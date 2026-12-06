import { differenceInDays, differenceInMonths } from 'date-fns'

import { formatLocalDate } from '@/lib/display-date'
import type { Locale } from '@/lib/i18n/locale'
import { translate } from '@/lib/i18n/messages'
import type { UserInfoResp } from '@/lib/api/types'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { getInitials } from '@/lib/utils'

import type { ProfileRecord } from './profile-data'

/** The backend sends `2026-10-13` and `2026-10-13 06:07:16`. */
function parseBackendDate(value?: string | null): Date | undefined {
  if (!value) {
    return undefined
  }

  const date = new Date(value.length === 10 ? `${value}T00:00:00` : value.replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? undefined : date
}

function formatBackendDate(value: string | null | undefined, locale: Locale): string | undefined {
  if (!value || !parseBackendDate(value)) return undefined
  return formatLocalDate(value.slice(0, 10), locale)
}

function formatGender(gender: number | undefined, locale: Locale): string {
  if (gender === 1) {
    return translate(locale, 'profile.male')
  }

  if (gender === 2) {
    return translate(locale, 'profile.female')
  }

  return translate(locale, 'profile.unknown')
}

function formatActiveDuration(createdAt: string | null | undefined, locale: Locale): string | undefined {
  const start = parseBackendDate(createdAt)

  if (!start) {
    return undefined
  }

  const days = Math.max(0, differenceInDays(new Date(), start))

  if (days < 1) {
    return translate(locale, 'profile.underDay')
  }

  const unit = (value: number, unit: 'day' | 'month' | 'year') =>
    new Intl.NumberFormat(locale, { style: 'unit', unit, unitDisplay: 'long' }).format(value)
  if (days < 30) {
    return unit(days, 'day')
  }

  const months = Math.max(1, differenceInMonths(new Date(), start))

  if (months < 12) {
    return unit(months, 'month')
  }

  const years = Math.floor(months / 12)
  const rest = months % 12
  return rest === 0
    ? unit(years, 'year')
    : translate(locale, 'profile.yearsMonths', { years: unit(years, 'year'), months: unit(rest, 'month') })
}

/** The record shown before the signed-in user resolves; the page never renders it in practice. */
function emptyProfile(): ProfileRecord {
  return {
    name: EMPTY_PLACEHOLDER,
    preferredName: EMPTY_PLACEHOLDER,
    legalName: EMPTY_PLACEHOLDER,
    pronouns: EMPTY_PLACEHOLDER,
    initials: '?',
    avatar: '',
    department: EMPTY_PLACEHOLDER,
    workEmail: EMPTY_PLACEHOLDER,
    personalEmail: EMPTY_PLACEHOLDER,
    workPhone: EMPTY_PLACEHOLDER,
    contractorId: EMPTY_PLACEHOLDER,
    startDate: EMPTY_PLACEHOLDER,
    activeDuration: EMPTY_PLACEHOLDER,
    bio: EMPTY_PLACEHOLDER,
    roleNames: []
  }
}

/** Builds the profile record from the signed-in user; every field has a real source. */
export function toProfileRecord(user: UserInfoResp | null, locale: Locale): ProfileRecord {
  if (!user) {
    return emptyProfile()
  }

  const name = user.nickname || user.username

  return {
    name,
    preferredName: user.username || EMPTY_PLACEHOLDER,
    legalName: name || EMPTY_PLACEHOLDER,
    pronouns: formatGender(user.gender, locale),
    initials: getInitials(name),
    avatar: user.avatar ?? '',
    department: user.deptName || EMPTY_PLACEHOLDER,
    workEmail: user.email || EMPTY_PLACEHOLDER,
    personalEmail: user.email || EMPTY_PLACEHOLDER,
    workPhone: user.phone || EMPTY_PLACEHOLDER,
    contractorId: String(user.id),
    startDate: formatBackendDate(user.registrationDate, locale) ?? EMPTY_PLACEHOLDER,
    activeDuration: formatActiveDuration(user.registrationDate, locale) ?? EMPTY_PLACEHOLDER,
    bio: user.description || EMPTY_PLACEHOLDER,
    roleNames: user.roleNames ?? []
  }
}
