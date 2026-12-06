import type { ColumnDef } from '@tanstack/react-table'
import { PenLine, Star, Trash2 } from 'lucide-react'

import { CopyableText } from '@/components/copyable-text'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { DefaultBadge, StatusCell } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { SmsConfigResp } from '@/lib/api/sms'
import type { DataTableFeatures } from '@/lib/data-table-features'

export type SmsAction = 'edit' | 'setDefault' | 'delete'

function RowActions({
  record,
  onAction
}: {
  record: SmsConfigResp
  onAction: (action: SmsAction, record: SmsConfigResp) => void
}) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canUpdate = hasPermission('system:smsConfig:update')
  const canSetDefault = hasPermission('system:smsConfig:setDefault') && !record.isDefault
  const canDelete = hasPermission('system:smsConfig:delete')

  return (
    <RowActionsMenu
      primary={
        canUpdate ? (
          <Button
            size="icon-sm"
            variant="ghost"
            aria-label={t('crud.edit')}
            title={t('crud.edit')}
            onClick={() => onAction('edit', record)}
          >
            <PenLine />
          </Button>
        ) : undefined
      }
      showMenu={canSetDefault || canDelete}
    >
      <DropdownMenuGroup>
        {canSetDefault && (
          <DropdownMenuItem onClick={() => onAction('setDefault', record)}>
            <Star className="size-4" />
            {t('crud.setDefault')}
          </DropdownMenuItem>
        )}
        {canDelete && (
          <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', record)}>
            <Trash2 className="size-4" />
            {t('crud.delete')}
          </DropdownMenuItem>
        )}
      </DropdownMenuGroup>
    </RowActionsMenu>
  )
}

export interface SmsColumnOptions {
  readonly supplierMap: Record<string, string>
  readonly onAction: (action: SmsAction, record: SmsConfigResp) => void
}

export function createSmsColumns(
  options: SmsColumnOptions,
  rowOffset: number,
  t: Translator
): ColumnDef<DataTableFeatures, SmsConfigResp>[] {
  const { supplierMap, onAction } = options

  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => (
        <div className="text-center text-sm text-muted-foreground tabular-nums">{rowOffset + row.index + 1}</div>
      )
    },
    {
      accessorKey: 'name',
      header: t('sms.configName'),
      enableHiding: false,
      cell: ({ row }) => <span className="font-medium text-foreground">{row.original.name}</span>
    },
    {
      accessorKey: 'supplier',
      header: t('sms.supplier'),
      cell: ({ row }) => <Badge variant="outline">{supplierMap[row.original.supplier] || row.original.supplier}</Badge>
    },
    {
      accessorKey: 'accessKey',
      header: 'Access Key',
      cell: ({ row }) => <CopyableText value={row.original.accessKey} className="max-w-35 truncate text-xs" />
    },
    {
      accessorKey: 'signature',
      header: t('sms.signature'),
      cell: ({ row }) => <span className="text-sm">{row.original.signature || '-'}</span>
    },
    {
      accessorKey: 'templateId',
      header: t('sms.templateId'),
      cell: ({ row }) => <span className="text-xs">{row.original.templateId}</span>
    },
    {
      accessorKey: 'weight',
      header: () => <div className="text-center">{t('sms.weight')}</div>,
      cell: ({ row }) => <div className="text-center text-xs">{row.original.weight ?? 1}</div>
    },
    {
      accessorKey: 'status',
      header: () => <div className="text-center">{t('crud.status')}</div>,
      cell: ({ row }) => (
        <div className="flex justify-center">
          <StatusCell status={row.original.status} />
        </div>
      )
    },
    {
      accessorKey: 'isDefault',
      header: () => <div className="text-center">{t('crud.default')}</div>,
      cell: ({ row }) => (
        <div className="flex justify-center">
          {row.original.isDefault ? (
            <DefaultBadge />
          ) : (
            <span className="text-xs text-muted-foreground">{t('crud.no')}</span>
          )}
        </div>
      )
    },
    {
      accessorKey: 'updateTime',
      header: t('crud.updatedAt'),
      cell: ({ row }) => (
        <span className="text-xs text-muted-foreground">{formatLocalDateTime(row.original.updateTime) || '-'}</span>
      )
    },
    {
      accessorKey: 'createTime',
      header: t('crud.createdAt'),
      cell: ({ row }) => (
        <span className="text-xs text-muted-foreground">{formatLocalDateTime(row.original.createTime) || '-'}</span>
      )
    },
    {
      id: 'actions',
      header: t('crud.actions'),
      enableHiding: false,
      cell: ({ row }) => <RowActions record={row.original} onAction={onAction} />
    }
  ]
}
