import * as React from 'react'

import { type ColumnVisibilityState, type PaginationState } from '@tanstack/react-table'
import { Plus } from 'lucide-react'

import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import {
  listPackages,
  packageKeys,
  type PackagePageQuery,
  type PackageResp,
  type PackageStatus
} from '@/lib/api/package'
import type { PageResp } from '@/lib/api/types'

import { createPackageColumns, getPackageColumnLabels, type PackageAction } from './package-columns'
import { PackageDeleteDialog } from './package-delete-dialog'
import { PackageDetailDrawer } from './package-detail-drawer'
import { PackageFormDrawer } from './package-form-drawer'
import { PackageTable } from './package-table'

/** Newest first; the package table has no alias in its queries. */
const DEFAULT_SORT = 'createTime,desc'

const HIDDEN_BY_DEFAULT: ColumnVisibilityState = {
  createUserString: false,
  updateUserString: false,
  updateTime: false
}

function getStatusItems(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: t('crud.enabled') },
    { value: '2', label: t('crud.disabled') }
  ]
}

export function PackageList() {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canCreate = hasPermission('tenant:package:create')
  const canGet = hasPermission('tenant:package:get')
  const canUpdate = hasPermission('tenant:package:update')
  const canDelete = hasPermission('tenant:package:delete')
  const fullscreen = useFullscreenTransition()

  const [keyword, setKeyword] = React.useState('')
  const [status, setStatus] = React.useState<PackageStatus | undefined>(undefined)
  // One state per overlay: a null value means it is closed. The form drawer holds an object,
  // because a null id there means 新增.
  const [detailId, setDetailId] = React.useState<string | number | null>(null)
  const [formTarget, setFormTarget] = React.useState<{ packageId: string | number | null } | null>(null)
  const [deletingPackage, setDeletingPackage] = React.useState<PackageResp | null>(null)

  const handleAction = React.useCallback((action: PackageAction, pkg: PackageResp) => {
    if (action === 'detail') {
      setDetailId(pkg.id)
      return
    }

    if (action === 'edit') {
      setFormTarget({ packageId: pkg.id })
      return
    }

    setDeletingPackage(pkg)
  }, [])

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: PackagePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        sort: DEFAULT_SORT,
        description: keyword || undefined,
        status
      }
      return { queryKey: packageKeys.list(params), queryFn: (signal: AbortSignal) => listPackages(params, signal) }
    },
    [keyword, status]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) => createPackageColumns({ rowOffset, canGet, canUpdate, canDelete, onAction: handleAction }, t),
    [canGet, canUpdate, canDelete, handleAction, t]
  )

  const { query, table, resetPage, resetColumns } = useListTable<PackageResp, PageResp<PackageResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id),
    initialColumnVisibility: HIDDEN_BY_DEFAULT
  })

  const handleKeywordSearch = (next: string) => {
    setKeyword(next)
    resetPage()
  }

  const handleStatusChange = (value: string | null) => {
    setStatus(value === '1' ? 1 : value === '2' ? 2 : undefined)
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        clearable
        placeholder={t('crud.searchNameDescription')}
        onSearch={handleKeywordSearch}
      />
      <FilterSelect
        label={t('crud.status')}
        options={getStatusItems(t)}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={handleStatusChange}
        className="w-full sm:w-32"
      />
    </>
  )

  const actions = (
    <TableToolbar
      table={table}
      className="w-full xl:w-auto xl:justify-end"
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={resetColumns}
      columnLabels={getPackageColumnLabels(t)}
      actions={
        canCreate ? (
          <Button onClick={() => setFormTarget({ packageId: null })}>
            <Plus />
            {t('tenant.addPackage')}
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title={t('tenant.packages')}
        description={t('tenant.packagesDescription')}
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <TableFillArea fullscreen={fullscreen}>
          <PackageTable
            table={table}
            isLoading={query.isPending}
            isError={query.isError}
            isShowingPreviousRows={query.isPlaceholderData}
            onRetry={() => void query.refetch()}
            fillHeight
          />
        </TableFillArea>
      </ListPageCard>

      <PackageDetailDrawer packageId={detailId} open={detailId !== null} onClose={() => setDetailId(null)} />
      <PackageFormDrawer
        packageId={formTarget?.packageId ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <PackageDeleteDialog
        pkg={deletingPackage}
        open={deletingPackage !== null}
        onClose={() => setDeletingPackage(null)}
      />
    </>
  )
}
