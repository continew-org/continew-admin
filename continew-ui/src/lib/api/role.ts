import { http, type Query } from '@/lib/http'
import type { DataResourceResp, DataRuleResp } from '@/lib/api/data-rule'
import type { DeptResp } from '@/lib/api/dept'
import type { PageResp } from '@/lib/api/types'
import type { LabelKey } from '@/lib/i18n/messages'

/**
 * `DataScopeEnum`:
 * 1: all data (ALL)
 * 2: this department and its descendants (DEPT_AND_CHILD)
 * 3: this department (DEPT)
 * 4: own records (SELF)
 * 5: selected departments (CUSTOM)
 */
export type DataScope = 1 | 2 | 3 | 4 | 5

export const DATA_SCOPE_OPTIONS = [
  { value: 1 as const, labelKey: 'role.allScope' },
  { value: 2 as const, labelKey: 'role.descendantScope' },
  { value: 3 as const, labelKey: 'role.departmentScope' },
  { value: 4 as const, labelKey: 'role.selfScope' },
  { value: 5 as const, labelKey: 'role.customScope' }
] as const

export const DATA_SCOPE_KEYS = {
  1: 'role.allData',
  2: 'role.descendantData',
  3: 'role.departmentData',
  4: 'role.selfData',
  5: 'role.customData'
} as const satisfies Record<DataScope, string>

/** One row of `GET /system/role` or `GET /system/role/list`. */
export interface RoleResp {
  id: string | number
  name: string
  code: string
  dataScope: DataScope
  sort: number
  isSystem: boolean
  description: string | null
  createUserString?: string | null
  createTime?: string | null
  updateUserString?: string | null
  updateTime?: string | null
  disabled?: boolean
}

/** Full record of `GET /system/role/{id}`. */
export interface RoleDetailResp extends RoleResp {
  menuCheckStrictly: boolean
  deptCheckStrictly: boolean
  menuIds: Array<string | number>
  deptIds: Array<string | number>
}

/** Query parameters for `GET /system/role/list`. */
export interface RoleQuery {
  sort?: string
  description?: string
  excludeRoleCodes?: string[]
}

export type RolePageQuery = RoleQuery

/** Payload for `POST /system/role` and `PUT /system/role/{id}`. */
export interface RoleReq {
  name: string
  code: string
  sort: number
  description?: string | null
}

/** Tree node of `GET /system/role/permission/tree`. */
export interface RolePermissionResp {
  id: string | number
  title: string
  parentId: string | number | null
  /** 1: directory, 2: menu, 3: button */
  type: number | string
  permission: string | null
  children?: RolePermissionResp[]
}

/** Payload for `PUT /system/role/{id}/permission`. */
export interface RolePermissionUpdateReq {
  roleId: string | number
  menuIds: Array<string | number>
  menuCheckStrictly: boolean
}

/** One row of `GET /system/role/{id}/user`. */
export interface RoleUserResp {
  /** User-role relation record ID (used when unassigning) */
  id: string | number
  roleId: string | number
  userId: string | number
  username: string
  nickname: string
  gender?: number
  status?: number
  isSystem?: boolean
  description?: string | null
  deptId?: string | number | null
  deptName?: string | null
  roleIds?: Array<string | number>
  roleNames?: string[]
}

/** Query parameters for `GET /system/role/{id}/user`. */
export interface RoleUserPageQuery {
  page?: number
  size?: number
  sort?: string
  description?: string
}

/** A role option from `GET /system/role/dict`. */
export interface RoleDictResp {
  label: string
  value: string | number
}

/** Every role from `GET /system/role/list`. */
export function listRoles(query?: RoleQuery, signal?: AbortSignal) {
  return http.get<RoleResp[]>('/system/role/list', {
    query: query as Query,
    signal
  })
}

/** Role picker options without requiring the role management list permission. */
export function listRoleDict(signal?: AbortSignal) {
  return http.get<RoleDictResp[]>('/system/role/dict', { signal })
}

/** Fetches a single role with its full menuIds and deptIds. */
export function getRole(id: string | number, signal?: AbortSignal) {
  return http.get<RoleDetailResp>(`/system/role/${id}`, { signal })
}

export function createRole(body: RoleReq) {
  return http.post<{ id: string | number }>('/system/role', body)
}

export function updateRole(id: string | number, body: RoleReq) {
  return http.put<void>(`/system/role/${id}`, body)
}

/** Batch deletes roles. The backend accepts `{ ids: List<Long> }`. */
export function deleteRoles(ids: Array<string | number>) {
  return http.del<void>('/system/role', { body: { ids } })
}

export function deleteRole(id: string | number) {
  return deleteRoles([id])
}

/** Fetches the full functional permissions tree for authorization. */
export function listRolePermissionTree(signal?: AbortSignal) {
  return http.get<RolePermissionResp[]>('/system/role/permission/tree', { signal })
}

/** Updates functional menu permissions for a role. */
export function updateRolePermission(id: string | number, body: RolePermissionUpdateReq) {
  return http.put<void>(`/system/role/${id}/permission`, body)
}

/** Paginated list of users assigned to this role. */
export function listRoleUsers(id: string | number, query?: RoleUserPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<RoleUserResp>>(`/system/role/${id}/user`, {
    query: query as Query,
    signal
  })
}

/** User IDs already assigned to this role. */
export function listRoleUserIds(id: string | number, signal?: AbortSignal) {
  return http.get<Array<string | number>>(`/system/role/${id}/user/id`, { signal })
}

/** Assigns users to this role in bulk. */
export function assignRoleToUsers(id: string | number, userIds: Array<string | number>) {
  return http.post<void>(`/system/role/${id}/user`, userIds)
}

/** Unassigns users from this role in bulk by user_role relation IDs. */
export function unassignRoleFromUsers(userRoleIds: Array<string | number>) {
  return http.del<void>('/system/role/user', { body: userRoleIds })
}

/** Field access: 1 read-write, 2 read-only, 3 masked, 4 hidden. */
export type DataFieldAccess = 1 | 2 | 3 | 4

export const DATA_FIELD_ACCESS_OPTIONS: ReadonlyArray<{
  readonly value: DataFieldAccess
  readonly labelKey: LabelKey
}> = [
  { value: 1, labelKey: 'dataRule.fieldAccessReadWrite' },
  { value: 2, labelKey: 'dataRule.fieldAccessReadOnly' },
  { value: 3, labelKey: 'dataRule.fieldAccessMask' },
  { value: 4, labelKey: 'dataRule.fieldAccessHidden' }
]

/** One field policy already bound to the role. */
export interface RoleDataFieldResp {
  resourceFieldId: number
  fieldKey: string
  fieldName: string
  writable?: boolean
  maskType: string
  access: DataFieldAccess
}

/** Everything the role data-permission panel renders. */
export interface RoleDataPermissionResp {
  dataScope: DataScope
  deptIds: Array<string | number>
  deptCheckStrictly: boolean
  resources: DataResourceResp[]
  rules: DataRuleResp[]
  ruleIds: number[]
  fields: RoleDataFieldResp[]
}

/** Payload for `PUT /system/role/{id}/dataPermission`; one request saves scope, rules and fields. */
export interface RoleDataPermissionUpdateReq {
  dataScope: DataScope
  deptIds?: Array<string | number>
  deptCheckStrictly?: boolean
  ruleIds: number[]
  fields: Array<{ resourceFieldId: number; access: DataFieldAccess }>
}

/** Fetches rows, rules and field policies bound to one role. */
export function getRoleDataPermission(id: string | number, signal?: AbortSignal) {
  return http.get<RoleDataPermissionResp>(`/system/role/${id}/dataPermission`, { signal })
}

/** Departments selectable while configuring a role's custom data scope. */
export function getRoleDeptTree(signal?: AbortSignal) {
  return http.get<DeptResp[]>('/system/role/dept/tree', { signal })
}

/** Replaces the role's data rules and field policies. */
export function updateRoleDataPermission(id: string | number, body: RoleDataPermissionUpdateReq) {
  return http.put<void>(`/system/role/${id}/dataPermission`, body)
}

export { roleKeys } from '@/lib/query-keys'
