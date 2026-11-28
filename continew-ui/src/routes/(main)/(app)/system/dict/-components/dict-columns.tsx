import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { ColumnDef } from '@tanstack/react-table'
import { Pencil, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import type { DictItemResp } from '@/lib/api/dict'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { DictLabelBadge } from './dict-display'

export type DictItemAction = 'update' | 'delete'

interface DictItemColumnOptions {
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onAction: (action: DictItemAction, item: DictItemResp) => void
}

function RowActions({ item, options }: { item: DictItemResp; options: DictItemColumnOptions }) {
  const { t } = useI18n()
  const { canUpdate, canDelete, onAction } = options

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu>
        {canUpdate && (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('update', item)}>
              <Pencil />
              {t('crud.edit')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        )}
        {canDelete && (
          <>
            {canUpdate && <DropdownMenuSeparator />}
            <DropdownMenuGroup>
              <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', item)}>
                <Trash2 />
                {t('crud.delete')}
              </DropdownMenuItem>
            </DropdownMenuGroup>
          </>
        )}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the dictionary item table columns; `rowOffset` keeps the serial number continuous across pages. */
export function createDictItemColumns(
  options: DictItemColumnOptions,
  rowOffset: number,
  t: Translator
): ColumnDef<DataTableFeatures, DictItemResp>[] {
  const columns: ColumnDef<DataTableFeatures, DictItemResp>[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'label',
      header: t('dict.label'),
      cell: ({ row }) => <DictLabelBadge label={row.original.label} color={row.original.color} />
    },
    {
      accessorKey: 'labelEn',
      header: t('dict.englishLabel'),
      cell: ({ row }) => <TextCell value={row.original.labelEn} />
    },
    {
      accessorKey: 'value',
      header: t('dict.value'),
      cell: ({ row }) => <TextCell value={row.original.value} />
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'sort',
      header: t('crud.sort'),
      cell: ({ row }) => <div>{row.original.sort}</div>
    },
    {
      accessorKey: 'description',
      header: t('crud.description'),
      cell: ({ row }) => <TextCell value={row.original.description} />
    },
    {
      accessorKey: 'createTime',
      header: t('crud.createdAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.createTime)} />
    }
  ]

  if (options.canUpdate || options.canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions item={row.original} options={options} />
    })
  }

  return columns
}
