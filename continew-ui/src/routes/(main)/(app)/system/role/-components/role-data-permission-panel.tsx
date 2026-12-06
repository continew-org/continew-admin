import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'

import { ChevronDown, ChevronRight, ExternalLink, RotateCcw, Search, X } from 'lucide-react'

import { cn } from 'cn'

import { CheckableTree } from '@/components/checkable-tree'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { InputGroup, InputGroupAddon, InputGroupButton, InputGroupInput } from '@/components/ui/input-group'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { usePermission } from '@/hooks/use-permission'
import type { DataResourceResp, DataRuleResp } from '@/lib/api/data-rule'
import { deptKeys, getDeptTree } from '@/lib/api/dept'
import {
  DATA_FIELD_ACCESS_OPTIONS,
  DATA_SCOPE_OPTIONS,
  type DataFieldAccess,
  getRoleDataPermission,
  roleKeys,
  type RoleResp,
  updateRoleDataPermission
} from '@/lib/api/role'
import { describeDataRule } from '@/lib/data-rule-summary'

import { DataScopeBadge } from './role-badge'
import { RoleLinkageSwitch } from './role-linkage-switch'
import {
  buildDataPermissionPayload,
  countDataPermissionChanges,
  type DataPermissionFormValues,
  groupDataPermissionResources,
  toCheckableDeptNodes,
  toDataPermissionFormValues
} from './role-workbench'

interface RoleDataPermissionPanelProps {
  readonly role: RoleResp
  readonly discardVersion: number
  readonly canUpdate: boolean
  readonly onDirtyChange: (dirty: boolean) => void
}

const FIELD_ACCESS_ITEMS = DATA_FIELD_ACCESS_OPTIONS.map(option => ({
  value: String(option.value),
  label: option.label
}))

const EMPTY_FORM_VALUES: DataPermissionFormValues = {
  dataScope: 1,
  deptIds: [],
  deptCheckStrictly: false,
  ruleIds: [],
  fieldAccess: {}
}

const EMPTY_RESOURCES: DataResourceResp[] = []
const EMPTY_RULES: DataRuleResp[] = []

function toggleId(set: ReadonlySet<number>, id: number): ReadonlySet<number> {
  const next = new Set(set)
  if (next.has(id)) {
    next.delete(id)
  } else {
    next.add(id)
  }
  return next
}

export function RoleDataPermissionPanel({
  role,
  discardVersion,
  canUpdate,
  onDirtyChange
}: RoleDataPermissionPanelProps) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const { hasPermission } = usePermission()

  const canReadDepts = hasPermission('system:dept:list')
  const canOpenMenu = hasPermission('system:menu:list')

  const [values, setValues] = React.useState<DataPermissionFormValues>(EMPTY_FORM_VALUES)
  const [baseline, setBaseline] = React.useState<DataPermissionFormValues>(EMPTY_FORM_VALUES)
  const [keyword, setKeyword] = React.useState('')
  const [onlyModified, setOnlyModified] = React.useState(false)
  const [collapsedGroups, setCollapsedGroups] = React.useState<ReadonlySet<number>>(() => new Set())
  const [collapsedRules, setCollapsedRules] = React.useState<ReadonlySet<number>>(() => new Set())
  const [openFieldGroups, setOpenFieldGroups] = React.useState<ReadonlySet<number>>(() => new Set())
  const [isSaving, setIsSaving] = React.useState(false)

  const seededRoleRef = React.useRef<string | null>(null)
  const baselineRef = React.useRef(baseline)
  baselineRef.current = baseline

  const query = useQuery({
    queryKey: roleKeys.dataPermission(role.id),
    queryFn: ({ signal }) => getRoleDataPermission(role.id, signal)
  })

  const depts = useQuery({
    queryKey: deptKeys.trees(),
    queryFn: ({ signal }) => getDeptTree(undefined, signal),
    enabled: canReadDepts
  })

  React.useEffect(() => {
    if (!query.data) return
    const roleId = String(role.id)
    if (seededRoleRef.current === roleId) return

    seededRoleRef.current = roleId
    const next = toDataPermissionFormValues(query.data)
    setValues(next)
    setBaseline(next)
  }, [query.data, role.id])

  React.useEffect(() => {
    if (discardVersion === 0) return
    setValues(baselineRef.current)
  }, [discardVersion])

  const dirtyCount = React.useMemo(() => countDataPermissionChanges(values, baseline), [values, baseline])

  React.useEffect(() => {
    onDirtyChange(dirtyCount > 0)
  }, [dirtyCount, onDirtyChange])

  const resources = query.data?.resources ?? EMPTY_RESOURCES
  const rules = query.data?.rules ?? EMPTY_RULES

  const groups = React.useMemo(
    () =>
      groupDataPermissionResources(resources, rules, keyword, onlyModified, values.fieldAccess, baseline.fieldAccess),
    [baseline.fieldAccess, resources, rules, keyword, onlyModified, values.fieldAccess]
  )

  const filtering = keyword.trim().length > 0 || onlyModified

  const deptTreeData = React.useMemo(() => toCheckableDeptNodes(depts.data ?? []), [depts.data])

  const scopeItems = React.useMemo(
    () =>
      DATA_SCOPE_OPTIONS.filter(option => option.value !== 5 || canReadDepts || values.dataScope === 5).map(option => ({
        value: String(option.value),
        label: option.label
      })),
    [canReadDepts, values.dataScope]
  )

  const readOnly = Boolean(role.isSystem) || !canUpdate
  const customScopeMissingDept = values.dataScope === 5 && values.deptIds.length === 0
  const canSave = !readOnly && dirtyCount > 0 && !customScopeMissingDept && !isSaving

  const toggleRule = (ruleId: number, checked: boolean) => {
    setValues(current => ({
      ...current,
      ruleIds: checked ? [...new Set([...current.ruleIds, ruleId])] : current.ruleIds.filter(item => item !== ruleId)
    }))
  }

  const setFieldAccess = (fieldId: number, access: DataFieldAccess) => {
    setValues(current => ({
      ...current,
      fieldAccess: { ...current.fieldAccess, [fieldId]: access }
    }))
  }

  const handleSave = async () => {
    if (!canSave) return

    setIsSaving(true)
    try {
      await updateRoleDataPermission(role.id, buildDataPermissionPayload(values, resources))
      setBaseline(values)
      toast.add({ title: '数据权限已保存', type: 'success' })
      void queryClient.invalidateQueries({ queryKey: roleKeys.all })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSaving(false)
    }
  }

  if (query.isPending) {
    return (
      <div className="flex flex-col gap-4 p-4 md:p-5">
        <Skeleton className="h-32 w-full rounded-lg" />
        <Skeleton className="h-20 w-full rounded-lg" />
        <Skeleton className="h-44 w-full rounded-lg" />
      </div>
    )
  }

  if (query.isError) {
    return <QueryState state="error" className="p-6" onRetry={() => void query.refetch()} />
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto">
        <div className="flex flex-col gap-4 p-4 md:p-5">
          <section className="overflow-hidden rounded-lg border">
            <header className="flex flex-wrap items-center justify-between gap-2 border-b bg-muted/20 px-4 py-3">
              <div className="flex items-center gap-2">
                <h3 className="text-sm font-medium">数据范围</h3>
                <DataScopeBadge scope={values.dataScope} />
              </div>
              {values.dataScope === 5 && (
                <span className="text-xs text-muted-foreground">已选 {values.deptIds.length} 个部门</span>
              )}
            </header>

            <div className="grid gap-3 p-4 sm:grid-cols-[minmax(0,260px)_minmax(0,1fr)] sm:items-start">
              <Select
                items={scopeItems}
                value={String(values.dataScope)}
                onValueChange={value =>
                  setValues(current => ({
                    ...current,
                    dataScope: Number(value) as DataPermissionFormValues['dataScope']
                  }))
                }
              >
                <SelectTrigger disabled={readOnly || isSaving} aria-label="数据范围">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent align="start" alignItemWithTrigger={false}>
                  <SelectGroup>
                    {scopeItems.map(item => (
                      <SelectItem key={item.value} value={item.value}>
                        {item.label}
                      </SelectItem>
                    ))}
                  </SelectGroup>
                </SelectContent>
              </Select>

              <p className="text-xs leading-relaxed text-muted-foreground sm:pt-2">
                数据范围决定角色能看到哪些数据行；自定义范围可指定部门。功能权限与字段权限相互独立，在本页一并保存。
              </p>
            </div>

            {values.dataScope === 5 && (
              <div className="flex flex-col gap-3 border-t p-4">
                {canReadDepts ? (
                  <CheckableTree
                    data={deptTreeData}
                    checkedKeys={values.deptIds}
                    onCheckedChange={keys => setValues(current => ({ ...current, deptIds: keys.map(String) }))}
                    checkStrictly={values.deptCheckStrictly}
                    loading={depts.isPending}
                    searchPlaceholder="搜索部门"
                    emptyText="未找到相关部门"
                    showSelectActions={!readOnly}
                    showExpandActions
                    readOnly={readOnly || isSaving}
                    toolbarExtra={
                      <RoleLinkageSwitch
                        checked={!values.deptCheckStrictly}
                        disabled={readOnly || isSaving}
                        onCheckedChange={checked => setValues(current => ({ ...current, deptCheckStrictly: !checked }))}
                      />
                    }
                  />
                ) : (
                  <p className="rounded-md border border-dashed px-3 py-6 text-center text-xs text-muted-foreground">
                    无部门查看权限，无法调整自定义部门
                  </p>
                )}

                {customScopeMissingDept && (
                  <p className="text-xs text-destructive">自定义数据范围下至少需要选择一个部门</p>
                )}
              </div>
            )}
          </section>

          <section className="flex flex-col gap-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <h3 className="text-sm font-medium">规则与字段</h3>
                <Badge variant="secondary" className="tabular-nums">
                  {groups.length}
                </Badge>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <InputGroup className="h-8 w-48">
                  <InputGroupAddon align="inline-start">
                    <Search className="size-3.5" />
                  </InputGroupAddon>
                  <InputGroupInput
                    aria-label="搜索资源、规则或字段"
                    placeholder="搜索资源、规则或字段"
                    value={keyword}
                    onChange={event => setKeyword(event.target.value)}
                    className="h-full text-xs"
                  />
                  {keyword && (
                    <InputGroupAddon align="inline-end">
                      <InputGroupButton
                        type="button"
                        size="icon-xs"
                        aria-label="清空搜索"
                        onClick={() => setKeyword('')}
                      >
                        <X className="size-3.5" />
                      </InputGroupButton>
                    </InputGroupAddon>
                  )}
                </InputGroup>

                <label className="flex cursor-pointer items-center gap-2 text-xs text-muted-foreground select-none">
                  <Checkbox
                    checked={onlyModified}
                    onCheckedChange={checked => setOnlyModified(Boolean(checked))}
                    aria-label="只看已修改"
                  />
                  只看已修改
                </label>
              </div>
            </div>

            {groups.length === 0 ? (
              <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed px-4 py-12 text-center">
                <p className="text-sm text-muted-foreground">
                  {keyword.trim() || onlyModified ? '没有匹配的数据规则或字段' : '暂无可配置的数据规则或字段'}
                </p>
                {keyword.trim() || onlyModified ? (
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => {
                      setKeyword('')
                      setOnlyModified(false)
                    }}
                  >
                    清除筛选
                  </Button>
                ) : canOpenMenu ? (
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => void navigate({ to: '/system/menu' })}
                  >
                    前往菜单管理配置
                  </Button>
                ) : null}
              </div>
            ) : (
              groups.map(group => {
                const collapsed = !filtering && collapsedGroups.has(group.id)
                const rulesOpen = filtering || !collapsedRules.has(group.id)
                const fieldsOpen = filtering || openFieldGroups.has(group.id)
                const changedCount =
                  group.rules.filter(rule => values.ruleIds.includes(rule.id) !== baseline.ruleIds.includes(rule.id))
                    .length +
                  group.fields.filter(
                    field => (values.fieldAccess[field.id] ?? 1) !== (baseline.fieldAccess[field.id] ?? 1)
                  ).length

                return (
                  <article key={group.id} className="overflow-hidden rounded-lg border">
                    <header className="flex flex-wrap items-center justify-between gap-2 border-b bg-muted/20 px-4 py-2.5">
                      <button
                        type="button"
                        aria-expanded={!collapsed}
                        aria-disabled={filtering || undefined}
                        onClick={() => {
                          if (!filtering) {
                            setCollapsedGroups(current => toggleId(current, group.id))
                          }
                        }}
                        className={cn(
                          'flex min-w-0 flex-wrap items-center gap-2 text-left',
                          filtering ? 'cursor-default' : 'cursor-pointer'
                        )}
                      >
                        {collapsed ? (
                          <ChevronRight className="size-4 shrink-0 text-muted-foreground" />
                        ) : (
                          <ChevronDown className="size-4 shrink-0 text-muted-foreground" />
                        )}
                        <h4 className="truncate text-sm font-medium">{group.name}</h4>
                        {group.disabled && <Badge variant="outline">已停用</Badge>}
                        {changedCount > 0 && (
                          <Badge variant="secondary" className="tabular-nums">
                            已修改 {changedCount}
                          </Badge>
                        )}
                        <span className="text-xs text-muted-foreground tabular-nums">
                          {group.rules.length} 条规则 · {group.fields.length} 个字段
                        </span>
                      </button>

                      {group.menuId !== null && canOpenMenu && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="xs"
                          onClick={() => void navigate({ to: '/system/menu', search: { id: String(group.menuId) } })}
                        >
                          <ExternalLink />
                          菜单节点
                        </Button>
                      )}
                    </header>

                    {!collapsed && (
                      <>
                        {group.rules.length > 0 && (
                          <div className="border-b">
                            <button
                              type="button"
                              aria-expanded={rulesOpen}
                              aria-disabled={filtering || undefined}
                              onClick={() => {
                                if (!filtering) {
                                  setCollapsedRules(current => toggleId(current, group.id))
                                }
                              }}
                              className="flex w-full items-center gap-1.5 px-4 pt-2.5 pb-1 text-xs font-medium text-muted-foreground hover:text-foreground"
                            >
                              {rulesOpen ? <ChevronDown className="size-3.5" /> : <ChevronRight className="size-3.5" />}
                              数据规则
                              <Badge variant="secondary" className="tabular-nums">
                                {group.rules.length}
                              </Badge>
                            </button>
                            {rulesOpen &&
                              group.rules.map(rule => {
                                const checked = values.ruleIds.includes(rule.id)
                                const ruleDisabled = readOnly || isSaving || (rule.status !== 1 && !checked)

                                return (
                                  <div
                                    key={rule.id}
                                    className="flex items-start gap-3 border-t px-4 py-2.5 first:border-t-0"
                                  >
                                    <Checkbox
                                      checked={checked}
                                      disabled={ruleDisabled}
                                      aria-label={rule.name}
                                      onCheckedChange={value => toggleRule(rule.id, Boolean(value))}
                                      className="mt-0.5"
                                    />
                                    <div className="min-w-0 flex-1">
                                      <div className="flex flex-wrap items-center gap-2">
                                        <span className="text-sm font-medium">{rule.name}</span>
                                        {rule.status !== 1 && <Badge variant="outline">已停用</Badge>}
                                      </div>
                                      <p className="mt-0.5 text-xs text-muted-foreground">{describeDataRule(rule)}</p>
                                    </div>
                                  </div>
                                )
                              })}
                          </div>
                        )}

                        {group.fields.length > 0 && (
                          <div>
                            <button
                              type="button"
                              aria-expanded={fieldsOpen}
                              aria-disabled={filtering || undefined}
                              onClick={() => {
                                if (!filtering) {
                                  setOpenFieldGroups(current => toggleId(current, group.id))
                                }
                              }}
                              className="flex w-full items-center gap-1.5 px-4 pt-2.5 pb-1 text-xs font-medium text-muted-foreground hover:text-foreground"
                            >
                              {fieldsOpen ? (
                                <ChevronDown className="size-3.5" />
                              ) : (
                                <ChevronRight className="size-3.5" />
                              )}
                              字段权限
                              <Badge variant="secondary" className="tabular-nums">
                                {group.fields.length}
                              </Badge>
                            </button>
                            {fieldsOpen &&
                              group.fields.map(field => (
                                <div
                                  key={field.id}
                                  className="flex items-center justify-between gap-3 border-t px-4 py-2 first:border-t-0"
                                >
                                  <div className="min-w-0">
                                    <div className="truncate text-sm">{field.fieldName}</div>
                                    <div className="truncate font-mono text-xs text-muted-foreground">
                                      {field.fieldKey}
                                    </div>
                                  </div>
                                  <Select
                                    items={FIELD_ACCESS_ITEMS}
                                    value={String(values.fieldAccess[field.id] ?? 1)}
                                    onValueChange={value => setFieldAccess(field.id, Number(value) as DataFieldAccess)}
                                  >
                                    <SelectTrigger size="sm" className="w-20 shrink-0" disabled={readOnly || isSaving}>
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
                              ))}
                          </div>
                        )}
                      </>
                    )}
                  </article>
                )
              })
            )}
          </section>
        </div>
      </div>

      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-t bg-muted/20 px-4 py-3">
        <span className={cn('text-xs', dirtyCount > 0 && !readOnly ? 'text-foreground' : 'text-muted-foreground')}>
          {readOnly
            ? role.isSystem
              ? '系统内置角色不可修改数据权限'
              : '当前账号无修改数据权限'
            : dirtyCount > 0
              ? `已修改 ${dirtyCount} 项`
              : '所有修改已保存'}
        </span>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={readOnly || dirtyCount === 0 || isSaving}
            onClick={() => setValues(baseline)}
          >
            <RotateCcw />
            放弃修改
          </Button>
          <Button type="button" size="sm" disabled={!canSave} onClick={() => void handleSave()}>
            {isSaving ? (
              <>
                <Spinner />
                保存中
              </>
            ) : (
              '保存'
            )}
          </Button>
        </div>
      </div>
    </div>
  )
}
