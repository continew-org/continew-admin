import type { CheckableTreeNode } from '@/components/checkable-tree'
import type { DataResourceFieldResp, DataResourceResp, DataRuleResp } from '@/lib/api/data-rule'
import type { DeptResp } from '@/lib/api/dept'
import type {
  DataFieldAccess,
  DataScope,
  RoleDataPermissionResp,
  RoleDataPermissionUpdateReq,
  RoleResp
} from '@/lib/api/role'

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

export interface DataPermissionFormValues {
  dataScope: DataScope
  deptIds: string[]
  deptCheckStrictly: boolean
  ruleIds: number[]
  fieldAccess: Record<number, DataFieldAccess>
}

export function toDataPermissionFormValues(record: RoleDataPermissionResp | undefined): DataPermissionFormValues {
  return {
    dataScope: record?.dataScope ?? 1,
    deptIds: (record?.deptIds ?? []).map(String),
    deptCheckStrictly: Boolean(record?.deptCheckStrictly),
    ruleIds: (record?.ruleIds ?? []).map(Number),
    fieldAccess: Object.fromEntries((record?.fields ?? []).map(field => [field.resourceFieldId, field.access]))
  }
}

export function buildDataPermissionPayload(
  values: DataPermissionFormValues,
  resources: readonly DataResourceResp[]
): RoleDataPermissionUpdateReq {
  const fields = resources
    .flatMap(resource => resource.fields)
    .map(field => ({
      resourceFieldId: field.id,
      access: values.fieldAccess[field.id] ?? 1
    }))
    .filter(field => field.access !== 1)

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

function nonDefaultFieldAccess(access: Record<number, DataFieldAccess>): string {
  return Object.entries(access)
    .filter(([, value]) => value !== 1)
    .sort(([left], [right]) => Number(left) - Number(right))
    .map(([id, value]) => `${id}:${value}`)
    .join(',')
}

/** Counts the sections that differ; the save bar says "已修改 N 项" without listing every field. */
export function countDataPermissionChanges(
  current: DataPermissionFormValues,
  baseline: DataPermissionFormValues
): number {
  let count = 0
  if (current.dataScope !== baseline.dataScope) count += 1
  if (current.dataScope === 5) {
    if (sortedStrings(current.deptIds) !== sortedStrings(baseline.deptIds)) count += 1
    if (current.deptCheckStrictly !== baseline.deptCheckStrictly) count += 1
  }
  if (sortedNumbers(current.ruleIds) !== sortedNumbers(baseline.ruleIds)) count += 1
  if (nonDefaultFieldAccess(current.fieldAccess) !== nonDefaultFieldAccess(baseline.fieldAccess)) count += 1
  return count
}

export function toCheckableDeptNodes(nodes: DeptResp[]): CheckableTreeNode[] {
  return nodes.map(node => ({
    id: String(node.id),
    parentId: node.parentId ? String(node.parentId) : null,
    label: node.name,
    children: node.children?.length ? toCheckableDeptNodes(node.children) : undefined
  }))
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
      name: orphan[0]?.resourceName ?? `资源 ${resourceId}`,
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
        ? group.fields.filter(field => (fieldAccess[field.id] ?? 1) !== (baselineFieldAccess[field.id] ?? 1))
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
