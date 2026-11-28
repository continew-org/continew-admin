import { LocalFieldError } from '@/components/local-field-error'
import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'

import { ListChecks } from 'lucide-react'

import { z } from 'zod'

import { cn } from 'cn'

import { EnglishNameField } from '@/components/english-name-field'
import { dictNameFields, englishNameSchema, dictNamePatch, submittedText } from '@/lib/translated-name'
import { EntityDrawer } from '@/components/entity-drawer'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { createDictItem, dictKeys, updateDictItem, type DictItemReq, type DictItemResp } from '@/lib/api/dict'

import { DICT_COLOR_DOT_CLASSES, DICT_COLOR_OPTIONS } from './dict-display'

const formSchema = z.object({
  labelEn: englishNameSchema,
  label: z.string().trim().min(1, 'validation.dictLabelRequired').max(30, 'validation.dictLabelLength'),
  value: z.string().trim().min(1, 'validation.dictValueRequired').max(30, 'validation.dictValueLength'),
  color: z.string(),
  sort: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'validation.sortInteger'),
  description: z.string().trim().max(200, 'validation.descriptionLength'),
  status: z.union([z.literal(1), z.literal(2)])
})

type DictItemFormValues = z.infer<typeof formSchema>

const EMPTY_FORM: DictItemFormValues = {
  ...dictNameFields(),
  value: '',
  color: 'none',
  sort: '999',
  description: '',
  status: 1
}

interface DictItemFormDrawerProps {
  /** The dictionary item being edited, or `null` to create one. */
  readonly item: DictItemResp | null
  readonly dictId: string | number
  readonly open: boolean
  readonly onClose: () => void
}

/** Creates or edits an item of the selected dictionary. */
export function DictItemFormDrawer({ item, dictId, open, onClose }: DictItemFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isEdit = item !== null
  const colorOptions = DICT_COLOR_OPTIONS.map(option => ({ value: option.value, label: t(option.labelKey) }))
  const submitLabel = isEdit ? t('crud.save') : t('crud.create')

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validators: { onDynamic: formSchema },
    validationLogic: revalidateLogic(),
    onSubmit: async ({ value, formApi }) => {
      const body: DictItemReq = {
        ...dictNamePatch(value, formApi.getFieldMeta('labelEn')?.isDirty, item ?? undefined),
        color: value.color === 'none' ? undefined : value.color,
        sort: Number(value.sort),
        description:
          item?.description === null && value.description === ''
            ? undefined
            : submittedText(value.description, item?.description),
        status: value.status,
        dictId: item?.dictId ?? dictId
      }

      try {
        if (item) {
          await updateDictItem(item.id, body)
        } else {
          await createDictItem(body)
        }

        toast.add({ title: item ? translateNow('crud.updated') : translateNow('crud.created'), type: 'success' })
        void queryClient.invalidateQueries({ queryKey: dictKeys.items() })
        void queryClient.invalidateQueries({ queryKey: dictKeys.displays() })
        onClose()
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  const isSaving = useSelector(form.store, state => state.isSubmitting)
  useFillFormOnce({
    open,
    isEdit,
    entityKey: item?.id,
    createKey: dictId,
    record: item ?? undefined,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            ...dictNameFields(record),
            value: record.value,
            color: record.color ?? 'none',
            sort: String(record.sort),
            description: record.description ?? '',
            status: record.status
          }
        : EMPTY_FORM,
    apply: values => form.reset(values, { keepDefaultValues: true }),
    resetOnClose: false
  })

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('dict.editItem') : t('dict.createItem')}
      icon={<ListChecks className="size-4" />}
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
            <form.Field name="label">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5" data-invalid={invalid}>
                    <FieldLabel htmlFor="dict-default-label">
                      {t('dict.defaultLabel')}
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      id="dict-default-label"
                      name="label"
                      value={field.state.value}
                      maxLength={30}
                      autoComplete="off"
                      placeholder={t('validation.dictLabelRequired')}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>

            <form.Field name="labelEn">
              {field => (
                <EnglishNameField
                  name="labelEn"
                  value={field.state.value}
                  errors={field.state.meta.errors}
                  onChange={field.handleChange}
                  onBlur={field.handleBlur}
                  disabled={isSaving}
                />
              )}
            </form.Field>

            <form.Field name="value">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5" data-invalid={invalid}>
                    <FieldLabel>
                      {t('dict.value')}
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      name="value"
                      value={field.state.value}
                      maxLength={30}
                      autoComplete="off"
                      placeholder={t('validation.dictValueRequired')}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>

            <form.Field name="color">
              {field => (
                <Field className="gap-1.5">
                  <FieldLabel>{t('dict.colorLabel')}</FieldLabel>
                  <Select
                    items={colorOptions}
                    value={field.state.value}
                    onValueChange={value => field.handleChange(value ?? 'none')}
                  >
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder={t('dict.chooseColor')} />
                    </SelectTrigger>
                    <SelectContent alignItemWithTrigger={false}>
                      <SelectGroup>
                        {colorOptions.map(option => (
                          <SelectItem key={option.value} value={option.value}>
                            {option.value === 'none' ? (
                              option.label
                            ) : (
                              <span className="flex items-center gap-2">
                                <span className={cn('size-2 rounded-full', DICT_COLOR_DOT_CLASSES[option.value])} />
                                {option.label}
                              </span>
                            )}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                  <FieldDescription>{t('dict.colorHint')}</FieldDescription>
                </Field>
              )}
            </form.Field>

            <form.Field name="sort">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5" data-invalid={invalid}>
                    <FieldLabel>
                      {t('crud.sort')}
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      name="sort"
                      type="number"
                      min={1}
                      step={1}
                      value={field.state.value}
                      aria-invalid={invalid}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                    />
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

            <form.Field name="status">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5 sm:col-span-2" orientation="horizontal" data-invalid={invalid}>
                    <FieldContent>
                      <FieldLabel>{t('crud.status')}</FieldLabel>
                      <FieldDescription>
                        {field.state.value === 1 ? t('dict.enabledHint') : t('dict.disabledHint')}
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
