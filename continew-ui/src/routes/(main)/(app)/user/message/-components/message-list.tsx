import * as React from 'react'

import { useQueryClient } from '@tanstack/react-query'
import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { CheckCheck, Eye, MailCheck, Trash2 } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { type Translator, t as translateNow } from '@/lib/i18n/messages'
import {
  deleteMessages,
  listMessages,
  type MessagePageQuery,
  type MessageResp,
  type MessageType,
  readAllMessages,
  readMessages
} from '@/lib/api/message'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { reportError } from '@/lib/http'
import { messageKeys } from '@/lib/query-keys'

import { messageTypeLabel, MessageTypeBadge, UnreadDot } from './message-display'
import { MessageDetailDrawer } from './message-detail-drawer'
import { useUnreadCounts } from './use-messages'

const DEFAULT_SORT = 'createTime,desc'

function getTypeOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: messageTypeLabel(1, t) },
    { value: '2', label: messageTypeLabel(2, t) }
  ]
}
function getReadOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: 'unread', label: t('message.unread') },
    { value: 'read', label: t('message.read') }
  ]
}

type MessageColumn = ColumnDef<DataTableFeatures, MessageResp>

interface MessageColumnOptions {
  readonly selected: ReadonlySet<string>
  readonly pageIds: React.RefObject<string[]>
  readonly onSelect: (ids: string[], checked: boolean) => void
  readonly onView: (message: MessageResp) => void
  readonly onRead: (message: MessageResp) => void
  readonly onDelete: (message: MessageResp) => void
}

function SelectAll({ selected, pageIds, onSelect }: Pick<MessageColumnOptions, 'selected' | 'pageIds' | 'onSelect'>) {
  const ids = pageIds.current
  const count = ids.filter(id => selected.has(id)).length

  return (
    <div className="flex items-center justify-center">
      <Checkbox
        checked={ids.length > 0 && count === ids.length}
        indeterminate={count > 0 && count < ids.length}
        // Read the ids on click: this header can render before the first page has arrived.
        onCheckedChange={checked => onSelect(pageIds.current, Boolean(checked))}
      />
    </div>
  )
}

function createMessageColumns(
  { selected, pageIds, onSelect, onView, onRead, onDelete }: MessageColumnOptions,
  t: Translator
): MessageColumn[] {
  return [
    {
      id: 'select',
      header: () => <SelectAll selected={selected} pageIds={pageIds} onSelect={onSelect} />,
      enableHiding: false,
      cell: ({ row }) => (
        <div className="flex items-center justify-center">
          <Checkbox
            checked={selected.has(String(row.original.id))}
            onCheckedChange={checked => onSelect([String(row.original.id)], Boolean(checked))}
          />
        </div>
      )
    },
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
        </button>
      )
    },
    {
      accessorKey: 'type',
      header: t('crud.type'),
      cell: ({ row }) => <MessageTypeBadge type={row.original.type} />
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
    {
      accessorKey: 'createTime',
      header: t('date.time'),
      cell: ({ row }) => formatLocalDateTime(row.original.createTime)
    },
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <div className="flex items-center justify-center">
          <RowActionsMenu>
            <DropdownMenuGroup>
              <DropdownMenuItem onClick={() => onView(row.original)}>
                <Eye />
                {t('crud.view')}
              </DropdownMenuItem>
              <DropdownMenuItem disabled={row.original.isRead} onClick={() => onRead(row.original)}>
                <MailCheck />
                {t('message.markRead')}
              </DropdownMenuItem>
            </DropdownMenuGroup>
            <DropdownMenuSeparator />
            <DropdownMenuItem variant="destructive" onClick={() => onDelete(row.original)}>
              <Trash2 />
              {t('crud.delete')}
            </DropdownMenuItem>
          </RowActionsMenu>
        </div>
      )
    }
  ]
}

function getColumnLabels(t: Translator): Record<string, string> {
  return { select: t('message.select'), actions: t('crud.actions') }
}

export function MessageList() {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const { messageCount } = useUnreadCounts()
  const fullscreen = useFullscreenTransition()
  const pageIds = React.useRef<string[]>([])
  const [selected, setSelected] = React.useState<ReadonlySet<string>>(() => new Set())
  const [viewId, setViewId] = React.useState<string | number | null>(null)
  const [deleteIds, setDeleteIds] = React.useState<string[] | null>(null)
  const [isReading, setIsReading] = React.useState(false)

  const [title, setTitle] = React.useState('')
  const [type, setType] = React.useState<MessageType | undefined>(undefined)
  const [isRead, setIsRead] = React.useState<boolean | undefined>(undefined)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: MessagePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        sort: DEFAULT_SORT,
        title: title || undefined,
        type,
        isRead
      }
      return { queryKey: messageKeys.list(params), queryFn: (signal: AbortSignal) => listMessages(params, signal) }
    },
    [title, type, isRead]
  )

  const refresh = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: messageKeys.unread() })
    void queryClient.invalidateQueries({ queryKey: messageKeys.lists() })
  }, [queryClient])

  const markRead = React.useCallback(
    async (ids: string[] | null) => {
      setIsReading(true)
      try {
        await (ids ? readMessages(ids) : readAllMessages())
        toast.add({
          title: ids ? translateNow('message.markedRead') : translateNow('message.allMarked'),
          type: 'success'
        })
        setSelected(new Set())
        refresh()
      } catch (error) {
        reportError(error)
      } finally {
        setIsReading(false)
      }
    },
    [refresh, setIsReading, setSelected]
  )

  const onSelect = React.useCallback(
    (ids: string[], checked: boolean) => {
      setSelected(previous => {
        const next = new Set(previous)
        for (const id of ids) {
          if (checked) next.add(id)
          else next.delete(id)
        }
        return next
      })
    },
    [setSelected]
  )

  const buildColumns = React.useCallback(
    () =>
      createMessageColumns(
        {
          selected,
          pageIds,
          onSelect,
          onView: message => setViewId(message.id),
          onRead: message => void markRead([String(message.id)]),
          onDelete: message => setDeleteIds([String(message.id)])
        },
        t
      ),
    [selected, onSelect, markRead, setViewId, setDeleteIds, t]
  )

  const { query, table, resetPage, resetColumns } = useListTable<MessageResp, PageResp<MessageResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  // Track the current page's ids so select-all only ever acts on visible rows.
  React.useEffect(() => {
    pageIds.current = (query.data?.list ?? []).map(row => String(row.id))
  }, [query.data])

  const handleSearch = (next: string) => {
    setTitle(next)
    resetPage()
  }

  const handleTypeChange = (value: string | null) => {
    setType(value === '1' ? 1 : value === '2' ? 2 : undefined)
    resetPage()
  }

  const handleReadChange = (value: string | null) => {
    setIsRead(value === 'read' ? true : value === 'unread' ? false : undefined)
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
        label={t('crud.type')}
        options={getTypeOptions(t)}
        value={type === undefined ? 'all' : String(type)}
        onValueChange={handleTypeChange}
        className="w-full sm:w-36"
      />
      <FilterSelect
        label={t('crud.status')}
        options={getReadOptions(t)}
        value={isRead === true ? 'read' : isRead === false ? 'unread' : 'all'}
        onValueChange={handleReadChange}
        className="w-full sm:w-32"
      />
    </>
  )

  const ids = pageIds.current.filter(id => selected.has(id))
  const suffix = ids.length > 0 ? ` (${ids.length})` : ''

  const actions = (
    <TableToolbar
      table={table}
      className="w-full xl:w-auto xl:justify-end"
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={resetColumns}
      columnLabels={getColumnLabels(t)}
      actions={
        <>
          <Button variant="outline" disabled={ids.length === 0 || isReading} onClick={() => void markRead(ids)}>
            <MailCheck />
            {t('message.markRead')}
            {suffix}
          </Button>
          <Button variant="outline" disabled={ids.length === 0} onClick={() => setDeleteIds(ids)}>
            <Trash2 />
            {t('crud.delete')}
            {suffix}
          </Button>
          <Button disabled={messageCount === 0 || isReading} onClick={() => void markRead(null)}>
            <CheckCheck />
            {t('shell.markRead')}
          </Button>
        </>
      }
    />
  )

  return (
    <>
      <ListPageCard
        title={t('message.inbox')}
        description={t('message.description')}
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
            emptyTitle={t('shell.noMessages')}
            fillHeight
          />
        </TableFillArea>
      </ListPageCard>

      <MessageDetailDrawer messageId={viewId} open={viewId !== null} onClose={() => setViewId(null)} />
      <DeleteConfirmDialog
        open={deleteIds !== null}
        onClose={() => setDeleteIds(null)}
        title={t('message.delete')}
        description={
          deleteIds && deleteIds.length > 1
            ? t('message.deleteSelected', { count: deleteIds.length })
            : t('message.deleteOne')
        }
        action={async () => {
          await deleteMessages(deleteIds ?? [])
          setSelected(new Set())
        }}
        invalidateKeys={[messageKeys.unread(), messageKeys.lists()]}
      />
    </>
  )
}
