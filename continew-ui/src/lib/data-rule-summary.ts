import {
  DATA_RULE_OPERATOR_MAP,
  DATA_VALUE_SOURCE_MAP,
  type DataRuleConditionResp,
  type DataRuleResp,
  VALUE_IGNORED_OPERATORS
} from '@/lib/api/data-rule'

export function describeDataRuleCondition(condition: DataRuleConditionResp) {
  const operator = DATA_RULE_OPERATOR_MAP[condition.operator]
  if (VALUE_IGNORED_OPERATORS.has(condition.operator)) {
    return `${condition.fieldName} ${operator}`
  }
  const value =
    condition.valueSource === 'FIXED' ? `「${condition.value ?? ''}」` : DATA_VALUE_SOURCE_MAP[condition.valueSource]
  return `${condition.fieldName} ${operator} ${value}`
}

/** Renders a rule as "field operator value", joining conditions with 且/或. */
export function describeDataRule(rule: DataRuleResp) {
  if (!rule.conditions.length) {
    return '无附加条件'
  }
  return rule.conditions
    .map((condition, index) => {
      const text = describeDataRuleCondition(condition)
      if (index === 0) {
        return text
      }
      return `${condition.logic === 'AND' ? '且' : '或'} ${text}`
    })
    .join(' ')
}
