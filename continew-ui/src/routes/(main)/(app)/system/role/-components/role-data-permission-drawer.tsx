import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'

import { SlidersHorizontal } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { DrawerFooter } from '@/components/ui/drawer'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { useLastRecord } from '@/hooks/use-last-record'
import {
  DATA_FIELD_ACCESS_OPTIONS,
  type DataFieldAccess,
  type DataRuleConditionResp,
  type DataRuleResp,
  getRoleDataPermission,
  roleKeys,
  type RoleResp,
  updateRoleDataPermission
} from '@/lib/api/role'

interface RoleDataPermissionDrawerProps {
  readonly role: RoleResp | null
  readonly open: boolean
  readonly onClose: () => void
}

const OPERATOR_LABELS: Readonly<Record<DataRuleConditionResp['operator'], string>> = {
  EQ: '等于',
  NE: '不等于',
  GT: '大于',
  GE: '大于等于',
  LT: '小于',
  LE: '小于等于',
  LIKE: '包含',
  NOT_LIKE: '不包含',
  IN: '属于',
  NOT_IN: '不属于',
  IS_NULL: '为空',
  IS_NOT_NULL: '不为空'
}

const VALUE_SOURCE_LABELS: Readonly<Record<DataRuleConditionResp['valueSource'], string>> = {
  FIXED: '',
  CURRENT_USER: '当前用户',
  CURRENT_DEPT: '当前部门',
  CURRENT_ROLE: '当前角色'
}

const FIELD_ACCESS_ITEMS = DATA_FIELD_ACCESS_OPTIONS.map(option => ({
  value: String(option.value),
  label: option.label
}))

const GROUP_HEADER_CLASS = 'flex items-center justify-between gap-2 text-sm font-medium'

function describeCondition(condition: DataRuleConditionResp) {
  const operator = OPERATOR_LABELS[condition.operator]
  if (condition.operator === 'IS_NULL' || condition.operator === 'IS_NOT_NULL') {
    return `${condition.fieldName} ${operator}`
  }
  const value =
    condition.valueSource === 'FIXED' ? `「${condition.value ?? ''}」` : VALUE_SOURCE_LABELS[condition.valueSource]
  return `${condition.fieldName} ${operator} ${value}`
}

function describeRule(rule: DataRuleResp) {
  if (!rule.conditions.length) {
    return '无附加条件'
  }
  return rule.conditions
    .map((condition, index) => {
      const text = describeCondition(condition)
      if (index === 0) {
        return text
      }
      return `${condition.logic === 'AND' ? '且' : '或'} ${text}`
    })
    .join(' ')
}

function toFormValues(record: Awaited<ReturnType<typeof getRoleDataPermission>> | undefined): {
  ruleIds: number[]
  fieldAccess: Record<number, DataFieldAccess>
} {
  return {
    ruleIds: record?.ruleIds.map(Number) ?? [],
    fieldAccess: Object.fromEntries((record?.fields ?? []).map(field => [field.resourceFieldId, field.access]))
  }
}

export function RoleDataPermissionDrawer({ role, open, onClose }: RoleDataPermissionDrawerProps) {
  const queryClient = useQueryClient()
  const shownRole = useLastRecord(role)
  const roleId = shownRole?.id ?? null

  const query = useQuery({
    queryKey: roleKeys.dataPermission(roleId),
    queryFn: ({ signal }) => getRoleDataPermission(roleId as string | number, signal),
    enabled: open && roleId !== null
  })

  const [ruleIds, setRuleIds] = React.useState<number[]>([])
  const [fieldAccess, setFieldAccess] = React.useState<Record<number, DataFieldAccess>>({})
  const [isSubmitting, setIsSubmitting] = React.useState(false)

  useFillFormOnce({
    open,
    isEdit: true,
    entityKey: roleId,
    record: query.data,
    version: query.dataUpdatedAt,
    buildValues: ({ record }) => toFormValues(record),
    apply: values => {
      setRuleIds(values.ruleIds)
      setFieldAccess(values.fieldAccess)
    },
    resetOnClose: false
  })

  const ruleGroups = React.useMemo(() => {
    const groups = new Map<string, DataRuleResp[]>()
    for (const rule of query.data?.rules ?? []) {
      const list = groups.get(rule.resourceName) ?? []
      list.push(rule)
      groups.set(rule.resourceName, list)
    }
    return Array.from(groups.entries())
  }, [query.data?.rules])

  const fieldGroups = React.useMemo(
    () => (query.data?.resources ?? []).filter(resource => resource.fields.length > 0),
    [query.data?.resources]
  )

  const toggleRule = (id: number, checked: boolean) => {
    setRuleIds(current => (checked ? [...new Set([...current, id])] : current.filter(item => item !== id)))
  }

  const handleSave = async () => {
    if (roleId === null) return

    setIsSubmitting(true)
    try {
      const fields = fieldGroups
        .flatMap(resource => resource.fields)
        .map(field => ({ resourceFieldId: field.id, access: fieldAccess[field.id] ?? 1 }))
        .filter(field => field.access !== 1)

      await updateRoleDataPermission(roleId, { ruleIds, fields })
      toast.add({ title: '修改数据权限成功', type: 'success' })
      onClose()
      void queryClient.invalidateQueries({ queryKey: roleKeys.all })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSubmitting(false)
    }
  }

  const isLoading = query.isPending

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title="数据权限"
      icon={<SlidersHorizontal className="size-4" />}
      badge={shownRole ? <Badge variant="secondary">{shownRole.name}</Badge> : undefined}
      width={42}
      closeDisabled={isSubmitting}
    >
      {isLoading ? (
        <div className="flex flex-col gap-4 p-4">
          <Skeleton className="h-20 w-full" />
          <Skeleton className="h-40 w-full" />
        </div>
      ) : query.isError ? (
        <QueryState state="error" className="p-6" onRetry={() => void query.refetch()} />
      ) : (
        <div className="flex min-h-0 flex-1 flex-col">
          <div className="flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto p-4">
            <section className="flex flex-col gap-3">
              <div>
                <h3 className={GROUP_HEADER_CLASS}>数据规则</h3>
                <p className="mt-1 text-xs text-muted-foreground">
                  绑定规则后按规则条件过滤数据；未绑定规则时沿用角色的数据范围设置。
                </p>
              </div>
              {ruleGroups.length === 0 ? (
                <p className="rounded-lg border border-dashed p-4 text-center text-sm text-muted-foreground">
                  暂无可用数据规则，请先创建数据规则。
                </p>
              ) : (
                ruleGroups.map(([resourceName, rules]) => (
                  <div key={resourceName} className="flex flex-col gap-2">
                    <div className="text-xs font-medium text-muted-foreground">{resourceName}</div>
                    {rules.map(rule => (
                      <div key={rule.id} className="flex items-start gap-2 rounded-lg border p-3">
                        <Checkbox
                          checked={ruleIds.includes(rule.id)}
                          disabled={isSubmitting}
                          onCheckedChange={checked => toggleRule(rule.id, Boolean(checked))}
                        />
                        <div className="min-w-0 flex-1">
                          <div className="text-sm font-medium">{rule.name}</div>
                          <div className="mt-0.5 text-xs text-muted-foreground">{describeRule(rule)}</div>
                        </div>
                      </div>
                    ))}
                  </div>
                ))
              )}
            </section>

            <section className="flex flex-col gap-3">
              <div>
                <h3 className={GROUP_HEADER_CLASS}>字段权限</h3>
                <p className="mt-1 text-xs text-muted-foreground">
                  未单独设置的字段默认读写，脱敏与隐藏仅影响读取出口。
                </p>
              </div>
              {fieldGroups.length === 0 ? (
                <p className="rounded-lg border border-dashed p-4 text-center text-sm text-muted-foreground">
                  暂无可配置字段。
                </p>
              ) : (
                fieldGroups.map(resource => (
                  <div key={resource.id} className="flex flex-col gap-2">
                    <div className="text-xs font-medium text-muted-foreground">{resource.name}</div>
                    {resource.fields.map(field => {
                      const access = fieldAccess[field.id] ?? 1

                      return (
                        <div
                          key={field.id}
                          className="flex items-center justify-between gap-3 rounded-lg border px-3 py-2"
                        >
                          <div className="min-w-0">
                            <div className="text-sm">{field.fieldName}</div>
                            <div className="text-xs text-muted-foreground">{field.fieldKey}</div>
                          </div>
                          <Select
                            items={FIELD_ACCESS_ITEMS}
                            value={String(access)}
                            onValueChange={value =>
                              setFieldAccess(current => ({
                                ...current,
                                [field.id]: Number(value) as DataFieldAccess
                              }))
                            }
                          >
                            <SelectTrigger size="sm" className="w-20" disabled={isSubmitting}>
                              <SelectValue />
                            </SelectTrigger>
                            <SelectContent align="end" alignItemWithTrigger={false}>
                              <SelectGroup>
                                {DATA_FIELD_ACCESS_OPTIONS.map(option => (
                                  <SelectItem key={option.value} value={String(option.value)}>
                                    {option.label}
                                  </SelectItem>
                                ))}
                              </SelectGroup>
                            </SelectContent>
                          </Select>
                        </div>
                      )
                    })}
                  </div>
                ))
              )}
            </section>
          </div>

          <DrawerFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              取消
            </Button>
            <Button type="button" disabled={isSubmitting} onClick={handleSave}>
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
        </div>
      )}
    </EntityDrawer>
  )
}
