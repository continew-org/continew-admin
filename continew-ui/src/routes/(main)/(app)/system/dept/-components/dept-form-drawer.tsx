import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Building2 } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { ParentTreeSelect } from '@/components/parent-tree-select'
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
import {
  createDept,
  deptKeys,
  getDept,
  getDeptTargetTree,
  type DeptReq,
  type DeptResp,
  updateDept
} from '@/lib/api/dept'
import { roleKeys } from '@/lib/api/role'
import { userKeys } from '@/lib/api/user'
import { toDeptNodeData, withOriginalDept } from '@/lib/dept-tree'

const formSchema = z.object({
  parentId: z
    .union([z.string(), z.number()])
    .refine(val => val !== null && val !== undefined && val !== '', 'validation.parentDept'),
  name: z.string().trim().min(1, 'validation.deptNameRequired').max(30, 'validation.deptNameLength'),
  sort: z.number().int('validation.sortWhole').min(1, 'validation.sortMin'),
  status: z.union([z.literal(1), z.literal(2)]),
  description: z.string().max(200, 'validation.descriptionLength')
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  parentId: '',
  name: '',
  sort: 999,
  status: 1,
  description: ''
}

function isSelectableDept(node: DeptResp): boolean {
  return !node.navigationOnly && node.status !== 2
}

function findDept(nodes: DeptResp[], id: string): DeptResp | null {
  for (const node of nodes) {
    if (String(node.id) === id) {
      return node
    }
    const found = findDept(node.children ?? [], id)
    if (found) {
      return found
    }
  }
  return null
}

function firstSelectableDeptId(nodes: DeptResp[]): string | number | null {
  for (const node of nodes) {
    if (isSelectableDept(node)) {
      return node.id
    }
    const childId = firstSelectableDeptId(node.children ?? [])
    if (childId !== null) {
      return childId
    }
  }
  return null
}

interface DeptFormDrawerProps {
  readonly deptId: string | number | null
  readonly defaultParentId?: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

export function DeptFormDrawer({ deptId, defaultParentId, open, onClose }: DeptFormDrawerProps) {
  const { t } = useI18n()
  const isEdit = deptId !== null
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)

  const detailQuery = useQuery({
    queryKey: deptKeys.detail(deptId),
    queryFn: ({ signal }) => getDept(deptId!, signal),
    enabled: open && isEdit
  })

  // 目标组织域只包含可操作的部门，导航节点只是用来保持层级可达
  const targetTree = useQuery({
    queryKey: deptKeys.targetTrees(),
    queryFn: ({ signal }) => getDeptTargetTree(signal),
    enabled: open
  })
  const targetTreeData = React.useMemo(() => targetTree.data ?? [], [targetTree.data])
  // 原上级可能不在可操作域内，补一个禁用节点让编辑态显示原归属而不是空值
  const parentTreeData = React.useMemo(
    () => withOriginalDept(targetTreeData, detailQuery.data?.parentId, t('dept.originalParentOutsideScope')),
    [targetTreeData, detailQuery.data?.parentId, t]
  )
  // 禁用部门仍可能出现在目标域里，选中后提交会被后端拒绝，这里直接置灰
  const disabledParentIds = React.useMemo(() => {
    const ids = new Set<string>()
    const visit = (nodes: DeptResp[]) => {
      for (const node of nodes) {
        if (node.status === 2) ids.add(String(node.id))
        if (node.children?.length) visit(node.children)
      }
    }
    visit(parentTreeData)
    return ids
  }, [parentTreeData])
  const toParentNodeData = React.useCallback(
    (nodes: DeptResp[], disabledIds: ReadonlySet<string>) =>
      toDeptNodeData(nodes, new Set([...disabledIds, ...disabledParentIds])),
    [disabledParentIds]
  )

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const payload: DeptReq = {
        parentId: value.parentId,
        name: value.name,
        sort: value.sort,
        status: value.status,
        description: value.description || undefined
      }

      try {
        if (isEdit && deptId !== null) {
          await updateDept(deptId, payload)
        } else {
          await createDept(payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: deptKeys.all })
      void queryClient.invalidateQueries({ queryKey: userKeys.deptTrees() })
      void queryClient.invalidateQueries({ queryKey: roleKeys.deptTrees() })
      toast.add({ title: isEdit ? translateNow('dept.updated') : translateNow('dept.created'), type: 'success' })
    }
  })

  // `form.state.isSubmitting` is a render-time snapshot, so the close guard, the close button and the
  // footer all read the subscribed value instead. It covers the whole request, unlike a `mutate()`
  // call that returns before the response lands.
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  const isRootDept = isEdit && (detailQuery.data?.parentId === 0 || detailQuery.data?.parentId === null)

  // A create waits for the target tree, then fills once: a tree that arrives after the drawer
  // opened must not overwrite what the user already typed. An explicit default parent is kept only
  // when it is selectable in the target tree; otherwise fall back to the first selectable dept.
  const createParentId = React.useMemo(() => {
    if (defaultParentId !== null && defaultParentId !== undefined && defaultParentId !== '') {
      const defaultNode = findDept(targetTreeData, String(defaultParentId))
      if (defaultNode && isSelectableDept(defaultNode)) {
        return defaultNode.id
      }
    }
    return firstSelectableDeptId(targetTreeData)
  }, [defaultParentId, targetTreeData])
  useFillFormOnce({
    open,
    isEdit,
    entityKey: deptId,
    record: detailQuery.data,
    version: detailQuery.dataUpdatedAt,
    ready: isEdit || targetTree.data !== undefined,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            parentId: record.parentId === null || record.parentId === undefined ? 0 : record.parentId,
            name: record.name ?? '',
            sort: record.sort ?? 999,
            status: record.status ?? 1,
            description: record.description ?? ''
          }
        : { ...EMPTY_FORM, parentId: createParentId ?? '' },
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  /**
   * Validates the whole object before submitting: `handleSubmit` returns as soon as the field
   * validators report an invalid form, so a rule that only sits on the form would stay hidden until
   * the other errors were fixed.
   */
  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the drawer does it here.
    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  const isLoadingDetail = isEdit && detailQuery.isLoading
  const isDetailError = isEdit && detailQuery.isError

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('dept.edit') : t('dept.create')}
      icon={<Building2 className="size-4" />}
      width={30}
      closeDisabled={isSubmitting}
    >
      {isLoadingDetail ? (
        <div className="flex min-h-0 flex-1 flex-col gap-4 p-4">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-20 w-full" />
        </div>
      ) : isDetailError ? (
        <QueryState state="error" className="p-6" onRetry={() => void detailQuery.refetch()} />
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
              {!isRootDept ? (
                <form.Field name="parentId" validators={{ onDynamic: formSchema.shape.parentId }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel>
                          {t('dept.parent')}
                          <RequiredMark />
                        </FieldLabel>
                        <ParentTreeSelect
                          value={field.state.value}
                          onChange={next => field.handleChange(next ?? '')}
                          data={parentTreeData}
                          currentId={deptId}
                          toNodeData={toParentNodeData}
                          disabled={isSubmitting || targetTree.isPending}
                          invalid={invalid}
                          placeholder={t('dept.selectParent')}
                          searchPlaceholder={t('dept.searchParent')}
                          emptyText={t('crud.noMatchingDepts')}
                        />
                        {targetTree.isError && (
                          <QueryState
                            state="error"
                            title={t('crud.deptError')}
                            onRetry={() => void targetTree.refetch()}
                            className="p-2"
                          />
                        )}
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              ) : (
                <Field>
                  <FieldLabel>{t('dept.parent')}</FieldLabel>
                  <Input value={t('dept.root')} disabled readOnly />
                  <FieldDescription>{t('dept.rootHint')}</FieldDescription>
                </Field>
              )}

              <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="dept-name">
                        {t('dept.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="dept-name"
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        placeholder={t('dept.enterName')}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="dept-sort">
                        {t('crud.sort')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="dept-sort"
                        name="sort"
                        type="number"
                        min={1}
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.valueAsNumber || 1)}
                        onBlur={field.handleBlur}
                        placeholder={t('dept.enterSort')}
                        disabled={isSubmitting}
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
                    <Field orientation="horizontal" className="items-center justify-between" data-invalid={invalid}>
                      <FieldContent>
                        <FieldLabel>{t('dept.status')}</FieldLabel>
                        <FieldDescription>
                          {field.state.value === 1 ? t('dept.enabledHint') : t('dept.disabledHint')}
                        </FieldDescription>
                      </FieldContent>
                      <Switch
                        checked={field.state.value === 1}
                        onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="description" validators={{ onDynamic: formSchema.shape.description }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="dept-description">{t('dept.about')}</FieldLabel>
                      <Textarea
                        id="dept-description"
                        name="description"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        placeholder={t('dept.enterDescription')}
                        rows={3}
                        disabled={isSubmitting}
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
