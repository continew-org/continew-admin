import { http, type Query } from '@/lib/http'

export interface CategoryResp {
  id: string | number
  parentId: string | number | null
  name: string
  sort: number
  status: 1 | 2
  description: string | null
  coverUrl: string | null
  createUserString?: string | null
  createTime?: string | null
  updateUserString?: string | null
  updateTime?: string | null
  children?: CategoryResp[]
}

export interface CategoryQuery {
  status?: number
}

export interface CategoryReq {
  parentId: string | number
  name: string
  sort: number
  status: 1 | 2
  description?: string | null
  coverUrl?: string | null
}

export function getCategoryTree(query?: CategoryQuery, signal?: AbortSignal) {
  return http.get<CategoryResp[]>('/system/category/tree', { query: query as Query, signal })
}

export function getCategory(id: string | number, signal?: AbortSignal) {
  return http.get<CategoryResp>(`/system/category/${id}`, { signal })
}

export function createCategory(body: CategoryReq) {
  return http.post<{ id: string | number }>('/system/category', body)
}

export function updateCategory(id: string | number, body: CategoryReq) {
  return http.put<void>(`/system/category/${id}`, body)
}

export function deleteCategories(ids: Array<string | number>) {
  return http.del<void>('/system/category', { body: { ids } })
}

export function deleteCategory(id: string | number) {
  return deleteCategories([id])
}

export { categoryKeys } from '@/lib/query-keys'
