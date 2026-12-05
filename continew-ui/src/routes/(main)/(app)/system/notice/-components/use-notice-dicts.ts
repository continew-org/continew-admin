import * as React from 'react'

import { useQuery } from '@tanstack/react-query'

import { useI18n } from '@/lib/i18n'
import type { LabelKey, Translator } from '@/lib/i18n/messages'
import { listDict, type LabelValueResp } from '@/lib/api/common'
import { dictKeys } from '@/lib/query-keys'

export interface NoticeDictOption {
  readonly value: string
  readonly label: string
}

export interface NoticeDicts {
  readonly typeOptions: NoticeDictOption[]
  readonly scopeOptions: NoticeDictOption[]
  readonly methodOptions: NoticeDictOption[]
  readonly statusOptions: NoticeDictOption[]
}

type FallbackOption = { value: string; labelKey: LabelKey }

const FALLBACK_SCOPE: FallbackOption[] = [
  { value: '1', labelKey: 'notice.everyone' },
  { value: '2', labelKey: 'notice.selectedUsers' }
]

const FALLBACK_METHODS: FallbackOption[] = [
  { value: '1', labelKey: 'shell.systemMessage' },
  { value: '2', labelKey: 'notice.signInPopup' }
]

const FALLBACK_STATUS: FallbackOption[] = [
  { value: '1', labelKey: 'notice.draft' },
  { value: '2', labelKey: 'notice.pending' },
  { value: '3', labelKey: 'notice.published' }
]

function normalize(options: LabelValueResp[]): NoticeDictOption[] {
  return options.map(item => ({ value: String(item.value), label: item.label }))
}

function orFallback(options: NoticeDictOption[], fallback: FallbackOption[], t: Translator) {
  return options.length > 0 ? options : fallback.map(option => ({ value: option.value, label: t(option.labelKey) }))
}

/** The four dictionaries the Vue notice screens use: one user dict and three enum dicts. */
export function useNoticeDicts(): NoticeDicts {
  const { locale, t } = useI18n()
  const typeQuery = useQuery({
    queryKey: dictKeys.code('notice_type', locale),
    queryFn: ({ signal }) => listDict('notice_type', locale, signal)
  })

  const scopeQuery = useQuery({
    queryKey: dictKeys.code('notice_scope_enum', locale),
    queryFn: ({ signal }) => listDict('notice_scope_enum', locale, signal)
  })

  const methodQuery = useQuery({
    queryKey: dictKeys.code('notice_method_enum', locale),
    queryFn: ({ signal }) => listDict('notice_method_enum', locale, signal)
  })

  const statusQuery = useQuery({
    queryKey: dictKeys.code('notice_status_enum', locale),
    queryFn: ({ signal }) => listDict('notice_status_enum', locale, signal)
  })

  // A stable object keeps the memoized table columns from rebuilding on every render.
  return React.useMemo(
    () => ({
      typeOptions: normalize(typeQuery.data ?? []),
      scopeOptions: orFallback(normalize(scopeQuery.data ?? []), FALLBACK_SCOPE, t),
      methodOptions: orFallback(normalize(methodQuery.data ?? []), FALLBACK_METHODS, t),
      statusOptions: orFallback(normalize(statusQuery.data ?? []), FALLBACK_STATUS, t)
    }),
    [typeQuery.data, scopeQuery.data, methodQuery.data, statusQuery.data, t]
  )
}
