import { http } from '@/lib/http'

import type { PageResp } from './types'

export interface OrderItemResp {
  id: string | number
  productName: string
  quantity: number
  price: number
  sort: number
}

export interface OrderResp {
  id: string | number
  orderNo: string
  customerName: string
  orderTime: string
  amount: number
  status: 1 | 2
  createUserString?: string | null
  createTime?: string | null
}

export interface OrderDetailResp extends OrderResp {
  items: OrderItemResp[]
  updateUserString?: string | null
  updateTime?: string | null
}

export type OrderPageQuery = {
  page: number
  size: number
  keyword?: string
  status?: number
  sort?: string
}

export interface OrderItemReq {
  id?: string | number | null
  productName: string
  quantity: number
  price: number
}

export interface OrderReq {
  orderNo: string
  customerName: string
  orderTime: string
  amount: number
  status: 1 | 2
  items: OrderItemReq[]
}

export function listOrders(query: OrderPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<OrderResp>>('/system/order', { query, signal })
}

export function getOrder(id: string | number, signal?: AbortSignal) {
  return http.get<OrderDetailResp>(`/system/order/${id}`, { signal })
}

export function createOrder(body: OrderReq) {
  return http.post('/system/order', body)
}

export function updateOrder(id: string | number, body: OrderReq) {
  return http.put(`/system/order/${id}`, body)
}

export function deleteOrder(id: string | number) {
  return http.del('/system/order', { body: { ids: [id] } })
}

export { orderKeys } from '@/lib/query-keys'
