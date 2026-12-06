import { StatusBadge, type StatusTone } from '@/components/status-cell'
import { useI18n } from '@/lib/i18n'
import { JOB_EXECUTE_REASON_KEYS, getJobExecuteStatusLabel, type JobExecuteStatus } from '@/lib/api/job-log'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

const STATUS_TONES: Record<JobExecuteStatus, StatusTone> = {
  1: 'info',
  2: 'warning',
  3: 'success',
  4: 'danger',
  5: 'danger',
  6: 'neutral'
}

/** The execution status as the shared status badge. */
export function JobExecuteStatusBadge({ status }: { status: JobExecuteStatus }) {
  const { t } = useI18n()
  const label = getJobExecuteStatusLabel(status, t) ?? EMPTY_PLACEHOLDER

  return <StatusBadge tone={STATUS_TONES[status] ?? 'neutral'} label={label} />
}

/** The execution note; the full label stays available through the native title. */
export function OperationReasonCell({ reason }: { reason: number | null | undefined }) {
  const { t } = useI18n()
  if (reason === null || reason === undefined || reason === 0) {
    return <span className="text-sm text-muted-foreground">{t('crud.none')}</span>
  }
  const key = JOB_EXECUTE_REASON_KEYS[reason]
  const label = key ? t(key) : String(reason)

  return (
    <span className="block max-w-56 truncate text-sm" title={label}>
      {label}
    </span>
  )
}
