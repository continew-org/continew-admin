import { useMemo } from 'react'
import { useQuery } from '@tanstack/react-query'

import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import { listDict } from '@/lib/api/common'
import { dictKeys } from '@/lib/query-keys'

export interface DictOption {
  readonly value: string
  readonly label: string
}

/** One dictionary of enum labels, falling back to the built-in presets when it is empty. */
export function useDictOptions(code: string, presets: (t: Translator) => DictOption[]): DictOption[] {
  const { t, locale } = useI18n()
  const { data } = useQuery({
    queryKey: dictKeys.code(code, locale),
    queryFn: ({ signal }) => listDict(code, locale, signal)
  })

  return useMemo(() => (data?.length ? data : presets(t)), [data, presets, t])
}

/** The code-to-label lookup the table cells and the drawers render with. */
export function toLabelMap(options: readonly DictOption[]): Record<string, string> {
  return Object.fromEntries(options.map(option => [option.value, option.label] as const))
}
