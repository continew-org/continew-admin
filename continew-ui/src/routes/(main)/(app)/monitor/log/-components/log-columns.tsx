import type { ColumnDef } from '@tanstack/react-table'

import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { formatLocalDateTime } from '@/lib/display-date'
import type { Translator } from '@/lib/i18n/messages'
import type { LogResp } from '@/lib/api/log'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { LogStatusCell, TimeTakenCell } from './log-display'

import { DeviceCell, UserCell } from '../../-components/monitor-cells'

type LogColumn = ColumnDef<DataTableFeatures, LogResp>
type TextColumnKey = 'createTime' | 'description' | 'ip' | 'address'

/** Labels for the columns whose header is a node, which the hide-columns menu cannot read. */
export function getLogColumnLabels(t: Translator): Record<string, string> {
  return {
    status: t('crud.status'),
    module: t('monitor.module'),
    timeTaken: t('monitor.duration')
  }
}

interface OperationColumnOptions {
  /** The index of the first row on the current page, so 序号 stays continuous. */
  readonly rowOffset: number
  readonly canViewDetail: boolean
  readonly onDetail: (log: LogResp) => void
}

function textColumn(key: TextColumnKey, header: string): LogColumn {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <TextCell value={key === 'createTime' ? formatLocalDateTime(row.original.createTime) : row.original[key]} />
    )
  }
}

function getUserColumn(t: Translator): LogColumn {
  return {
    id: 'user',
    header: t('monitor.user'),
    cell: ({ row: { original } }) => <UserCell nickname={original.createUserString} username={original.username} />
  }
}

function getDeviceColumn(t: Translator): LogColumn {
  return {
    id: 'device',
    header: t('monitor.device'),
    cell: ({ row: { original } }) => <DeviceCell browser={original.browser} os={original.os} />
  }
}

function indexColumn(rowOffset: number, t: Translator): LogColumn {
  return {
    id: 'index',
    header: t('crud.index'),
    enableHiding: false,
    cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
  }
}

function statusColumn(t: Translator): LogColumn {
  return {
    id: 'status',
    header: () => <div>{t('crud.status')}</div>,
    cell: ({ row }) => <LogStatusCell status={row.original.status} errorMsg={row.original.errorMsg} />
  }
}

export function createLoginLogColumns(rowOffset: number, t: Translator): LogColumn[] {
  return [
    indexColumn(rowOffset, t),
    textColumn('createTime', t('workplace.time')),
    getUserColumn(t),
    textColumn('description', t('monitor.loginAction')),
    statusColumn(t),
    textColumn('ip', t('workplace.ip')),
    textColumn('address', t('monitor.location')),
    getDeviceColumn(t)
  ]
}

export function createOperationLogColumns(
  { rowOffset, canViewDetail, onDetail }: OperationColumnOptions,
  t: Translator
): LogColumn[] {
  return [
    indexColumn(rowOffset, t),
    {
      accessorKey: 'createTime',
      header: t('monitor.operationTime'),
      cell: ({ row }) =>
        canViewDetail ? (
          <Button
            variant="link"
            className="h-auto border-0 p-0 text-sm font-normal"
            onClick={() => onDetail(row.original)}
          >
            {formatLocalDateTime(row.original.createTime)}
          </Button>
        ) : (
          <TextCell value={formatLocalDateTime(row.original.createTime)} />
        )
    },
    getUserColumn(t),
    textColumn('description', t('monitor.operation')),
    {
      accessorKey: 'module',
      header: () => <div>{t('monitor.module')}</div>,
      cell: ({ row }) => (
        <div>
          <TextCell value={row.original.module} />
        </div>
      )
    },
    statusColumn(t),
    textColumn('ip', t('monitor.operationIp')),
    textColumn('address', t('monitor.location')),
    {
      accessorKey: 'timeTaken',
      header: () => <div>{t('monitor.duration')}</div>,
      cell: ({ row }) => <TimeTakenCell timeTaken={row.original.timeTaken} />
    },
    getDeviceColumn(t)
  ]
}
