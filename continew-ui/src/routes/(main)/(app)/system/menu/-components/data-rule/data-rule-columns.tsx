import type { ColumnDef } from '@tanstack/react-table'

import { PenLine, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { DropdownMenuGroup, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import type { DataRuleResp } from '@/lib/api/data-rule'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { describeDataRule } from '@/lib/data-rule-summary'
import type { Translator } from '@/lib/i18n/messages'

export type DataRuleAction = 'edit' | 'delete'

function RowActions({
  rule,
  t,
  onAction
}: {
  rule: DataRuleResp
  t: Translator
  onAction: (action: DataRuleAction, rule: DataRuleResp) => void
}) {
  return (
    <RowActionsMenu>
      <DropdownMenuGroup>
        <DropdownMenuItem onClick={() => onAction('edit', rule)}>
          <PenLine />
          {t('dataRule.edit')}
        </DropdownMenuItem>
        <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', rule)}>
          <Trash2 />
          {t('crud.delete')}
        </DropdownMenuItem>
      </DropdownMenuGroup>
    </RowActionsMenu>
  )
}

export function createDataRuleColumns(
  onAction: (action: DataRuleAction, rule: DataRuleResp) => void,
  t: Translator
): ColumnDef<DataTableFeatures, DataRuleResp>[] {
  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <span className="tabular-nums">{row.index + 1}</span>
    },
    {
      accessorKey: 'name',
      header: t('dataRule.columnName'),
      cell: ({ row }) => <span className="font-medium">{row.original.name}</span>
    },
    {
      accessorKey: 'resourceName',
      header: t('dataRule.columnResource'),
      cell: ({ row }) => <span>{row.original.resourceName || EMPTY_PLACEHOLDER}</span>
    },
    {
      id: 'conditions',
      header: t('dataRule.columnConditions'),
      cell: ({ row }) => <span className="text-muted-foreground">{describeDataRule(row.original, t)}</span>
    },
    {
      accessorKey: 'description',
      header: t('crud.description'),
      cell: ({ row }) => (
        <span className="inline-block max-w-60 truncate">{row.original.description || EMPTY_PLACEHOLDER}</span>
      )
    },
    {
      id: 'actions',
      header: t('crud.actions'),
      enableHiding: false,
      cell: ({ row }) => <RowActions rule={row.original} t={t} onAction={onAction} />
    }
  ]
}
