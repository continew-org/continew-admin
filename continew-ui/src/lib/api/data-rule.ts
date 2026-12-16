import { http } from '@/lib/http'
import type { LabelKey } from '@/lib/i18n/messages'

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
/** 1: enabled, 2: disabled */
export type DataRuleStatus = 1 | 2

export const DATA_RULE_OPERATOR_KEYS: Readonly<Record<DataRuleOperator, LabelKey>> = {
  EQ: 'dataRule.operatorEq',
  NE: 'dataRule.operatorNe',
  GT: 'dataRule.operatorGt',
  GE: 'dataRule.operatorGe',
  LT: 'dataRule.operatorLt',
  LE: 'dataRule.operatorLe',
  LIKE: 'dataRule.operatorLike',
  NOT_LIKE: 'dataRule.operatorNotLike',
  IN: 'dataRule.operatorIn',
  NOT_IN: 'dataRule.operatorNotIn',
  IS_NULL: 'dataRule.operatorIsNull',
  IS_NOT_NULL: 'dataRule.operatorIsNotNull'
}

export const DATA_RULE_OPERATOR_OPTIONS = (
  Object.entries(DATA_RULE_OPERATOR_KEYS) as Array<[DataRuleOperator, LabelKey]>
).map(([value, labelKey]) => ({ value, labelKey }))

export const DATA_VALUE_SOURCE_KEYS: Readonly<Record<DataValueSource, LabelKey>> = {
  FIXED: 'dataRule.valueSourceFixed',
  CURRENT_USER: 'dataRule.valueSourceCurrentUser',
  CURRENT_DEPT: 'dataRule.valueSourceCurrentDept',
  CURRENT_ROLE: 'dataRule.valueSourceCurrentRole'
}

export const DATA_VALUE_SOURCE_OPTIONS = (Object.entries(DATA_VALUE_SOURCE_KEYS) as Array<[DataValueSource, LabelKey]>)
  .filter(([value]) => value !== 'FIXED')
  .map(([value, labelKey]) => ({ value, labelKey }))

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
  /** Whether the column stores ciphertext and only supports equality operators with fixed values. */
  encrypted?: boolean
  /** Whether the field may be configured read-write; system-maintained fields are false. */
  writable?: boolean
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
