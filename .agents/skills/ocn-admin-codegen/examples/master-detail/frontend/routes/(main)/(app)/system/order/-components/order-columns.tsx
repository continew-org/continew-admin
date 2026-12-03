import type { ColumnDef } from '@tanstack/react-table'

import { Eye, Pen, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import type { OrderResp } from '@/lib/api/order'
import type { DataTableFeatures } from '@/lib/data-table-features'

export type OrderAction = 'detail' | 'edit' | 'delete'

const ROW_ACTION_PERMISSIONS = ['system:order:get', 'system:order:update', 'system:order:delete']

function RowActions({
  order,
  onAction
}: {
  order: OrderResp
  onAction: (action: OrderAction, order: OrderResp) => void
}) {
  const { hasPermission, hasAnyPermission } = usePermission()

  if (!hasAnyPermission(ROW_ACTION_PERMISSIONS)) {
    return null
  }

  const canDetail = hasPermission('system:order:get')
  const canEdit = hasPermission('system:order:update')
  const canDelete = hasPermission('system:order:delete')

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu showMenu={canDetail || canEdit || canDelete}>
        {canDetail ? (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('detail', order)}>
              <Eye />
              查看详情
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
        {canDetail && (canEdit || canDelete) ? <DropdownMenuSeparator /> : null}
        <DropdownMenuGroup>
          {canEdit ? (
            <DropdownMenuItem onClick={() => onAction('edit', order)}>
              <Pen />
              修改订单
            </DropdownMenuItem>
          ) : null}
          {canDelete ? (
            <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', order)}>
              <Trash2 />
              删除
            </DropdownMenuItem>
          ) : null}
        </DropdownMenuGroup>
      </RowActionsMenu>
    </div>
  )
}

/** Builds the order table columns; the detail action opens the child-item drawer. */
export function createOrderColumns(
  onAction: (action: OrderAction, order: OrderResp) => void,
  rowOffset: number
): ColumnDef<DataTableFeatures, OrderResp>[] {
  return [
    {
      id: 'index',
      header: '序号',
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'orderNo',
      header: '订单号',
      cell: ({ row }) => <TextCell value={row.original.orderNo} className="font-medium" />
    },
    {
      accessorKey: 'customerName',
      header: '客户名称',
      cell: ({ row }) => <TextCell value={row.original.customerName} />
    },
    {
      accessorKey: 'orderTime',
      header: '下单时间',
      cell: ({ row }) => <TextCell value={row.original.orderTime} />
    },
    {
      accessorKey: 'amount',
      header: '订单金额',
      cell: ({ row }) => <span>{Number(row.original.amount).toFixed(2)}</span>
    },
    {
      accessorKey: 'status',
      header: '状态',
      cell: ({ row }) => <StatusCell status={row.original.status} />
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
      cell: ({ row }) => <RowActions order={row.original} onAction={onAction} />
    }
  ]
}
