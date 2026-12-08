import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { UserShield } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { createRole, roleKeys, type RoleReq, updateRole } from '@/lib/api/role'

import { useRoleDetail } from './use-role-detail'

const NAME_PATTERN = /^[\u4e00-\u9fa5a-zA-Z0-9_-]{2,30}$/
const CODE_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{1,29}$/

const formSchema = z.object({
  name: z.string().min(1, 'validation.roleNameRequired').regex(NAME_PATTERN, 'validation.roleNamePattern'),
  code: z.string().min(1, 'validation.roleCodeRequired').regex(CODE_PATTERN, 'validation.roleCodePattern'),
  sort: z.number().int().min(1, 'validation.sortMin'),
  description: z.string().max(200, 'validation.descriptionLength').optional().nullable()
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  name: '',
  code: '',
  sort: 1,
  description: ''
}

interface RoleFormDrawerProps {
  readonly roleId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
  /** Hands the new role id back so the workbench can select it right away. */
  readonly onCreated?: (roleId: string | number) => void
}

export function RoleFormDrawer({ roleId, open, onClose, onCreated }: RoleFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isCreate = roleId === null
  const formRef = React.useRef<HTMLFormElement>(null)

  const detail = useRoleDetail(roleId, { enabled: open })

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      // Scope and departments are owned by the data-permission panel; profile saves must not carry them.
      const payload: RoleReq = {
        name: value.name.trim(),
        code: value.code.trim(),
        sort: value.sort,
        description: value.description ? value.description.trim() : null
      }
      try {
        if (roleId === null) {
          const created = await createRole(payload)
          toast.add({ title: translateNow('role.created'), type: 'success' })
          onClose()
          void queryClient.invalidateQueries({ queryKey: roleKeys.all })
          onCreated?.(created.id)
          return
        }

        await updateRole(roleId, payload)
        toast.add({ title: translateNow('role.updated'), type: 'success' })
        onClose()
        void queryClient.invalidateQueries({ queryKey: roleKeys.all })
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  // `form.state` is a render-time snapshot, so the "saving" state that gates closing goes through a
  // subscription.
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: roleId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            name: record.name,
            code: record.code,
            sort: record.sort,
            description: record.description ?? ''
          }
        : { ...EMPTY_FORM },
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  /**
   * Validates the whole object before submitting: `handleSubmit` returns as soon as the field
   * validators report an invalid form.
   */
  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the drawer does it here.
    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  const renderTextField = (
    name: 'name' | 'code',
    label: string,
    input: { placeholder: string; disabled?: boolean }
  ) => (
    <form.Field name={name} validators={{ onDynamic: formSchema.shape[name] }}>
      {field => {
        const invalid = field.state.meta.errors.length > 0

        return (
          <Field data-invalid={invalid}>
            <FieldLabel>
              {label}
              <RequiredMark />
            </FieldLabel>
            <Input
              name={name}
              value={field.state.value}
              onChange={event => field.handleChange(event.target.value)}
              onBlur={field.handleBlur}
              maxLength={30}
              disabled={isSubmitting || input.disabled}
              placeholder={input.placeholder}
              aria-invalid={invalid}
            />
            <LocalFieldError errors={field.state.meta.errors} />
          </Field>
        )
      }}
    </form.Field>
  )

  const isLoading = !isCreate && (detail.isPending || detail.fetchStatus !== 'idle')
  const isDetailError = !isCreate && !isLoading && detail.isError

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('role.create') : t('role.edit')}
      icon={<UserShield className="size-4" />}
      width={32}
      closeDisabled={isSubmitting}
    >
      {isLoading ? (
        <div className="flex min-h-0 flex-1 flex-col gap-4 p-4">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-20 w-full" />
        </div>
      ) : isDetailError ? (
        <QueryState state="error" className="p-6" onRetry={() => void detail.refetch()} />
      ) : (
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
            <FieldGroup>
              {renderTextField('name', t('role.name'), { placeholder: t('role.enterName') })}

              {renderTextField('code', t('role.code'), {
                placeholder: t('role.enterCode'),
                disabled: !isCreate && Boolean(detail.data?.isSystem)
              })}

              <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>{t('crud.sort')}</FieldLabel>
                      <Input
                        name="sort"
                        type="number"
                        min={1}
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.valueAsNumber || 1)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        placeholder={t('crud.sortHint')}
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
                    <Field data-invalid={invalid}>
                      <FieldLabel>{t('crud.description')}</FieldLabel>
                      <Textarea
                        name="description"
                        value={field.state.value ?? ''}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        disabled={isSubmitting}
                        maxLength={200}
                        rows={3}
                        placeholder={t('role.enterDescription')}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>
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
      )}
    </EntityDrawer>
  )
}
