import type { CheckableTreeNode } from '@/components/checkable-tree'
import type { DataResourceFieldResp, DataResourceResp, DataRuleResp } from '@/lib/api/data-rule'
import type { DeptResp } from '@/lib/api/dept'
import type {
  DataFieldAccess,
  DataScope,
  RoleDataPermissionResp,
  RoleDataPermissionUpdateReq,
  RolePermissionResp,
  RoleResp
} from '@/lib/api/role'
import { withAncestorKeys } from '@/lib/tree-check'
import { buildTreeIndex } from '@/lib/tree-index'

export const ROLE_TABS = ['overview', 'permission', 'data', 'members'] as const

export type RoleTab = (typeof ROLE_TABS)[number]

export function normalizeRoleTab(value: unknown): RoleTab {
  return ROLE_TABS.includes(value as RoleTab) ? (value as RoleTab) : 'overview'
}

/** Matches the sidebar search against the three fields a user can plausibly remember. */
export function filterRoles(roles: readonly RoleResp[], keyword: string): RoleResp[] {
  const normalized = keyword.trim().toLowerCase()
  if (!normalized) return [...roles]

  return roles.filter(role =>
    [role.name, role.code, role.description ?? ''].some(value => value.toLowerCase().includes(normalized))
  )
}

/** The neighbor a deleted role hands its selection to; null when it was the only one. */
export function pickFallbackRoleId(roles: readonly RoleResp[], removedId: string | number): string | null {
  if (roles.length === 0) return null

  const index = roles.findIndex(role => String(role.id) === String(removedId))
  if (index === -1) return String(roles[0].id)

  const next = roles[index + 1] ?? roles[index - 1]
  return next ? String(next.id) : null
}

function toPermissionTreeNodes(nodes: readonly RolePermissionResp[]): CheckableTreeNode[] {
  return nodes.map(node => ({
    id: String(node.id),
    parentId: node.parentId ? String(node.parentId) : null,
    label: node.title,
    children: node.children?.length ? toPermissionTreeNodes(node.children) : undefined
  }))
}

/** Cascade saves include missing ancestors; independent mode persists only the selected ids. */
export function resolveRolePermissionMenuIds(
  nodes: readonly RolePermissionResp[],
  selectedMenuIds: readonly (string | number)[],
  menuCheckStrictly: boolean
): string[] {
  const selected = [...new Set(selectedMenuIds.map(String))]
  if (menuCheckStrictly) return selected

  return withAncestorKeys(buildTreeIndex(toPermissionTreeNodes(nodes)), selected)
}

export interface DataPermissionFormValues {
  dataScope: DataScope
  deptIds: string[]
  deptCheckStrictly: boolean
  ruleIds: number[]
  fieldAccess: Record<number, DataFieldAccess>
}

/** 系统维护字段不可配置读写，默认只读；可写字段默认读写。 */
export function defaultFieldAccess(field: Pick<DataResourceFieldResp, 'writable'>): DataFieldAccess {
  return field.writable === false ? 2 : 1
}

export function resolveFieldAccess(
  field: Pick<DataResourceFieldResp, 'id' | 'writable'>,
  fieldAccess: Readonly<Record<number, DataFieldAccess>>
): DataFieldAccess {
  const access = fieldAccess[field.id] ?? defaultFieldAccess(field)
  return field.writable === false && access === 1 ? 2 : access
}

export function toDataPermissionFormValues(record: RoleDataPermissionResp | undefined): DataPermissionFormValues {
  return {
    dataScope: record?.dataScope ?? 1,
    deptIds: (record?.deptIds ?? []).map(String),
    deptCheckStrictly: Boolean(record?.deptCheckStrictly),
    ruleIds: (record?.ruleIds ?? []).map(Number),
    fieldAccess: Object.fromEntries(
      (record?.fields ?? []).map(field => {
        const access = field.writable === false && field.access === 1 ? 2 : field.access
        return [field.resourceFieldId, access]
      })
    )
  }
}

const fieldIndexCache = new WeakMap<readonly DataResourceResp[], ReadonlyMap<number, DataResourceFieldResp>>()

function getFieldIndex(resources: readonly DataResourceResp[]): ReadonlyMap<number, DataResourceFieldResp> {
  let index = fieldIndexCache.get(resources)
  if (!index) {
    const fields = new Map<number, DataResourceFieldResp>()
    for (const resource of resources) {
      for (const field of resource.fields) {
        fields.set(field.id, field)
      }
    }
    index = fields
    fieldIndexCache.set(resources, index)
  }
  return index
}

export function normalizeDataPermissionFormValues(
  values: DataPermissionFormValues,
  resources: readonly DataResourceResp[]
): DataPermissionFormValues {
  const fields = getFieldIndex(resources)

  const fieldAccess: Record<number, DataFieldAccess> = {}
  for (const field of fields.values()) {
    const access = resolveFieldAccess(field, values.fieldAccess)
    if (access !== defaultFieldAccess(field)) {
      fieldAccess[field.id] = access
    }
  }

  return {
    dataScope: values.dataScope,
    deptIds: values.dataScope === 5 ? [...new Set(values.deptIds.map(String))] : [],
    deptCheckStrictly: values.dataScope === 5 ? values.deptCheckStrictly : false,
    ruleIds: [...new Set(values.ruleIds.map(Number))],
    fieldAccess
  }
}

export function toDataPermissionFormValuesFromPayload(
  payload: RoleDataPermissionUpdateReq,
  resources: readonly DataResourceResp[]
): DataPermissionFormValues {
  const fieldAccess: Record<number, DataFieldAccess> = Object.fromEntries(
    payload.fields.map(field => [field.resourceFieldId, field.access])
  )

  return normalizeDataPermissionFormValues(
    {
      dataScope: payload.dataScope,
      deptIds: (payload.deptIds ?? []).map(String),
      deptCheckStrictly: Boolean(payload.deptCheckStrictly),
      ruleIds: payload.ruleIds.map(Number),
      fieldAccess
    },
    resources
  )
}

export function buildDataPermissionPayload(
  values: DataPermissionFormValues,
  resources: readonly DataResourceResp[]
): RoleDataPermissionUpdateReq {
  const fields = resources.flatMap(resource =>
    resource.fields.flatMap(field => {
      const access = resolveFieldAccess(field, values.fieldAccess)
      return access === defaultFieldAccess(field) ? [] : [{ resourceFieldId: field.id, access }]
    })
  )

  return {
    dataScope: values.dataScope,
    deptIds: values.dataScope === 5 ? [...new Set(values.deptIds)] : [],
    deptCheckStrictly: values.dataScope === 5 ? values.deptCheckStrictly : false,
    ruleIds: [...new Set(values.ruleIds)],
    fields
  }
}

function sortedNumbers(values: readonly number[]): string {
  return [...values]
    .map(Number)
    .sort((a, b) => a - b)
    .join(',')
}

function sortedStrings(values: readonly string[]): string {
  return [...values].sort().join(',')
}

function comparableFieldAccess(
  id: number,
  access: Readonly<Record<number, DataFieldAccess>>,
  fields?: ReadonlyMap<number, DataResourceFieldResp>
): DataFieldAccess {
  const field = fields?.get(id)
  if (field) return resolveFieldAccess(field, access)

  const raw = access[id]
  return raw === undefined || raw === 1 ? 1 : raw
}

function hasSameFieldAccess(
  current: Readonly<Record<number, DataFieldAccess>>,
  baseline: Readonly<Record<number, DataFieldAccess>>,
  resources?: readonly DataResourceResp[]
): boolean {
  if (current === baseline) return true

  const fields = resources ? getFieldIndex(resources) : undefined
  const ids = new Set<number>([...Object.keys(current).map(Number), ...Object.keys(baseline).map(Number)])
  for (const id of ids) {
    if (comparableFieldAccess(id, current, fields) !== comparableFieldAccess(id, baseline, fields)) return false
  }
  return true
}

/** Counts differing sections; the save bar shows the count without listing every field. */
export function countDataPermissionChanges(
  current: DataPermissionFormValues,
  baseline: DataPermissionFormValues,
  resources?: readonly DataResourceResp[]
): number {
  let count = 0
  if (current.dataScope !== baseline.dataScope) count += 1
  if (current.dataScope === 5) {
    if (sortedStrings(current.deptIds) !== sortedStrings(baseline.deptIds)) count += 1
    if (current.deptCheckStrictly !== baseline.deptCheckStrictly) count += 1
  }
  if (sortedNumbers(current.ruleIds) !== sortedNumbers(baseline.ruleIds)) count += 1
  if (!hasSameFieldAccess(current.fieldAccess, baseline.fieldAccess, resources)) {
    count += 1
  }
  return count
}

/** Mirrors the server read model after a successful save, before the refetch settles. */
export function mergeSavedDataPermission(
  current: RoleDataPermissionResp,
  payload: RoleDataPermissionUpdateReq
): RoleDataPermissionResp {
  const resources = current.resources
  const values = toDataPermissionFormValuesFromPayload(payload, resources)
  const fields = [...getFieldIndex(resources).values()].map(field => ({
    resourceFieldId: field.id,
    fieldKey: field.fieldKey,
    fieldName: field.fieldName,
    writable: field.writable,
    maskType: field.maskType,
    access: resolveFieldAccess(field, values.fieldAccess)
  }))

  return {
    ...current,
    dataScope: values.dataScope,
    deptIds: values.deptIds,
    deptCheckStrictly: values.deptCheckStrictly,
    ruleIds: values.ruleIds,
    fields
  }
}

export function toCheckableDeptNodes(nodes: readonly DeptResp[]): CheckableTreeNode[] {
  return nodes.map(node => ({
    id: String(node.id),
    parentId: node.parentId ? String(node.parentId) : null,
    label: node.name,
    disabled: node.navigationOnly || undefined,
    children: node.children?.length ? toCheckableDeptNodes(node.children) : undefined
  }))
}

export function hasMissingCustomScopeDept(values: Pick<DataPermissionFormValues, 'dataScope' | 'deptIds'>): boolean {
  return values.dataScope === 5 && values.deptIds.length === 0
}

export interface DataPermissionResourceGroup {
  readonly id: number
  readonly name: string
  readonly menuId: number | null
  readonly disabled: boolean
  readonly rules: DataRuleResp[]
  readonly fields: DataResourceFieldResp[]
}

export function groupDataPermissionResources(
  resources: readonly DataResourceResp[],
  rules: readonly DataRuleResp[],
  keyword: string,
  onlyModified: boolean,
  fieldAccess: Record<number, DataFieldAccess>,
  baselineFieldAccess: Record<number, DataFieldAccess> = {}
): DataPermissionResourceGroup[] {
  const groups = new Map<number, DataPermissionResourceGroup>()

  for (const resource of resources) {
    groups.set(resource.id, {
      id: resource.id,
      name: resource.name,
      menuId: resource.menuId,
      disabled: resource.status !== 1,
      rules: [],
      fields: resource.fields
    })
  }

  const orphanRules = new Map<number, DataRuleResp[]>()
  for (const rule of rules) {
    const group = groups.get(rule.resourceId)
    if (group) {
      group.rules.push(rule)
    } else {
      orphanRules.set(rule.resourceId, [...(orphanRules.get(rule.resourceId) ?? []), rule])
    }
  }

  // Rules can outlive a removed resource row; keep them visible so the binding is not silent.
  for (const [resourceId, orphan] of orphanRules) {
    groups.set(resourceId, {
      id: resourceId,
      name: orphan[0]?.resourceName ?? `#${resourceId}`,
      menuId: null,
      disabled: true,
      rules: orphan,
      fields: []
    })
  }

  const normalized = keyword.trim().toLowerCase()

  return Array.from(groups.values())
    .map(group => ({
      ...group,
      fields: onlyModified
        ? group.fields.filter(
            field => resolveFieldAccess(field, fieldAccess) !== resolveFieldAccess(field, baselineFieldAccess)
          )
        : group.fields
    }))
    .filter(group => group.rules.length > 0 || group.fields.length > 0)
    .filter(group => {
      if (!normalized) return true
      return (
        group.name.toLowerCase().includes(normalized) ||
        group.rules.some(rule => rule.name.toLowerCase().includes(normalized)) ||
        group.fields.some(
          field =>
            field.fieldKey.toLowerCase().includes(normalized) || field.fieldName.toLowerCase().includes(normalized)
        )
      )
    })
}
