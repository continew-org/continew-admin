import { createFileRoute } from '@tanstack/react-router'

import { DataRuleList } from './-components/data-rule-list'

export const Route = createFileRoute('/(main)/(app)/system/data-rule')({
  component: DataRuleList
})
