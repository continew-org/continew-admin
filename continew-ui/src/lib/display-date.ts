import { getLocale, type Locale } from '@/lib/i18n/locale'

function parseWallTime(value: string) {
  const parts = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})(?::(\d{2}))?$/.exec(value)
  if (!parts) return null
  const [, day, time, seconds] = parts
  const timestamp = `${day}T${time}:${seconds ?? '00'}`
  const date = new Date(`${timestamp}Z`)
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(timestamp) ? { day, time, seconds } : null
}

/**
 * Admin surfaces use the same technical wall-clock format in every language. `locale` stays in the
 * signature so callers keep passing the active language; the format itself is locale-independent.
 */
export function formatLocalDateTime(value?: string | null, _locale: Locale = getLocale()): string {
  if (!value) return ''
  const parsed = parseWallTime(value)
  return parsed ? `${parsed.day} ${parsed.time}:${parsed.seconds ?? '00'}` : value
}

/** A date bucket keeps the technical `yyyy-MM-dd` form; `short` drops the year for compact cells. */
export function formatLocalDate(value: string, _locale: Locale = getLocale(), short = false): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return value
  const date = new Date(`${value}T00:00:00Z`)
  if (Number.isNaN(date.getTime()) || !date.toISOString().startsWith(value)) return value
  return short ? value.slice(5) : value
}

/** Minute precision for narrow cells and notification rows; the API keeps the full value. */
export function formatLocalMinute(value?: string | null, _locale: Locale = getLocale(), compact = false): string {
  if (!value) return ''
  const parsed = parseWallTime(value)
  return parsed ? `${compact ? parsed.day.slice(5) : parsed.day} ${parsed.time}` : value
}
