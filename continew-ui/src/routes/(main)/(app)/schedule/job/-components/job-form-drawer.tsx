import * as React from 'react'

import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Layers, ListChecks, Plus, Trash2 } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { InputGroup, InputGroupAddon, InputGroupInput } from '@/components/ui/input-group'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { type Translator, t as translateNow } from '@/lib/i18n/messages'
import {
  createJob,
  getJobBlockStrategyOptions,
  getJobRouteKeyOptions,
  getJobTaskTypeOptions,
  getJobTriggerTypeOptions,
  jobKeys,
  listJobGroups,
  updateJob,
  type JobBlockStrategy,
  type JobReq,
  type JobResp,
  type JobRouteKey,
  type JobTaskType,
  type JobTriggerType
} from '@/lib/api/job'

/** The built-in expressions the Vue client offers in its cron picker. */
function getCronPresets(t: Translator) {
  return [
    { label: t('job.minute'), value: '0 * * * * ?' },
    { label: t('job.halfHour'), value: '0 0/30 * * * ?' },
    { label: t('job.hour'), value: '0 0 * * * ?' },
    { label: t('job.midnight'), value: '0 0 0 * * ?' },
    { label: t('job.monthStart'), value: '0 0 0 1 * ?' },
    { label: t('job.monthEnd'), value: '0 0 0 L * ?' },
    { label: t('job.monthLastWeekday'), value: '0 0 0 LW * ?' },
    { label: t('job.sunday'), value: '0 0 0 ? * 1' }
  ]
}

/** All numeric fields arrive as strings so the inputs stay controlled and empty-able. */
const positiveInteger = (message: string, min: number) =>
  z.string().refine(value => /^\d+$/.test(value) && Number(value) >= min, message)

const formSchema = z.object({
  groupName: z.string().min(1, 'validation.jobGroup'),
  jobName: z.string().trim().min(1, 'validation.jobName').max(64, 'validation.jobNameLength'),
  description: z.string().max(200, 'validation.jobDescription'),
  triggerType: z.union([z.literal('2'), z.literal('3')]),
  triggerInterval: z.string().trim().min(1, 'validation.jobTrigger'),
  taskType: z.union([z.literal('1'), z.literal('2'), z.literal('3')]),
  executorInfo: z.string().trim().min(1, 'validation.jobExecutor').max(255, 'validation.jobExecutorLength'),
  argsStr: z.string(),
  routeKey: z.union([z.literal('1'), z.literal('2'), z.literal('3'), z.literal('4')]),
  blockStrategy: z.union([z.literal('1'), z.literal('2'), z.literal('3')]),
  executorTimeout: positiveInteger('validation.jobTimeout', 1),
  maxRetryTimes: positiveInteger('validation.jobMaxRetries', 0),
  retryInterval: positiveInteger('validation.jobRetryInterval', 1),
  parallelNum: positiveInteger('validation.jobParallelism', 1),
  jobStatus: z.union([z.literal(0), z.literal(1)]),
  executorType: z.number().nullable(),
  argsType: z.number().nullable()
})

type FormValues = z.infer<typeof formSchema>
type NumberFieldName = 'executorTimeout' | 'maxRetryTimes' | 'retryInterval' | 'parallelNum'

const EMPTY_FORM: FormValues = {
  groupName: '',
  jobName: '',
  description: '',
  triggerType: '2',
  triggerInterval: '60',
  taskType: '1',
  executorInfo: '',
  argsStr: '',
  routeKey: '4',
  blockStrategy: '1',
  executorTimeout: '60',
  maxRetryTimes: '3',
  retryInterval: '1',
  parallelNum: '1',
  jobStatus: 0,
  executorType: 1,
  argsType: null
}

function toFormValues(job: JobResp): FormValues {
  const parsedArgsType = job.argsType === null || job.argsType === '' ? null : Number(job.argsType)

  return {
    groupName: job.groupName,
    jobName: job.jobName,
    description: job.description ?? '',
    triggerType: String(job.triggerType) as FormValues['triggerType'],
    triggerInterval: job.triggerInterval,
    taskType: String(job.taskType) as FormValues['taskType'],
    executorInfo: job.executorInfo,
    argsStr: job.argsStr ?? '',
    routeKey: String(job.routeKey) as FormValues['routeKey'],
    blockStrategy: String(job.blockStrategy) as FormValues['blockStrategy'],
    executorTimeout: String(job.executorTimeout),
    maxRetryTimes: String(job.maxRetryTimes),
    retryInterval: String(job.retryInterval),
    parallelNum: String(job.parallelNum),
    jobStatus: job.jobStatus ?? 0,
    executorType: job.executorType ?? null,
    argsType: parsedArgsType !== null && Number.isFinite(parsedArgsType) ? parsedArgsType : null
  }
}

/** One editable shard parameter; the stable id keeps the row's DOM/focus when others are removed. */
interface ShardArg {
  readonly id: string
  readonly value: string
}

let shardArgSeq = 0

function nextShardArgId() {
  shardArgSeq += 1
  return `shard-arg-${shardArgSeq}`
}

function toShardArgs(values: readonly string[]): ShardArg[] {
  return values.map(value => ({ id: nextShardArgId(), value }))
}

/** Static-slice jobs store their shard parameters as a JSON array of strings. */
function parseShardArgs(argsStr: string | null): ShardArg[] {
  if (!argsStr) {
    return toShardArgs([''])
  }

  try {
    const parsed: unknown = JSON.parse(argsStr)
    if (Array.isArray(parsed) && parsed.every(item => typeof item === 'string')) {
      return toShardArgs(parsed)
    }
  } catch {
    // A hand-edited value that is not JSON falls back to one empty row.
  }

  return toShardArgs([''])
}

interface JobFormDrawerProps {
  /** The job being edited, or `null` to create one. The list row is the only source of it. */
  readonly job: JobResp | null
  readonly open: boolean
  readonly onClose: () => void
  /** The group filter of the list, used as the create default. */
  readonly defaultGroupName?: string
}

/** Create and edit form for one job, with the fields and sections of the Vue client's modal. */
export function JobFormDrawer({ job, open, onClose, defaultGroupName }: JobFormDrawerProps) {
  const { t } = useI18n()
  const triggerTypes = React.useMemo(() => getJobTriggerTypeOptions(t), [t])
  const taskTypes = React.useMemo(() => getJobTaskTypeOptions(t), [t])
  const routeKeys = React.useMemo(() => getJobRouteKeyOptions(t), [t])
  const blockStrategies = React.useMemo(() => getJobBlockStrategyOptions(t), [t])
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const submitLockRef = React.useRef(false)
  const isCreate = job === null

  const groups = useQuery({
    queryKey: jobKeys.groups(),
    queryFn: ({ signal }) => listJobGroups(signal),
    enabled: open
  })

  const groupOptions = React.useMemo(() => {
    const list = groups.data ?? []
    return job?.groupName && !list.includes(job.groupName) ? [job.groupName, ...list] : list
  }, [groups.data, job])

  const groupItems = React.useMemo(() => groupOptions.map(group => ({ value: group, label: group })), [groupOptions])

  const [args, setArgs] = React.useState<ShardArg[]>(() => toShardArgs(['']))
  const [argsError, setArgsError] = React.useState(false)
  const [triggerError, setTriggerError] = React.useState<'job.intervalMin' | 'job.enterCron' | null>(null)

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const body: JobReq = {
        groupName: value.groupName,
        jobName: value.jobName.trim(),
        description: value.description.trim(),
        triggerType: Number(value.triggerType) as JobTriggerType,
        triggerInterval: value.triggerInterval.trim(),
        executorType: value.executorType,
        taskType: Number(value.taskType) as JobTaskType,
        executorInfo: value.executorInfo.trim(),
        argsStr: value.taskType === '3' ? JSON.stringify(args.map(arg => arg.value)) : value.argsStr,
        argsType: value.argsType,
        routeKey: Number(value.routeKey) as JobRouteKey,
        blockStrategy: Number(value.blockStrategy) as JobBlockStrategy,
        executorTimeout: Number(value.executorTimeout),
        maxRetryTimes: Number(value.maxRetryTimes),
        retryInterval: Number(value.retryInterval),
        parallelNum: Number(value.parallelNum),
        jobStatus: value.jobStatus
      }

      try {
        if (job) {
          await updateJob(job.id, body)
        } else {
          await createJob(body)
        }

        onClose()
        void queryClient.invalidateQueries({ queryKey: jobKeys.lists() })
        toast.add({ title: job ? translateNow('crud.updated') : translateNow('crud.created'), type: 'success' })
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: job?.id,
    record: job ?? undefined,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record ? toFormValues(record) : { ...EMPTY_FORM, groupName: defaultGroupName ?? '' },
    apply: values => form.reset(values, { keepDefaultValues: true }),
    onFilled: ({ isEdit: editing, record }) => {
      setArgs(editing && record ? parseShardArgs(record.argsStr) : toShardArgs(['']))
      setArgsError(false)
      setTriggerError(null)
    },
    resetOnClose: false
  })

  // A create may open before the groups arrive; fill the first one once they do.
  React.useEffect(() => {
    if (!open || job || groups.data === undefined || form.state.values.groupName) {
      return
    }

    const firstGroup = groups.data[0]
    if (firstGroup) {
      form.setFieldValue('groupName', firstGroup)
    }
  }, [open, job, groups.data, form])

  const updateArg = (id: string, value: string) => {
    setArgs(current => current.map(item => (item.id === id ? { ...item, value } : item)))
    setArgsError(false)
  }

  const addArg = () => {
    setArgs(current => [...current, { id: nextShardArgId(), value: '' }])
    setArgsError(false)
  }

  const removeArg = (id: string) => {
    setArgs(current => current.filter(item => item.id !== id))
    setArgsError(false)
  }

  const submit = async () => {
    if (submitLockRef.current) {
      return
    }
    submitLockRef.current = true

    try {
      const values = form.state.values

      let nextTriggerError: typeof triggerError = null
      if (values.triggerType === '2' && (!/^\d+$/.test(values.triggerInterval) || Number(values.triggerInterval) < 1)) {
        nextTriggerError = 'job.intervalMin'
      }
      if (values.triggerType === '3' && !values.triggerInterval.trim()) {
        nextTriggerError = 'job.enterCron'
      }
      setTriggerError(nextTriggerError)

      const nextArgsError = values.taskType === '3' && (args.length === 0 || args.some(arg => !arg.value.trim()))
      setArgsError(nextArgsError)

      await form.validate('submit')
      if (nextTriggerError || nextArgsError) {
        return
      }

      await form.handleSubmit()

      requestAnimationFrame(() => {
        formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
      })
    } finally {
      submitLockRef.current = false
    }
  }

  const renderNumberField = (name: NumberFieldName, label: string, min: number, unit?: string) => (
    <form.Field name={name} validators={{ onDynamic: formSchema.shape[name] }}>
      {field => {
        const invalid = field.state.meta.errors.length > 0

        return (
          <Field className="gap-1.5" data-invalid={invalid}>
            <FieldLabel>
              {label}
              <RequiredMark />
            </FieldLabel>
            {unit ? (
              <InputGroup>
                <InputGroupInput
                  type="number"
                  min={min}
                  value={field.state.value}
                  onChange={event => field.handleChange(event.target.value)}
                  onBlur={field.handleBlur}
                  placeholder={t('config.enterField', { label })}
                  aria-invalid={invalid}
                />
                <InputGroupAddon align="inline-end">{unit}</InputGroupAddon>
              </InputGroup>
            ) : (
              <Input
                type="number"
                min={min}
                value={field.state.value}
                onChange={event => field.handleChange(event.target.value)}
                onBlur={field.handleBlur}
                placeholder={t('config.enterField', { label })}
                aria-invalid={invalid}
              />
            )}
            <LocalFieldError errors={field.state.meta.errors} />
          </Field>
        )
      }}
    </form.Field>
  )

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('job.add') : t('job.edit')}
      icon={<ListChecks className="size-4" />}
      width={40}
      canClose={() => !form.state.isSubmitting}
    >
      <form
        ref={formRef}
        noValidate
        className="flex min-h-0 flex-1 flex-col"
        onSubmit={event => {
          event.preventDefault()
          void submit()
        }}
      >
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
          <div className="flex flex-col gap-6">
            <section className="flex flex-col gap-4">
              <h3 className="text-sm font-medium text-foreground">{t('job.basics')}</h3>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="groupName" validators={{ onDynamic: formSchema.shape.groupName }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel>
                          {t('job.group')}
                          <RequiredMark />
                        </FieldLabel>

                        {groups.isPending && groupOptions.length === 0 ? (
                          <Skeleton className="h-8 w-full" />
                        ) : (
                          <Select
                            items={groupItems}
                            value={field.state.value}
                            onValueChange={value => field.handleChange(value ?? '')}
                          >
                            <SelectTrigger className="w-full" aria-invalid={invalid}>
                              <SelectValue placeholder={t('validation.jobGroup')} />
                            </SelectTrigger>
                            <SelectContent alignItemWithTrigger={false}>
                              {groupOptions.length > 0 ? (
                                <SelectGroup>
                                  {groupItems.map(option => (
                                    <SelectItem key={option.value} value={option.value}>
                                      {option.label}
                                    </SelectItem>
                                  ))}
                                </SelectGroup>
                              ) : (
                                <Empty className="p-3">
                                  <EmptyHeader>
                                    <EmptyMedia variant="icon">
                                      <Layers />
                                    </EmptyMedia>
                                    <EmptyTitle>{groups.isError ? t('job.groupsError') : t('job.noGroups')}</EmptyTitle>
                                    <EmptyDescription>
                                      {groups.isError ? t('tenant.reopen') : t('job.groupsHint')}
                                    </EmptyDescription>
                                  </EmptyHeader>
                                </Empty>
                              )}
                            </SelectContent>
                          </Select>
                        )}

                        {groupOptions.length > 0 ? <LocalFieldError errors={field.state.meta.errors} /> : null}
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="jobName" validators={{ onDynamic: formSchema.shape.jobName }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel>
                          {t('job.name')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          name="jobName"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={64}
                          placeholder={t('validation.jobName')}
                          aria-invalid={invalid}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Field name="description" validators={{ onDynamic: formSchema.shape.description }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>{t('crud.description')}</FieldLabel>
                      <Textarea
                        name="description"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={200}
                        rows={3}
                        placeholder={t('crud.enterDescription')}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>
            </section>

            <section className="flex flex-col gap-4 border-t pt-4">
              <h3 className="text-sm font-medium text-foreground">{t('job.schedule')}</h3>

              <form.Subscribe selector={state => state.values.triggerType}>
                {triggerType => (
                  <div className="grid gap-4 sm:grid-cols-2">
                    <form.Field name="triggerType">
                      {field => (
                        <Field className="gap-1.5">
                          <FieldLabel>
                            {t('job.triggerType')}
                            <RequiredMark />
                          </FieldLabel>
                          <Select
                            items={triggerTypes}
                            value={field.state.value}
                            onValueChange={value => {
                              const next = value === '3' ? ('3' as const) : ('2' as const)
                              if (next === field.state.value) {
                                return
                              }
                              field.handleChange(next)
                              form.setFieldValue('triggerInterval', next === '2' ? '60' : '0 * * * * ?')
                              setTriggerError(null)
                            }}
                          >
                            <SelectTrigger className="w-full">
                              <SelectValue />
                            </SelectTrigger>
                            <SelectContent alignItemWithTrigger={false}>
                              <SelectGroup>
                                {triggerTypes.map(option => (
                                  <SelectItem key={option.value} value={option.value}>
                                    {option.label}
                                  </SelectItem>
                                ))}
                              </SelectGroup>
                            </SelectContent>
                          </Select>
                        </Field>
                      )}
                    </form.Field>

                    <form.Field name="triggerInterval" validators={{ onDynamic: formSchema.shape.triggerInterval }}>
                      {field => {
                        const invalid = Boolean(triggerError) || field.state.meta.errors.length > 0

                        return (
                          <Field className="gap-1.5" data-invalid={invalid}>
                            <FieldLabel>
                              {triggerType === '2' ? t('job.interval') : t('job.cron')}
                              <RequiredMark />
                            </FieldLabel>
                            {triggerType === '2' ? (
                              <InputGroup>
                                <InputGroupInput
                                  type="number"
                                  min={1}
                                  value={field.state.value}
                                  onChange={event => {
                                    field.handleChange(event.target.value)
                                    setTriggerError(null)
                                  }}
                                  onBlur={field.handleBlur}
                                  placeholder={t('job.enterInterval')}
                                  aria-invalid={invalid}
                                />
                                <InputGroupAddon align="inline-end">{t('date.secondsUnit')}</InputGroupAddon>
                              </InputGroup>
                            ) : (
                              <div className="flex gap-2">
                                <Input
                                  value={field.state.value}
                                  onChange={event => {
                                    field.handleChange(event.target.value)
                                    setTriggerError(null)
                                  }}
                                  onBlur={field.handleBlur}
                                  placeholder="0 * * * * ?"
                                  aria-invalid={invalid}
                                />
                                <DropdownMenu>
                                  <DropdownMenuTrigger
                                    render={<Button type="button" variant="outline" className="shrink-0" />}
                                  >
                                    {t('job.presets')}
                                  </DropdownMenuTrigger>
                                  <DropdownMenuContent align="end" className="w-52">
                                    {getCronPresets(t).map(preset => (
                                      <DropdownMenuItem
                                        key={preset.value}
                                        onClick={() => {
                                          field.handleChange(preset.value)
                                          setTriggerError(null)
                                        }}
                                      >
                                        <span className="flex flex-col">
                                          <span>{preset.label}</span>
                                          <span className="text-xs text-muted-foreground">{preset.value}</span>
                                        </span>
                                      </DropdownMenuItem>
                                    ))}
                                  </DropdownMenuContent>
                                </DropdownMenu>
                              </div>
                            )}
                            {triggerError ? (
                              <FieldError>{t(triggerError)}</FieldError>
                            ) : (
                              <LocalFieldError errors={field.state.meta.errors} />
                            )}
                          </Field>
                        )
                      }}
                    </form.Field>
                  </div>
                )}
              </form.Subscribe>
            </section>

            <section className="flex flex-col gap-4 border-t pt-4">
              <h3 className="text-sm font-medium text-foreground">{t('job.taskSettings')}</h3>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="taskType">
                  {field => (
                    <Field className="gap-1.5">
                      <FieldLabel>
                        {t('job.taskType')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={taskTypes}
                        value={field.state.value}
                        onValueChange={value => {
                          field.handleChange(
                            (value === '2' ? '2' : value === '3' ? '3' : '1') as FormValues['taskType']
                          )
                          setArgsError(false)
                        }}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {taskTypes.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                    </Field>
                  )}
                </form.Field>

                <form.Field name="executorInfo" validators={{ onDynamic: formSchema.shape.executorInfo }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel>
                          {t('job.executor')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          name="executorInfo"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={255}
                          placeholder={t('validation.jobExecutor')}
                          aria-invalid={invalid}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Subscribe selector={state => state.values.taskType}>
                {taskType =>
                  taskType === '3' ? (
                    <Field className="gap-1.5" data-invalid={Boolean(argsError)}>
                      <FieldLabel>{t('job.parameters')}</FieldLabel>
                      <div className="flex flex-col gap-2">
                        {args.map((arg, index) => (
                          <div key={arg.id} className="flex items-center gap-2">
                            <Input
                              value={arg.value}
                              onChange={event => updateArg(arg.id, event.target.value)}
                              placeholder={t('job.enterShard', { number: index + 1 })}
                              aria-invalid={Boolean(argsError)}
                            />
                            <Tooltip>
                              <TooltipTrigger
                                render={
                                  <Button
                                    type="button"
                                    variant="outline"
                                    size="icon-sm"
                                    onClick={() => removeArg(arg.id)}
                                  />
                                }
                              >
                                <Trash2 />
                              </TooltipTrigger>
                              <TooltipContent side="top">{t('job.removeParameter')}</TooltipContent>
                            </Tooltip>
                          </div>
                        ))}
                        <Button type="button" size="sm" variant="outline" onClick={addArg}>
                          <Plus />
                          {t('job.addShard')}
                        </Button>
                      </div>
                      {argsError ? (
                        <FieldError>{t('job.incompleteShards')}</FieldError>
                      ) : (
                        <FieldDescription>{t('job.shardHint')}</FieldDescription>
                      )}
                    </Field>
                  ) : (
                    <form.Field name="argsStr">
                      {field => (
                        <Field className="gap-1.5">
                          <FieldLabel>{t('job.parameters')}</FieldLabel>
                          <Textarea
                            name="argsStr"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            rows={3}
                            placeholder={t('job.enterParameters')}
                          />
                        </Field>
                      )}
                    </form.Field>
                  )
                }
              </form.Subscribe>
            </section>

            <section className="flex flex-col gap-4 border-t pt-4">
              <h3 className="text-sm font-medium text-foreground">{t('crud.advanced')}</h3>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="routeKey">
                  {field => (
                    <Field className="gap-1.5">
                      <FieldLabel>
                        {t('job.routing')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={routeKeys}
                        value={field.state.value}
                        onValueChange={value => field.handleChange((value ?? '4') as FormValues['routeKey'])}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {routeKeys.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                    </Field>
                  )}
                </form.Field>

                <form.Field name="blockStrategy">
                  {field => (
                    <Field className="gap-1.5">
                      <FieldLabel>
                        {t('job.blocking')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={blockStrategies}
                        value={field.state.value}
                        onValueChange={value => field.handleChange((value ?? '1') as FormValues['blockStrategy'])}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {blockStrategies.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                    </Field>
                  )}
                </form.Field>

                {renderNumberField('executorTimeout', t('job.timeout'), 1, t('date.secondsUnit'))}
                {renderNumberField('maxRetryTimes', t('job.maxRetries'), 0)}
                {renderNumberField('retryInterval', t('job.retryInterval'), 1, t('date.secondsUnit'))}
                {renderNumberField('parallelNum', t('job.parallelism'), 1)}
              </div>
            </section>
          </div>
        </div>

        <DrawerFooter>
          <form.Subscribe selector={state => state.isSubmitting}>
            {isSubmitting => (
              <>
                <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
                  {t('crud.cancel')}
                </Button>
                <Button type="submit" disabled={isSubmitting}>
                  {isSubmitting ? (
                    <>
                      <Spinner />
                      {t('crud.saving')}
                    </>
                  ) : (
                    t('crud.save')
                  )}
                </Button>
              </>
            )}
          </form.Subscribe>
        </DrawerFooter>
      </form>
    </EntityDrawer>
  )
}
