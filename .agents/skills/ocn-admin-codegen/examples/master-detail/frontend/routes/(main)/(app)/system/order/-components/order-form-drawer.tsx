import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'

import { Plus, ShoppingCart, Trash2 } from 'lucide-react'

import { z } from 'zod'

import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useDetailQuery } from '@/hooks/use-detail-query'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { createOrder, getOrder, orderKeys, updateOrder, type OrderDetailResp, type OrderReq } from '@/lib/api/order'

function normalizeOrderTime(value: string) {
  // datetime-local stops at minute precision, while the API expects yyyy-MM-dd HH:mm:ss
  const withSeconds = value.length === 16 ? `${value}:00` : value
  return withSeconds.replace('T', ' ')
}

function toDatetimeLocal(value: string | null) {
  return value ? value.replace(' ', 'T') : ''
}

const itemSchema = z.object({
  id: z.union([z.string(), z.number()]).nullable().optional(),
  productName: z.string().trim().min(1, '请输入商品名称').max(128, '商品名称长度不能超过 128 个字符'),
  quantity: z
    .string()
    .regex(/^\d+$/, '数量必须是整数')
    .refine(value => Number(value) >= 1, '数量必须大于 0'),
  price: z.string().regex(/^\d+(\.\d{1,2})?$/, '单价必须是大于等于 0 的数字，最多两位小数')
})

const formSchema = z.object({
  orderNo: z.string().trim().min(1, '请输入订单号').max(32, '订单号长度不能超过 32 个字符'),
  customerName: z.string().trim().min(1, '请输入客户名称').max(64, '客户名称长度不能超过 64 个字符'),
  orderTime: z.string().min(1, '请选择下单时间'),
  amount: z.string().regex(/^\d+(\.\d{1,2})?$/, '订单金额必须是大于等于 0 的数字，最多两位小数'),
  status: z.union([z.literal(1), z.literal(2)]),
  items: z.array(itemSchema).min(1, '至少一条明细')
})

type FormValues = z.infer<typeof formSchema>

function createEmptyItem(): FormValues['items'][number] {
  return { id: null, productName: '', quantity: '1', price: '0' }
}

const EMPTY_FORM: FormValues = {
  orderNo: '',
  customerName: '',
  orderTime: '',
  amount: '0',
  status: 1,
  items: [createEmptyItem()]
}

function toFormValues(detail: OrderDetailResp): FormValues {
  return {
    orderNo: detail.orderNo,
    customerName: detail.customerName,
    orderTime: toDatetimeLocal(detail.orderTime),
    amount: String(detail.amount ?? 0),
    status: detail.status,
    items:
      detail.items.length > 0
        ? detail.items.map(item => ({
            id: item.id,
            productName: item.productName,
            quantity: String(item.quantity),
            price: String(item.price)
          }))
        : [createEmptyItem()]
  }
}

interface OrderFormDrawerProps {
  /** The order being edited, or `null` to create one. */
  readonly orderId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Creates or edits an order together with its detail rows; detail rows are part of the same request. */
export function OrderFormDrawer({ orderId, open, onClose }: OrderFormDrawerProps) {
  const queryClient = useQueryClient()

  const isEdit = orderId !== null
  const detailQuery = useDetailQuery(orderKeys.detail(orderId), getOrder, orderId, { enabled: open })
  const detail = detailQuery.data

  const finish = (message: string) => {
    onClose()
    void queryClient.invalidateQueries({ queryKey: orderKeys.all })
    toast.add({ title: message, type: 'success' })
  }

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const body: OrderReq = {
        orderNo: value.orderNo.trim(),
        customerName: value.customerName.trim(),
        orderTime: normalizeOrderTime(value.orderTime),
        amount: Number(value.amount),
        status: value.status,
        items: value.items.map(item => ({
          id: item.id ?? undefined,
          productName: item.productName.trim(),
          quantity: Number(item.quantity),
          price: Number(item.price)
        }))
      }

      try {
        if (orderId === null) {
          await createOrder(body)
          finish('新增成功')
          return
        }

        await updateOrder(orderId, body)
        finish('修改成功')
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  useFillFormOnce({
    open,
    isEdit: orderId !== null,
    entityKey: orderId,
    record: detail,
    version: detailQuery.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : EMPTY_FORM),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? '修改订单' : '新增订单'}
      icon={<ShoppingCart className="size-4" />}
      width={48}
      closeDisabled={isSubmitting}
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
              <form.Field name="orderNo" validators={{ onDynamic: formSchema.shape.orderNo }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>
                        订单号
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="orderNo"
                        value={field.state.value}
                        maxLength={32}
                        placeholder="请输入订单号，例如：SO202601010001"
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="customerName" validators={{ onDynamic: formSchema.shape.customerName }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>
                        客户名称
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="customerName"
                        value={field.state.value}
                        maxLength={64}
                        placeholder="请输入客户名称"
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="orderTime" validators={{ onDynamic: formSchema.shape.orderTime }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>
                        下单时间
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="orderTime"
                        type="datetime-local"
                        value={field.state.value}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="amount" validators={{ onDynamic: formSchema.shape.amount }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>
                        订单金额
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="amount"
                        type="number"
                        min={0}
                        step="0.01"
                        value={field.state.value}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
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
                        <FieldLabel>订单状态</FieldLabel>
                        <FieldDescription>
                          {field.state.value === 1 ? '启用状态，订单可正常流转' : '禁用状态，订单停止流转'}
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

              <form.Field name="items" mode="array" validators={{ onDynamic: formSchema.shape.items }}>
                {itemsField => {
                  const invalid = itemsField.state.meta.errors.length > 0

                  return (
                    <Field className="sm:col-span-2" data-invalid={invalid}>
                      <div className="flex items-center justify-between">
                        <FieldLabel>
                          订单明细
                          <RequiredMark />
                        </FieldLabel>
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          disabled={isSubmitting}
                          onClick={() => itemsField.pushValue(createEmptyItem())}
                        >
                          <Plus />
                          添加明细
                        </Button>
                      </div>
                      <div className="flex flex-col gap-3">
                        {itemsField.state.value.map((item, index) => (
                          <div key={`${item.id ?? 'new'}-${index}`} className="rounded-lg border p-3">
                            <div className="mb-2 flex items-center justify-between">
                              <span className="text-sm text-muted-foreground">明细 {index + 1}</span>
                              <Button
                                type="button"
                                variant="ghost"
                                size="icon-xs"
                                disabled={isSubmitting || itemsField.state.value.length <= 1}
                                onClick={() => itemsField.removeValue(index)}
                              >
                                <Trash2 />
                              </Button>
                            </div>
                            <FieldGroup className="grid gap-3 sm:grid-cols-3">
                              <form.Field name={`items[${index}].productName`}>
                                {field => {
                                  const fieldInvalid = field.state.meta.errors.length > 0

                                  return (
                                    <Field data-invalid={fieldInvalid}>
                                      <FieldLabel>商品名称</FieldLabel>
                                      <Input
                                        name={`items[${index}].productName`}
                                        value={field.state.value}
                                        maxLength={128}
                                        placeholder="请输入商品名称"
                                        aria-invalid={fieldInvalid}
                                        onChange={event => field.handleChange(event.target.value)}
                                        onBlur={field.handleBlur}
                                      />
                                      <FieldError errors={field.state.meta.errors} />
                                    </Field>
                                  )
                                }}
                              </form.Field>
                              <form.Field name={`items[${index}].quantity`}>
                                {field => {
                                  const fieldInvalid = field.state.meta.errors.length > 0

                                  return (
                                    <Field data-invalid={fieldInvalid}>
                                      <FieldLabel>数量</FieldLabel>
                                      <Input
                                        name={`items[${index}].quantity`}
                                        type="number"
                                        min={1}
                                        step={1}
                                        value={field.state.value}
                                        aria-invalid={fieldInvalid}
                                        onChange={event => field.handleChange(event.target.value)}
                                        onBlur={field.handleBlur}
                                      />
                                      <FieldError errors={field.state.meta.errors} />
                                    </Field>
                                  )
                                }}
                              </form.Field>
                              <form.Field name={`items[${index}].price`}>
                                {field => {
                                  const fieldInvalid = field.state.meta.errors.length > 0

                                  return (
                                    <Field data-invalid={fieldInvalid}>
                                      <FieldLabel>单价</FieldLabel>
                                      <Input
                                        name={`items[${index}].price`}
                                        type="number"
                                        min={0}
                                        step="0.01"
                                        value={field.state.value}
                                        aria-invalid={fieldInvalid}
                                        onChange={event => field.handleChange(event.target.value)}
                                        onBlur={field.handleBlur}
                                      />
                                      <FieldError errors={field.state.meta.errors} />
                                    </Field>
                                  )
                                }}
                              </form.Field>
                            </FieldGroup>
                          </div>
                        ))}
                      </div>
                      <FieldError errors={itemsField.state.meta.errors} />
                    </Field>
                  )
                }}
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
      ) : detailQuery.isError ? (
        <QueryState state="error" className="p-6" onRetry={() => void detailQuery.refetch()} />
      ) : (
        <div className="flex min-h-0 flex-1 flex-col gap-4 p-4">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-24 w-full" />
        </div>
      )}
    </EntityDrawer>
  )
}
