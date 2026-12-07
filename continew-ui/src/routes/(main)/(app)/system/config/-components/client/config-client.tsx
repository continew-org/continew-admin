import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { type ColumnVisibilityState, type PaginationState } from '@tanstack/react-table'

import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import { listClient, type ClientResp } from '@/lib/api/client'
import { listAccountType } from '@/lib/api/common'
import type { PageResp } from '@/lib/api/types'
import { clientKeys } from '@/lib/query-keys'

import { type DictOption, toLabelMap, useDictOptions } from '../use-dict-options'
import {
  getAccountTypePresets,
  getAuthTypeOptions,
  createClientColumns,
  getLogoutModePresets,
  getReplacedRangePresets,
  type ClientAction
} from './columns'
import { ClientDeleteDialog } from './delete-dialog'
import { ClientDetailDrawer } from './detail-drawer'
import { ClientFormDrawer } from './form-drawer'

function getClientTypePresets(t: Translator): DictOption[] {
  return [
    { label: t('client.type.pc'), value: 'PC' },
    { label: t('client.type.app'), value: 'APP' },
    { label: t('client.type.mini'), value: 'MINI' },
    { label: t('client.type.web'), value: 'WEB' }
  ]
}

const HIDDEN_BY_DEFAULT: ColumnVisibilityState = {
  refreshTokenTimeout: false,
  refreshTokenMode: false,
  replacedRange: false,
  maxLoginCount: false,
  overflowLogoutMode: false,
  createUserString: false,
  updateUserString: false,
  updateTime: false
}

/** One skeleton width per column id, so hidden columns cannot shift the placeholder shapes. */
const SKELETON_WIDTHS: Record<string, string> = {
  index: 'mx-auto w-6',
  name: 'w-24',
  clientKey: 'w-24',
  clientId: 'w-28',
  clientType: 'w-20',
  authType: 'w-24',
  accessBoundary: 'w-28',
  status: 'mx-auto w-12 rounded-full',
  isConcurrent: 'mx-auto w-12 rounded-full',
  createTime: 'w-32',
  updateTime: 'w-32'
}

function getStatusOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: t('crud.enabled') },
    { value: '2', label: t('crud.disabled') }
  ]
}

export function ConfigClient() {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const [clientType, setClientType] = React.useState<string | undefined>(undefined)
  const [status, setStatus] = React.useState<number | undefined>(undefined)

  // One state per overlay: a null value means it is closed. The form drawer holds an object, because
  // a null id there means 新增.
  const [formTarget, setFormTarget] = React.useState<{ clientId: string | number | null } | null>(null)
  const [detailTarget, setDetailTarget] = React.useState<ClientResp | null>(null)
  const [deleteTarget, setDeleteTarget] = React.useState<ClientResp | null>(null)

  const clientTypeOptions = useDictOptions('client_type', getClientTypePresets)
  const authTypeOptions = useDictOptions('auth_type_enum', getAuthTypeOptions)
  // 账号类型来自后端已注册的账号体系，不是字典；接口失败或为空时保留内置的系统用户
  const { data: accountTypeData } = useQuery({
    queryKey: clientKeys.accountTypes(),
    queryFn: ({ signal }) => listAccountType(signal)
  })
  const accountTypeOptions = React.useMemo(
    () => (accountTypeData?.length ? accountTypeData : getAccountTypePresets(t)),
    [accountTypeData, t]
  )
  const replacedRangeOptions = useDictOptions('replaced_range_enum', getReplacedRangePresets)
  const logoutModeOptions = useDictOptions('logout_mode_enum', getLogoutModePresets)

  const clientTypeMap = React.useMemo(() => toLabelMap(clientTypeOptions), [clientTypeOptions])
  const accountTypeMap = React.useMemo(() => toLabelMap(accountTypeOptions), [accountTypeOptions])
  const authTypeMap = React.useMemo(() => toLabelMap(authTypeOptions), [authTypeOptions])
  const replacedRangeMap = React.useMemo(() => toLabelMap(replacedRangeOptions), [replacedRangeOptions])
  const logoutModeMap = React.useMemo(() => toLabelMap(logoutModeOptions), [logoutModeOptions])

  const handleRowAction = React.useCallback((action: ClientAction, record: ClientResp) => {
    if (action === 'detail') {
      setDetailTarget(record)
      return
    }

    if (action === 'edit') {
      setFormTarget({ clientId: record.id })
      return
    }

    setDeleteTarget(record)
  }, [])

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params = { page: pagination.pageIndex + 1, size: pagination.pageSize, clientType, status }
      return { queryKey: clientKeys.list(params), queryFn: (signal: AbortSignal) => listClient(params, signal) }
    },
    [clientType, status]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) =>
      createClientColumns(
        { clientTypeMap, authTypeMap, replacedRangeMap, logoutModeMap, onAction: handleRowAction },
        rowOffset,
        t
      ),
    [clientTypeMap, authTypeMap, replacedRangeMap, logoutModeMap, handleRowAction, t]
  )

  const { query, table, resetPage, resetColumns } = useListTable<ClientResp, PageResp<ClientResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id),
    initialColumnVisibility: HIDDEN_BY_DEFAULT
  })

  const filters = (
    <>
      <FilterSelect
        label={t('client.type')}
        options={[{ value: 'all', label: t('crud.all') }, ...clientTypeOptions]}
        value={clientType ?? 'all'}
        onValueChange={value => {
          setClientType(!value || value === 'all' ? undefined : value)
          resetPage()
        }}
        className="w-full sm:w-40"
      />
      <FilterSelect
        label={t('crud.status')}
        options={getStatusOptions(t)}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={value => {
          setStatus(!value || value === 'all' ? undefined : Number(value))
          resetPage()
        }}
        className="w-full sm:w-32"
      />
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
        hasPermission('system:client:create') && (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ clientId: null })}>
            <Plus />
            {t('client.add')}
          </Button>
        )
      }
    />
  )

  return (
    <>
      <ListPageCard
        title={t('client.config')}
        description={t('client.description')}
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
          skeletonWidths={table.getVisibleLeafColumns().map(column => SKELETON_WIDTHS[column.id] ?? 'w-24')}
        />
      </ListPageCard>

      <ClientFormDrawer
        clientId={formTarget?.clientId ?? null}
        open={formTarget !== null}
        clientTypeOptions={clientTypeOptions}
        accountTypeOptions={accountTypeOptions}
        authTypeOptions={authTypeOptions}
        replacedRangeOptions={replacedRangeOptions}
        logoutModeOptions={logoutModeOptions}
        onClose={() => setFormTarget(null)}
      />
      <ClientDetailDrawer
        client={detailTarget}
        open={detailTarget !== null}
        clientTypeMap={clientTypeMap}
        accountTypeMap={accountTypeMap}
        authTypeMap={authTypeMap}
        replacedRangeMap={replacedRangeMap}
        logoutModeMap={logoutModeMap}
        onClose={() => setDetailTarget(null)}
      />
      <ClientDeleteDialog client={deleteTarget} open={deleteTarget !== null} onClose={() => setDeleteTarget(null)} />
    </>
  )
}
