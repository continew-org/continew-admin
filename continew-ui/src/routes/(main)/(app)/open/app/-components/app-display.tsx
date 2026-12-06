import { CopyButton } from '@/components/copy-button'
import { Badge } from '@/components/ui/badge'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { AppResp } from '@/lib/api/app'

export function appLabel(app: Pick<AppResp, 'name'> | null | undefined) {
  return app?.name ?? ''
}

export function ExpireTimeCell({ expireTime }: { expireTime: string | null | undefined }) {
  const { t } = useI18n()
  if (!expireTime) {
    return <span className="text-sm text-muted-foreground">{t('app.noExpiry')}</span>
  }

  const isExpired = new Date(expireTime.replace(/-/g, '/')).getTime() < Date.now()

  if (isExpired) {
    return (
      <div className="flex items-center gap-1.5">
        <span className="text-sm text-destructive tabular-nums">{formatLocalDateTime(expireTime)}</span>
        <Badge variant="destructive" className="px-1.5 py-0 text-xs font-normal">
          {t('app.expired')}
        </Badge>
      </div>
    )
  }

  return <span className="text-sm tabular-nums">{formatLocalDateTime(expireTime)}</span>
}

export function AccessKeyCell({ accessKey }: { accessKey: string }) {
  const { t } = useI18n()
  return (
    <div className="flex items-center gap-1.5">
      <span className="truncate text-sm" title={accessKey}>
        {accessKey}
      </span>
      <CopyButton
        value={accessKey}
        label={t('app.copyAccessKey')}
        successMessage={t('app.accessCopied')}
        size="icon-sm"
        className="size-6 shrink-0"
      />
    </div>
  )
}
