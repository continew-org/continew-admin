import type { ColumnDef } from '@tanstack/react-table'

import { PenLine, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { DropdownMenuGroup, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import type { DataRuleResp } from '@/lib/api/data-rule'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { describeDataRule } from '@/lib/data-rule-summary'

export type DataRuleAction = 'edit' | 'delete'

function RowActions({
  rule,
  onAction
}: {
  rule: DataRuleResp
  onAction: (action: DataRuleAction, rule: DataRuleResp) => void
}) {
  return (
    <RowActionsMenu>
      <DropdownMenuGroup>
        <DropdownMenuItem onClick={() => onAction('edit', rule)}>
          <PenLine />
          修改规则
        </DropdownMenuItem>
        <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', rule)}>
          <Trash2 />
          删除
        </DropdownMenuItem>
      </DropdownMenuGroup>
    </RowActionsMenu>
  )
}

export function createDataRuleColumns(
  onAction: (action: DataRuleAction, rule: DataRuleResp) => void
): ColumnDef<DataTableFeatures, DataRuleResp>[] {
  return [
    {
      id: 'index',
      header: '序号',
      enableHiding: false,
      cell: ({ row }) => <span className="tabular-nums">{row.index + 1}</span>
    },
    {
      accessorKey: 'name',
      header: '规则名称',
      cell: ({ row }) => <span className="font-medium">{row.original.name}</span>
    },
    {
      accessorKey: 'resourceName',
      header: '数据资源',
      cell: ({ row }) => <span>{row.original.resourceName || EMPTY_PLACEHOLDER}</span>
    },
    {
      id: 'conditions',
      header: '规则条件',
      cell: ({ row }) => <span className="text-muted-foreground">{describeDataRule(row.original)}</span>
    },
    {
      accessorKey: 'description',
      header: '描述',
      cell: ({ row }) => (
        <span className="inline-block max-w-60 truncate">{row.original.description || EMPTY_PLACEHOLDER}</span>
      )
    },
    {
      id: 'actions',
      header: '操作',
      enableHiding: false,
      cell: ({ row }) => <RowActions rule={row.original} onAction={onAction} />
    }
  ]
}
