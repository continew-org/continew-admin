import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { ChevronRight, Cloud, HardDrive } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { PasswordInput } from '@/components/password-input'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/collapsible'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import {
  createStorage,
  getStorage,
  type StorageReq,
  type StorageResp,
  type StorageStatus,
  type StorageType,
  updateStorage
} from '@/lib/api/storage'
import { encryptByRsa } from '@/lib/crypto'
import { storageKeys } from '@/lib/query-keys'

import { bytesToMegabytes, megabytesToBytes, storageTypeLabel } from './display'

/** Mirrors `RegexConstants.GENERAL_CODE`, which the backend applies to 编码. */
const CODE_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{1,29}$/

/** Mirrors `RegexConstants.URL_HTTP`, which the backend applies to an OSS Endpoint. */
const ENDPOINT_PATTERN = /^(https?):\/\/[\w-+&@#/%?=~_|!:,.;]*[\w-+&@#/%=~_|]$/

/** The smallest multipart size S3-compatible object storage accepts, in MB. */
const OSS_MIN_PART_SIZE_MB = 5

/** The local engine has no such floor, so anything above zero is usable. */
const LOCAL_MIN_PART_SIZE_MB = 1

const MB_SUFFIX_CLASS = 'pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground'

/**
 * A create has to carry a secret, but an edit leaves the field empty to mean "keep the stored one".
 * The object schema cannot express that, so the rule only sits on the field for a create.
 */
const createSecretKeyRule = z.string().trim().min(1, 'validation.secretKey')

const formSchema = z
  .object({
    type: z.number().int().min(1).max(2),
    name: z.string().trim().min(1, 'validation.fileName').max(100, 'validation.storageNameLength'),
    code: z.string().trim().regex(CODE_PATTERN, 'validation.storageCode'),
    accessKey: z.string().trim().max(255, 'validation.storageAccessKeyLength'),
    secretKey: z.string().max(255, 'validation.storageSecretKeyLength'),
    endpoint: z.string().trim().max(255, 'validation.endpointLength'),
    bucketName: z.string().trim().max(255, 'validation.bucketLength'),
    domain: z.string().trim().max(255, 'validation.storageDomainLength'),
    multipartUploadThreshold: z
      .number({ message: 'validation.multipartThreshold' })
      .optional()
      .refine(value => value === undefined || value > 0, 'validation.multipartThresholdMin'),
    multipartUploadPartSize: z
      .number({ message: 'validation.multipartSize' })
      .optional()
      .refine(value => value === undefined || value > 0, 'validation.multipartSizeMin'),
    multipartTempDir: z.string().trim().max(255, 'validation.tempPathLength'),
    recycleBinEnabled: z.boolean(),
    recycleBinPath: z.string().trim().max(255, 'validation.recyclePathLength'),
    sort: z.number().int({ message: 'validation.sortWhole' }).min(1, 'validation.sortPositive'),
    description: z.string().trim().max(200, 'validation.descriptionLength'),
    status: z.number().int().min(1).max(2)
  })
  .superRefine((values, ctx) => {
    // The backend validates each type against its own group: an OSS storage needs credentials and
    // an Endpoint, a local one needs the two paths. 域名 is optional for OSS, because the backend
    // derives a URL prefix from the Endpoint and Bucket when it is blank.
    const isOss = values.type === 2

    if (isOss) {
      if (!values.accessKey) {
        ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['accessKey'], message: 'validation.accessKey' })
      }
      if (!values.endpoint) {
        ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['endpoint'], message: 'validation.endpoint' })
      } else if (!ENDPOINT_PATTERN.test(values.endpoint)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['endpoint'],
          message: 'validation.endpointScheme'
        })
      }
      if (!values.bucketName) {
        ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['bucketName'], message: 'validation.bucket' })
      }
    } else {
      if (!values.bucketName) {
        ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['bucketName'], message: 'validation.storagePath' })
      }
      if (!values.domain) {
        ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['domain'], message: 'validation.storageAccessPath' })
      }
    }

    if (values.recycleBinEnabled && !values.recycleBinPath) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['recycleBinPath'], message: 'validation.recyclePath' })
    }

    const partSize = values.multipartUploadPartSize
    if (partSize !== undefined) {
      const minPartSize = isOss ? OSS_MIN_PART_SIZE_MB : LOCAL_MIN_PART_SIZE_MB
      if (partSize < minPartSize) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['multipartUploadPartSize'],
          message: 'storage.minPartSize'
        })
      }
    }

    const threshold = values.multipartUploadThreshold
    if (threshold !== undefined && partSize !== undefined && threshold < partSize) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['multipartUploadThreshold'],
        message: 'validation.thresholdPartSize'
      })
    }
  })

type FormValues = z.infer<typeof formSchema>

function createDefaults(type: StorageType): FormValues {
  return {
    type,
    name: '',
    code: '',
    accessKey: '',
    secretKey: '',
    endpoint: '',
    bucketName: '',
    domain: '',
    multipartUploadThreshold: undefined,
    multipartUploadPartSize: undefined,
    multipartTempDir: '',
    recycleBinEnabled: true,
    recycleBinPath: '.RECYCLE.BIN/',
    sort: 1,
    description: '',
    status: 1
  }
}

function toFormValues(storage: StorageResp): FormValues {
  return {
    type: storage.type,
    name: storage.name ?? '',
    code: storage.code ?? '',
    accessKey: storage.accessKey ?? '',
    // The backend never returns the Secret Key, so it stays empty and never reaches the body.
    secretKey: '',
    endpoint: storage.endpoint ?? '',
    bucketName: storage.bucketName ?? '',
    domain: storage.domain ?? '',
    multipartUploadThreshold: bytesToMegabytes(storage.multipartUploadThreshold),
    multipartUploadPartSize: bytesToMegabytes(storage.multipartUploadPartSize),
    multipartTempDir: storage.multipartTempDir ?? '',
    recycleBinEnabled: storage.recycleBinEnabled ?? true,
    recycleBinPath: storage.recycleBinPath ?? '',
    sort: storage.sort ?? 1,
    description: storage.description ?? '',
    status: storage.status ?? 1
  }
}

/** The body both modes send; a blank Secret Key is left out so an update keeps the stored one. */
function toStorageReq(values: FormValues): StorageReq {
  const isOss = values.type === 2

  return {
    name: values.name,
    code: values.code,
    type: values.type as StorageType,
    accessKey: isOss ? values.accessKey : null,
    endpoint: isOss ? values.endpoint : null,
    bucketName: values.bucketName,
    domain: values.domain || null,
    multipartUploadThreshold: megabytesToBytes(values.multipartUploadThreshold),
    multipartUploadPartSize: megabytesToBytes(values.multipartUploadPartSize),
    multipartTempDir: !isOss && values.multipartTempDir ? values.multipartTempDir : null,
    recycleBinEnabled: values.recycleBinEnabled,
    recycleBinPath: values.recycleBinEnabled ? values.recycleBinPath : null,
    sort: values.sort,
    description: values.description || undefined,
    status: values.status as StorageStatus
  }
}

function StorageFormSkeleton({ onClose }: { onClose: () => void }) {
  const { t } = useI18n()
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        <div className="flex flex-col gap-4">
          {Array.from({ length: 7 }).map((_, index) => (
            <div key={index} className="flex flex-col gap-1.5">
              <Skeleton className="h-4 w-16" />
              <Skeleton className="h-9 w-full" />
            </div>
          ))}
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-5 w-10 rounded-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-20 w-full" />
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

interface StorageFormDrawerProps {
  /**
   * The storage being edited, or `null` to create one.
   *
   * Unlike the delete dialog, `null` cannot mean "nothing picked yet": a create has to be able to
   * open the drawer, so `open` carries that state instead.
   */
  readonly storageId: string | number | null
  /** The type a create starts from, chosen by the toolbar. An edit reads it from the detail. */
  readonly storageType: StorageType
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Create and edit form for one storage, built like the user screen's form drawer.
 *
 * The field set and its order follow the Vue client's `AddModal.vue`, including its collapsed
 * 高级配置 section for the multipart settings, which the backend stores in bytes and the form
 * edits in MB.
 */
export function StorageFormDrawer({ storageId, storageType, open, onClose }: StorageFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isEdit = storageId !== null
  const formRef = React.useRef<HTMLFormElement>(null)
  const [advancedOpen, setAdvancedOpen] = React.useState(false)

  const detail = useQuery({
    queryKey: storageKeys.detail(storageId),
    queryFn: ({ signal }) => getStorage(storageId!, signal),
    enabled: open && isEdit
  })

  const form = useForm({
    defaultValues: createDefaults(storageType),
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const payload = toStorageReq(value)
      const secretKey = value.secretKey.trim()

      if (value.type === 2 && secretKey) {
        try {
          payload.secretKey = encryptByRsa(secretKey)
        } catch {
          // Encryption happens locally, so the HTTP layer is not there to report it.
          toast.add({ title: translateNow('storage.encryptionFailed'), type: 'error' })
          return
        }
      }

      try {
        if (storageId === null) {
          await createStorage(payload)
        } else {
          await updateStorage(storageId, payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: storageKeys.all })
      toast.add({ title: isEdit ? translateNow('crud.updated') : translateNow('crud.created'), type: 'success' })
    }
  })

  // `form.state` is a render-time snapshot, so the value that reveals the recycle-bin path and the
  // "saving" flag that disables every control come from subscriptions.
  const recycleBinEnabled = useSelector(form.store, state => state.values.recycleBinEnabled)
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  const activeType = (isEdit ? detail.data?.type : undefined) ?? storageType
  const isOss = activeType === 2
  const isDefaultStorage = Boolean(isEdit && detail.data?.isDefault)

  useFillFormOnce({
    open,
    isEdit,
    entityKey: storageId,
    createKey: storageType,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record ? toFormValues(record) : createDefaults(storageType),
    apply: values => form.reset(values, { keepDefaultValues: true }),
    onFilled: ({ isEdit: editing, record }) => {
      // A storage that already uses the multipart settings should show them without a click.
      setAdvancedOpen(
        Boolean(
          editing &&
          record &&
          (record.multipartUploadThreshold || record.multipartUploadPartSize || record.multipartTempDir)
        )
      )
    }
  })

  /**
   * Validates the whole object before submitting: `handleSubmit` returns as soon as the field
   * validators report an invalid form, so the type-specific rules above would otherwise stay hidden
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

  const typeLabel = storageTypeLabel(activeType, t)

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t(isEdit ? 'storage.editType' : 'storage.addType', { type: typeLabel })}
      icon={isOss ? <Cloud className="size-4" /> : <HardDrive className="size-4" />}
      width={36}
      closeDisabled={isSubmitting}
      canClose={() => !isSubmitting}
    >
      {!isEdit || detail.data ? (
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
            <FieldGroup className="gap-4">
              <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('crud.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={100}
                        placeholder={t('storage.exampleName')}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="code" validators={{ onDynamic: formSchema.shape.code }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('crud.code')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="code"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={30}
                        placeholder={t('storage.enterCode')}
                        disabled={isEdit || isSubmitting}
                        aria-invalid={invalid}
                      />
                      {invalid ? (
                        <LocalFieldError errors={field.state.meta.errors} />
                      ) : isEdit ? (
                        <FieldDescription>{t('crud.codeLocked')}</FieldDescription>
                      ) : null}
                    </Field>
                  )
                }}
              </form.Field>

              {isOss ? (
                <>
                  <form.Field name="accessKey" validators={{ onDynamic: formSchema.shape.accessKey }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            Access Key
                            <RequiredMark />
                          </FieldLabel>
                          <Input
                            name="accessKey"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('validation.accessKey')}
                            autoComplete="off"
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          <LocalFieldError errors={field.state.meta.errors} />
                        </Field>
                      )
                    }}
                  </form.Field>

                  <form.Field
                    name="secretKey"
                    validators={!isEdit && isOss ? { onDynamic: createSecretKeyRule } : undefined}
                  >
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            Secret Key
                            {!isEdit && <RequiredMark />}
                          </FieldLabel>
                          <PasswordInput
                            name="secretKey"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={isEdit ? t('storage.keepSecret') : t('validation.secretKey')}
                            autoComplete="new-password"
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          {invalid ? (
                            <LocalFieldError errors={field.state.meta.errors} />
                          ) : (
                            <FieldDescription>{t('storage.secretHint')}</FieldDescription>
                          )}
                        </Field>
                      )
                    }}
                  </form.Field>

                  <form.Field name="endpoint" validators={{ onDynamic: formSchema.shape.endpoint }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            Endpoint
                            <RequiredMark />
                          </FieldLabel>
                          <Input
                            name="endpoint"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('validation.endpoint')}
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          <LocalFieldError errors={field.state.meta.errors} />
                        </Field>
                      )
                    }}
                  </form.Field>

                  <form.Field name="bucketName" validators={{ onDynamic: formSchema.shape.bucketName }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            Bucket
                            <RequiredMark />
                          </FieldLabel>
                          <Input
                            name="bucketName"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('validation.bucket')}
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          <LocalFieldError errors={field.state.meta.errors} />
                        </Field>
                      )
                    }}
                  </form.Field>

                  <form.Field name="domain" validators={{ onDynamic: formSchema.shape.domain }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>{t('crud.domain')}</FieldLabel>
                          <Input
                            name="domain"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('storage.enterDomain')}
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          {invalid ? (
                            <LocalFieldError errors={field.state.meta.errors} />
                          ) : (
                            <FieldDescription>{t('storage.domainHint')}</FieldDescription>
                          )}
                        </Field>
                      )
                    }}
                  </form.Field>
                </>
              ) : (
                <>
                  <form.Field name="bucketName" validators={{ onDynamic: formSchema.shape.bucketName }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            {t('storage.path')}
                            <RequiredMark />
                          </FieldLabel>
                          <Input
                            name="bucketName"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('validation.storagePath')}
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          <LocalFieldError errors={field.state.meta.errors} />
                        </Field>
                      )
                    }}
                  </form.Field>

                  <form.Field name="domain" validators={{ onDynamic: formSchema.shape.domain }}>
                    {field => {
                      const invalid = field.state.meta.errors.length > 0

                      return (
                        <Field className="gap-1.5" data-invalid={invalid}>
                          <FieldLabel>
                            {t('storage.accessPath')}
                            <RequiredMark />
                          </FieldLabel>
                          <Input
                            name="domain"
                            value={field.state.value}
                            onChange={event => field.handleChange(event.target.value)}
                            onBlur={field.handleBlur}
                            maxLength={255}
                            placeholder={t('validation.storageAccessPath')}
                            disabled={isSubmitting}
                            aria-invalid={invalid}
                          />
                          <LocalFieldError errors={field.state.meta.errors} />
                        </Field>
                      )
                    }}
                  </form.Field>
                </>
              )}

              <form.Field name="recycleBinEnabled">
                {field => (
                  <Field
                    orientation="horizontal"
                    className="items-center justify-between py-1"
                    data-invalid={field.state.meta.errors.length > 0}
                  >
                    <FieldContent>
                      <FieldLabel>{t('storage.enableRecycle')}</FieldLabel>
                      <FieldDescription>
                        {isEdit ? t('storage.recycleImmutable') : t('storage.recycleHint')}
                      </FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value}
                      onCheckedChange={field.handleChange}
                      disabled={isEdit || isSubmitting}
                      aria-invalid={field.state.meta.errors.length > 0}
                    />
                  </Field>
                )}
              </form.Field>

              {recycleBinEnabled ? (
                <form.Field name="recycleBinPath" validators={{ onDynamic: formSchema.shape.recycleBinPath }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel>
                          {t('storage.recyclePath')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          name="recycleBinPath"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={255}
                          placeholder={t('validation.recyclePath')}
                          disabled={isEdit || isSubmitting}
                          aria-invalid={invalid}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              ) : null}

              <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>{t('crud.sort')}</FieldLabel>
                      <Input
                        name="sort"
                        type="number"
                        min={1}
                        step="1"
                        value={field.state.value ?? 1}
                        onChange={event =>
                          field.handleChange(Number.isNaN(event.target.valueAsNumber) ? 1 : event.target.valueAsNumber)
                        }
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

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
                        rows={3}
                        maxLength={200}
                        placeholder={t('crud.optional')}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="status">
                {field => (
                  <Field
                    orientation="horizontal"
                    className="items-center justify-between py-1"
                    data-invalid={field.state.meta.errors.length > 0}
                  >
                    <FieldContent>
                      <FieldLabel>{t('crud.status')}</FieldLabel>
                      <FieldDescription>
                        {isDefaultStorage
                          ? t('storage.defaultCannotDisable')
                          : field.state.value === 1
                            ? t('storage.enabledHint')
                            : t('storage.disabledHint')}
                      </FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value === 1}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                      disabled={isDefaultStorage || isSubmitting}
                      aria-invalid={field.state.meta.errors.length > 0}
                    />
                  </Field>
                )}
              </form.Field>

              <Collapsible open={advancedOpen} onOpenChange={setAdvancedOpen}>
                <CollapsibleTrigger render={<Button variant="ghost" className="group justify-start gap-1" />}>
                  <ChevronRight className="transition-transform group-data-panel-open:rotate-90" />
                  {t('crud.advanced')}
                </CollapsibleTrigger>

                <CollapsibleContent>
                  <FieldGroup className="gap-4 pt-2">
                    <form.Field
                      name="multipartUploadThreshold"
                      validators={{ onDynamic: formSchema.shape.multipartUploadThreshold }}
                    >
                      {field => {
                        const invalid = field.state.meta.errors.length > 0

                        return (
                          <Field className="gap-1.5" data-invalid={invalid}>
                            <FieldLabel>{t('storage.threshold')}</FieldLabel>
                            <div className="relative">
                              <Input
                                name="multipartUploadThreshold"
                                type="number"
                                min={0.01}
                                step="0.01"
                                value={field.state.value ?? ''}
                                onChange={event =>
                                  field.handleChange(event.target.value === '' ? undefined : event.target.valueAsNumber)
                                }
                                onBlur={field.handleBlur}
                                placeholder={t('storage.useDefault')}
                                className="pr-12"
                                disabled={isSubmitting}
                                aria-invalid={invalid}
                              />
                              <span className={MB_SUFFIX_CLASS}>MB</span>
                            </div>
                            {invalid ? (
                              <LocalFieldError errors={field.state.meta.errors} />
                            ) : (
                              <FieldDescription>{t('storage.thresholdHint')}</FieldDescription>
                            )}
                          </Field>
                        )
                      }}
                    </form.Field>

                    <form.Field
                      name="multipartUploadPartSize"
                      validators={{ onDynamic: formSchema.shape.multipartUploadPartSize }}
                    >
                      {field => {
                        const invalid = field.state.meta.errors.length > 0

                        return (
                          <Field className="gap-1.5" data-invalid={invalid}>
                            <FieldLabel>{t('storage.partSize')}</FieldLabel>
                            <div className="relative">
                              <Input
                                name="multipartUploadPartSize"
                                type="number"
                                min={0.01}
                                step="0.01"
                                value={field.state.value ?? ''}
                                onChange={event =>
                                  field.handleChange(event.target.value === '' ? undefined : event.target.valueAsNumber)
                                }
                                onBlur={field.handleBlur}
                                placeholder={t('storage.useDefault')}
                                className="pr-12"
                                disabled={isSubmitting}
                                aria-invalid={invalid}
                              />
                              <span className={MB_SUFFIX_CLASS}>MB</span>
                            </div>
                            {invalid ? (
                              <LocalFieldError
                                errors={field.state.meta.errors}
                                formatError={code =>
                                  code === 'storage.minPartSize'
                                    ? t('storage.minPartSize', {
                                        min: activeType === 2 ? OSS_MIN_PART_SIZE_MB : LOCAL_MIN_PART_SIZE_MB
                                      })
                                    : undefined
                                }
                              />
                            ) : (
                              <FieldDescription>
                                {t('storage.partSizeHint', {
                                  oss: OSS_MIN_PART_SIZE_MB,
                                  local: LOCAL_MIN_PART_SIZE_MB
                                })}
                              </FieldDescription>
                            )}
                          </Field>
                        )
                      }}
                    </form.Field>

                    {!isOss ? (
                      <form.Field name="multipartTempDir" validators={{ onDynamic: formSchema.shape.multipartTempDir }}>
                        {field => {
                          const invalid = field.state.meta.errors.length > 0

                          return (
                            <Field className="gap-1.5" data-invalid={invalid}>
                              <FieldLabel>{t('storage.tempPath')}</FieldLabel>
                              <Input
                                name="multipartTempDir"
                                value={field.state.value}
                                onChange={event => field.handleChange(event.target.value)}
                                onBlur={field.handleBlur}
                                maxLength={255}
                                placeholder={t('storage.useDefault')}
                                disabled={isSubmitting}
                                aria-invalid={invalid}
                              />
                              {invalid ? (
                                <LocalFieldError errors={field.state.meta.errors} />
                              ) : (
                                <FieldDescription>{t('storage.tempPathHint')}</FieldDescription>
                              )}
                            </Field>
                          )
                        }}
                      </form.Field>
                    ) : null}
                  </FieldGroup>
                </CollapsibleContent>
              </Collapsible>
            </FieldGroup>
          </div>

          <DrawerFooter>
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
          </DrawerFooter>
        </form>
      ) : detail.isError ? (
        <QueryState state="error" className="p-6" onRetry={() => void detail.refetch()} />
      ) : (
        <StorageFormSkeleton onClose={onClose} />
      )}
    </EntityDrawer>
  )
}
