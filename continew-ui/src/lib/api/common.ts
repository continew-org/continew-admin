import type { Locale } from '@/lib/i18n/locale'
import { http } from '@/lib/http'

export interface LabelValueResp<T = string> {
  label: string
  value: T
  disabled?: boolean
}

export interface FileUploadResp {
  id: string | number
  url: string
  thUrl?: string
  metadata?: Record<string, unknown>
}

/** Fetches dictionary items by dict code: `GET /system/common/dict/{code}` */
export function listDict(code: string, locale: Locale, signal?: AbortSignal) {
  return http.get<LabelValueResp[]>(`/system/common/dict/${code}`, { signal, query: { locale } })
}

/** Fetches the registered account types a client can serve: `GET /system/common/account-type` */
export function listAccountType(signal?: AbortSignal) {
  return http.get<LabelValueResp<string>[]>('/system/common/account-type', { signal })
}

/** Uploads a file: `POST /system/common/file` */
export function uploadFile(file: File, parentPath = '/') {
  const formData = new FormData()
  formData.append('file', file)
  return http.post<FileUploadResp>('/system/common/file', formData, {
    query: { parentPath }
  })
}

/** Fetches public site option dict: `GET /system/common/dict/option/site` */
export function listSiteOptionDict(signal?: AbortSignal) {
  return http.get<LabelValueResp<string>[]>('/system/common/dict/option/site', { signal })
}
