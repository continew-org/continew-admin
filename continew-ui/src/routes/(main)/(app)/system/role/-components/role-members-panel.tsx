import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'
import { type ColumnDef, type PaginationState, type RowSelectionState, useTable } from '@tanstack/react-table'

import { Plus, Trash2 } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { StatusCell } from '@/components/status-cell'
import { TablePagination } from '@/components/table-pagination'
import { TableSearch } from '@/components/table-search'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { toast } from '@/components/ui/toast'
import { useI18n } from '@/lib/i18n'
import { t as translateNow, type Translator } from '@/lib/i18n/messages'
import { listRoleUsers, roleKeys, type RoleResp, type RoleUserResp, unassignRoleFromUsers } from '@/lib/api/role'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { dataTableFeatures, type DataTableFeatures } from '@/lib/data-table-features'
import { getPinnedCellStyle } from '@/lib/pinned-column-style'
import { pinActionsColumn } from '@/lib/table-pin-actions'

import { RoleUserAddDrawer } from './role-user-add-drawer'

interface RoleMembersPanelProps {
  readonly role: RoleResp
  readonly canAssign: boolean
  readonly canUnassign: boolean
}

const EMPTY_MEMBERS: RoleUserResp[] = []

interface MemberColumnOptions {
  readonly canUnassign: boolean
  readonly isUnassigning: boolean
  readonly onUnassign: (member: RoleUserResp) => void
  /** Rows already shown on earlier pages, so the serial number keeps counting across pages. */
  readonly rowOffset: number
}

function createMemberColumns(
  { canUnassign, isUnassigning, onUnassign, rowOffset }: MemberColumnOptions,
  t: Translator
): ColumnDef<DataTableFeatures, RoleUserResp>[] {
  const columns: ColumnDef<DataTableFeatures, RoleUserResp>[] = [
    {
      id: 'select',
      header: ({ table }) => {
        const isAll = table.getIsAllPageRowsSelected()
        const isSome = table.getIsSomePageRowsSelected()

        return (
          <div className="flex items-center justify-center">
            <Checkbox
              aria-label={t('crud.selectPage')}
              checked={isAll}
              indeterminate={!isAll && isSome}
              onCheckedChange={value => table.toggleAllPageRowsSelected(Boolean(value))}
            />
          </div>
        )
      },
      cell: ({ row }) => (
        <div className="flex items-center justify-center">
          <Checkbox
            aria-label={row.original.nickname || row.original.username}
            checked={row.getIsSelected()}
            onCheckedChange={value => row.toggleSelected(Boolean(value))}
          />
        </div>
      ),
      enableSorting: false,
      size: 36
    },
    {
      id: 'index',
      header: t('crud.index'),
      enableSorting: false,
      cell: ({ row }) => <span className="tabular-nums">{rowOffset + row.index + 1}</span>
    },
    {
      accessorKey: 'nickname',
      header: t('profile.nickname'),
      cell: ({ row }) => <span>{row.original.nickname || EMPTY_PLACEHOLDER}</span>
    },
    {
      accessorKey: 'username',
      header: t('login.username'),
      cell: ({ row }) => <span>{row.original.username || EMPTY_PLACEHOLDER}</span>
    },
    {
      accessorKey: 'deptName',
      header: t('user.department'),
      cell: ({ row }) => <span>{row.original.deptName || EMPTY_PLACEHOLDER}</span>
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    }
  ]

  if (canUnassign) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      cell: ({ row }) => (
        <div className="flex items-center justify-center">
          <Button variant="destructive" disabled={isUnassigning} onClick={() => onUnassign(row.original)}>
            {t('role.unassign')}
          </Button>
        </div>
      )
    })
  }

  return columns
}

export function RoleMembersPanel({ role, canAssign, canUnassign }: RoleMembersPanelProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()

  const [pagination, setPagination] = React.useState<PaginationState>({ pageIndex: 0, pageSize: 10 })
  const [rowSelection, setRowSelection] = React.useState<RowSelectionState>({})
  const [keyword, setKeyword] = React.useState('')
  const [isAddOpen, setIsAddOpen] = React.useState(false)
  const [isUnassigning, setIsUnassigning] = React.useState(false)

  React.useEffect(() => {
    setPagination({ pageIndex: 0, pageSize: 10 })
    setRowSelection({})
    setKeyword('')
    setIsAddOpen(false)
  }, [role.id])

  const memberParams = {
    page: pagination.pageIndex + 1,
    size: pagination.pageSize,
    description: keyword || undefined
  }

  const query = useQuery({
    queryKey: roleKeys.users(role.id, memberParams),
    queryFn: ({ signal }) => listRoleUsers(role.id, memberParams, signal)
  })

  const total = query.data?.total ?? 0
  const pageCount = Math.max(Math.ceil(total / pagination.pageSize), 1)

  const refreshMembers = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: roleKeys.usersRoot(role.id) })
    void queryClient.invalidateQueries({ queryKey: roleKeys.userIds(role.id) })
  }, [queryClient, role.id])

  const handleUnassignSingle = React.useCallback(
    async (member: RoleUserResp) => {
      setIsUnassigning(true)
      try {
        await unassignRoleFromUsers([member.id])
        toast.add({ title: translateNow('role.unassigned'), type: 'success' })
        refreshMembers()
      } catch {
        // The HTTP layer already reported the failure.
      } finally {
        setIsUnassigning(false)
      }
    },
    [refreshMembers]
  )

  const selectedCount = Object.keys(rowSelection).length

  const handleUnassignBatch = async () => {
    const selectedIds = Object.keys(rowSelection)
    if (selectedIds.length === 0) return

    setIsUnassigning(true)
    try {
      await unassignRoleFromUsers(selectedIds)
      toast.add({ title: translateNow('role.unassignedCount', { count: selectedIds.length }), type: 'success' })
      setRowSelection({})
      refreshMembers()
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsUnassigning(false)
    }
  }

  const handleSearch = (next: string) => {
    setKeyword(next)
    setPagination(current => (current.pageIndex === 0 ? current : { ...current, pageIndex: 0 }))
  }

  const columns = React.useMemo(
    () =>
      createMemberColumns(
        {
          canUnassign,
          isUnassigning,
          onUnassign: handleUnassignSingle,
          rowOffset: pagination.pageIndex * pagination.pageSize
        },
        t
      ),
    [canUnassign, isUnassigning, handleUnassignSingle, pagination.pageIndex, pagination.pageSize, t]
  )

  const table = useTable({
    features: dataTableFeatures,
    data: query.data?.list ?? EMPTY_MEMBERS,
    columns,
    enableColumnPinning: false,
    initialState: { columnPinning: pinActionsColumn(columns), columnSizing: { actions: 96 } },
    state: { pagination, rowSelection },
    manualPagination: true,
    rowCount: total,
    pageCount,
    autoResetPageIndex: false,
    enableRowSelection: true,
    onPaginationChange: setPagination,
    onRowSelectionChange: setRowSelection,
    getRowId: row => String(row.id)
  })

  return (
    <div className="flex min-h-0 flex-1 flex-col gap-3 p-4 md:p-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="w-full sm:w-64">
          <TableSearch className="h-8" placeholder={t('role.searchMembers')} onSearch={handleSearch} />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {canAssign && (
            <Button size="sm" onClick={() => setIsAddOpen(true)}>
              <Plus />
              {t('role.addMembers')}
            </Button>
          )}
          {canUnassign && (
            <Button
              variant="destructive"
              size="sm"
              disabled={selectedCount === 0 || isUnassigning}
              onClick={() => void handleUnassignBatch()}
            >
              <Trash2 />
              {selectedCount > 0 ? t('role.removeCount', { count: selectedCount }) : t('role.removeSelected')}
            </Button>
          )}
        </div>
      </div>

      <div className="flex min-h-[320px] min-w-0 flex-1 flex-col rounded-md border *:data-[slot=table-container]:min-h-0 *:data-[slot=table-container]:flex-1 *:data-[slot=table-container]:overflow-auto md:min-h-0">
        <Table scrollArea>
          <TableHeader>
            {table.getHeaderGroups().map(headerGroup => (
              <TableRow key={headerGroup.id}>
                {headerGroup.headers.map(header => (
                  <TableHead
                    key={header.id}
                    pinned={header.column.getIsPinned()}
                    style={getPinnedCellStyle(header.column)}
                  >
                    {header.isPlaceholder ? null : <table.FlexRender header={header} />}
                  </TableHead>
                ))}
              </TableRow>
            ))}
          </TableHeader>

          <TableBody>
            {table.getRowModel().rows.length ? (
              table.getRowModel().rows.map(row => (
                <TableRow key={row.id} data-state={row.getIsSelected() ? 'selected' : undefined}>
                  {row.getVisibleCells().map(cell => (
                    <TableCell key={cell.id} pinned={cell.column.getIsPinned()} style={getPinnedCellStyle(cell.column)}>
                      <table.FlexRender cell={cell} />
                    </TableCell>
                  ))}
                </TableRow>
              ))
            ) : query.isPending ? (
              Array.from({ length: 4 }).map((_, index) => (
                <TableRow key={index}>
                  <TableCell colSpan={columns.length} className="py-3">
                    <Skeleton className="h-4 w-full" />
                  </TableCell>
                </TableRow>
              ))
            ) : query.isError ? (
              <TableRow>
                <TableCell colSpan={columns.length} className="h-32">
                  <QueryState state="error" onRetry={() => void query.refetch()} />
                </TableCell>
              </TableRow>
            ) : (
              <TableRow>
                <TableCell colSpan={columns.length} className="h-32">
                  <QueryState state="empty" title={t('role.noMembers')} />
                </TableCell>
              </TableRow>
            )}
          </TableBody>
        </Table>
      </div>

      <TablePagination table={table} showTopBorder={false} />

      <RoleUserAddDrawer role={role} open={isAddOpen} onClose={() => setIsAddOpen(false)} onSuccess={refreshMembers} />
    </div>
  )
}
