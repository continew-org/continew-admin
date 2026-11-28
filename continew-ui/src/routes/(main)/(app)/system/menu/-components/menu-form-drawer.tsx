import { LocalFieldError } from '@/components/local-field-error'
import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import { invalidateMenuRoutes } from '@/hooks/use-menu'
import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { FileText, Folder, MousePointerClick } from 'lucide-react'

import { EnglishNameField } from '@/components/english-name-field'
import { menuNameFields, englishNameSchema, menuNamePatch, optionalMenuText } from '@/lib/translated-name'
import { EntityDrawer } from '@/components/entity-drawer'
import { ParentTreeSelect } from '@/components/parent-tree-select'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { createMenu, getMenu, menuKeys, type MenuReq, type MenuResp, updateMenu } from '@/lib/api/menu'
import { cn } from 'cn'

import { toMenuNodeData } from './menu-tree'

const IconPicker = React.lazy(() => import('./icon-picker').then(mod => ({ default: mod.IconPicker })))

const formSchema = z
  .object({
    type: z.union([z.literal(1), z.literal(2), z.literal(3)]),
    titleEn: englishNameSchema,
    title: z.string().min(1, 'validation.menuTitleRequired').max(30, 'validation.menuTitleLength'),
    parentId: z.union([z.string(), z.number()]).nullable().optional(),
    icon: z.string().nullable().optional(),
    sort: z.number().int().min(1, 'validation.sortMin'),
    status: z.union([z.literal(1), z.literal(2)]),
    path: z.string().max(255, 'validation.menuPathLength').optional().nullable(),
    name: z.string().max(50, 'validation.componentNameLength').optional().nullable(),
    component: z.string().max(255, 'validation.componentPathLength').optional().nullable(),
    redirect: z.string().max(255, 'validation.redirectLength').optional().nullable(),
    permission: z.string().max(100, 'validation.permissionLength').optional().nullable(),
    isExternal: z.boolean(),
    isCache: z.boolean(),
    isHidden: z.boolean()
  })
  .superRefine((data, ctx) => {
    if (data.type === 2 && !data.path?.trim()) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['path'],
        message: 'validation.menuPathRequired'
      })
    }

    if (data.isExternal && data.path && !/^https?:\/\//i.test(data.path)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['path'],
        message: 'validation.externalUrl'
      })
    }
  })

type FormValues = z.infer<typeof formSchema>
type TextFieldName = 'path' | 'name' | 'component' | 'redirect' | 'permission'
type SwitchFieldName = 'isHidden' | 'isExternal' | 'isCache'

const DEFAULT_FORM_VALUES: FormValues = {
  type: 2,
  ...menuNameFields(),
  parentId: null,
  icon: null,
  sort: 1,
  status: 1,
  path: '',
  name: '',
  component: '',
  redirect: '',
  permission: '',
  isExternal: false,
  isCache: false,
  isHidden: false
}

/** Menu types keep their accent colour, while the radio dot carries the checked state on its own. */
const MENU_TYPE_OPTIONS = [
  {
    value: 1,
    labelKey: 'menu.type.directory',
    icon: Folder,
    selectedClass: cn(
      'has-data-checked:border-sky-500/50 has-data-checked:bg-sky-500/10 has-data-checked:shadow-2xs',
      'has-data-checked:text-sky-700 dark:has-data-checked:text-sky-300'
    )
  },
  {
    value: 2,
    labelKey: 'menu.type.menu',
    icon: FileText,
    selectedClass: cn(
      'has-data-checked:border-emerald-500/50 has-data-checked:bg-emerald-500/10 has-data-checked:shadow-2xs',
      'has-data-checked:text-emerald-700 dark:has-data-checked:text-emerald-300'
    )
  },
  {
    value: 3,
    labelKey: 'menu.type.button',
    icon: MousePointerClick,
    selectedClass: cn(
      'has-data-checked:border-purple-500/50 has-data-checked:bg-purple-500/10 has-data-checked:shadow-2xs',
      'has-data-checked:text-purple-700 dark:has-data-checked:text-purple-300'
    )
  }
] as const

interface MenuFormDrawerProps {
  readonly menuId: string | number | null
  readonly defaultParentId?: string | number | null
  readonly open: boolean
  readonly onClose: () => void
  readonly menuTree: MenuResp[]
}

export function MenuFormDrawer({ menuId, defaultParentId, open, onClose, menuTree }: MenuFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isEdit = Boolean(menuId)
  const formRef = React.useRef<HTMLFormElement>(null)

  const form = useForm({
    defaultValues: DEFAULT_FORM_VALUES,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value, formApi }) => {
      const payload: MenuReq = {
        type: value.type,
        ...menuNamePatch(value, formApi.getFieldMeta('titleEn')?.isDirty, menuDetail),
        parentId: value.parentId ? value.parentId : null,
        icon: value.type !== 3 ? value.icon || null : null,
        sort: value.sort,
        status: value.status,
        path: value.type !== 3 ? optionalMenuText(value.path, menuDetail?.path) : null,
        name: value.type === 2 ? optionalMenuText(value.name, menuDetail?.name) : null,
        component: value.type === 2 ? optionalMenuText(value.component, menuDetail?.component) : null,
        redirect: value.type !== 3 ? optionalMenuText(value.redirect, menuDetail?.redirect) : null,
        permission: value.type !== 1 ? optionalMenuText(value.permission, menuDetail?.permission) : null,
        isExternal: value.type !== 3 ? value.isExternal : false,
        isCache: value.type === 2 ? value.isCache : false,
        isHidden: value.type !== 3 ? value.isHidden : false
      }

      try {
        if (menuId === null) {
          await createMenu(payload)
        } else {
          await updateMenu(menuId, payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      toast.add({ title: isEdit ? translateNow('menu.updated') : translateNow('menu.created'), type: 'success' })
      void queryClient.invalidateQueries({ queryKey: menuKeys.all })
      void invalidateMenuRoutes()
      onClose()
    }
  })

  // `form.state` is a render-time snapshot, so the values that pick which fields render, and the
  // "saving" flag that disables them, come from subscriptions.
  const menuType = useSelector(form.store, state => state.values.type)
  const isExternal = useSelector(form.store, state => state.values.isExternal)
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  const {
    data: menuDetail,
    dataUpdatedAt: menuDetailUpdatedAt,
    isLoading: isLoadingDetail,
    isError: isDetailError,
    refetch: refetchDetail
  } = useQuery({
    queryKey: menuKeys.detail(menuId),
    queryFn: ({ signal }) => getMenu(menuId!, signal),
    enabled: open && isEdit
  })

  useFillFormOnce({
    open,
    isEdit,
    entityKey: menuId,
    record: menuDetail,
    version: menuDetailUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            type: record.type,
            ...menuNameFields(record),
            parentId: record.parentId ?? null,
            icon: record.icon ?? null,
            sort: record.sort,
            status: record.status,
            path: record.path ?? '',
            name: record.name ?? '',
            component: record.component ?? '',
            redirect: record.redirect ?? '',
            permission: record.permission ?? '',
            isExternal: Boolean(record.isExternal),
            isCache: Boolean(record.isCache),
            isHidden: Boolean(record.isHidden)
          }
        : { ...DEFAULT_FORM_VALUES, parentId: defaultParentId ?? null },
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  /**
   * Validates the whole object before submitting: `handleSubmit` returns as soon as the field
   * validators report an invalid form, so the route-path rule that only sits on the form would stay
   * hidden until the other errors were fixed.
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
    name: TextFieldName,
    label: React.ReactNode,
    options: { placeholder: string; description?: string }
  ) => (
    <form.Field name={name} validators={{ onDynamic: formSchema.shape[name] }}>
      {field => {
        const invalid = field.state.meta.errors.length > 0

        return (
          <Field data-invalid={invalid}>
            <FieldLabel htmlFor={`menu-${name}`}>{label}</FieldLabel>
            <Input
              id={`menu-${name}`}
              name={name}
              value={field.state.value ?? ''}
              onChange={event => field.handleChange(event.target.value)}
              onBlur={field.handleBlur}
              placeholder={options.placeholder}
              disabled={isSubmitting}
              aria-invalid={invalid}
            />
            {options.description && <FieldDescription>{options.description}</FieldDescription>}
            <LocalFieldError errors={field.state.meta.errors} />
          </Field>
        )
      }}
    </form.Field>
  )

  const renderSwitchField = (name: SwitchFieldName, label: string, description: (checked: boolean) => string) => (
    <form.Field name={name}>
      {field => (
        <Field orientation="horizontal" className="items-center justify-between">
          <FieldContent>
            <FieldLabel>{label}</FieldLabel>
            <FieldDescription>{description(field.state.value)}</FieldDescription>
          </FieldContent>
          <Switch
            aria-label={label}
            checked={field.state.value}
            onCheckedChange={field.handleChange}
            disabled={isSubmitting}
          />
        </Field>
      )}
    </form.Field>
  )

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('menu.edit') : t('menu.create')}
      width={32}
      closeDisabled={isSubmitting}
    >
      {isEdit && isLoadingDetail ? (
        <div className="flex min-h-0 flex-1 flex-col gap-4 p-4">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      ) : isEdit && isDetailError ? (
        <QueryState state="error" className="p-6" onRetry={() => void refetchDetail()} />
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
            <FieldGroup className="gap-4">
              <form.Field name="type">
                {field => {
                  const isTypeDisabled = isEdit || isSubmitting

                  return (
                    <Field>
                      <FieldLabel>{t('menu.typeLabel')}</FieldLabel>
                      <RadioGroup
                        value={String(field.state.value)}
                        onValueChange={value => field.handleChange(Number(value) as FormValues['type'])}
                        disabled={isTypeDisabled}
                        className="grid grid-cols-3 gap-2"
                      >
                        {MENU_TYPE_OPTIONS.map(option => (
                          <Label
                            key={option.value}
                            className={cn(
                              'flex w-full items-center justify-center gap-2 rounded-lg border p-2.5 text-xs font-medium transition-colors',
                              'border-border/60 bg-muted/30 text-muted-foreground',
                              'has-[:focus-visible]:border-ring has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50',
                              isTypeDisabled
                                ? 'cursor-not-allowed opacity-50'
                                : 'cursor-pointer hover:bg-muted/60 hover:text-foreground',
                              option.selectedClass
                            )}
                          >
                            <RadioGroupItem value={String(option.value)} className="absolute size-0 opacity-0" />
                            <option.icon className="size-4 shrink-0" />
                            <span>{t(option.labelKey)}</span>
                          </Label>
                        ))}
                      </RadioGroup>
                      {isEdit && (
                        <FieldDescription className="text-muted-foreground">{t('menu.typeLocked')}</FieldDescription>
                      )}
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="parentId">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>{t('menu.parent')}</FieldLabel>
                      <ParentTreeSelect
                        value={field.state.value}
                        onChange={field.handleChange}
                        data={menuTree}
                        currentId={menuId}
                        toNodeData={toMenuNodeData}
                        disabled={isSubmitting}
                        invalid={invalid}
                        placeholder={t('menu.chooseParent')}
                        searchPlaceholder={t('menu.searchParent')}
                        emptyText={t('menu.parentEmpty')}
                        allOptionLabel={t('crud.root')}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <form.Field name="title" validators={{ onDynamic: formSchema.shape.title }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel htmlFor="menu-title">
                          {t('menu.defaultTitle')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="menu-title"
                          name="title"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder={menuType === 3 ? t('menu.buttonExample') : t('menu.nameExample')}
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="titleEn">
                  {field => (
                    <EnglishNameField
                      name="titleEn"
                      value={field.state.value}
                      errors={field.state.meta.errors}
                      onChange={field.handleChange}
                      onBlur={field.handleBlur}
                      disabled={isSubmitting}
                    />
                  )}
                </form.Field>

                <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel htmlFor="menu-sort">
                          {t('crud.sort')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="menu-sort"
                          name="sort"
                          type="number"
                          min={1}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.valueAsNumber || 1)}
                          onBlur={field.handleBlur}
                          placeholder={t('crud.sortHint')}
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              {menuType !== 3 && (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  {renderTextField(
                    'path',
                    <>
                      {t('menu.path')}
                      {menuType === 2 && <RequiredMark />}
                    </>,
                    {
                      placeholder: isExternal ? 'https://example.com' : '/system/user',
                      description: isExternal ? t('menu.externalUrlHint') : t('menu.routeHint')
                    }
                  )}

                  <form.Field name="icon">
                    {field => (
                      <Field>
                        <FieldLabel>{t('menu.icon')}</FieldLabel>
                        <React.Suspense fallback={<Skeleton className="h-9 w-full" />}>
                          <IconPicker value={field.state.value} onChange={field.handleChange} disabled={isSubmitting} />
                        </React.Suspense>
                      </Field>
                    )}
                  </form.Field>
                </div>
              )}

              {menuType === 3 &&
                renderTextField('permission', t('menu.permission'), {
                  placeholder: t('menu.enterPermission'),
                  description: t('menu.permissionHint')
                })}

              {menuType === 2 && (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  {renderTextField('name', t('menu.componentName'), { placeholder: t('menu.enterComponentName') })}
                  {renderTextField('component', t('menu.componentPath'), { placeholder: t('menu.enterComponentPath') })}
                  {renderTextField('permission', t('menu.permission'), { placeholder: t('menu.enterPermission') })}
                  {renderTextField('redirect', t('menu.redirect'), { placeholder: t('menu.enterRedirect') })}
                </div>
              )}

              {menuType === 1 &&
                renderTextField('redirect', t('menu.redirect'), { placeholder: t('menu.enterRedirect') })}

              <form.Field name="status">
                {field => (
                  <Field orientation="horizontal" className="items-center justify-between">
                    <FieldContent>
                      <FieldLabel>{t('menu.status')}</FieldLabel>
                      <FieldDescription>
                        {field.state.value === 1 ? t('menu.enabledHint') : t('menu.disabledHint')}
                      </FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value === 1}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                      disabled={isSubmitting}
                    />
                  </Field>
                )}
              </form.Field>

              {menuType !== 3 &&
                renderSwitchField('isHidden', t('menu.hide'), hidden =>
                  hidden ? t('menu.hiddenHint') : t('menu.shownHint')
                )}

              {menuType !== 3 &&
                renderSwitchField('isExternal', t('menu.externalSetting'), external =>
                  external ? t('menu.externalHint') : t('menu.internalHint')
                )}

              {menuType === 2 &&
                renderSwitchField('isCache', t('menu.cacheSetting'), cache =>
                  cache ? t('menu.cacheHint') : t('menu.noCacheHint')
                )}
            </FieldGroup>
          </div>

          <DrawerFooter>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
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
