import type { LabelKey, Translator } from '@/lib/i18n/messages'
import { http } from '@/lib/http'
import type { PageResp } from '@/lib/api/types'

/** `JobStatusEnum`: 0 禁用, 1 启用. */
export type JobStatus = 0 | 1

/** `JobTriggerTypeEnum`: 2 固定时间, 3 CRON. */
export type JobTriggerType = 2 | 3

/** `JobTaskTypeEnum`: 1 集群, 2 广播, 3 静态切片. */
export type JobTaskType = 1 | 2 | 3

/** `JobRouteStrategyEnum`. */
export type JobRouteKey = 1 | 2 | 3 | 4

/** `JobBlockStrategyEnum`. */
export type JobBlockStrategy = 1 | 2 | 3

/** One row of `GET /schedule/job`; the API has no separate detail endpoint. */
export interface JobResp {
  id: string | number
  groupName: string
  jobName: string
  description: string | null
  triggerType: JobTriggerType
  /** Seconds for a fixed-time trigger, a Quartz expression for CRON. */
  triggerInterval: string
  executorType: number | null
  executorInfo: string
  taskType: JobTaskType
  argsStr: string | null
  argsType: string | null
  routeKey: JobRouteKey
  blockStrategy: JobBlockStrategy
  executorTimeout: number
  maxRetryTimes: number
  retryInterval: number
  parallelNum: number
  jobStatus: JobStatus
  nextTriggerAt: string | null
  createDt: string
  updateDt: string | null
}

export type JobQuery = {
  page: number
  size: number
  /** The API has no sort parameter; the backend decides the order. */
  groupName?: string
  jobName?: string
  jobStatus?: JobStatus
}

/** The body of `POST /schedule/job` and `PUT /schedule/job/{id}`. */
export type JobReq = {
  groupName: string
  jobName: string
  description?: string
  triggerType: JobTriggerType
  triggerInterval: string
  executorType?: number | null
  taskType: JobTaskType
  executorInfo: string
  argsStr?: string
  argsType?: number | null
  routeKey: JobRouteKey
  blockStrategy: JobBlockStrategy
  executorTimeout: number
  maxRetryTimes: number
  retryInterval: number
  parallelNum: number
  /** Kept on update so editing a job never flips its status. */
  jobStatus?: JobStatus
}

/** The body of `PATCH /schedule/job/{id}/status`. */
export type JobStatusReq = {
  jobStatus: JobStatus
}

const JOB_STATUS_KEYS = {
  0: 'crud.disabled',
  1: 'crud.enabled'
} as const satisfies Record<JobStatus, LabelKey>

export function getJobStatusOptions(t: Translator) {
  return [
    { value: 'all', label: t('crud.all') },
    { value: '1', label: t(JOB_STATUS_KEYS[1]) },
    { value: '0', label: t(JOB_STATUS_KEYS[0]) }
  ]
}

const JOB_TRIGGER_TYPE_KEYS = {
  2: 'job.fixedInterval',
  3: 'job.cronType'
} as const satisfies Record<JobTriggerType, LabelKey>

export function getJobTriggerTypeLabel(value: JobTriggerType, t: Translator) {
  const key = JOB_TRIGGER_TYPE_KEYS[value]
  return key ? t(key) : undefined
}

export function getJobTriggerTypeOptions(t: Translator) {
  return Object.entries(JOB_TRIGGER_TYPE_KEYS).map(([value, key]) => ({ value, label: t(key) }))
}

const JOB_TASK_TYPE_KEYS = {
  1: 'job.cluster',
  2: 'job.broadcast',
  3: 'job.staticShard'
} as const satisfies Record<JobTaskType, LabelKey>

export function getJobTaskTypeLabel(value: JobTaskType, t: Translator) {
  const key = JOB_TASK_TYPE_KEYS[value]
  return key ? t(key) : undefined
}

export function getJobTaskTypeOptions(t: Translator) {
  return Object.entries(JOB_TASK_TYPE_KEYS).map(([value, key]) => ({ value, label: t(key) }))
}

const JOB_ROUTING_KEYS = {
  1: 'job.hash',
  2: 'job.random',
  3: 'job.lru',
  4: 'job.roundRobin'
} as const satisfies Record<JobRouteKey, LabelKey>

export function getJobRouteKeyLabel(value: JobRouteKey, t: Translator) {
  const key = JOB_ROUTING_KEYS[value]
  return key ? t(key) : undefined
}

export function getJobRouteKeyOptions(t: Translator) {
  return Object.entries(JOB_ROUTING_KEYS).map(([value, key]) => ({ value, label: t(key) }))
}

const JOB_BLOCK_STRATEGY_KEYS = {
  1: 'job.discard',
  2: 'job.replace',
  3: 'job.parallel'
} as const satisfies Record<JobBlockStrategy, LabelKey>

export function getJobBlockStrategyLabel(value: JobBlockStrategy, t: Translator) {
  const key = JOB_BLOCK_STRATEGY_KEYS[value]
  return key ? t(key) : undefined
}

export function getJobBlockStrategyOptions(t: Translator) {
  return Object.entries(JOB_BLOCK_STRATEGY_KEYS).map(([value, key]) => ({ value, label: t(key) }))
}

/** One page of jobs. */
export function listJobs(query: JobQuery, signal?: AbortSignal) {
  return http.get<PageResp<JobResp>>('/schedule/job', { query, signal })
}

export function createJob(body: JobReq) {
  return http.post<void>('/schedule/job', body)
}

export function updateJob(id: string | number, body: JobReq) {
  return http.put<void>(`/schedule/job/${id}`, body)
}

/** Enables or disables a job. */
export function updateJobStatus(id: string | number, body: JobStatusReq) {
  return http.patch<void>(`/schedule/job/${id}/status`, body)
}

export function deleteJob(id: string | number) {
  return http.del<void>(`/schedule/job/${id}`)
}

/** Runs a job once, outside its schedule. */
export function triggerJob(id: string | number) {
  return http.post<void>(`/schedule/job/trigger/${id}`)
}

/** The job groups the scheduler knows about. */
export function listJobGroups(signal?: AbortSignal) {
  return http.get<string[]>('/schedule/job/group', { signal })
}

export { jobKeys } from '@/lib/query-keys'
