import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { HelpCircle, Smartphone } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import { createClient, getClient, updateClient, type ClientReq } from '@/lib/api/client'
import { isBoundaryPath, isIpOrCidr } from '@/lib/client-boundary'
import { clientKeys } from '@/lib/query-keys'

import { ClientAuthTypeSelect } from './auth-type-select'
import { getRefreshTokenModeOptions } from './columns'

const INTEGER_TEXT_PATTERN = /^-?\d+$/

/**
 * These four numbers are edited as text so that emptying a box leaves it empty. Storing a number
 * made `valueAsNumber` return `NaN`, which the previous code replaced with `-1` — a real business
 * value ("unlimited" / "never expires"), so clearing a field silently changed what would be saved.
 */
const integerText = z.string().trim().regex(INTEGER_TEXT_PATTERN, 'validation.integer')

const toLines = (text: string) =>
  text
    .split('\n')
    .map(line => line.trim())
    .filter(Boolean)

const CLIENT_KEY_PATTERN = /^[a-z0-9][a-z0-9-]{0,49}$/

const pathListText = z
  .string()
  .refine(text => toLines(text).length <= 50, 'validation.pathMax')
  .refine(text => toLines(text).every(isBoundaryPath), 'validation.pathFormat')

const ipListText = z
  .string()
  .refine(text => toLines(text).length <= 50, 'validation.ipMax')
  .refine(text => toLines(text).every(isIpOrCidr), 'validation.ipFormat')

/** `null` when the text is not an integer yet; `-1` stays a real, valid value. */
const toNumber = (text: string) => (INTEGER_TEXT_PATTERN.test(text.trim()) ? Number(text) : null)

const clientFormSchema = z
  .object({
    name: z.string().trim().min(1, 'validation.clientName').max(50, 'validation.clientNameLength'),
    clientKey: z
      .string()
      .trim()
      .refine(value => value === '' || CLIENT_KEY_PATTERN.test(value), 'validation.clientKey'),
    accessPath: pathListText,
    denyPath: pathListText,
    ipWhitelist: ipListText,
    strictClientBinding: z.boolean(),
    clientType: z.string().min(1, 'validation.clientType'),
    accountType: z.string().min(1, 'validation.clientAccountType'),
    authType: z.array(z.string()).min(1, 'validation.clientAuth'),
    activeTimeout: integerText,
    timeout: integerText,
    refreshTokenTimeout: integerText
      .refine(value => Number(value) >= 60, 'validation.refreshMin')
      .refine(value => Number(value) <= 315360000, 'validation.refreshMax'),
    refreshTokenMode: z.string().min(1, 'validation.refreshMode'),
    isConcurrent: z.boolean(),
    replacedRange: z.string().optional(),
    maxLoginCount: integerText,
    overflowLogoutMode: z.string().optional(),
    status: z.number().int().min(1).max(2)
  })
  .superRefine((data, ctx) => {
    const maxLoginCount = toNumber(data.maxLoginCount)

    if (!data.isConcurrent && !data.replacedRange) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['replacedRange'],
        message: 'validation.replaceRange'
      })
    }
    if (data.isConcurrent && maxLoginCount !== null && maxLoginCount !== -1 && !data.overflowLogoutMode) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['overflowLogoutMode'],
        message: 'validation.overflowMode'
      })
    }
    if (data.isConcurrent && maxLoginCount !== null && maxLoginCount <= 0 && maxLoginCount !== -1) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['maxLoginCount'],
        message: 'validation.sessionCount'
      })
    }
  })

type ClientFormValues = z.infer<typeof clientFormSchema>

const DEFAULT_FORM_VALUES: ClientFormValues = {
  clientType: 'PC',
  accountType: 'SYS_USER',
  name: '',
  clientKey: '',
  accessPath: '',
  denyPath: '',
  ipWhitelist: '',
  strictClientBinding: false,
  authType: ['ACCOUNT'],
  activeTimeout: '1800',
  timeout: '86400',
  refreshTokenTimeout: '2592000',
  refreshTokenMode: 'COOKIE',
  isConcurrent: true,
  replacedRange: undefined,
  maxLoginCount: '-1',
  overflowLogoutMode: undefined,
  status: 1
}

function ClientFormSkeleton({ onClose }: { onClose: () => void }) {
  const { t } = useI18n()
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          {Array.from({ length: 8 }).map((_, index) => (
            <div key={index} className="flex flex-col gap-1.5">
              <Skeleton className="h-4 w-16" />
              <Skeleton className="h-9 w-full" />
            </div>
          ))}
          <div className="flex flex-col gap-1.5 sm:col-span-2">
            <Skeleton className="h-4 w-16" />
            <Skeleton className="h-5 w-10 rounded-full" />
          </div>
        </div>
      </div>

      <DrawerFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          {t('crud.cancel')}
        </Button>
        <Button disabled>{t('crud.save')}</Button>
      </DrawerFooter>
    </div>
  )
}

interface ClientFormDrawerProps {
  readonly clientId: string | number | null
  readonly open: boolean
  readonly clientTypeOptions: { label: string; value: string }[]
  readonly accountTypeOptions: { label: string; value: string }[]
  readonly authTypeOptions: { label: string; value: string }[]
  readonly replacedRangeOptions: { label: string; value: string }[]
  readonly logoutModeOptions: { label: string; value: string }[]
  readonly onClose: () => void
}

export function ClientFormDrawer({
  clientId,
  open,
  clientTypeOptions,
  accountTypeOptions,
  authTypeOptions,
  replacedRangeOptions,
  logoutModeOptions,
  onClose
}: ClientFormDrawerProps) {
  const { t } = useI18n()
  const refreshModes = getRefreshTokenModeOptions(t)
  const queryClient = useQueryClient()
  const isEdit = Boolean(clientId)
  const formRef = React.useRef<HTMLFormElement>(null)

  const form = useForm({
    defaultValues: DEFAULT_FORM_VALUES,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: clientFormSchema },
    onSubmit: async ({ value }) => {
      const payload: ClientReq = {
        clientType: value.clientType,
        accountType: value.accountType,
        name: value.name.trim(),
        // An empty key clears it on update; omitting the field would keep the stored value
        clientKey: value.clientKey.trim(),
        accessPath: toLines(value.accessPath),
        denyPath: toLines(value.denyPath),
        ipWhitelist: toLines(value.ipWhitelist),
        strictClientBinding: value.strictClientBinding,
        authType: value.authType,
        activeTimeout: Number(value.activeTimeout),
        timeout: Number(value.timeout),
        refreshTokenTimeout: Number(value.refreshTokenTimeout),
        refreshTokenMode: value.refreshTokenMode,
        isConcurrent: value.isConcurrent,
        replacedRange: value.isConcurrent ? undefined : value.replacedRange,
        maxLoginCount: value.isConcurrent ? Number(value.maxLoginCount) : -1,
        overflowLogoutMode:
          value.isConcurrent && Number(value.maxLoginCount) !== -1 ? value.overflowLogoutMode : undefined,
        status: value.status as 1 | 2
      }

      try {
        if (clientId === null) {
          await createClient(payload)
        } else {
          await updateClient(clientId, payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      toast.add({ title: isEdit ? translateNow('client.updated') : translateNow('client.created'), type: 'success' })
      void queryClient.invalidateQueries({ queryKey: clientKeys.all })
      onClose()
    }
  })

  // `form.state` is a render-time snapshot, so the values that gate each field and the "saving" flag
  // that disables them all come from subscriptions.
  const isConcurrent = useSelector(form.store, state => state.values.isConcurrent)
  const maxLoginCount = useSelector(form.store, state => state.values.maxLoginCount)
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  // Fetch client details when editing
  const {
    data: clientDetail,
    dataUpdatedAt: clientDetailUpdatedAt,
    isLoading,
    isError: isDetailError,
    refetch: refetchDetail
  } = useQuery({
    queryKey: clientKeys.detail(clientId ?? ''),
    queryFn: ({ signal }) => getClient(clientId!, signal),
    enabled: open && isEdit
  })

  useFillFormOnce({
    open,
    isEdit,
    entityKey: clientId,
    record: clientDetail,
    version: clientDetailUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            clientType: record.clientType,
            accountType: record.accountType || 'SYS_USER',
            name: record.name ?? '',
            clientKey: record.clientKey ?? '',
            accessPath: (record.accessPath ?? []).join('\n'),
            denyPath: (record.denyPath ?? []).join('\n'),
            ipWhitelist: (record.ipWhitelist ?? []).join('\n'),
            strictClientBinding: record.strictClientBinding ?? false,
            authType: record.authType || ['ACCOUNT'],
            activeTimeout: String(record.activeTimeout ?? 1800),
            timeout: String(record.timeout ?? 86400),
            refreshTokenTimeout: String(record.refreshTokenTimeout ?? 2592000),
            refreshTokenMode: record.refreshTokenMode ?? 'COOKIE',
            isConcurrent: record.isConcurrent ?? true,
            replacedRange: record.replacedRange || undefined,
            maxLoginCount: String(record.maxLoginCount ?? -1),
            overflowLogoutMode: record.overflowLogoutMode || undefined,
            status: record.status ?? 1
          }
        : { ...DEFAULT_FORM_VALUES },
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  // Keep the fields that no longer apply out of the payload and out of the error list.
  React.useEffect(() => {
    if (isConcurrent) {
      form.setFieldValue('replacedRange', undefined)
      return
    }

    form.setFieldValue('maxLoginCount', '-1')
    form.setFieldValue('overflowLogoutMode', undefined)
  }, [isConcurrent, form])

  React.useEffect(() => {
    const count = Number(maxLoginCount)

    if (count === -1 || count === 0) {
      form.setFieldValue('overflowLogoutMode', undefined)
    }
  }, [maxLoginCount, form])

  /**
   * Validates the whole object before submitting: `handleSubmit` returns as soon as the field
   * validators report an invalid form, so the cross-field rules above would otherwise stay hidden
   * until the other errors were fixed.
   */
  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the drawer does it here.
    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('client.edit') : t('client.add')}
      icon={<Smartphone className="size-4" />}
      width={36}
      closeDisabled={isSubmitting}
      canClose={() => !isSubmitting}
    >
      {isEdit && isLoading ? (
        <ClientFormSkeleton onClose={onClose} />
      ) : isDetailError ? (
        // Without the record the form would post its defaults over an existing client.
        <QueryState state="error" className="p-6" onRetry={() => void refetchDetail()} />
      ) : (
        <form
          ref={formRef}
          noValidate
          onSubmit={event => {
            event.preventDefault()
            void submit()
          }}
          className="flex min-h-0 flex-1 flex-col"
        >
          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
            <FieldGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              {/* 客户端名称 */}
              <form.Field name="name" validators={{ onDynamic: clientFormSchema.shape.name }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 客户端 Key */}
              <form.Field name="clientKey" validators={{ onDynamic: clientFormSchema.shape.clientKey }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>{t('client.key')}</FieldLabel>
                      <Input
                        name="clientKey"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 客户端类型 */}
              <form.Field name="clientType" validators={{ onDynamic: clientFormSchema.shape.clientType }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.type')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={clientTypeOptions}
                        value={field.state.value}
                        disabled={isSubmitting}
                        onValueChange={val => {
                          if (!val) return
                          field.handleChange(val)
                        }}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue placeholder={t('validation.clientType')} />
                        </SelectTrigger>
                        <SelectContent align="start" alignItemWithTrigger={false}>
                          <SelectGroup>
                            {clientTypeOptions.map(c => (
                              <SelectItem key={c.value} value={c.value}>
                                {c.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 账号类型 */}
              <form.Field name="accountType" validators={{ onDynamic: clientFormSchema.shape.accountType }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.accountType')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={accountTypeOptions}
                        value={field.state.value}
                        disabled={isSubmitting}
                        onValueChange={val => {
                          if (!val) return
                          field.handleChange(val)
                        }}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue placeholder={t('validation.clientAccountType')} />
                        </SelectTrigger>
                        <SelectContent align="start" alignItemWithTrigger={false}>
                          <SelectGroup>
                            {accountTypeOptions.map(c => (
                              <SelectItem key={c.value} value={c.value}>
                                {c.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 认证类型 - Select 多选 */}
              <form.Field name="authType" validators={{ onDynamic: clientFormSchema.shape.authType }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.authTypes')}
                        <RequiredMark />
                      </FieldLabel>
                      <ClientAuthTypeSelect
                        value={field.state.value}
                        onChange={field.handleChange}
                        options={authTypeOptions}
                        disabled={isSubmitting}
                        invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* Token 最低活跃频率 */}
              <form.Field name="activeTimeout" validators={{ onDynamic: clientFormSchema.shape.activeTimeout }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel className="flex items-center gap-1">
                        <span>{t('client.activeTimeout')}</span>
                        <RequiredMark />
                        <Tooltip>
                          <TooltipTrigger render={<span className="inline-flex cursor-help text-muted-foreground" />}>
                            <HelpCircle className="size-3.5" />
                          </TooltipTrigger>
                          <TooltipContent side="top">{t('client.activeHint')}</TooltipContent>
                        </Tooltip>
                      </FieldLabel>
                      <div className="relative">
                        <Input
                          name="activeTimeout"
                          type="number"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          disabled={isSubmitting}
                          className="pr-10"
                          aria-invalid={invalid}
                        />
                        <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground">
                          {t('date.secondsUnit')}
                        </span>
                      </div>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* Token 有效期 */}
              <form.Field name="timeout" validators={{ onDynamic: clientFormSchema.shape.timeout }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel className="flex items-center gap-1">
                        <span>{t('client.timeout')}</span>
                        <RequiredMark />
                        <Tooltip>
                          <TooltipTrigger render={<span className="inline-flex cursor-help text-muted-foreground" />}>
                            <HelpCircle className="size-3.5" />
                          </TooltipTrigger>
                          <TooltipContent side="top">{t('client.timeoutHint')}</TooltipContent>
                        </Tooltip>
                      </FieldLabel>
                      <div className="relative">
                        <Input
                          name="timeout"
                          type="number"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          disabled={isSubmitting}
                          className="pr-10"
                          aria-invalid={invalid}
                        />
                        <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground">
                          {t('date.secondsUnit')}
                        </span>
                      </div>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* Refresh Token 有效期 */}
              <form.Field
                name="refreshTokenTimeout"
                validators={{ onDynamic: clientFormSchema.shape.refreshTokenTimeout }}
              >
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel className="flex items-center gap-1">
                        <span>{t('client.refreshTimeout')}</span>
                        <RequiredMark />
                        <Tooltip>
                          <TooltipTrigger render={<span className="inline-flex cursor-help text-muted-foreground" />}>
                            <HelpCircle className="size-3.5" />
                          </TooltipTrigger>
                          <TooltipContent side="top">{t('client.refreshHint')}</TooltipContent>
                        </Tooltip>
                      </FieldLabel>
                      <div className="relative">
                        <Input
                          name="refreshTokenTimeout"
                          type="number"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          disabled={isSubmitting}
                          className="pr-10"
                          aria-invalid={invalid}
                        />
                        <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground">
                          {t('date.secondsUnit')}
                        </span>
                      </div>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* Refresh Token 传输模式 */}
              <form.Field name="refreshTokenMode" validators={{ onDynamic: clientFormSchema.shape.refreshTokenMode }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.refreshMode')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={refreshModes}
                        value={field.state.value}
                        disabled={isSubmitting}
                        onValueChange={val => {
                          if (!val) return
                          field.handleChange(val)
                        }}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue placeholder={t('validation.refreshMode')} />
                        </SelectTrigger>
                        <SelectContent align="start" alignItemWithTrigger={false}>
                          <SelectGroup>
                            {refreshModes.map(opt => (
                              <SelectItem key={opt.value} value={opt.value}>
                                {opt.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 是否允许同一账号多地同时登录 */}
              <form.Field name="isConcurrent">
                {field => (
                  <Field
                    orientation="horizontal"
                    className="items-center justify-between py-1 sm:col-span-2"
                    data-invalid={field.state.meta.errors.length > 0}
                  >
                    <FieldContent>
                      <FieldLabel>{t('client.allowConcurrent')}</FieldLabel>
                      <FieldDescription>{t('client.concurrentHint')}</FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value}
                      onCheckedChange={field.handleChange}
                      disabled={isSubmitting}
                      aria-invalid={field.state.meta.errors.length > 0}
                    />
                  </Field>
                )}
              </form.Field>

              {/* 顶人下线的范围（isConcurrent=false 时生效且必选） */}
              <form.Field name="replacedRange" validators={{ onDynamic: clientFormSchema.shape.replacedRange }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.replaceScope')}
                        {!isConcurrent && <RequiredMark />}
                      </FieldLabel>
                      <Select
                        items={replacedRangeOptions}
                        value={field.state.value || ''}
                        disabled={isConcurrent || isSubmitting}
                        onValueChange={val => field.handleChange(val || undefined)}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue
                            placeholder={isConcurrent ? t('client.concurrentNotApplicable') : t('client.chooseRange')}
                          />
                        </SelectTrigger>
                        <SelectContent align="start" alignItemWithTrigger={false}>
                          <SelectGroup>
                            {replacedRangeOptions.map(opt => (
                              <SelectItem key={opt.value} value={opt.value}>
                                {opt.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 同一账号最大登录数量（isConcurrent=true 时有效） */}
              <form.Field name="maxLoginCount" validators={{ onDynamic: clientFormSchema.shape.maxLoginCount }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel className="flex items-center gap-1">
                        <span>{t('client.maxSessions')}</span>
                        <Tooltip>
                          <TooltipTrigger render={<span className="inline-flex cursor-help text-muted-foreground" />}>
                            <HelpCircle className="size-3.5" />
                          </TooltipTrigger>
                          <TooltipContent side="top">{t('client.unlimitedHint')}</TooltipContent>
                        </Tooltip>
                      </FieldLabel>
                      <div className="relative">
                        <Input
                          name="maxLoginCount"
                          type="number"
                          value={field.state.value}
                          disabled={!isConcurrent || isSubmitting}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          className="pr-10"
                          aria-invalid={invalid}
                        />
                        <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground">
                          {t('client.sessionUnit')}
                        </span>
                      </div>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 溢出人数的下线方式 */}
              <form.Field
                name="overflowLogoutMode"
                validators={{ onDynamic: clientFormSchema.shape.overflowLogoutMode }}
              >
                {field => {
                  const invalid = field.state.meta.errors.length > 0
                  const count = Number(maxLoginCount)
                  const disabled = !isConcurrent || count === -1 || count === 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>
                        {t('client.excessPolicy')}
                        {!disabled && <RequiredMark />}
                      </FieldLabel>
                      <Select
                        items={logoutModeOptions}
                        value={field.state.value || ''}
                        disabled={disabled || isSubmitting}
                        onValueChange={val => field.handleChange(val || undefined)}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue
                            placeholder={disabled ? t('client.unlimitedNotApplicable') : t('client.chooseOverflow')}
                          />
                        </SelectTrigger>
                        <SelectContent align="start" alignItemWithTrigger={false}>
                          <SelectGroup>
                            {logoutModeOptions.map(opt => (
                              <SelectItem key={opt.value} value={opt.value}>
                                {opt.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 允许访问的接口路径（Ant 风格，每行一条，留空不限制） */}
              <form.Field name="accessPath" validators={{ onDynamic: clientFormSchema.shape.accessPath }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>{t('client.accessPath')}</FieldLabel>
                      <Textarea
                        name="accessPath"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        rows={3}
                        className="resize-none"
                        aria-invalid={invalid}
                      />
                      <FieldDescription>{t('client.accessPathHint')}</FieldDescription>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 拒绝访问的接口路径（优先于允许列表） */}
              <form.Field name="denyPath" validators={{ onDynamic: clientFormSchema.shape.denyPath }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>{t('client.denyPath')}</FieldLabel>
                      <Textarea
                        name="denyPath"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        rows={3}
                        className="resize-none"
                        aria-invalid={invalid}
                      />
                      <FieldDescription>{t('client.denyPathHint')}</FieldDescription>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* IP 白名单（每行一条，留空不限制） */}
              <form.Field name="ipWhitelist" validators={{ onDynamic: clientFormSchema.shape.ipWhitelist }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>{t('client.ipWhitelist')}</FieldLabel>
                      <Textarea
                        name="ipWhitelist"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        rows={3}
                        className="resize-none"
                        aria-invalid={invalid}
                      />
                      <FieldDescription>{t('client.ipWhitelistHint')}</FieldDescription>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {/* 是否校验 X-Client-Id 与令牌绑定客户端一致 */}
              <form.Field name="strictClientBinding">
                {field => (
                  <Field
                    orientation="horizontal"
                    className="items-center justify-between py-1 sm:col-span-2"
                    data-invalid={field.state.meta.errors.length > 0}
                  >
                    <FieldContent>
                      <FieldLabel>{t('client.strictBinding')}</FieldLabel>
                      <FieldDescription>{t('client.strictBindingHint')}</FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value}
                      onCheckedChange={field.handleChange}
                      disabled={isSubmitting}
                      aria-invalid={field.state.meta.errors.length > 0}
                    />
                  </Field>
                )}
              </form.Field>

              {/* 状态 */}
              <form.Field name="status">
                {field => (
                  <Field
                    orientation="horizontal"
                    className="items-center justify-between py-1 sm:col-span-2"
                    data-invalid={field.state.meta.errors.length > 0}
                  >
                    <FieldContent>
                      <FieldLabel>{t('crud.status')}</FieldLabel>
                      <FieldDescription>{t('client.enableHint')}</FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value === 1}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                      disabled={isSubmitting}
                      aria-invalid={field.state.meta.errors.length > 0}
                    />
                  </Field>
                )}
              </form.Field>
            </FieldGroup>
          </div>

          <DrawerFooter>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              {t('crud.cancel')}
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting && <Spinner className="size-4" />}
              {t('crud.save')}
            </Button>
          </DrawerFooter>
        </form>
      )}
    </EntityDrawer>
  )
}
