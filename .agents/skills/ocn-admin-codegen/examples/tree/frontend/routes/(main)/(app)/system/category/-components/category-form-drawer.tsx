import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'

import { FolderTree } from 'lucide-react'

import { z } from 'zod'

import { EntityDrawer } from '@/components/entity-drawer'
import { ParentTreeSelect } from '@/components/parent-tree-select'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  categoryKeys,
  createCategory,
  getCategory,
  updateCategory,
  type CategoryReq,
  type CategoryResp
} from '@/lib/api/category'

import { toCategoryNodeData } from './category-tree'
import { MediaUploadField } from './media-upload-field'

const formSchema = z.object({
  parentId: z.union([z.string(), z.number(), z.null()]),
  name: z.string().trim().min(1, '分类名称不能为空').max(64, '分类名称长度不能超过 64 个字符'),
  sort: z.number().int().min(1, '排序最小值为 1'),
  status: z.union([z.literal(1), z.literal(2)]),
  description: z.string().max(200, '描述长度不能超过 200 个字符'),
  coverUrl: z.string().nullable()
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  parentId: null,
  name: '',
  sort: 999,
  status: 1,
  description: '',
  coverUrl: null
}

interface CategoryFormDrawerProps {
  readonly categoryId: string | number | null
  readonly defaultParentId?: string | number | null
  readonly open: boolean
  readonly categoryTree: CategoryResp[]
  readonly onClose: () => void
}

export function CategoryFormDrawer({
  categoryId,
  defaultParentId,
  open,
  categoryTree,
  onClose
}: CategoryFormDrawerProps) {
  const isEdit = categoryId !== null
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)

  const detailQuery = useQuery({
    queryKey: categoryKeys.detail(categoryId),
    queryFn: ({ signal }) => getCategory(categoryId!, signal),
    enabled: open && isEdit
  })

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const payload: CategoryReq = {
        parentId: value.parentId === null || value.parentId === '' ? 0 : value.parentId,
        name: value.name.trim(),
        sort: value.sort,
        status: value.status,
        description: value.description || undefined,
        coverUrl: value.coverUrl ?? undefined
      }

      try {
        if (isEdit && categoryId !== null) {
          await updateCategory(categoryId, payload)
        } else {
          await createCategory(payload)
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: categoryKeys.all })
      toast.add({ title: isEdit ? '修改分类成功' : '新增分类成功', type: 'success' })
    }
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  useFillFormOnce({
    open,
    isEdit,
    entityKey: categoryId,
    record: detailQuery.data,
    version: detailQuery.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            parentId:
              record.parentId === null || record.parentId === undefined || Number(record.parentId) === 0
                ? null
                : record.parentId,
            name: record.name ?? '',
            sort: record.sort ?? 999,
            status: record.status ?? 1,
            description: record.description ?? '',
            coverUrl: record.coverUrl ?? null
          }
        : { ...EMPTY_FORM, parentId: defaultParentId ?? null },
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
      title={isEdit ? '修改分类' : '新增分类'}
      icon={<FolderTree className="size-4" />}
      width={40}
      closeDisabled={isSubmitting}
    >
      {isLoadingDetail ? (
        <div className="flex min-h-0 flex-1 flex-col gap-4 p-4">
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
            <FieldGroup className="grid gap-4 sm:grid-cols-2">
              <form.Field name="parentId" validators={{ onDynamic: formSchema.shape.parentId }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>上级分类</FieldLabel>
                      <ParentTreeSelect
                        value={field.state.value}
                        onChange={next => field.handleChange(next ?? null)}
                        data={categoryTree}
                        currentId={categoryId}
                        toNodeData={toCategoryNodeData}
                        disabled={isSubmitting}
                        invalid={invalid}
                        placeholder="选择上级分类"
                        searchPlaceholder="搜索上级分类"
                        emptyText="未找到相关分类"
                        allOptionLabel="根节点"
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="category-name">
                        分类名称
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="category-name"
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        placeholder="请输入分类名称，例如：数码产品"
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel htmlFor="category-sort">
                        排序
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="category-sort"
                        name="sort"
                        type="number"
                        min={1}
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.valueAsNumber || 1)}
                        onBlur={field.handleBlur}
                        placeholder="请输入排序值（越小越靠前）"
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <FieldError errors={field.state.meta.errors} />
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
                        <FieldLabel>分类状态</FieldLabel>
                        <FieldDescription>
                          {field.state.value === 1 ? '启用状态，分类可在业务中选择' : '禁用状态，分类不可被新业务选择'}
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
                    <Field className="sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel htmlFor="category-description">分类描述</FieldLabel>
                      <Textarea
                        id="category-description"
                        name="description"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        placeholder="请输入分类描述信息（选填，最大 200 字）"
                        rows={3}
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="coverUrl" validators={{ onDynamic: formSchema.shape.coverUrl }}>
                {field => (
                  <div className="sm:col-span-2">
                    <MediaUploadField
                      value={field.state.value}
                      onChange={next => field.handleChange(next)}
                      kind="image"
                      maxSizeMB={5}
                      label="封面图片"
                      description="支持图片上传，保存的是上传接口返回的 URL（选填）"
                      disabled={isSubmitting}
                    />
                  </div>
                )}
              </form.Field>
            </FieldGroup>
          </div>

          <DrawerFooter>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              取消
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  保存中
                </>
              ) : (
                '保存'
              )}
            </Button>
          </DrawerFooter>
        </form>
      )}
    </EntityDrawer>
  )
}
