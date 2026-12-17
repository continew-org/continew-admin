import { LocalFieldError } from '@/components/local-field-error'
import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { revalidateLogic, useForm } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'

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
  getUserFieldPermissions,
  updateUser,
  userKeys,
  type UserDetailResp
} from '@/lib/api/user'
import { encryptByRsa } from '@/lib/crypto'
import { withOriginalDept } from '@/lib/dept-tree'

import { genderLabel } from './user-display'
import {
  buildUserReq,
  createUserFormSchema,
  getBlockedCreateFields,
  getUserFieldAccess,
  isUserFieldRequired,
  toUserFieldPermissionMap,
  type UserFieldPermissions,
  type UserFormValues
} from './user-field-policy'
import { useUserDetail } from './use-user-detail'
import { UserRoleSelect } from './user-role-select'

type TextFieldName = 'nickname' | 'username' | 'phone' | 'email'

const EMPTY_PERMISSIONS: UserFieldPermissions = new Map()

const EMPTY_FORM: UserFormValues = {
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
function toFormValues(user: UserDetailResp): UserFormValues {
  return {
    nickname: user.nickname ?? '',
    username: user.username ?? '',
    // The backend never returns a stored password, so it stays empty and never reaches the body.
    password: '',
    phone: user.phone ?? '',
    email: user.email ?? '',
    gender: user.gender ?? 0,
    deptId: user.deptId === null || user.deptId === undefined ? '' : String(user.deptId),
    roleIds: (user.roleIds ?? []).map(String),
    description: user.description ?? '',
    status: user.status ?? 1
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

  const genderItems = ([0, 1, 2] as const).map(value => ({ value: String(value), label: genderLabel(value, t) }))

  const fieldPermissionsQuery = useQuery({
    queryKey: userKeys.fieldPermissions(),
    queryFn: ({ signal }) => getUserFieldPermissions(signal),
    enabled: open,
    staleTime: 0,
    refetchOnMount: 'always'
  })
  const fieldPermissions = React.useMemo<UserFieldPermissions | null>(() => {
    const data = fieldPermissionsQuery.data
    return data?.length ? toUserFieldPermissionMap(data) : null
  }, [fieldPermissionsQuery.data])
  const permissionsError =
    fieldPermissionsQuery.isError || (fieldPermissionsQuery.isSuccess && fieldPermissions === null)
  const blockedCreateFields = React.useMemo(
    () => (fieldPermissions && isCreate ? getBlockedCreateFields(fieldPermissions) : []),
    [fieldPermissions, isCreate]
  )

  // A new schema object on every render would re-register the validators, so it is tied to the mode and access map.
  const validationSchema = React.useMemo(
    () => createUserFormSchema(isCreate, fieldPermissions ?? EMPTY_PERMISSIONS),
    [isCreate, fieldPermissions]
  )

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
      if (!fieldPermissions) return
      if (userId === null) {
        if (getBlockedCreateFields(fieldPermissions).length > 0) return
        let password: string
        try {
          password = encryptByRsa(value.password)
        } catch {
          // Encryption happens locally, so the HTTP layer is not there to report it.
          toast.add({ title: translateNow('profile.encryptionFailed'), type: 'error' })
          return
        }

        try {
          await createUser({ ...buildUserReq(value, true, fieldPermissions), password })

          finish(t('crud.created'))
        } catch {
          // The HTTP layer already reported the failure.
        }

        return
      }

      try {
        await updateUser(userId, buildUserReq(value, false, fieldPermissions))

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

  const renderFieldLabel = (label: string, fieldKey: string, permissions: UserFieldPermissions) => {
    const access = getUserFieldAccess(fieldKey, permissions)
    return (
      <FieldLabel>
        {label}
        {isUserFieldRequired(fieldKey, isCreate, permissions) && <RequiredMark />}
        {access === 2 && (
          <span className="text-xs font-normal text-muted-foreground">({t('dataRule.fieldAccessReadOnly')})</span>
        )}
        {access === 3 && (
          <span className="text-xs font-normal text-muted-foreground">({t('dataRule.fieldAccessMask')})</span>
        )}
      </FieldLabel>
    )
  }

  const renderTextField = (
    name: TextFieldName,
    label: string,
    input: { maxLength: number; placeholder: string; autoComplete?: string },
    permissions: UserFieldPermissions
  ) => {
    const access = getUserFieldAccess(name, permissions)
    if (access === 4 || (isCreate && access !== 1)) return null
    const disabled = access === 2 || access === 3

    return (
      <form.Field name={name}>
        {field => {
          const invalid = field.state.meta.errors.length > 0

          return (
            <Field data-invalid={invalid}>
              {renderFieldLabel(label, name, permissions)}
              <Input
                name={name}
                value={field.state.value}
                onChange={event => field.handleChange(event.target.value)}
                onBlur={field.handleBlur}
                autoComplete={input.autoComplete}
                maxLength={input.maxLength}
                placeholder={input.placeholder}
                disabled={disabled}
                aria-invalid={invalid}
              />
              <LocalFieldError errors={field.state.meta.errors} />
            </Field>
          )
        }}
      </form.Field>
    )
  }

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: userId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    ready: fieldPermissions !== null,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : { ...EMPTY_FORM }),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  const shouldRenderField = (fieldKey: string, permissions: UserFieldPermissions) => {
    const access = getUserFieldAccess(fieldKey, permissions)
    return access !== 4 && (!isCreate || access === 1)
  }

  const isFieldDisabledByAccess = (fieldKey: string, permissions: UserFieldPermissions) => {
    const access = getUserFieldAccess(fieldKey, permissions)
    return access === 2 || access === 3
  }

  const renderPermissionsError = () => (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto p-4">
        <QueryState
          state="error"
          title={t('user.fieldPermissionError')}
          onRetry={() => void fieldPermissionsQuery.refetch()}
          className="p-6"
        />
      </div>
      <DrawerFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          {t('crud.cancel')}
        </Button>
        <Button disabled>{t('crud.save')}</Button>
      </DrawerFooter>
    </div>
  )

  const renderForm = (permissions: UserFieldPermissions) => (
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
          {isCreate && blockedCreateFields.length > 0 ? (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/5 px-3 py-2 text-sm text-destructive"
            >
              {t('user.fieldCreateBlocked', { fields: blockedCreateFields.map(field => field.fieldName).join(', ') })}
            </div>
          ) : null}

          {renderTextField(
            'nickname',
            t('profile.nickname'),
            { maxLength: 30, placeholder: t('user.enterNickname') },
            permissions
          )}

          {renderTextField(
            'username',
            t('login.username'),
            {
              maxLength: 64,
              placeholder: t('validation.username'),
              autoComplete: 'off'
            },
            permissions
          )}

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

          {renderTextField(
            'phone',
            t('profile.phone'),
            {
              maxLength: 14,
              placeholder: t('user.enterPhone'),
              autoComplete: 'off'
            },
            permissions
          )}

          {renderTextField(
            'email',
            t('user.email'),
            {
              maxLength: 255,
              placeholder: t('user.enterEmail'),
              autoComplete: 'off'
            },
            permissions
          )}

          {shouldRenderField('gender', permissions) ? (
            <form.Field name="gender">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field data-invalid={invalid}>
                    {renderFieldLabel(t('profile.gender'), 'gender', permissions)}
                    <Select
                      items={genderItems}
                      value={String(field.state.value)}
                      onValueChange={value => field.handleChange(value ? Number(value) : field.state.value)}
                    >
                      <SelectTrigger
                        className="w-full"
                        disabled={isFieldDisabledByAccess('gender', permissions)}
                        aria-invalid={invalid}
                      >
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
          ) : null}

          {shouldRenderField('deptId', permissions) ? (
            <form.Field name="deptId">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field data-invalid={invalid}>
                    {renderFieldLabel(t('user.department'), 'deptId', permissions)}
                    <DeptTreeSelect
                      data={deptTreeData}
                      loading={depts.isPending}
                      disabled={depts.isPending || depts.isError || isFieldDisabledByAccess('deptId', permissions)}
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
          ) : null}

          {shouldRenderField('roleIds', permissions) ? (
            <form.Field name="roleIds">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field data-invalid={invalid}>
                    {renderFieldLabel(t('user.roles'), 'roleIds', permissions)}
                    <UserRoleSelect
                      value={field.state.value}
                      onChange={field.handleChange}
                      disabled={isFieldDisabledByAccess('roleIds', permissions)}
                      invalid={invalid}
                      enabled={open}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>
          ) : null}

          {shouldRenderField('description', permissions) ? (
            <form.Field name="description">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field data-invalid={invalid}>
                    {renderFieldLabel(t('crud.description'), 'description', permissions)}
                    <Textarea
                      name="description"
                      value={field.state.value}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                      rows={3}
                      maxLength={200}
                      placeholder={t('user.enterDescription')}
                      disabled={isFieldDisabledByAccess('description', permissions)}
                      aria-invalid={invalid}
                    />
                    <LocalFieldError errors={field.state.meta.errors} />
                  </Field>
                )
              }}
            </form.Field>
          ) : null}

          {shouldRenderField('status', permissions) ? (
            <form.Field name="status">
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field orientation="horizontal" data-invalid={invalid}>
                    <FieldContent>
                      {renderFieldLabel(t('crud.status'), 'status', permissions)}
                      <FieldDescription>
                        {field.state.value === 1 ? t('user.enabledHint') : t('user.disabledHint')}
                      </FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value === 1}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                      disabled={isFieldDisabledByAccess('status', permissions)}
                      aria-invalid={invalid}
                    />
                  </Field>
                )
              }}
            </form.Field>
          ) : null}
        </FieldGroup>
      </div>

      <DrawerFooter>
        <form.Subscribe selector={state => state.isSubmitting}>
          {isSubmitting => (
            <>
              <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
                {t('crud.cancel')}
              </Button>
              <Button type="submit" disabled={isSubmitting || (isCreate && blockedCreateFields.length > 0)}>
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

  const renderContent = () => {
    if (fieldPermissionsQuery.isPending) return <UserFormSkeleton onClose={onClose} />
    if (permissionsError || !fieldPermissions) return renderPermissionsError()
    if (isCreate) return renderForm(fieldPermissions)
    return (
      <DetailGate
        query={detail}
        errorTitle={t('user.loadError')}
        errorClassName="p-6"
        skeleton={<UserFormSkeleton onClose={onClose} />}
      >
        {() => renderForm(fieldPermissions)}
      </DetailGate>
    )
  }

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('user.create') : t('user.edit')}
      icon={isCreate ? <User2 className="size-4" /> : <Pen className="size-4" />}
      canClose={() => !form.state.isSubmitting}
    >
      {renderContent()}
    </EntityDrawer>
  )
}
