import type { ColumnDef } from '@tanstack/react-table'

import { Pen, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import type { DemoResp } from '@/lib/api/demo'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Locale } from '@/lib/i18n/locale'
import type { Translator } from '@/lib/i18n/messages'

export type DemoAction = 'edit' | 'delete'

/** Every code the row menu can show; the menu is dropped when the user has none of them. */
const ROW_ACTION_PERMISSIONS = ['system:demo:update', 'system:demo:delete']

function RowActions({ demo, onAction }: { demo: DemoResp; onAction: (action: DemoAction, demo: DemoResp) => void }) {
  const { t } = useI18n()
  const { hasPermission, hasAnyPermission } = usePermission()

  if (!hasAnyPermission(ROW_ACTION_PERMISSIONS)) {
    return null
  }

  const canEdit = hasPermission('system:demo:update')
  const canDelete = hasPermission('system:demo:delete')

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu showMenu={canEdit || canDelete}>
        {canEdit ? (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('edit', demo)}>
              <Pen />
              {t('demo.edit')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
        {canEdit && canDelete ? <DropdownMenuSeparator /> : null}
        {canDelete ? (
          <DropdownMenuGroup>
            <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', demo)}>
              <Trash2 />
              {t('crud.delete')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the demo table columns; every business column is a plain value cell. */
export function createDemoColumns(
  onAction: (action: DemoAction, demo: DemoResp) => void,
  rowOffset: number,
  t: Translator,
  locale: Locale
): ColumnDef<DataTableFeatures, DemoResp>[] {
  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'name',
      header: t('crud.name'),
      cell: ({ row }) => <TextCell value={row.original.name} className="max-w-72 font-medium" />
    },
    {
      accessorKey: 'quantity',
      header: t('demo.quantity'),
      cell: ({ row }) => <div>{row.original.quantity}</div>
    },
    {
      accessorKey: 'onlineTime',
      header: t('demo.onlineTime'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.onlineTime, locale)} />
    },
    {
      accessorKey: 'createUserString',
      header: t('crud.createdBy'),
      cell: ({ row }) => <TextCell value={row.original.createUserString} />
    },
    {
      accessorKey: 'createTime',
      header: t('crud.createdAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.createTime, locale)} />
    },
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions demo={row.original} onAction={onAction} />
    }
  ]
}
