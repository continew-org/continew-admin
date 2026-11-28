import { type ColumnDef } from '@tanstack/react-table'
import { RotateCcw, Square } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { TextCell } from '@/components/text-cell'
import { DropdownMenuGroup, DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { JobLogResp } from '@/lib/api/job-log'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { JobExecuteStatusBadge, OperationReasonCell } from './job-log-display'

/** The row actions the table raises. */
export type JobLogAction = 'stop' | 'retry'

interface JobLogColumnOptions {
  /** The index of the first row on the current page, so 序号 stays continuous. */
  readonly rowOffset: number
  readonly canStop: boolean
  readonly canRetry: boolean
  readonly onAction: (action: JobLogAction, log: JobLogResp) => void
}

function RowActions({
  log,
  canStop,
  canRetry,
  onAction
}: {
  log: JobLogResp
  canStop: boolean
  canRetry: boolean
  onAction: (action: JobLogAction, log: JobLogResp) => void
}) {
  const { t } = useI18n()
  const canStopNow = log.taskBatchStatus === 2
  const canRetryNow = log.taskBatchStatus === 4 || log.taskBatchStatus === 5 || log.taskBatchStatus === 6

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu>
        <DropdownMenuGroup>
          {canStop ? (
            <DropdownMenuItem disabled={!canStopNow} onClick={() => onAction('stop', log)}>
              <Square />
              {t('job.stop')}
            </DropdownMenuItem>
          ) : null}
          {canRetry ? (
            <DropdownMenuItem disabled={!canRetryNow} onClick={() => onAction('retry', log)}>
              <RotateCcw />
              {t('crud.retry')}
            </DropdownMenuItem>
          ) : null}
        </DropdownMenuGroup>
      </RowActionsMenu>
    </div>
  )
}

/** Builds the column set of the job log table, in the order of the Vue client's page. */
export function createJobLogColumns({ rowOffset, canStop, canRetry, onAction }: JobLogColumnOptions, t: Translator) {
  const columns: ColumnDef<DataTableFeatures, JobLogResp>[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => (
        <div className="text-center text-sm text-muted-foreground tabular-nums">{rowOffset + row.index + 1}</div>
      )
    },
    {
      accessorKey: 'groupName',
      header: t('job.group'),
      cell: ({ row }) => <TextCell value={row.original.groupName} />
    },
    {
      accessorKey: 'jobName',
      header: t('job.name'),
      cell: ({ row }) => <TextCell value={row.original.jobName} />
    },
    {
      accessorKey: 'createDt',
      header: t('job.scheduledAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.createDt)} />
    },
    {
      accessorKey: 'taskBatchStatus',
      header: () => <div className="text-center">{t('job.executionStatus')}</div>,
      cell: ({ row }) => (
        <div className="flex justify-center">
          <JobExecuteStatusBadge status={row.original.taskBatchStatus} />
        </div>
      )
    },
    {
      accessorKey: 'operationReason',
      header: t('job.executionNote'),
      cell: ({ row }) => <OperationReasonCell reason={row.original.operationReason} />
    },
    {
      accessorKey: 'executionAt',
      header: t('job.executedAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.executionAt)} />
    }
  ]

  if (canStop || canRetry) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions log={row.original} canStop={canStop} canRetry={canRetry} onAction={onAction} />
    })
  }

  return columns
}
