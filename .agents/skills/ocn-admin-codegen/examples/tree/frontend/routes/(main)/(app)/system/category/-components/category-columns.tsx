import type { ColumnDef } from '@tanstack/react-table'

import { ChevronRight, FolderTree, PenLine, Plus, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import type { CategoryResp } from '@/lib/api/category'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { cn } from 'cn'

export type CategoryAction = 'edit' | 'add-child' | 'delete'

const ROW_ACTION_PERMISSIONS = ['system:category:create', 'system:category:update', 'system:category:delete']

function RowActions({
  category,
  onAction
}: {
  category: CategoryResp
  onAction: (action: CategoryAction, category: CategoryResp) => void
}) {
  const { hasPermission, hasAnyPermission } = usePermission()

  if (!hasAnyPermission(ROW_ACTION_PERMISSIONS)) {
    return null
  }

  const canCreate = hasPermission('system:category:create')
  const canUpdate = hasPermission('system:category:update')
  const canDelete = hasPermission('system:category:delete')
  const hasChildren = Boolean(category.children?.length)

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu showMenu={canCreate || canUpdate || canDelete}>
        <DropdownMenuGroup>
          {canUpdate ? (
            <DropdownMenuItem onClick={() => onAction('edit', category)}>
              <PenLine />
              修改分类
            </DropdownMenuItem>
          ) : null}
          {canCreate ? (
            <DropdownMenuItem onClick={() => onAction('add-child', category)}>
              <Plus />
              添加下级
            </DropdownMenuItem>
          ) : null}
        </DropdownMenuGroup>
        {canDelete ? (
          <>
            <DropdownMenuSeparator />
            <DropdownMenuGroup>
              <DropdownMenuItem
                variant="destructive"
                disabled={hasChildren}
                onClick={() => onAction('delete', category)}
              >
                <Trash2 />
                {hasChildren ? '存在下级' : '删除'}
              </DropdownMenuItem>
            </DropdownMenuGroup>
          </>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the category tree columns; the first cell owns the expand button and depth indent. */
export function createCategoryColumns(
  onAction: (action: CategoryAction, category: CategoryResp) => void
): ColumnDef<DataTableFeatures, CategoryResp>[] {
  return [
    {
      accessorKey: 'name',
      header: '分类名称',
      enableHiding: false,
      cell: ({ row }) => {
        const category = row.original
        const canExpand = row.getCanExpand()
        const isExpanded = row.getIsExpanded()
        const depth = row.depth

        return (
          <div className="flex items-center gap-2" style={{ paddingLeft: `${depth * 24}px` }}>
            {canExpand ? (
              <button
                type="button"
                onClick={event => {
                  event.stopPropagation()
                  row.toggleExpanded()
                }}
                className="flex size-5 shrink-0 items-center justify-center rounded-xs text-muted-foreground transition-colors hover:bg-muted hover:text-foreground"
              >
                <ChevronRight
                  className={cn('size-4 transition-transform duration-200', isExpanded && 'rotate-90 text-foreground')}
                />
              </button>
            ) : (
              <span className="size-5 shrink-0" />
            )}

            <FolderTree className="size-4 shrink-0 text-muted-foreground" />

            <span className={cn('truncate text-sm', depth === 0 ? 'font-medium text-foreground' : 'text-foreground')}>
              {category.name}
            </span>
          </div>
        )
      }
    },
    {
      accessorKey: 'status',
      header: '状态',
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'sort',
      header: '排序',
      cell: ({ row }) => <span>{row.original.sort}</span>
    },
    {
      accessorKey: 'description',
      header: '描述',
      cell: ({ row }) => <TextCell value={row.original.description} />
    },
    {
      accessorKey: 'createTime',
      header: '创建时间',
      cell: ({ row }) => <TextCell value={row.original.createTime} />
    },
    {
      id: 'actions',
      header: () => <div className="text-center">操作</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions category={row.original} onAction={onAction} />
    }
  ]
}
