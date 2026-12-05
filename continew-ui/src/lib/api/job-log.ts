import type { LabelKey, Translator } from '@/lib/i18n/messages'
import { http } from '@/lib/http'
import type { PageResp } from '@/lib/api/types'

/** `JobExecuteStatusEnum`. */
export type JobExecuteStatus = 1 | 2 | 3 | 4 | 5 | 6

/** One row of `GET /schedule/log`; the API has no detail endpoint. */
export interface JobLogResp {
  id: string | number
  groupName: string
  jobName: string
  jobId: string | number
  taskBatchStatus: JobExecuteStatus
  operationReason: number | null
  executorType: number | null
  executorInfo: string | null
  executionAt: string | null
  createDt: string
}

export type JobLogQuery = {
  page: number
  size: number
  /** The API has no sort parameter; the backend decides the order. */
  jobId?: string | number
  groupName?: string
  jobName?: string
  taskBatchStatus?: JobExecuteStatus
  /** `start,end`, both `yyyy-MM-dd HH:mm:ss`, for the `LocalDateTime[]` filter. */
  datetimeRange?: string
}

const JOB_EXECUTE_STATUS_KEYS = {
  1: 'job.pending',
  2: 'job.running',
  3: 'crud.success',
  4: 'job.failed',
  5: 'job.statusStopped',
  6: 'job.cancelled'
} as const satisfies Record<JobExecuteStatus, LabelKey>

export function getJobExecuteStatusLabel(value: JobExecuteStatus, t: Translator) {
  const key = JOB_EXECUTE_STATUS_KEYS[value]
  return key ? t(key) : undefined
}

export function getJobExecuteStatusOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    ...Object.entries(JOB_EXECUTE_STATUS_KEYS).map(([value, key]) => ({ value, label: t(key) }))
  ]
}

export const JOB_EXECUTE_REASON_KEYS: Readonly<Partial<Record<number, LabelKey>>> = {
  0: 'crud.none',
  1: 'job.reason.timeout',
  2: 'job.reason.noClient',
  3: 'job.reason.closed',
  4: 'job.reason.discarded',
  5: 'job.reason.replaced',
  6: 'job.reason.empty',
  7: 'job.reason.exception',
  8: 'job.reason.manualStop',
  9: 'job.reason.conditionError',
  10: 'job.reason.interrupted',
  11: 'job.reason.callbackError',
  12: 'job.reason.noAction',
  13: 'job.reason.disabledNode',
  14: 'job.reason.conditionFailed',
  15: 'job.reason.complete',
  16: 'job.reason.running',
  17: 'job.reason.waiting',
  18: 'job.reason.failed',
  19: 'job.reason.success'
}

/** One page of job logs. */
export function listJobLogs(query: JobLogQuery, signal?: AbortSignal) {
  return http.get<PageResp<JobLogResp>>('/schedule/log', { query, signal })
}

/** Stops one running job batch. */
export function stopJobLog(id: string | number) {
  return http.post<void>(`/schedule/log/stop/${id}`)
}

/** Retries one finished job batch. */
export function retryJobLog(id: string | number) {
  return http.post<void>(`/schedule/log/retry/${id}`)
}

export { jobLogKeys } from '@/lib/query-keys'
