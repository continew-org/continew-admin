import { z } from 'zod'

import type { DictItemResp } from '@/lib/api/dict'
import type { MenuResp } from '@/lib/api/menu'
import type { Locale } from '@/lib/i18n/locale'

/** Display a menu in the active language, falling back to the primary title. */
export function menuDisplayTitle(record: Pick<MenuResp, 'title' | 'titleEn'>, locale: Locale): string {
  return locale === 'en-US' && record.titleEn?.trim() ? record.titleEn.trim() : record.title
}

/** Raw management values; display projections must never populate a write form. */
export function menuNameFields(record?: Pick<MenuResp, 'title' | 'titleEn'>) {
  return { title: record?.title ?? '', titleEn: record?.titleEn ?? '' }
}

/** A missing translation is an empty input, not a copy of the displayed fallback. */
export function dictNameFields(record?: Pick<DictItemResp, 'label' | 'labelEn'>) {
  return { label: record?.label ?? '', labelEn: record?.labelEn ?? '' }
}

export const englishNameSchema = z.string().trim().max(100, 'validation.englishNameLength')

/** Preserve the bytes of an unchanged record, including an edit that was reverted. */
export function submittedText(value: string, original?: string | null) {
  return value === original ? original : value.trim()
}

/** Form inputs represent both null and an empty string as an empty control. */
export function optionalMenuText(value?: string | null, original?: string | null) {
  return original !== undefined && (value ?? '') === (original ?? '') ? original : value?.trim() || null
}

/** An untouched translation is omitted; an edited blank explicitly removes it. */
export function menuNamePatch(
  values: ReturnType<typeof menuNameFields>,
  englishDirty = false,
  original?: Pick<MenuResp, 'title' | 'titleEn'>
) {
  return {
    title: submittedText(values.title, original?.title),
    ...(englishDirty && values.titleEn !== (original?.titleEn ?? '') && { titleEn: values.titleEn.trim() })
  }
}

/** A dictionary value is a business identifier, independent of either display label. */
export function dictNamePatch(
  values: ReturnType<typeof dictNameFields> & { value: string },
  englishDirty = false,
  original?: Pick<DictItemResp, 'label' | 'labelEn' | 'value'>
) {
  return {
    label: submittedText(values.label, original?.label),
    value: submittedText(values.value, original?.value),
    ...(englishDirty && values.labelEn !== (original?.labelEn ?? '') && { labelEn: values.labelEn.trim() })
  }
}
