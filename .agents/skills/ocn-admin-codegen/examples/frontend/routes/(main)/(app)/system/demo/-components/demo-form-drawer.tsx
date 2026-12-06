import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'

import { Boxes } from 'lucide-react'

import { z } from 'zod'

import { EntityDrawer } from '@/components/entity-drawer'
import { LocalFieldError } from '@/components/local-field-error'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useDetailQuery } from '@/hooks/use-detail-query'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { createDemo, demoKeys, getDemo, updateDemo, type DemoDetailResp, type DemoReq } from '@/lib/api/demo'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'

function normalizeOnlineTime(value: string): string {
  // datetime-local stops at minute precision, while the API expects yyyy-MM-dd HH:mm:ss
  const withSeconds = value.length === 16 ? `${value}:00` : value
  return withSeconds.replace('T', ' ')
}

function toDatetimeLocal(value: string | null): string | null {
  return value ? value.replace(' ', 'T') : null
}

const formSchema = z
  .object({
    name: z.string().trim().min(1, 'validation.demoName').max(64, 'validation.demoNameLength'),
    quantity: z.string().regex(/^\d+$/, 'validation.demoQuantity'),
    onlineTime: z.string().nullable(),
    extConfig: z.string().nullable()
  })
  .superRefine((value, ctx) => {
    if (!value.extConfig) return

    try {
      const parsed: unknown = JSON.parse(value.extConfig)
      if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
        ctx.addIssue({ code: 'custom', path: ['extConfig'], message: 'validation.demoObject' })
      }
    } catch {
      ctx.addIssue({ code: 'custom', path: ['extConfig'], message: 'validation.demoJson' })
    }
  })

type DemoFormValues = z.infer<typeof formSchema>

const EMPTY_FORM: DemoFormValues = {
  name: '',
  quantity: '0',
  onlineTime: null,
  extConfig: null
}

function toFormValues(detail: DemoDetailResp): DemoFormValues {
  return {
    name: detail.name,
    quantity: String(detail.quantity),
    onlineTime: toDatetimeLocal(detail.onlineTime),
    extConfig: detail.extConfig ? JSON.stringify(detail.extConfig, null, 2) : null
  }
}

interface DemoFormDrawerProps {
  /** The demo being edited, or `null` to create one. */
  readonly demoId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Creates or edits a demo; every action is a drawer, matching the notice management screen. */
export function DemoFormDrawer({ demoId, open, onClose }: DemoFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()

  const isEdit = demoId !== null
  const detailQuery = useDetailQuery(demoKeys.detail(demoId), getDemo, demoId, { enabled: open })
  const detail = detailQuery.data

  const finish = (message: string) => {
    onClose()
    void queryClient.invalidateQueries({ queryKey: demoKeys.all })
    toast.add({ title: message, type: 'success' })
  }

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const body: DemoReq = {
        name: value.name.trim(),
        quantity: Number(value.quantity),
        onlineTime: value.onlineTime ? normalizeOnlineTime(value.onlineTime) : null,
        extConfig: value.extConfig ? (JSON.parse(value.extConfig) as Record<string, unknown>) : null
      }

      try {
        if (demoId === null) {
          await createDemo(body)
          finish(translateNow('crud.created'))
          return
        }

        await updateDemo(demoId, body)
        finish(translateNow('crud.updated'))
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  useFillFormOnce({
    open,
    isEdit: demoId !== null,
    entityKey: demoId,
    record: detail,
    version: detailQuery.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : EMPTY_FORM),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('demo.edit') : t('demo.create')}
      icon={<Boxes className="size-4" />}
      width={48}
      canClose={() => !form.state.isSubmitting}
    >
      {!isEdit || (detail && !detailQuery.isError && detailQuery.fetchStatus === 'idle') ? (
        <form
          noValidate
          className="flex min-h-0 flex-1 flex-col"
          onSubmit={event => {
            event.preventDefault()
            void form.handleSubmit()
          }}
        >
          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
            <FieldGroup className="grid gap-4 sm:grid-cols-2">
              <form.Field name="name">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="demo-name">
                        {t('crud.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="demo-name"
                        name="name"
                        aria-describedby={invalid ? `demo-${field.name}-error` : undefined}
                        value={field.state.value}
                        maxLength={64}
                        placeholder={t('validation.demoName')}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <LocalFieldError id={`demo-${field.name}-error`} errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="quantity">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="demo-quantity">
                        {t('demo.quantity')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="demo-quantity"
                        name="quantity"
                        aria-describedby={invalid ? `demo-${field.name}-error` : undefined}
                        type="number"
                        min={0}
                        value={field.state.value}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <LocalFieldError id={`demo-${field.name}-error`} errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="onlineTime">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="demo-onlineTime">{t('demo.onlineTime')}</FieldLabel>
                      <Input
                        id="demo-onlineTime"
                        name="onlineTime"
                        aria-describedby={invalid ? `demo-${field.name}-error` : undefined}
                        type="datetime-local"
                        value={field.state.value ?? ''}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value || null)}
                        onBlur={field.handleBlur}
                      />
                      <LocalFieldError id={`demo-${field.name}-error`} errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="extConfig">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel htmlFor="demo-extConfig">{t('demo.extConfig')}</FieldLabel>
                      <Textarea
                        id="demo-extConfig"
                        name="extConfig"
                        aria-describedby={invalid ? `demo-${field.name}-error` : undefined}
                        rows={6}
                        className="font-mono"
                        placeholder={'{"key": "value"}'}
                        value={field.state.value ?? ''}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value || null)}
                        onBlur={field.handleBlur}
                      />
                      <FieldDescription>{t('demo.extConfigHint')}</FieldDescription>
                      <LocalFieldError id={`demo-${field.name}-error`} errors={field.state.meta.errors} />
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
      ) : detailQuery.isError ? (
        <div className="flex min-h-0 flex-1 flex-col">
          <QueryState state="error" className="p-6" onRetry={() => void detailQuery.refetch()} />
          <DrawerFooter>
            <Button type="button" variant="outline" onClick={onClose}>
              {t('crud.cancel')}
            </Button>
          </DrawerFooter>
        </div>
      ) : (
        <DemoFormSkeleton onClose={onClose} />
      )}
    </EntityDrawer>
  )
}

function DemoFormSkeleton({ onClose }: { onClose: () => void }) {
  const { t } = useI18n()
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto p-4">
        <div className="grid gap-4 sm:grid-cols-2">
          {Array.from({ length: 4 }, (_, index) => (
            <div key={index} className={index === 3 ? 'flex flex-col gap-1.5 sm:col-span-2' : 'flex flex-col gap-1.5'}>
              <Skeleton className="h-3.5 w-16" />
              <Skeleton className="h-9 w-full" />
            </div>
          ))}
        </div>
      </div>
      <DrawerFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          {t('crud.cancel')}
        </Button>
      </DrawerFooter>
    </div>
  )
}
