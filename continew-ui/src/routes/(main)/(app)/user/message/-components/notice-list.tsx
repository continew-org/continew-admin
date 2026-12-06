import * as React from 'react'

import type { ColumnDef, PaginationState } from '@tanstack/react-table'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import { listUserNotices, type UserNoticePageQuery } from '@/lib/api/message'
import type { NoticeResp } from '@/lib/api/notice'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { messageKeys } from '@/lib/query-keys'
import { NoticeTypeBadge } from '@/routes/(main)/(app)/system/notice/-components/notice-display'
import { useNoticeDicts } from '@/routes/(main)/(app)/system/notice/-components/use-notice-dicts'
import { NoticeViewDrawer } from '@/routes/(main)/(app)/system/notice/-components/notice-view-drawer'

import { UnreadDot } from './message-display'

const DEFAULT_SORT = 'publishTime,desc'

type NoticeColumn = ColumnDef<DataTableFeatures, NoticeResp>

function createNoticeColumns(
  typeOptions: { value: string; label: string }[],
  onView: (notice: NoticeResp) => void,
  t: Translator
): NoticeColumn[] {
  return [
    {
      accessorKey: 'title',
      header: t('crud.title'),
      cell: ({ row }) => (
        <button
          type="button"
          className="flex max-w-96 min-w-0 items-center gap-2 text-left hover:text-primary"
          onClick={() => onView(row.original)}
        >
          <UnreadDot unread={!row.original.isRead} />
          <span className={row.original.isRead ? 'truncate text-muted-foreground' : 'truncate font-medium'}>
            {row.original.title}
          </span>
          {row.original.isTop && <span className="shrink-0 text-xs text-primary">{t('shell.pinned')}</span>}
        </button>
      )
    },
    {
      accessorKey: 'type',
      header: t('notice.category'),
      cell: ({ row }) => <NoticeTypeBadge type={row.original.type} options={typeOptions} />
    },
    {
      accessorKey: 'isRead',
      header: t('crud.status'),
      cell: ({ row }) => (
        <span className={row.original.isRead ? 'text-muted-foreground' : 'text-destructive'}>
          {row.original.isRead ? t('message.read') : t('message.unread')}
        </span>
      )
    },
    { accessorKey: 'createUserString', header: t('notice.publisher') },
    {
      accessorKey: 'publishTime',
      header: t('notice.publishTime'),
      cell: ({ row }) => formatLocalDateTime(row.original.publishTime)
    }
  ]
}

export function NoticeList() {
  const { t } = useI18n()
  const { typeOptions } = useNoticeDicts()
  const fullscreen = useFullscreenTransition()
  const [viewId, setViewId] = React.useState<string | number | null>(null)
  const [title, setTitle] = React.useState('')
  const [type, setType] = React.useState<string | undefined>(undefined)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: UserNoticePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        sort: DEFAULT_SORT,
        title: title || undefined,
        type
      }
      return {
        queryKey: messageKeys.noticeList(params),
        queryFn: (signal: AbortSignal) => listUserNotices(params, signal)
      }
    },
    [title, type]
  )

  const buildColumns = React.useCallback(
    () => createNoticeColumns(typeOptions, notice => setViewId(notice.id), t),
    [typeOptions, t]
  )

  const { query, table, resetPage, resetColumns } = useListTable<NoticeResp, PageResp<NoticeResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const handleSearch = (next: string) => {
    setTitle(next)
    resetPage()
  }

  const handleTypeChange = (value: string | null) => {
    setType(value === 'all' ? undefined : (value ?? undefined))
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full md:w-56"
        clearable
        placeholder={t('message.searchTitle')}
        onSearch={handleSearch}
      />
      <FilterSelect
        label={t('notice.category')}
        options={[{ value: 'all', label: t('crud.all') }, ...typeOptions]}
        value={type ?? 'all'}
        onValueChange={handleTypeChange}
        className="w-full sm:w-36"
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
    />
  )

  return (
    <>
      <ListPageCard
        title={t('message.notices')}
        description={t('message.noticesDescription')}
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <TableFillArea fullscreen={fullscreen}>
          <DataTable
            table={table}
            isLoading={query.isPending}
            isError={query.isError}
            isShowingPreviousRows={query.isPlaceholderData}
            onRetry={() => void query.refetch()}
            emptyTitle={t('shell.noNotices')}
            fillHeight
          />
        </TableFillArea>
      </ListPageCard>

      <NoticeViewDrawer noticeId={viewId} open={viewId !== null} onClose={() => setViewId(null)} source="self" />
    </>
  )
}
