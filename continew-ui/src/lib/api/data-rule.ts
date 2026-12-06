import { http } from '@/lib/http'

export type DataValueType = 'STRING' | 'NUMBER' | 'DATE'

export type DataRuleOperator =
  | 'EQ'
  | 'NE'
  | 'GT'
  | 'GE'
  | 'LT'
  | 'LE'
  | 'LIKE'
  | 'NOT_LIKE'
  | 'IN'
  | 'NOT_IN'
  | 'IS_NULL'
  | 'IS_NOT_NULL'

export type DataValueSource = 'FIXED' | 'CURRENT_USER' | 'CURRENT_DEPT' | 'CURRENT_ROLE'
export type DataRuleLogic = 'AND' | 'OR'
/** 1: 启用，2: 禁用 */
export type DataRuleStatus = 1 | 2

export const DATA_RULE_OPERATOR_MAP: Readonly<Record<DataRuleOperator, string>> = {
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

export const DATA_RULE_OPERATOR_OPTIONS = (
  Object.entries(DATA_RULE_OPERATOR_MAP) as Array<[DataRuleOperator, string]>
).map(([value, label]) => ({ value, label }))

export const DATA_VALUE_SOURCE_MAP: Readonly<Record<DataValueSource, string>> = {
  FIXED: '',
  CURRENT_USER: '当前用户',
  CURRENT_DEPT: '当前部门',
  CURRENT_ROLE: '当前角色'
}

export const DATA_VALUE_SOURCE_OPTIONS = (Object.entries(DATA_VALUE_SOURCE_MAP) as Array<[DataValueSource, string]>)
  .filter(([value]) => value !== 'FIXED')
  .map(([value, label]) => ({ value, label }))

export const DATA_VALUE_TYPE_MAP: Readonly<Record<DataValueType, string>> = {
  STRING: '文本',
  NUMBER: '数字',
  DATE: '日期'
}

/** Operators that take no condition value. */
export const VALUE_IGNORED_OPERATORS: ReadonlySet<DataRuleOperator> = new Set(['IS_NULL', 'IS_NOT_NULL'])

/** One field registered under a data resource. */
export interface DataResourceFieldResp {
  id: number
  fieldKey: string
  fieldName: string
  valueType: DataValueType
  /** Comma-separated operators allowed on this field; null or empty means all. */
  operators: string | null
  maskType: string
  sort: number
}

/** One data resource with its registered fields. */
export interface DataResourceResp {
  id: number
  resourceKey: string
  name: string
  /** Menu node that hosts this resource's data rules; null means no menu entry. */
  menuId: number | null
  description: string | null
  adminExempt: boolean
  status: 1 | 2
  sort: number
  fields: DataResourceFieldResp[]
}

/** One condition of a data rule, used to describe what the rule filters. */
export interface DataRuleConditionResp {
  id: number
  fieldKey: string
  fieldName: string
  operator: DataRuleOperator
  valueType: DataValueType
  valueSource: DataValueSource
  value: string | null
  logic: DataRuleLogic
  sort: number
}

/** One data rule that can be bound to a role. */
export interface DataRuleResp {
  id: number
  resourceId: number
  resourceKey: string
  resourceName: string
  name: string
  description: string | null
  status: DataRuleStatus
  sort: number
  conditions: DataRuleConditionResp[]
}

export interface DataRuleConditionReq {
  fieldKey: string
  operator: DataRuleOperator
  valueType: DataValueType
  valueSource: DataValueSource
  value?: string
  logic?: DataRuleLogic
}

/** Payload for `POST /system/data/rule` and `PUT /system/data/rule/{id}`. */
export interface DataRuleReq {
  resourceId: number
  name: string
  description?: string | null
  status: DataRuleStatus
  conditions: DataRuleConditionReq[]
}

/** Lists resources and their fields. */
export function listDataResources(signal?: AbortSignal) {
  return http.get<DataResourceResp[]>('/system/data/resource', { signal })
}

/** Lists enabled rules, optionally narrowed to one resource. */
export function listDataRules(resourceId?: number, signal?: AbortSignal) {
  return http.get<DataRuleResp[]>('/system/data/rule', {
    query: resourceId === undefined ? undefined : { resourceId },
    signal
  })
}

/** Fetches one rule with its conditions. */
export function getDataRule(id: string | number, signal?: AbortSignal) {
  return http.get<DataRuleResp>(`/system/data/rule/${id}`, { signal })
}

export function createDataRule(body: DataRuleReq) {
  return http.post<string | number>('/system/data/rule', body)
}

export function updateDataRule(id: string | number, body: DataRuleReq) {
  return http.put<void>(`/system/data/rule/${id}`, body)
}

export function deleteDataRules(ids: Array<string | number>) {
  return http.del<void>('/system/data/rule', { body: ids })
}
