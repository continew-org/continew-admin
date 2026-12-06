import type { ColumnDef } from '@tanstack/react-table'
import { Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { SuccessFailureCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { SmsLogResp } from '@/lib/api/sms-log'
import type { DataTableFeatures } from '@/lib/data-table-features'

type SmsLogColumn = ColumnDef<DataTableFeatures, SmsLogResp>
type TextColumnKey = 'phone' | 'createUserString' | 'createTime'

/** Labels for the columns whose header is a node, which the hide-columns menu cannot read. */
export function getSmsLogColumnLabels(t: Translator): Record<string, string> {
  return {
    status: t('sms.sendStatus')
  }
}

interface SmsLogColumnOptions {
  /** The index of the first row on the current page, so 序号 stays continuous. */
  readonly rowOffset: number
  /** The delete action needs `system:smsLog:delete`; the column is dropped without it. */
  readonly canDelete: boolean
  readonly onDelete: (log: SmsLogResp) => void
}

function textColumn(key: TextColumnKey, header: string): SmsLogColumn {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <TextCell value={key === 'createTime' ? formatLocalDateTime(row.original.createTime) : row.original[key]} />
    )
  }
}

function RowActions({ log, onDelete }: { log: SmsLogResp; onDelete: (log: SmsLogResp) => void }) {
  const { t } = useI18n()
  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu>
        <DropdownMenuGroup>
          <DropdownMenuItem variant="destructive" disabled={Boolean(log.disabled)} onClick={() => onDelete(log)}>
            <Trash2 />
            {t('crud.delete')}
          </DropdownMenuItem>
        </DropdownMenuGroup>
      </RowActionsMenu>
    </div>
  )
}

export function createSmsLogColumns(
  { rowOffset, canDelete, onDelete }: SmsLogColumnOptions,
  t: Translator
): SmsLogColumn[] {
  const columns: SmsLogColumn[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    textColumn('phone', t('user.mobile')),
    {
      accessorKey: 'params',
      header: t('sms.parameters'),
      cell: ({ row }) => <TextCell value={row.original.params} maxWidth="max-w-72" truncate={false} />
    },
    {
      accessorKey: 'status',
      header: () => <div>{t('sms.sendStatus')}</div>,
      cell: ({ row }) => <SuccessFailureCell status={row.original.status} />
    },
    {
      accessorKey: 'resMsg',
      header: t('sms.result'),
      cell: ({ row }) => <TextCell value={row.original.resMsg} maxWidth="max-w-72" truncate={false} />
    },
    textColumn('createUserString', t('monitor.operator')),
    textColumn('createTime', t('monitor.operationTime'))
  ]

  if (canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions log={row.original} onDelete={onDelete} />
    })
  }

  return columns
}
