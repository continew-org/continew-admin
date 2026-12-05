import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { cn } from 'cn'
import { FileText, Folder, MousePointerClick } from 'lucide-react'
import { z } from 'zod'

import { EnglishNameField } from '@/components/english-name-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { LocalFieldError } from '@/components/local-field-error'
import { ParentTreeSelect } from '@/components/parent-tree-select'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { StatusBadge } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { refreshMenus } from '@/hooks/use-menu'
import {
  createMenu,
  getMenu,
  MENU_TYPE,
  menuKeys,
  type MenuReq,
  type MenuResp,
  type MenuType,
  updateMenu
} from '@/lib/api/menu'
import { useI18n } from '@/lib/i18n'
import {
  englishNameSchema,
  menuDisplayTitle,
  menuNameFields,
  menuNamePatch,
  optionalMenuText
} from '@/lib/translated-name'

import { createParentNodeMapper, findMenuNodeById, isValidParent, nextSortValue, parentErrorMessage } from './menu-tree'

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
    if (data.type === MENU_TYPE.MENU && !data.path?.trim()) {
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
  readonly defaultType?: MenuType
  readonly lockType?: boolean
  readonly open: boolean
  readonly onClose: () => void
  readonly menuTree: MenuResp[]
}

export function MenuFormDrawer({
  menuId,
  defaultParentId,
  defaultType = MENU_TYPE.MENU,
  lockType = false,
  open,
  onClose,
  menuTree
}: MenuFormDrawerProps) {
  const { t, locale } = useI18n()
  const queryClient = useQueryClient()
  const isEdit = Boolean(menuId)
  const formRef = React.useRef<HTMLFormElement>(null)
  const idPrefix = React.useId()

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

  const form = useForm({
    defaultValues: DEFAULT_FORM_VALUES,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value, formApi }) => {
      const payload: MenuReq = {
        type: value.type,
        ...menuNamePatch(value, formApi.getFieldMeta('titleEn')?.isDirty, menuDetail),
        parentId: value.parentId ? value.parentId : null,
        icon: value.type !== MENU_TYPE.BUTTON ? value.icon || null : null,
        sort: value.sort,
        status: value.status,
        path: value.type !== MENU_TYPE.BUTTON ? optionalMenuText(value.path, menuDetail?.path) : null,
        name: value.type === MENU_TYPE.MENU ? optionalMenuText(value.name, menuDetail?.name) : null,
        component: value.type === MENU_TYPE.MENU ? optionalMenuText(value.component, menuDetail?.component) : null,
        redirect: value.type !== MENU_TYPE.BUTTON ? optionalMenuText(value.redirect, menuDetail?.redirect) : null,
        permission:
          value.type !== MENU_TYPE.DIRECTORY ? optionalMenuText(value.permission, menuDetail?.permission) : null,
        isExternal: value.type !== MENU_TYPE.BUTTON ? value.isExternal : false,
        isCache: value.type === MENU_TYPE.MENU ? value.isCache : false,
        isHidden: value.type !== MENU_TYPE.BUTTON ? value.isHidden : false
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

      toast.add({ title: isEdit ? t('menu.updated') : t('menu.created'), type: 'success' })
      void refreshMenus(queryClient)
      onClose()
    }
  })

  const menuType = useSelector(form.store, state => state.values.type)
  const isExternal = useSelector(form.store, state => state.values.isExternal)
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)
  const parentNodeMapper = React.useMemo(() => createParentNodeMapper(menuType, locale), [menuType, locale])

  useFillFormOnce({
    open,
    isEdit,
    entityKey: `${menuId ?? 'new'}-${defaultParentId ?? 'root'}-${defaultType}-${lockType}`,
    record: menuDetail,
    version: menuDetailUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => {
      if (editing && record) {
        return {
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
      }

      const parentNode = defaultParentId != null ? findMenuNodeById(menuTree, defaultParentId) : null
      const siblings = defaultParentId != null ? (parentNode?.children ?? []) : menuTree

      return {
        ...DEFAULT_FORM_VALUES,
        type: defaultType,
        parentId: defaultParentId ?? null,
        sort: nextSortValue(siblings, defaultType)
      }
    },
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  const isQuickButtonCreate = !isEdit && lockType && menuType === MENU_TYPE.BUTTON
  const parentMenu = defaultParentId != null ? findMenuNodeById(menuTree, defaultParentId) : null

  let drawerTitle: string
  if (isEdit) {
    drawerTitle =
      menuType === MENU_TYPE.DIRECTORY
        ? t('menu.editDirectory')
        : menuType === MENU_TYPE.MENU
          ? t('menu.edit')
          : t('menu.editButton')
  } else if (isQuickButtonCreate) {
    drawerTitle = t('menu.addButton')
  } else {
    drawerTitle = t('menu.create')
  }

  const renderTextField = (
    name: TextFieldName,
    label: React.ReactNode,
    placeholder: string,
    options: { mono?: boolean; description?: string } = {}
  ) => (
    <form.Field name={name} validators={{ onDynamic: formSchema.shape[name] }}>
      {field => {
        const invalid = field.state.meta.errors.length > 0
        const controlId = `${idPrefix}-${name}`

        return (
          <Field data-invalid={invalid}>
            <FieldLabel htmlFor={controlId}>{label}</FieldLabel>
            <Input
              id={controlId}
              name={name}
              value={field.state.value ?? ''}
              onChange={event => field.handleChange(event.target.value)}
              onBlur={field.handleBlur}
              placeholder={placeholder}
              disabled={isSubmitting}
              aria-invalid={invalid}
              className={cn('max-[769px]:text-base!', options.mono && 'font-mono')}
            />
            {options.description && <FieldDescription>{options.description}</FieldDescription>}
            <LocalFieldError errors={field.state.meta.errors} />
          </Field>
        )
      }}
    </form.Field>
  )

  const renderSwitchField = (name: SwitchFieldName, label: string, describe: (checked: boolean) => string) => (
    <form.Field name={name}>
      {field => {
        const switchId = `${idPrefix}-${name}`
        const labelId = `${switchId}-label`

        return (
          <Field
            orientation="horizontal"
            className="items-center justify-between gap-4 rounded-xl border bg-muted/20 px-4 py-3"
          >
            <div className="flex min-w-0 flex-col gap-1">
              <div className="flex items-center gap-2">
                <FieldLabel id={labelId} htmlFor={switchId}>
                  {label}
                </FieldLabel>
                <StatusBadge
                  tone={field.state.value ? 'primary' : 'neutral'}
                  label={field.state.value ? t('crud.enabled') : t('crud.disabled')}
                />
              </div>
              <FieldDescription>{describe(field.state.value)}</FieldDescription>
            </div>
            <Switch
              id={switchId}
              aria-labelledby={labelId}
              checked={field.state.value}
              onCheckedChange={field.handleChange}
              disabled={isSubmitting}
            />
          </Field>
        )
      }}
    </form.Field>
  )

  return (
    <EntityDrawer open={open} onClose={onClose} title={drawerTitle} width={32} closeDisabled={isSubmitting}>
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
              {isQuickButtonCreate && parentMenu && (
                <div className="flex items-center justify-between gap-2 rounded-xl border bg-muted/20 px-3.5 py-2.5 text-sm">
                  <span className="text-muted-foreground">{t('menu.parent')}</span>
                  <Badge variant="secondary">{menuDisplayTitle(parentMenu, locale)}</Badge>
                </div>
              )}

              {!isQuickButtonCreate && (
                <form.Field name="type">
                  {field => {
                    const isTypeDisabled = isEdit || lockType || isSubmitting
                    const typeLabelId = `${idPrefix}-type-label`

                    return (
                      <Field>
                        <FieldLabel id={typeLabelId}>{t('menu.typeLabel')}</FieldLabel>
                        <RadioGroup
                          aria-labelledby={typeLabelId}
                          value={String(field.state.value)}
                          onValueChange={value => {
                            const nextType = Number(value) as FormValues['type']
                            field.handleChange(nextType)
                            // A parent picked for the previous type may not be allowed for the new one.
                            const parent = findMenuNodeById(menuTree, form.getFieldValue('parentId'))
                            if (!isValidParent(parent, nextType)) form.setFieldValue('parentId', null)
                          }}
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
                      </Field>
                    )
                  }}
                </form.Field>
              )}

              {!isQuickButtonCreate && (
                <form.Field
                  name="parentId"
                  validators={{
                    onDynamic: ({ value, fieldApi }) => {
                      const type = fieldApi.form.getFieldValue('type')
                      return isValidParent(findMenuNodeById(menuTree, value), type)
                        ? undefined
                        : { message: parentErrorMessage(type) }
                    }
                  }}
                >
                  {field => {
                    const invalid = field.state.meta.errors.length > 0
                    const parentIdControlId = `${idPrefix}-parentId`

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel htmlFor={parentIdControlId}>{t('menu.parent')}</FieldLabel>
                        <ParentTreeSelect
                          id={parentIdControlId}
                          value={field.state.value}
                          onChange={field.handleChange}
                          data={menuTree}
                          currentId={menuId}
                          toNodeData={parentNodeMapper}
                          disabled={isSubmitting}
                          invalid={invalid}
                          placeholder={menuType === MENU_TYPE.BUTTON ? t('menu.chooseOwner') : t('menu.chooseParent')}
                          searchPlaceholder={t('menu.searchParent')}
                          emptyText={t('menu.parentEmpty')}
                          allOptionLabel={menuType === MENU_TYPE.BUTTON ? undefined : t('crud.root')}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              )}

              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <form.Field name="title" validators={{ onDynamic: formSchema.shape.title }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0
                    const titleId = `${idPrefix}-title`

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel htmlFor={titleId}>
                          {menuType === MENU_TYPE.BUTTON ? t('menu.buttonName') : t('menu.name')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id={titleId}
                          name="title"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder={menuType === MENU_TYPE.BUTTON ? t('menu.buttonExample') : t('menu.nameExample')}
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                          className="max-[769px]:text-base!"
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0
                    const sortId = `${idPrefix}-sort`

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel htmlFor={sortId}>
                          {t('crud.sort')}
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id={sortId}
                          name="sort"
                          type="number"
                          min={1}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.valueAsNumber || 1)}
                          onBlur={field.handleBlur}
                          placeholder={t('crud.sortHint')}
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                          className="max-[769px]:text-base!"
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Field name="titleEn" validators={{ onDynamic: formSchema.shape.titleEn }}>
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

              {menuType !== MENU_TYPE.BUTTON && (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  {renderTextField(
                    'path',
                    <>
                      {t('menu.path')}
                      {menuType === MENU_TYPE.MENU && <RequiredMark />}
                    </>,
                    isExternal ? 'https://example.com' : '/system/user',
                    {
                      mono: true,
                      description: isExternal ? t('menu.externalUrlHint') : t('menu.routeHint')
                    }
                  )}

                  <form.Field name="icon">
                    {field => {
                      const iconControlId = `${idPrefix}-icon`
                      return (
                        <Field>
                          <FieldLabel htmlFor={iconControlId}>{t('menu.icon')}</FieldLabel>
                          <React.Suspense fallback={<Skeleton className="h-9 w-full" />}>
                            <IconPicker
                              id={iconControlId}
                              value={field.state.value}
                              onChange={field.handleChange}
                              disabled={isSubmitting}
                            />
                          </React.Suspense>
                        </Field>
                      )
                    }}
                  </form.Field>
                </div>
              )}

              {menuType === MENU_TYPE.BUTTON &&
                renderTextField('permission', t('menu.permission'), t('menu.permissionExample'), {
                  mono: true,
                  description: t('menu.permissionHint')
                })}

              {menuType === MENU_TYPE.MENU && (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  {renderTextField('name', t('menu.componentName'), t('menu.enterComponentName'), {
                    mono: true,
                    description: t('menu.componentNameHint')
                  })}
                  {renderTextField('component', t('menu.componentPath'), t('menu.enterComponentPath'), {
                    mono: true,
                    description: t('menu.componentPathHint')
                  })}
                  {renderTextField('permission', t('menu.permission'), t('crud.optional'), { mono: true })}
                  {renderTextField('redirect', t('menu.redirect'), t('crud.optional'), { mono: true })}
                </div>
              )}

              {menuType === MENU_TYPE.DIRECTORY &&
                renderTextField('redirect', t('menu.redirect'), t('crud.optional'), { mono: true })}

              <form.Field name="status">
                {field => {
                  const statusId = `${idPrefix}-status`
                  const statusLabelId = `${statusId}-label`
                  const enabled = field.state.value === 1

                  return (
                    <Field
                      orientation="horizontal"
                      className="items-center justify-between gap-4 rounded-xl border bg-muted/20 px-4 py-3"
                    >
                      <div className="flex min-w-0 flex-col gap-1">
                        <div className="flex items-center gap-2">
                          <FieldLabel id={statusLabelId} htmlFor={statusId}>
                            {t('menu.status')}
                          </FieldLabel>
                          <StatusBadge
                            tone={enabled ? 'success' : 'danger'}
                            label={enabled ? t('crud.enabled') : t('crud.disabled')}
                          />
                        </div>
                        <FieldDescription>{enabled ? t('menu.enabledHint') : t('menu.disabledHint')}</FieldDescription>
                      </div>
                      <Switch
                        id={statusId}
                        aria-labelledby={statusLabelId}
                        checked={enabled}
                        onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                        disabled={isSubmitting}
                      />
                    </Field>
                  )
                }}
              </form.Field>

              {menuType !== MENU_TYPE.BUTTON &&
                renderSwitchField('isHidden', t('menu.hide'), hidden =>
                  hidden ? t('menu.hiddenHint') : t('menu.shownHint')
                )}
              {menuType !== MENU_TYPE.BUTTON &&
                renderSwitchField('isExternal', t('menu.externalSetting'), external =>
                  external ? t('menu.externalHint') : t('menu.internalHint')
                )}
              {menuType === MENU_TYPE.MENU &&
                renderSwitchField('isCache', t('menu.cacheSetting'), checked =>
                  checked ? t('menu.cacheRegisteredHint') : t('menu.noCacheHint')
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
