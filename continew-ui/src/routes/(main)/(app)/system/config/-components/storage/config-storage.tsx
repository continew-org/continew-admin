import * as React from 'react'

import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { Cloud, HardDrive, RefreshCw } from 'lucide-react'

import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableSearch } from '@/components/table-search'
import { Button } from '@/components/ui/button'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import { type Translator, t as translateNow } from '@/lib/i18n/messages'
import {
  listStorage,
  setDefaultStorage,
  type StorageResp,
  type StorageStatus,
  type StorageType,
  updateStorageStatus
} from '@/lib/api/storage'
import { storageKeys } from '@/lib/query-keys'

import {
  createLocalStorageColumns,
  createOssStorageColumns,
  LOCAL_TABLE_MIN_WIDTH,
  OSS_TABLE_MIN_WIDTH,
  type StorageAction
} from './columns'
import { StorageDeleteDialog } from './delete-dialog'
import { StorageFormDrawer } from './form-drawer'
import { StorageGroupPanel } from './group-panel'
import { StorageToolbar } from './toolbar'

/** The list endpoint is unpaged, so the backend orders it by the storage's own 排序 column. */
const DEFAULT_SORT = ['sort,asc']

/** Stable empty array, so a failed query does not rebuild the group rows on every render. */
const EMPTY_STORAGES: StorageResp[] = []

function getTypeOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: t('storage.local') },
    { value: '2', label: t('storage.object') }
  ]
}

function getStatusOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: t('crud.enabled') },
    { value: '2', label: t('crud.disabled') }
  ]
}

interface StorageFormTarget {
  readonly type: StorageType
  /** `null` creates a storage of that type; an id edits it. */
  readonly storageId: string | number | null
}

export function ConfigStorage() {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const [searchInput, setSearchInput] = React.useState('')
  const [keyword, setKeyword] = React.useState('')
  const [type, setType] = React.useState<StorageType | undefined>(undefined)
  const [status, setStatus] = React.useState<StorageStatus | undefined>(undefined)

  // One state per overlay: a null value means it is closed, and a null id inside the form target
  // means 新增 (of that type).
  const [formTarget, setFormTarget] = React.useState<StorageFormTarget | null>(null)
  const [deleteTarget, setDeleteTarget] = React.useState<StorageResp | null>(null)

  const query = useQuery({
    queryKey: storageKeys.list({ description: keyword || undefined, type, status, sort: DEFAULT_SORT }),
    queryFn: ({ signal }) =>
      listStorage({ description: keyword || undefined, type, status, sort: DEFAULT_SORT }, signal),
    placeholderData: keepPreviousData
  })

  const storages = query.data ?? EMPTY_STORAGES
  const localStorages = React.useMemo(() => storages.filter(storage => storage.type === 1), [storages])
  const ossStorages = React.useMemo(() => storages.filter(storage => storage.type === 2), [storages])

  const setDefaultMutation = useMutation({
    mutationFn: (id: string | number) => setDefaultStorage(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: storageKeys.all })
      toast.add({ title: translateNow('storage.defaultSaved'), type: 'success' })
    }
  })

  const statusMutation = useMutation({
    mutationFn: ({ id, nextStatus }: { id: string | number; nextStatus: StorageStatus }) =>
      updateStorageStatus(id, nextStatus),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: storageKeys.all })
      toast.add({ title: translateNow('crud.statusUpdated'), type: 'success' })
    }
  })

  const handleRowAction = React.useCallback(
    (action: StorageAction, storage: StorageResp) => {
      if (action === 'edit') {
        setFormTarget({ type: storage.type, storageId: storage.id })
        return
      }

      if (action === 'setDefault') {
        setDefaultMutation.mutate(storage.id)
        return
      }

      if (action === 'toggleStatus') {
        statusMutation.mutate({ id: storage.id, nextStatus: storage.status === 1 ? 2 : 1 })
        return
      }

      setDeleteTarget(storage)
    },
    [setDefaultMutation, statusMutation]
  )

  const localColumns = React.useMemo(
    () => createLocalStorageColumns({ onAction: handleRowAction }, t),
    [handleRowAction, t]
  )
  const ossColumns = React.useMemo(
    () => createOssStorageColumns({ onAction: handleRowAction }, t),
    [handleRowAction, t]
  )

  const hasActiveFilters = keyword !== '' || type !== undefined || status !== undefined

  const handleResetFilters = () => {
    setSearchInput('')
    setKeyword('')
    setType(undefined)
    setStatus(undefined)
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        value={searchInput}
        onValueChange={setSearchInput}
        onSearch={setKeyword}
        placeholder={t('storage.search')}
      />
      <FilterSelect
        label={t('crud.type')}
        options={getTypeOptions(t)}
        value={type === undefined ? 'all' : String(type)}
        onValueChange={value => setType(!value || value === 'all' ? undefined : (Number(value) as StorageType))}
        className="w-full sm:w-32"
      />
      <FilterSelect
        label={t('crud.status')}
        options={getStatusOptions(t)}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={value => setStatus(!value || value === 'all' ? undefined : (Number(value) as StorageStatus))}
        className="w-full sm:w-32"
      />
      {hasActiveFilters && (
        <Button type="button" variant="ghost" onClick={handleResetFilters}>
          <RefreshCw />
          {t('crud.reset')}
        </Button>
      )}
    </>
  )

  const actions = (
    <StorageToolbar
      canCreate={hasPermission('system:storage:create')}
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onCreate={type => setFormTarget({ type, storageId: null })}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
    />
  )

  return (
    <>
      <ListPageCard
        title={t('storage.settings')}
        description={t('storage.description')}
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <div className="flex flex-col">
          {type !== 2 && (
            <StorageGroupPanel
              title={t('storage.local')}
              icon={<HardDrive className="size-4 text-muted-foreground" />}
              minWidth={LOCAL_TABLE_MIN_WIDTH}
              items={localStorages}
              columns={localColumns}
              isLoading={query.isPending}
            />
          )}

          {type !== 1 && (
            <StorageGroupPanel
              title={t('storage.object')}
              icon={<Cloud className="size-4 text-muted-foreground" />}
              minWidth={OSS_TABLE_MIN_WIDTH}
              items={ossStorages}
              columns={ossColumns}
              isLoading={query.isPending}
            />
          )}
        </div>
      </ListPageCard>

      <StorageFormDrawer
        storageId={formTarget?.storageId ?? null}
        storageType={formTarget?.type ?? 1}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <StorageDeleteDialog storage={deleteTarget} open={deleteTarget !== null} onClose={() => setDeleteTarget(null)} />
    </>
  )
}
