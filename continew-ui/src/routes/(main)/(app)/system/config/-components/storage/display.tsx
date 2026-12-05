import { DefaultBadge, StatusBadge } from '@/components/status-cell'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { StorageResp, StorageType } from '@/lib/api/storage'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

export function storageTypeLabel(type: StorageType, t: Translator) {
  if (type === 1) return t('storage.local')
  if (type === 2) return t('storage.object')
  return t('storage.unknown')
}

/** What the backend registers for the type, shown under the drawer title. */
export function storageTypeDescription(type: StorageType, t: Translator) {
  return type === 1 ? t('storage.localDescription') : t('storage.objectDescription')
}

/** The name with its code underneath, plus the default marker the row menu keys off. */
export function StorageNameCell({ storage }: { storage: StorageResp }) {
  return (
    <span className="flex min-w-0 flex-col gap-0.5">
      <span className="flex min-w-0 items-center gap-1.5">
        <span className="truncate text-sm font-medium text-foreground" title={storage.name}>
          {storage.name}
        </span>
        {storage.isDefault ? <DefaultBadge /> : null}
      </span>
      <span className="truncate text-muted-foreground" title={storage.code}>
        {storage.code}
      </span>
    </span>
  )
}

/** A path or address, truncated so a long value cannot widen the column. */
export function MonoCell({ value }: { value?: string | null }) {
  if (!value) {
    return <span className="text-sm">{EMPTY_PLACEHOLDER}</span>
  }

  return (
    <span className="block truncate" title={value}>
      {value}
    </span>
  )
}

export function RecycleBinCell({ enabled }: { enabled?: boolean | null }) {
  const { t } = useI18n()
  return (
    <StatusBadge
      tone={enabled ? 'success' : 'neutral'}
      label={enabled ? t('storage.recycleEnabled') : t('storage.recycleDisabled')}
    />
  )
}

const BYTES_PER_MEGABYTE = 1024 * 1024

/** The backend stores the multipart settings in bytes; the drawer edits them in MB. */
export function bytesToMegabytes(bytes?: number | null) {
  if (typeof bytes !== 'number' || bytes <= 0) {
    return undefined
  }

  return Number((bytes / BYTES_PER_MEGABYTE).toFixed(2))
}

export function megabytesToBytes(megabytes?: number | null) {
  const value = Number(megabytes)

  if (!Number.isFinite(value) || value <= 0) {
    return null
  }

  return Math.round(value * BYTES_PER_MEGABYTE)
}
