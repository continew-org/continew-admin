import * as React from 'react'

import { useMutation, useQueryClient } from '@tanstack/react-query'
import { type ColumnVisibilityState, type PaginationState } from '@tanstack/react-table'

import { Plus, RefreshCw } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import { type Translator, t as translateNow } from '@/lib/i18n/messages'
import { listSmsConfig, setDefaultSmsConfig, type SmsConfigResp } from '@/lib/api/sms'
import type { PageResp } from '@/lib/api/types'
import { reportError } from '@/lib/http'
import { smsKeys } from '@/lib/query-keys'

import { type DictOption, toLabelMap, useDictOptions } from '../use-dict-options'
import { createSmsColumns, type SmsAction } from './columns'
import { SmsDeleteDialog } from './delete-dialog'
import { SmsFormDrawer } from './form-drawer'

function getSupplierPresets(t: Translator): DictOption[] {
  return [
    { label: t('sms.provider.aliyun'), value: 'alibaba' },
    { label: t('sms.provider.tencent'), value: 'tencent' },
    { label: t('sms.provider.huawei'), value: 'huawei' },
    { label: t('sms.provider.yuntongxun'), value: 'cloopen' },
    { label: t('sms.provider.netease'), value: 'netease' },
    { label: t('sms.provider.emay'), value: 'emay' },
    { label: t('sms.provider.zhutong'), value: 'zhutong' },
    { label: t('sms.provider.dingyou'), value: 'dingyou' },
    { label: t('sms.provider.lianlu'), value: 'lianlu' },
    { label: t('sms.provider.luosimao'), value: 'luosimao' }
  ]
}

const HIDDEN_BY_DEFAULT: ColumnVisibilityState = {
  updateTime: false,
  createTime: false
}

export function ConfigSms() {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const [searchInput, setSearchInput] = React.useState('')
  const [keyword, setKeyword] = React.useState('')
  const [supplier, setSupplier] = React.useState<string | undefined>(undefined)

  // One state per overlay: a null value means it is closed. The form drawer holds an object, because
  // a null id there means 新增.
  const [formTarget, setFormTarget] = React.useState<{ smsId: string | number | null } | null>(null)
  const [deleteTarget, setDeleteTarget] = React.useState<SmsConfigResp | null>(null)

  const supplierOptions = useDictOptions('sms_supplier', getSupplierPresets)
  const supplierMap = React.useMemo(() => toLabelMap(supplierOptions), [supplierOptions])

  const setDefaultMutation = useMutation({
    mutationFn: (id: string | number) => setDefaultSmsConfig(id),
    onSuccess: () => {
      toast.add({ title: translateNow('crud.defaultSaved'), type: 'success' })
      void queryClient.invalidateQueries({ queryKey: smsKeys.all })
    },
    onError: err => reportError(err, translateNow('crud.setFailed'))
  })

  const handleRowAction = React.useCallback(
    (action: SmsAction, record: SmsConfigResp) => {
      if (action === 'edit') {
        setFormTarget({ smsId: record.id })
        return
      }

      if (action === 'setDefault') {
        setDefaultMutation.mutate(record.id)
        return
      }

      setDeleteTarget(record)
    },
    [setDefaultMutation]
  )

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params = { page: pagination.pageIndex + 1, size: pagination.pageSize, name: keyword || undefined, supplier }
      return { queryKey: smsKeys.list(params), queryFn: (signal: AbortSignal) => listSmsConfig(params, signal) }
    },
    [keyword, supplier]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) => createSmsColumns({ supplierMap, onAction: handleRowAction }, rowOffset, t),
    [supplierMap, handleRowAction, t]
  )

  const { query, table, resetPage, resetColumns } = useListTable<SmsConfigResp, PageResp<SmsConfigResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id),
    initialColumnVisibility: HIDDEN_BY_DEFAULT
  })

  const handleSearch = React.useCallback(
    (next: string) => {
      setKeyword(next)
      resetPage()
    },
    [resetPage]
  )

  const handleResetFilters = () => {
    setSearchInput('')
    setKeyword('')
    setSupplier(undefined)
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-60"
        value={searchInput}
        onValueChange={setSearchInput}
        onSearch={handleSearch}
        placeholder={t('sms.searchName')}
      />
      <FilterSelect
        label={t('sms.provider')}
        options={[{ value: 'all', label: t('crud.all') }, ...supplierOptions]}
        value={supplier ?? 'all'}
        onValueChange={value => {
          setSupplier(!value || value === 'all' ? undefined : value)
          resetPage()
        }}
        className="w-full sm:w-32"
      />
      {(keyword !== '' || supplier !== undefined) && (
        <Button type="button" variant="ghost" onClick={handleResetFilters}>
          <RefreshCw />
          {t('crud.reset')}
        </Button>
      )}
    </>
  )

  const actions = (
    <TableToolbar
      table={table}
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={resetColumns}
      actions={
        hasPermission('system:smsConfig:create') && (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ smsId: null })}>
            <Plus />
            {t('config.add')}
          </Button>
        )
      }
    />
  )

  return (
    <>
      <ListPageCard
        title={t('sms.settings')}
        description={t('sms.description')}
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <DataTable
          table={table}
          isLoading={query.isPending}
          isError={query.isError}
          isShowingPreviousRows={query.isPlaceholderData}
          onRetry={() => void query.refetch()}
          skeletonWidths={['mx-auto w-6', 'w-24', 'w-16', 'w-28', 'w-20']}
        />
      </ListPageCard>

      <SmsFormDrawer
        smsId={formTarget?.smsId ?? null}
        open={formTarget !== null}
        supplierOptions={supplierOptions}
        onClose={() => setFormTarget(null)}
      />
      <SmsDeleteDialog sms={deleteTarget} open={deleteTarget !== null} onClose={() => setDeleteTarget(null)} />
    </>
  )
}
