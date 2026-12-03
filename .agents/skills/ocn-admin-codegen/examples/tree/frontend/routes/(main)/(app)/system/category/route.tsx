import { createFileRoute } from '@tanstack/react-router'

import { CategoryList } from './-components/category-list'

export const Route = createFileRoute('/(main)/(app)/system/category')({
  component: CategoryList
})
