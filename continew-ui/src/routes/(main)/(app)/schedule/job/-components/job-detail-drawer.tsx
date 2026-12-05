import type { ReactNode } from 'react'

import { ListChecks } from 'lucide-react'

import { CopyableText } from '@/components/copyable-text'
import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { StatusCell } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import {
  getJobBlockStrategyLabel,
  getJobRouteKeyLabel,
  getJobTaskTypeLabel,
  getJobTriggerTypeLabel,
  type JobResp
} from '@/lib/api/job'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

function LabelBadge({ children }: { children: ReactNode }) {
  return <Badge variant="secondary">{children}</Badge>
}

interface JobDetailDrawerProps {
  /** The job to show; the list row is the record, since the API has no detail endpoint. */
  readonly job: JobResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Read-only detail panel for one job, with the field order of the Vue client's drawer. */
export function JobDetailDrawer({ job, open, onClose }: JobDetailDrawerProps) {
  const { t } = useI18n()
  const shownJob = useLastRecord(job)

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('job.details')}
      icon={<ListChecks className="size-4" />}
      width={36}
    >
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        {shownJob ? (
          <DetailGrid>
            <DetailField label="ID" className="sm:col-span-2">
              <CopyableText value={String(shownJob.id)} />
            </DetailField>
            <DetailField label={t('job.group')}>{shownJob.groupName || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.name')}>{shownJob.jobName || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.triggerType')}>
              <LabelBadge>{getJobTriggerTypeLabel(shownJob.triggerType, t) ?? EMPTY_PLACEHOLDER}</LabelBadge>
            </DetailField>
            {shownJob.triggerType === 3 ? (
              <DetailField label="Cron">{shownJob.triggerInterval || EMPTY_PLACEHOLDER}</DetailField>
            ) : shownJob.triggerType === 2 ? (
              <DetailField label={t('job.interval')}>
                {shownJob.triggerInterval
                  ? t('date.secondsValue', { count: shownJob.triggerInterval })
                  : EMPTY_PLACEHOLDER}
              </DetailField>
            ) : (
              <div />
            )}
            <DetailField label={t('job.taskType')}>
              <LabelBadge>{getJobTaskTypeLabel(shownJob.taskType, t) ?? EMPTY_PLACEHOLDER}</LabelBadge>
            </DetailField>
            <DetailField label={t('job.executor')}>{shownJob.executorInfo || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.parameters')}>{shownJob.argsStr || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.routing')}>
              <LabelBadge>{getJobRouteKeyLabel(shownJob.routeKey, t) ?? EMPTY_PLACEHOLDER}</LabelBadge>
            </DetailField>
            <DetailField label={t('job.blocking')}>
              <LabelBadge>{getJobBlockStrategyLabel(shownJob.blockStrategy, t) ?? EMPTY_PLACEHOLDER}</LabelBadge>
            </DetailField>
            <DetailField label={t('job.timeout')}>
              {shownJob.executorTimeout === null || shownJob.executorTimeout === undefined
                ? EMPTY_PLACEHOLDER
                : t('date.secondsValue', { count: shownJob.executorTimeout })}
            </DetailField>
            <DetailField label={t('job.maxRetries')}>{shownJob.maxRetryTimes ?? EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.retryInterval')}>
              {shownJob.retryInterval === null || shownJob.retryInterval === undefined
                ? EMPTY_PLACEHOLDER
                : t('date.secondsValue', { count: shownJob.retryInterval })}
            </DetailField>
            <DetailField label={t('job.parallelism')}>{shownJob.parallelNum ?? EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('job.status')}>
              <StatusCell status={shownJob.jobStatus === 1 ? 1 : 2} />
            </DetailField>
            <div />
            <DetailField label={t('crud.description')} className="sm:col-span-2">
              {shownJob.description || EMPTY_PLACEHOLDER}
            </DetailField>
          </DetailGrid>
        ) : null}
      </div>
    </EntityDrawer>
  )
}
