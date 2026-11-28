import { getLocale, type Locale } from '@/lib/i18n/locale'

/** Format an API LocalDateTime as wall time, never as an instant in the browser's time zone. */
export function formatLocalDateTime(value?: string | null, locale: Locale = getLocale()): string {
  if (!value || locale === 'zh-CN') return value ?? ''
  const parts = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})(?::(\d{2}))?$/.exec(value)
  if (!parts) return value
  const [, year, month, day, hour, minute, second] = parts
  const date = new Date(`${year}-${month}-${day}T${hour}:${minute}:${second ?? '00'}Z`)
  if (Number.isNaN(date.getTime())) return value
  return (second ? withSeconds : withoutSeconds).format(date)
}

const options = { timeZone: 'UTC', dateStyle: 'medium' } as const
const withSeconds = new Intl.DateTimeFormat('en-US', { ...options, timeStyle: 'medium' })
const withoutSeconds = new Intl.DateTimeFormat('en-US', { ...options, timeStyle: 'short' })
const dateOnly = new Intl.DateTimeFormat('en-US', options)
const monthDay = new Intl.DateTimeFormat('en-US', { timeZone: 'UTC', month: 'short', day: 'numeric' })
const compactTime = new Intl.DateTimeFormat('en-US', {
  timeZone: 'UTC',
  month: 'short',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit'
})

/** Format a date bucket without converting its day into the browser's time zone. */
export function formatLocalDate(value: string, locale: Locale = getLocale(), short = false): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return value
  const date = new Date(`${value}T00:00:00Z`)
  if (Number.isNaN(date.getTime()) || !date.toISOString().startsWith(value)) return value
  if (locale === 'zh-CN') return short ? value.slice(5) : value
  return (short ? monthDay : dateOnly).format(date)
}

/** Minute precision for narrow table cells and notification rows; the API keeps the full value. */
export function formatLocalMinute(value?: string | null, locale: Locale = getLocale(), compact = false): string {
  if (!value) return ''
  const parts = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})(?::\d{2})?$/.exec(value)
  if (!parts) return value
  const [, day, time] = parts
  if (locale === 'zh-CN') return `${compact ? day.slice(5) : day} ${time}`
  const date = new Date(`${day}T${time}:00Z`)
  return Number.isNaN(date.getTime()) ? value : (compact ? compactTime : withoutSeconds).format(date)
}
