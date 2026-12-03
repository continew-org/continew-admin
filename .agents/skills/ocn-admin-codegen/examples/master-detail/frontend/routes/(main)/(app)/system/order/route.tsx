import { createFileRoute } from '@tanstack/react-router'

import { OrderList } from './-components/order-list'

export const Route = createFileRoute('/(main)/(app)/system/order')({
  component: OrderList
})
