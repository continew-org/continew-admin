import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'

import { Bookmark } from 'lucide-react'

import { z } from 'zod'

import { EntityDrawer } from '@/components/entity-drawer'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import { createDict, dictKeys, updateDict, type DictResp } from '@/lib/api/dict'

const NAME_PATTERN = /^[\u4e00-\u9fa5a-zA-Z0-9_-]{2,30}$/
const CODE_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{1,29}$/

const formSchema = z.object({
  name: z.string().trim().regex(NAME_PATTERN, 'validation.dictName'),
  code: z.string().trim().regex(CODE_PATTERN, 'validation.dictCode'),
  description: z.string().trim().max(200, 'validation.descriptionLength')
})

type DictFormValues = z.infer<typeof formSchema>

const EMPTY_FORM: DictFormValues = {
  name: '',
  code: '',
  description: ''
}

interface DictFormDrawerProps {
  /** The dictionary being edited, or `null` to create one. */
  readonly dict: DictResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Creates a dictionary or edits its name and description; the code cannot change after creation. */
export function DictFormDrawer({ dict, open, onClose }: DictFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isEdit = dict !== null
  const submitLabel = isEdit ? t('crud.save') : t('crud.create')

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validators: { onDynamic: formSchema },
    validationLogic: revalidateLogic(),
    onSubmit: async ({ value }) => {
      const body = {
        name: value.name.trim(),
        code: value.code.trim(),
        description: value.description.trim()
      }

      try {
        if (dict) {
          await updateDict(dict.id, body)
        } else {
          await createDict(body)
        }

        toast.add({ title: dict ? translateNow('crud.updated') : translateNow('crud.created'), type: 'success' })
        void queryClient.invalidateQueries({ queryKey: dictKeys.lists() })
        onClose()
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  useFillFormOnce({
    open,
    isEdit,
    entityKey: dict?.id,
    record: dict ?? undefined,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record ? { name: record.name, code: record.code, description: record.description ?? '' } : EMPTY_FORM,
    apply: values => form.reset(values, { keepDefaultValues: true }),
    resetOnClose: false
  })

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('dict.edit') : t('dict.create')}
      icon={<Bookmark className="size-4" />}
      width={32}
      canClose={() => !form.state.isSubmitting}
    >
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
                    <FieldLabel>
                      {t('crud.name')}
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      name="name"
                      value={field.state.value}
                      maxLength={30}
                      autoComplete="off"
                      placeholder={t('dict.enterName')}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>

            <form.Field name="code">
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
                      maxLength={30}
                      autoComplete="off"
                      disabled={isEdit}
                      placeholder={t('dict.enterCode')}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
                    {isEdit ? <FieldDescription>{t('crud.codeLocked')}</FieldDescription> : null}
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>

            <form.Field name="description">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                    <FieldLabel>{t('crud.description')}</FieldLabel>
                    <Textarea
                      name="description"
                      value={field.state.value}
                      rows={3}
                      maxLength={200}
                      placeholder={t('crud.enterDescription')}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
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
                      {isEdit ? t('crud.saving') : t('crud.creating')}
                    </>
                  ) : (
                    submitLabel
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
