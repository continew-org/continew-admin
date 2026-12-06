import * as React from 'react'

import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Clock, LayoutGrid } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { ExpiryPicker } from '@/components/expiry-picker'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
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
import { appKeys, createApp, type AppDetailResp, type AppReq, type AppStatus, updateApp } from '@/lib/api/app'

import { useAppDetail } from './use-app-detail'

const formSchema = z.object({
  name: z.string().trim().min(1, 'validation.appName').max(100, 'validation.appNameLength'),
  status: z.number().int().min(1).max(2),
  expireTime: z.string().refine(val => {
    if (!val) return true
    const date = new Date(val.replace(/-/g, '/'))
    return !Number.isNaN(date.getTime()) && date.getTime() > Date.now()
  }, 'validation.appExpiry'),
  description: z.string().max(200, 'validation.descriptionLength')
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  name: '',
  status: 1,
  expireTime: '',
  description: ''
}

function toFormValues(app: AppDetailResp): FormValues {
  return {
    name: app.name ?? '',
    status: app.status ?? 1,
    expireTime: app.expireTime ?? '',
    description: app.description ?? ''
  }
}

function AppFormSkeleton() {
  return (
    <div className="flex min-h-0 flex-1 flex-col p-4">
      <div className="flex flex-col gap-4">
        <div className="flex flex-col gap-1.5">
          <Skeleton className="h-4 w-16" />
          <Skeleton className="h-9 w-full" />
        </div>
        <div className="flex flex-col gap-1.5">
          <Skeleton className="h-4 w-16" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-3.5 w-48" />
        </div>
        <div className="flex flex-col gap-1.5">
          <Skeleton className="h-4 w-16" />
          <Skeleton className="h-20 w-full" />
        </div>
        <div className="flex items-center justify-between py-1">
          <div className="flex flex-col gap-1">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-3.5 w-48" />
          </div>
          <Skeleton className="h-5 w-9 rounded-full" />
        </div>
      </div>
    </div>
  )
}

interface AppFormDrawerProps {
  /** The app being edited, or `null` when creating a new app. */
  readonly appId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

export function AppFormDrawer({ appId, open, onClose }: AppFormDrawerProps) {
  const { t } = useI18n()
  const isCreate = appId === null
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const detail = useAppDetail(appId, { enabled: open })

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const payload: AppReq = {
        name: value.name,
        status: value.status as AppStatus,
        expireTime: value.expireTime || null,
        description: value.description || undefined
      }

      try {
        if (isCreate) {
          await createApp(payload)
        } else {
          await updateApp(appId, payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: appKeys.all })
      toast.add({ title: isCreate ? translateNow('app.added') : translateNow('app.updated'), type: 'success' })
    }
  })

  /** Run the object validator first; handleSubmit stops at field errors and would hide form-level ones. */
  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: appId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : { ...EMPTY_FORM }),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('app.add') : t('app.edit')}
      icon={<LayoutGrid className="size-4" />}
      width={30}
      canClose={() => !form.state.isSubmitting}
    >
      {isCreate || (!detail.isError && detail.data && detail.fetchStatus === 'idle') ? (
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
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="app-name">
                        {t('app.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="app-name"
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={100}
                        placeholder={t('app.nameExample')}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="expireTime" validators={{ onDynamic: formSchema.shape.expireTime }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="app-expire-time">{t('app.expires')}</FieldLabel>
                      <ExpiryPicker
                        id="app-expire-time"
                        value={field.state.value}
                        onChange={field.handleChange}
                        neverLabel={t('app.noExpiry')}
                        placeholder={t('app.chooseExpiry')}
                        invalid={invalid}
                      />
                      <FieldDescription>
                        <span className="flex items-center gap-1">
                          <Clock className="size-3" />
                          {t('app.expiryHint')}
                        </span>
                      </FieldDescription>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="description" validators={{ onDynamic: formSchema.shape.description }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="app-description">{t('app.description')}</FieldLabel>
                      <Textarea
                        id="app-description"
                        name="description"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={200}
                        rows={3}
                        placeholder={t('app.enterDescription')}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="status" validators={{ onDynamic: formSchema.shape.status }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field orientation="horizontal" data-invalid={invalid}>
                      <FieldContent>
                        <FieldLabel>{t('crud.status')}</FieldLabel>
                        <FieldDescription>
                          {field.state.value === 1 ? t('app.enabledHint') : t('app.disabledHint')}
                        </FieldDescription>
                      </FieldContent>
                      <Switch
                        checked={field.state.value === 1}
                        onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                        aria-invalid={invalid}
                      />
                    </Field>
                  )
                }}
              </form.Field>
            </FieldGroup>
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
      ) : detail.isError ? (
        <QueryState state="error" className="p-6" onRetry={() => void detail.refetch()} />
      ) : (
        <AppFormSkeleton />
      )}
    </EntityDrawer>
  )
}
