import type { ColumnDef } from '@tanstack/react-table'

import { Eye, KeyRound, Pen, RotateCcw, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { AppResp } from '@/lib/api/app'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { AccessKeyCell, ExpireTimeCell } from './app-display'

/** The row actions the table raises. */
export type AppAction = 'detail' | 'edit' | 'secret' | 'resetSecret' | 'delete'

type TextColumnKey = 'description' | 'createUserString' | 'createTime' | 'updateUserString' | 'updateTime'

function textColumn(key: TextColumnKey, header: string): ColumnDef<DataTableFeatures, AppResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <TextCell
        value={
          key === 'createTime' || key === 'updateTime' ? formatLocalDateTime(row.original[key]) : row.original[key]
        }
      />
    )
  }
}

function RowActions({ app, onAction }: { app: AppResp; onAction: (action: AppAction, app: AppResp) => void }) {
  const { t } = useI18n()
  const isLocked = Boolean(app.disabled)

  return (
    <div className="flex items-center">
      <RowActionsMenu
        primary={
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={t('app.details')}
            title={t('app.details')}
            onClick={() => onAction('detail', app)}
          >
            <Eye />
          </Button>
        }
      >
        <DropdownMenuGroup>
          <DropdownMenuItem disabled={isLocked} onClick={() => onAction('edit', app)}>
            <Pen />
            {t('app.edit')}
          </DropdownMenuItem>
          <DropdownMenuItem onClick={() => onAction('secret', app)}>
            <KeyRound />
            {t('app.viewKey')}
          </DropdownMenuItem>
          <DropdownMenuItem disabled={isLocked} onClick={() => onAction('resetSecret', app)}>
            <RotateCcw />
            {t('app.resetKey')}
          </DropdownMenuItem>
        </DropdownMenuGroup>
        <DropdownMenuSeparator />
        <DropdownMenuItem variant="destructive" disabled={isLocked} onClick={() => onAction('delete', app)}>
          <Trash2 />
          {t('crud.delete')}
        </DropdownMenuItem>
      </RowActionsMenu>
    </div>
  )
}

/**
 * Builds the app table columns; `rowOffset` keeps the serial number continuous across pages.
 */
export function createAppColumns(
  onAction: (action: AppAction, app: AppResp) => void,
  rowOffset: number,
  t: Translator
) {
  const columns: ColumnDef<DataTableFeatures, AppResp>[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'name',
      header: t('app.name'),
      cell: ({ row }) => <span className="font-medium text-foreground">{row.original.name}</span>
    },
    {
      accessorKey: 'accessKey',
      header: 'Access Key',
      cell: ({ row }) => <AccessKeyCell accessKey={row.original.accessKey} />
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'expireTime',
      header: t('app.expires'),
      cell: ({ row }) => <ExpireTimeCell expireTime={row.original.expireTime} />
    },
    textColumn('description', t('crud.description')),
    textColumn('createUserString', t('crud.createdBy')),
    textColumn('createTime', t('crud.createdAt')),
    textColumn('updateUserString', t('crud.updatedBy')),
    textColumn('updateTime', t('crud.updatedAt')),
    {
      id: 'actions',
      header: t('crud.actions'),
      enableHiding: false,
      cell: ({ row }) => <RowActions app={row.original} onAction={onAction} />
    }
  ]

  return columns
}
