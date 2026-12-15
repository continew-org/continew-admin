import { LocalFieldError } from '@/components/local-field-error'
import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Pen, User2 } from 'lucide-react'

import { DetailGate } from '@/components/detail-gate'
import { DeptTreeSelect } from '@/components/dept-tree-select'
import { EntityDrawer } from '@/components/entity-drawer'
import { PasswordInput } from '@/components/password-input'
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
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  createUser,
  getUserDeptTargetTree,
  updateUser,
  userKeys,
  type UserDetailResp,
  type UserGender,
  type UserReq,
  type UserStatus
} from '@/lib/api/user'
import { encryptByRsa } from '@/lib/crypto'
import { withOriginalDept } from '@/lib/dept-tree'
import { PASSWORD_PATTERN } from '@/lib/password'

import { genderLabel } from './user-display'
import { useUserDetail } from './use-user-detail'
import { UserRoleSelect } from './user-role-select'

/** Mirrors the backend username rule: 4-64 chars, letter first, letters/digits/underscore. */
const USERNAME_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{3,64}$/

/** Mirrors the backend name rule: 2-30 CJK/letters/digits/`_`/`-`. */
const NAME_PATTERN = /^[\u4e00-\u9fa5a-zA-Z0-9_-]{2,30}$/

/** Mirrors Hutool's `RegexPool.MOBILE`, which the backend's `@Mobile` also uses. */
const PHONE_PATTERN = /^(?:0|86|\+86)?1[3-9]\d{9}$/

/** The backend's `@Email` accepts single-label domains, so only reject malformed input. */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/

const baseSchema = z.object({
  nickname: z.string().regex(NAME_PATTERN, 'validation.nicknamePattern'),
  username: z.string().regex(USERNAME_PATTERN, 'validation.usernamePattern'),
  // Filled only when creating; `createSchema` adds the non-empty rule.
  password: z.string(),
  phone: z.string().refine(value => value === '' || PHONE_PATTERN.test(value), 'validation.phone'),
  email: z
    .string()
    .max(255, 'validation.emailLength')
    .refine(value => value === '' || EMAIL_PATTERN.test(value), 'validation.email'),
  gender: z.number().int().min(0).max(2),
  deptId: z.string().min(1, 'validation.userDept'),
  roleIds: z.array(z.string()).min(1, 'validation.selectRole'),
  description: z.string().max(200, 'validation.descriptionLength'),
  status: z.number().int().min(1).max(2)
})

/** Creating a user requires a password; editing never sends one, so the field stays optional. */
const createSchema = baseSchema.extend({
  password: z.string().min(1, 'validation.passwordRequired').regex(PASSWORD_PATTERN, 'validation.userPasswordPolicy')
})

type FormValues = z.infer<typeof baseSchema>

type TextFieldName = 'nickname' | 'username' | 'phone' | 'email'

/** Whether the schema rejects an empty value, which is what the marker tells the user. */
const isRequired = (field: keyof FormValues) => !baseSchema.shape[field].safeParse('').success

const EMPTY_FORM: FormValues = {
  nickname: '',
  username: '',
  password: '',
  phone: '',
  email: '',
  gender: 1,
  deptId: '',
  roleIds: [],
  description: '',
  status: 1
}

/** `deptId` and `roleIds` become strings so they can drive the pickers. */
function toFormValues(user: UserDetailResp): FormValues {
  return {
    nickname: user.nickname,
    username: user.username,
    // The backend never returns a stored password, so it stays empty and never reaches the body.
    password: '',
    phone: user.phone ?? '',
    email: user.email ?? '',
    gender: user.gender,
    deptId: user.deptId === null ? '' : String(user.deptId),
    roleIds: user.roleIds.map(String),
    description: user.description ?? '',
    status: user.status
  }
}

function UserFormSkeleton({ onClose }: { onClose: () => void }) {
  const { t } = useI18n()
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        <div className="flex flex-col gap-4">
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-12" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-16" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-12" />
            <Skeleton className="h-9 w-full" />
          </div>
          <div className="flex flex-col gap-1.5">
            <Skeleton className="h-4 w-10" />
            <Skeleton className="h-9 w-full" />
          </div>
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

interface UserFormDrawerProps {
  /**
   * The user being edited, or `null` to create one.
   *
   * Unlike the detail drawer, `null` cannot mean "nothing picked yet": a create has to be able to
   * open the drawer, so `open` carries that state instead.
   */
  readonly userId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Create/edit form for one user; only create mode renders the password field.
 */
export function UserFormDrawer({ userId, open, onClose }: UserFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const isCreate = userId === null

  // A new schema object on every render would re-register the validators, so it is tied to the mode.
  const genderItems = ([0, 1, 2] as const).map(value => ({ value: String(value), label: genderLabel(value, t) }))
  const validationSchema = React.useMemo(() => (isCreate ? createSchema : baseSchema), [isCreate])

  // Shares its key with the detail drawer, so opening either one warms the other. Fetching on open
  // matters more here than there: the form submits every field, so a stale base would overwrite
  // whatever another admin saved in the meantime.
  const detail = useUserDetail(userId, { enabled: open })

  const depts = useQuery({
    queryKey: userKeys.deptTrees(),
    queryFn: ({ signal }) => getUserDeptTargetTree(signal),
    enabled: open
  })

  // 原所属部门可能不在可分配域内，补一个禁用节点让编辑态显示原归属而不是空值
  const deptTreeData = React.useMemo(() => {
    const originalName = detail.data?.deptName?.trim()

    return withOriginalDept(
      depts.data ?? [],
      detail.data?.deptId,
      originalName ? t('user.deptOutsideScopeNamed', { name: originalName }) : t('user.deptOutsideScope')
    )
  }, [depts.data, detail.data?.deptId, detail.data?.deptName, t])

  const toUserReq = (values: FormValues): UserReq => ({
    nickname: values.nickname.trim(),
    username: values.username.trim(),
    gender: values.gender as UserGender,
    deptId: values.deptId,
    roleIds: values.roleIds,
    status: values.status as UserStatus,
    // Trim empty strings to undefined so they are omitted from JSON, preventing unique
    // index constraint violations on MySQL (which allows multiple NULLs but only one '').
    email: values.email.trim() || undefined,
    phone: values.phone.trim() || undefined,
    description: values.description.trim() || undefined
  })

  const finish = (message: string) => {
    onClose()
    // One prefix covers both the list and the cached detail.
    void queryClient.invalidateQueries({ queryKey: userKeys.all })
    toast.add({ title: message, type: 'success' })
  }

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: validationSchema },
    onSubmit: async ({ value }) => {
      if (userId === null) {
        let password: string
        try {
          password = encryptByRsa(value.password)
        } catch {
          // Encryption happens locally, so the HTTP layer is not there to report it.
          toast.add({ title: translateNow('profile.encryptionFailed'), type: 'error' })
          return
        }

        try {
          await createUser({ ...toUserReq(value), password })

          finish(t('crud.created'))
        } catch {
          // The HTTP layer already reported the failure.
        }

        return
      }

      try {
        await updateUser(userId, toUserReq(value))

        finish(t('crud.updated'))
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  /** Run the object validator first; handleSubmit stops at field errors and would hide form-level ones. */
  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the drawer does it here.
    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  const renderTextField = (
    name: TextFieldName,
    label: string,
    input: { maxLength: number; placeholder: string; autoComplete?: string }
  ) => (
    <form.Field name={name}>
      {field => {
        const invalid = field.state.meta.errors.length > 0

        return (
          <Field data-invalid={invalid}>
            <FieldLabel>
              {label}
              {isRequired(name) && <RequiredMark />}
            </FieldLabel>
            <Input
              name={name}
              value={field.state.value}
              onChange={event => field.handleChange(event.target.value)}
              onBlur={field.handleBlur}
              autoComplete={input.autoComplete}
              maxLength={input.maxLength}
              placeholder={input.placeholder}
              aria-invalid={invalid}
            />
            <LocalFieldError errors={field.state.meta.errors} />
          </Field>
        )
      }}
    </form.Field>
  )

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: userId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : { ...EMPTY_FORM }),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  const renderForm = () => (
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
          {renderTextField('nickname', t('profile.nickname'), { maxLength: 30, placeholder: t('user.enterNickname') })}

          {renderTextField('username', t('login.username'), {
            maxLength: 64,
            placeholder: t('validation.username'),
            autoComplete: 'off'
          })}

          {isCreate ? (
            <form.Field name="password">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field data-invalid={invalid}>
                    <FieldLabel htmlFor="user-create-password">
                      {t('login.password')}
                      <RequiredMark />
                    </FieldLabel>
                    <PasswordInput
                      name="password"
                      id="user-create-password"
                      value={field.state.value}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                      maxLength={32}
                      placeholder={t('validation.password')}
                      autoComplete="new-password"
                      aria-invalid={invalid}
                    />
                    {invalid ? (
                      <LocalFieldError errors={field.state.meta.errors} />
                    ) : (
                      <FieldDescription>{t('validation.userPasswordPolicy')}</FieldDescription>
                    )}
                  </Field>
                )
              }}
            </form.Field>
          ) : null}

          {renderTextField('phone', t('profile.phone'), {
            maxLength: 14,
            placeholder: t('user.enterPhone'),
            autoComplete: 'off'
          })}

          {renderTextField('email', t('user.email'), {
            maxLength: 255,
            placeholder: t('user.enterEmail'),
            autoComplete: 'off'
          })}

          <form.Field name="gender">
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field data-invalid={invalid}>
                  <FieldLabel>{t('profile.gender')}</FieldLabel>
                  <Select
                    items={genderItems}
                    value={String(field.state.value)}
                    onValueChange={value => field.handleChange(value ? Number(value) : field.state.value)}
                  >
                    <SelectTrigger className="w-full" aria-invalid={invalid}>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent align="start" alignItemWithTrigger={false}>
                      <SelectGroup>
                        {genderItems.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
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

          <form.Field name="deptId">
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field data-invalid={invalid}>
                  <FieldLabel>
                    {t('user.department')}
                    {isRequired('deptId') && <RequiredMark />}
                  </FieldLabel>
                  <DeptTreeSelect
                    data={deptTreeData}
                    loading={depts.isPending}
                    disabled={depts.isPending || depts.isError}
                    value={field.state.value}
                    onChange={field.handleChange}
                    invalid={invalid}
                    enabled={open}
                  />
                  {depts.isError && (
                    <QueryState
                      state="error"
                      title={t('crud.deptError')}
                      onRetry={() => void depts.refetch()}
                      className="p-2"
                    />
                  )}
                  <LocalFieldError errors={field.state.meta.errors} />
                </Field>
              )
            }}
          </form.Field>

          <form.Field name="roleIds">
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field data-invalid={invalid}>
                  <FieldLabel>
                    {t('user.roles')}
                    {isRequired('roleIds') && <RequiredMark />}
                  </FieldLabel>
                  <UserRoleSelect
                    value={field.state.value}
                    onChange={field.handleChange}
                    invalid={invalid}
                    enabled={open}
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
                <Field data-invalid={invalid}>
                  <FieldLabel>{t('crud.description')}</FieldLabel>
                  <Textarea
                    name="description"
                    value={field.state.value}
                    onChange={event => field.handleChange(event.target.value)}
                    onBlur={field.handleBlur}
                    rows={3}
                    maxLength={200}
                    placeholder={t('user.enterDescription')}
                    aria-invalid={invalid}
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
                <Field orientation="horizontal" data-invalid={invalid}>
                  <FieldContent>
                    <FieldLabel>{t('crud.status')}</FieldLabel>
                    <FieldDescription>
                      {field.state.value === 1 ? t('user.enabledHint') : t('user.disabledHint')}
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
  )

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('user.create') : t('user.edit')}
      icon={isCreate ? <User2 className="size-4" /> : <Pen className="size-4" />}
      canClose={() => !form.state.isSubmitting}
    >
      {/* A create has nothing to load, so its form is ready the moment the drawer opens. An edit
            waits for the record to settle, so the form never renders on a stale base. */}
      {isCreate ? (
        renderForm()
      ) : (
        <DetailGate
          query={detail}
          errorTitle={t('user.loadError')}
          errorClassName="p-6"
          skeleton={<UserFormSkeleton onClose={onClose} />}
        >
          {renderForm}
        </DetailGate>
      )}
    </EntityDrawer>
  )
}
