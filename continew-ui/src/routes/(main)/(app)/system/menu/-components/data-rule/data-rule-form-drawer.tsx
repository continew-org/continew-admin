import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { ListFilter, Plus, X } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { LocalFieldError } from '@/components/local-field-error'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { roleKeys } from '@/lib/api/role'
import {
  createDataRule,
  DATA_RULE_OPERATOR_OPTIONS,
  DATA_VALUE_SOURCE_OPTIONS,
  type DataResourceFieldResp,
  type DataRuleLogic,
  type DataRuleOperator,
  type DataRuleReq,
  type DataRuleResp,
  type DataValueSource,
  type DataValueType,
  getDataRule,
  listDataResources,
  updateDataRule,
  VALUE_IGNORED_OPERATORS
} from '@/lib/api/data-rule'
import { useI18n } from '@/lib/i18n'
import { dataRuleKeys } from '@/lib/query-keys'

const OPERATOR_VALUES = [
  'EQ',
  'NE',
  'GT',
  'GE',
  'LT',
  'LE',
  'LIKE',
  'NOT_LIKE',
  'IN',
  'NOT_IN',
  'IS_NULL',
  'IS_NOT_NULL'
] as const
const VALUE_TYPE_VALUES = ['STRING', 'NUMBER', 'DATE'] as const
const VALUE_SOURCE_VALUES = ['FIXED', 'CURRENT_USER', 'CURRENT_DEPT', 'CURRENT_ROLE'] as const
const ENCRYPTED_OPERATORS: ReadonlySet<DataRuleOperator> = new Set(['EQ', 'NE', 'IN', 'NOT_IN'])

const conditionSchema = z
  .object({
    fieldKey: z.string().min(1, 'validation.dataRuleFieldRequired'),
    operator: z.enum(OPERATOR_VALUES),
    valueType: z.enum(VALUE_TYPE_VALUES),
    valueSource: z.enum(VALUE_SOURCE_VALUES),
    value: z.string().max(255, 'validation.dataRuleValueLength'),
    logic: z.enum(['AND', 'OR'])
  })
  .superRefine((condition, ctx) => {
    const needsValue = condition.valueSource === 'FIXED' && !VALUE_IGNORED_OPERATORS.has(condition.operator)
    if (needsValue && !condition.value.trim()) {
      ctx.addIssue({ code: 'custom', path: ['value'], message: 'validation.dataRuleValueRequired' })
    } else if (
      needsValue &&
      (condition.operator === 'IN' || condition.operator === 'NOT_IN') &&
      condition.value.split(',').every(part => !part.trim())
    ) {
      ctx.addIssue({ code: 'custom', path: ['value'], message: 'validation.dataRuleValueListRequired' })
    }
  })

const formSchema = z.object({
  resourceId: z.number().int().positive('validation.dataRuleResourceRequired'),
  name: z.string().trim().min(1, 'validation.dataRuleNameRequired').max(64, 'validation.dataRuleNameLength'),
  description: z.string().max(255, 'validation.dataRuleDescriptionLength'),
  conditions: z.array(conditionSchema).min(1, 'validation.dataRuleConditionsRequired')
})

type FormValues = z.infer<typeof formSchema>
type ConditionValues = FormValues['conditions'][number]

const EMPTY_CONDITION: ConditionValues = {
  fieldKey: '',
  operator: 'EQ',
  valueType: 'STRING',
  valueSource: 'CURRENT_USER',
  value: '',
  logic: 'AND'
}

const EMPTY_FORM: FormValues = {
  resourceId: 0,
  name: '',
  description: '',
  conditions: [{ ...EMPTY_CONDITION }]
}

function operatorOptionsFor(field?: DataResourceFieldResp) {
  const baseOptions = field?.encrypted
    ? DATA_RULE_OPERATOR_OPTIONS.filter(option => ENCRYPTED_OPERATORS.has(option.value))
    : DATA_RULE_OPERATOR_OPTIONS
  if (!field?.operators) {
    return baseOptions
  }
  const allowed = new Set(
    field.operators
      .split(',')
      .map(value => value.trim())
      .filter(Boolean)
  )
  return baseOptions.filter(option => allowed.has(option.value))
}

function toFormValues(rule: DataRuleResp): FormValues {
  return {
    resourceId: rule.resourceId,
    name: rule.name,
    description: rule.description ?? '',
    conditions: rule.conditions.map(condition => ({
      fieldKey: condition.fieldKey,
      operator: condition.operator,
      valueType: condition.valueType,
      valueSource: condition.valueSource,
      value: condition.value ?? '',
      logic: condition.logic ?? 'AND'
    }))
  }
}

interface DataRuleFormDrawerProps {
  readonly ruleId: string | number | null
  /** Entering from a menu node fixes the resource, so no resource picker is shown. */
  readonly fixedResourceId?: number
  readonly open: boolean
  readonly onClose: () => void
}

export function DataRuleFormDrawer({ ruleId, fixedResourceId, open, onClose }: DataRuleFormDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const isCreate = ruleId === null
  const formRef = React.useRef<HTMLFormElement>(null)

  const logicItems = React.useMemo(
    () => [
      { value: 'AND', label: t('dataRule.logicAnd') },
      { value: 'OR', label: t('dataRule.logicOr') }
    ],
    [t]
  )

  const valueSourceItems = React.useMemo(
    () => [
      { value: 'FIXED', label: t('dataRule.valueSourceFixed') },
      ...DATA_VALUE_SOURCE_OPTIONS.map(option => ({ value: option.value, label: t(option.labelKey) }))
    ],
    [t]
  )
  const valueSourceItemsFor = (field?: DataResourceFieldResp) =>
    field?.valueType === 'NUMBER' && !field.encrypted
      ? valueSourceItems
      : valueSourceItems.filter(item => item.value === 'FIXED')

  const resources = useQuery({
    queryKey: dataRuleKeys.resources(),
    queryFn: ({ signal }) => listDataResources(signal),
    enabled: open
  })

  const detail = useQuery({
    queryKey: dataRuleKeys.detail(ruleId),
    queryFn: ({ signal }) => getDataRule(ruleId as string | number, signal),
    enabled: open && ruleId !== null
  })

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const payload: DataRuleReq = {
        resourceId: value.resourceId,
        name: value.name.trim(),
        description: value.description.trim() || null,
        status: detail.data?.status ?? 1,
        conditions: value.conditions.map((condition, index) => ({
          fieldKey: condition.fieldKey,
          operator: condition.operator,
          valueType: condition.valueType,
          valueSource: condition.valueSource,
          value:
            condition.valueSource === 'FIXED' && !VALUE_IGNORED_OPERATORS.has(condition.operator)
              ? condition.value.trim()
              : undefined,
          logic: index === 0 ? 'AND' : condition.logic
        }))
      }

      try {
        if (ruleId === null) {
          await createDataRule(payload)
          toast.add({ title: t('dataRule.created'), type: 'success' })
        } else {
          await updateDataRule(ruleId, payload)
          toast.add({ title: t('dataRule.updated'), type: 'success' })
        }
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: dataRuleKeys.all })
      void queryClient.invalidateQueries({ queryKey: roleKeys.all })
    }
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)
  const resourceId = useSelector(form.store, state => state.values.resourceId)
  // 条件字段的联动依赖兄弟字段值，必须订阅表单值；数组 Field 仅订阅数组级变更不会因子字段改动重渲染
  const conditions = useSelector(form.store, state => state.values.conditions)

  const selectedResource = resources.data?.find(resource => resource.id === resourceId)
  const fields = React.useMemo(() => selectedResource?.fields ?? [], [selectedResource])
  const fieldOptions = React.useMemo(
    () => fields.map(field => ({ value: field.fieldKey, label: field.fieldName })),
    [fields]
  )

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: ruleId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? toFormValues(record)
        : {
            ...EMPTY_FORM,
            resourceId: fixedResourceId ?? 0,
            conditions: [{ ...EMPTY_CONDITION }]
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

  const isLoading = resources.isPending || (!isCreate && (detail.isPending || detail.fetchStatus !== 'idle'))
  const isLoadError = !isLoading && (resources.isError || (!isCreate && detail.isError))

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? t('dataRule.create') : t('dataRule.edit')}
      icon={<ListFilter className="size-4" />}
      width={40}
      closeDisabled={isSubmitting}
    >
      {isLoading ? (
        <div className="flex flex-col gap-4 p-4">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-32 w-full" />
          <Skeleton className="h-32 w-full" />
        </div>
      ) : isLoadError ? (
        <QueryState
          state="error"
          className="p-6"
          onRetry={() => {
            void resources.refetch()
            if (!isCreate) void detail.refetch()
          }}
        />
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
              {fixedResourceId === undefined && (
                <form.Field name="resourceId" validators={{ onDynamic: formSchema.shape.resourceId }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field data-invalid={invalid}>
                        <FieldLabel>
                          {t('dataRule.resource')}
                          <RequiredMark />
                        </FieldLabel>
                        <Select
                          items={(resources.data ?? []).map(resource => ({
                            value: String(resource.id),
                            label: resource.name
                          }))}
                          value={field.state.value > 0 ? String(field.state.value) : ''}
                          onValueChange={value => {
                            field.handleChange(Number(value))
                            form.setFieldValue('conditions', [{ ...EMPTY_CONDITION }])
                          }}
                        >
                          <SelectTrigger aria-invalid={invalid} disabled={isSubmitting}>
                            <SelectValue placeholder={t('dataRule.chooseResource')} />
                          </SelectTrigger>
                          <SelectContent align="start" alignItemWithTrigger={false}>
                            <SelectGroup>
                              {(resources.data ?? []).map(resource => (
                                <SelectItem key={resource.id} value={String(resource.id)}>
                                  {resource.name}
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
              )}

              <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field data-invalid={invalid}>
                      <FieldLabel>
                        {t('dataRule.name')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="name"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={64}
                        disabled={isSubmitting}
                        placeholder={t('dataRule.enterName')}
                        aria-invalid={invalid}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="conditions" mode="array">
                {conditionsField => (
                  <Field>
                    <FieldLabel>
                      {t('dataRule.conditions')}
                      <RequiredMark />
                    </FieldLabel>

                    {conditions.map((condition, index) => {
                      const selectedField = fields.find(item => item.fieldKey === condition.fieldKey)
                      const operatorOptions = operatorOptionsFor(selectedField)
                      const operatorItems = operatorOptions.map(option => ({
                        value: option.value,
                        label: t(option.labelKey)
                      }))
                      const valueSourceOptions = valueSourceItemsFor(selectedField)
                      const needsValue =
                        condition.valueSource === 'FIXED' && !VALUE_IGNORED_OPERATORS.has(condition.operator)

                      return (
                        <div key={index} className="flex flex-col gap-3 rounded-lg border p-3">
                          <div className="flex items-center justify-between gap-2">
                            <div className="flex items-center gap-2 text-sm font-medium">
                              {index > 0 && (
                                <form.Field name={`conditions[${index}].logic`}>
                                  {field => (
                                    <Select
                                      items={logicItems}
                                      value={field.state.value}
                                      onValueChange={value => field.handleChange(value as DataRuleLogic)}
                                    >
                                      <SelectTrigger size="sm" className="w-16" disabled={isSubmitting}>
                                        <SelectValue />
                                      </SelectTrigger>
                                      <SelectContent alignItemWithTrigger={false}>
                                        <SelectGroup>
                                          {logicItems.map(item => (
                                            <SelectItem key={item.value} value={item.value}>
                                              {item.label}
                                            </SelectItem>
                                          ))}
                                        </SelectGroup>
                                      </SelectContent>
                                    </Select>
                                  )}
                                </form.Field>
                              )}
                              <span>{t('dataRule.conditionIndex', { index: index + 1 })}</span>
                            </div>
                            <Button
                              type="button"
                              variant="ghost"
                              size="icon-xs"
                              aria-label={t('dataRule.removeCondition')}
                              disabled={isSubmitting || conditions.length <= 1}
                              onClick={() => conditionsField.removeValue(index)}
                            >
                              <X className="size-3.5" />
                            </Button>
                          </div>

                          <div className="grid gap-3 sm:grid-cols-2">
                            <form.Field
                              name={`conditions[${index}].fieldKey`}
                              validators={{ onDynamic: conditionSchema.shape.fieldKey }}
                            >
                              {field => {
                                const invalid = field.state.meta.errors.length > 0

                                return (
                                  <Field data-invalid={invalid}>
                                    <FieldLabel>{t('dataRule.field')}</FieldLabel>
                                    <Select
                                      items={fieldOptions}
                                      value={field.state.value}
                                      onValueChange={value => {
                                        if (!value) return
                                        const nextField = fields.find(item => item.fieldKey === value)
                                        field.handleChange(value)
                                        form.setFieldValue(
                                          `conditions[${index}].valueType`,
                                          (nextField?.valueType ?? 'STRING') as DataValueType
                                        )
                                        const nextOperators = operatorOptionsFor(nextField)
                                        form.setFieldValue(
                                          `conditions[${index}].operator`,
                                          (nextOperators[0]?.value ?? 'EQ') as DataRuleOperator
                                        )
                                        const nextValueSources = valueSourceItemsFor(nextField)
                                        if (!nextValueSources.some(item => item.value === condition.valueSource)) {
                                          form.setFieldValue(`conditions[${index}].valueSource`, 'FIXED')
                                        }
                                      }}
                                    >
                                      <SelectTrigger aria-invalid={invalid} disabled={isSubmitting}>
                                        <SelectValue placeholder={t('dataRule.chooseField')} />
                                      </SelectTrigger>
                                      <SelectContent align="start" alignItemWithTrigger={false}>
                                        <SelectGroup>
                                          {fieldOptions.map(option => (
                                            <SelectItem key={option.value} value={option.value}>
                                              {option.label}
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

                            <form.Field name={`conditions[${index}].operator`}>
                              {field => (
                                <Field>
                                  <FieldLabel>{t('dataRule.operator')}</FieldLabel>
                                  <Select
                                    items={operatorItems}
                                    value={field.state.value}
                                    onValueChange={value => field.handleChange(value as DataRuleOperator)}
                                  >
                                    <SelectTrigger disabled={isSubmitting}>
                                      <SelectValue />
                                    </SelectTrigger>
                                    <SelectContent align="start" alignItemWithTrigger={false}>
                                      <SelectGroup>
                                        {operatorItems.map(option => (
                                          <SelectItem key={option.value} value={option.value}>
                                            {option.label}
                                          </SelectItem>
                                        ))}
                                      </SelectGroup>
                                    </SelectContent>
                                  </Select>
                                </Field>
                              )}
                            </form.Field>

                            <form.Field name={`conditions[${index}].valueSource`}>
                              {field => (
                                <Field>
                                  <FieldLabel>{t('dataRule.valueSource')}</FieldLabel>
                                  <Select
                                    items={valueSourceOptions}
                                    value={field.state.value}
                                    onValueChange={value => field.handleChange(value as DataValueSource)}
                                  >
                                    <SelectTrigger disabled={isSubmitting}>
                                      <SelectValue />
                                    </SelectTrigger>
                                    <SelectContent align="start" alignItemWithTrigger={false}>
                                      <SelectGroup>
                                        {valueSourceOptions.map(option => (
                                          <SelectItem key={option.value} value={option.value}>
                                            {option.label}
                                          </SelectItem>
                                        ))}
                                      </SelectGroup>
                                    </SelectContent>
                                  </Select>
                                </Field>
                              )}
                            </form.Field>

                            {needsValue && (
                              <form.Field
                                name={`conditions[${index}].value`}
                                validators={{ onDynamic: conditionSchema.shape.value }}
                              >
                                {field => {
                                  const invalid = field.state.meta.errors.length > 0

                                  return (
                                    <Field data-invalid={invalid}>
                                      <FieldLabel>{t('dataRule.conditionValue')}</FieldLabel>
                                      <Input
                                        value={field.state.value}
                                        onChange={event => field.handleChange(event.target.value)}
                                        onBlur={field.handleBlur}
                                        maxLength={255}
                                        disabled={isSubmitting}
                                        placeholder={
                                          condition.operator === 'IN' || condition.operator === 'NOT_IN'
                                            ? t('dataRule.multiValueHint')
                                            : t('dataRule.enterConditionValue')
                                        }
                                        aria-invalid={invalid}
                                      />
                                      <LocalFieldError errors={field.state.meta.errors} />
                                    </Field>
                                  )
                                }}
                              </form.Field>
                            )}
                          </div>
                        </div>
                      )
                    })}

                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      disabled={isSubmitting}
                      onClick={() => conditionsField.pushValue({ ...EMPTY_CONDITION })}
                    >
                      <Plus />
                      {t('dataRule.addCondition')}
                    </Button>
                    <LocalFieldError errors={conditionsField.state.meta.errors} />
                  </Field>
                )}
              </form.Field>

              <form.Field name="description" validators={{ onDynamic: formSchema.shape.description }}>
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
                        disabled={isSubmitting}
                        maxLength={255}
                        rows={2}
                        placeholder={t('dataRule.descriptionPlaceholder')}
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
