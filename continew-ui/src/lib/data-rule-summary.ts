import {
  DATA_RULE_OPERATOR_KEYS,
  DATA_VALUE_SOURCE_KEYS,
  type DataRuleConditionResp,
  type DataRuleResp,
  VALUE_IGNORED_OPERATORS
} from '@/lib/api/data-rule'
import type { Translator } from '@/lib/i18n/messages'

export function describeDataRuleCondition(condition: DataRuleConditionResp, t: Translator) {
  const operator = t(DATA_RULE_OPERATOR_KEYS[condition.operator])
  if (VALUE_IGNORED_OPERATORS.has(condition.operator)) {
    return `${condition.fieldName} ${operator}`
  }
  const value =
    condition.valueSource === 'FIXED'
      ? t('dataRule.valueLiteral', { value: condition.value ?? '' })
      : t(DATA_VALUE_SOURCE_KEYS[condition.valueSource])
  return `${condition.fieldName} ${operator} ${value}`
}

/** Renders a rule as "field operator value", joining conditions with and/or. */
export function describeDataRule(rule: DataRuleResp, t: Translator) {
  if (!rule.conditions.length) {
    return t('dataRule.noConditions')
  }
  return rule.conditions
    .map((condition, index) => {
      const text = describeDataRuleCondition(condition, t)
      if (index === 0) {
        return text
      }
      return `${condition.logic === 'AND' ? t('dataRule.logicAnd') : t('dataRule.logicOr')} ${text}`
    })
    .join(' ')
}
