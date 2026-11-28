import type { ColumnDef } from '@tanstack/react-table'
import { LogOut } from 'lucide-react'

import { TextCell } from '@/components/text-cell'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { formatLocalDateTime, formatLocalMinute } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { OnlineUserResp } from '@/lib/api/online'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { DeviceCell, UserCell } from '../../-components/monitor-cells'

type OnlineUserColumn = ColumnDef<DataTableFeatures, OnlineUserResp>
type TextColumnKey = 'ip' | 'address'

interface OnlineUserColumnOptions {
  readonly showStatus: boolean
  readonly rowOffset: number
  /** The signed-in account may not hold `monitor:online:kickout`; the column is dropped then. */
  readonly canKickout: boolean
  /** The backend rejects kicking out the session that sends the request. */
  readonly isCurrentSession: (sessionId: string) => boolean
  readonly onKickout: (user: OnlineUserResp) => void
}

function textColumn(key: TextColumnKey, header: string): OnlineUserColumn {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => <TextCell value={row.original[key]} />
  }
}

function TimeCell({ value, estimated = false }: { value: string | null; estimated?: boolean }) {
  const { t, locale } = useI18n()
  if (!value) return <span>{EMPTY_PLACEHOLDER}</span>
  const prefix = estimated ? t('monitor.approx') : ''
  const formatted = formatLocalDateTime(value, locale)
  const compact = formatLocalMinute(value, locale, true)
  return (
    <span className="whitespace-nowrap tabular-nums" title={prefix + formatted}>
      {prefix + compact}
    </span>
  )
}

function StatusCell({ user }: { user: OnlineUserResp }) {
  const { t, locale } = useI18n()
  const { idleExpired, online, idleExpireTime, sessionExpireTime } = user
  const expiry = [
    idleExpireTime && t('monitor.idleExpiry', { time: formatLocalDateTime(idleExpireTime, locale) }),
    sessionExpireTime && t('monitor.absoluteExpiry', { time: formatLocalDateTime(sessionExpireTime, locale) })
  ]
    .filter(Boolean)
    .join(locale === 'en-US' ? '; ' : '；')
  if (idleExpired) {
    return (
      <Badge
        variant="destructive"
        title={[t('monitor.idlePending'), expiry].filter(Boolean).join(locale === 'en-US' ? '; ' : '；')}
      >
        {t('monitor.idleTimeout')}
      </Badge>
    )
  }
  if (online === null || online === undefined) return <span>{EMPTY_PLACEHOLDER}</span>
  return (
    <Badge variant={online ? 'default' : 'secondary'} title={expiry || undefined}>
      {online ? t('monitor.online') : t('monitor.idle')}
    </Badge>
  )
}

function KickoutCell({
  user,
  isCurrentSession,
  onKickout
}: {
  user: OnlineUserResp
  isCurrentSession: (sessionId: string) => boolean
  onKickout: (user: OnlineUserResp) => void
}) {
  const { t } = useI18n()
  return (
    <div className="flex items-center justify-center">
      {isCurrentSession(user.sessionId) ? (
        <Badge variant="secondary">{t('monitor.currentSession')}</Badge>
      ) : (
        <Button
          variant="ghost"
          size="icon-sm"
          className="text-destructive hover:bg-destructive/10 hover:text-destructive"
          aria-label={t('monitor.forceSignOut')}
          title={t('monitor.forceSignOut')}
          onClick={() => onKickout(user)}
        >
          <LogOut />
        </Button>
      )}
    </div>
  )
}

export function createOnlineUserColumns(
  { rowOffset, showStatus, canKickout, isCurrentSession, onKickout }: OnlineUserColumnOptions,
  t: Translator
) {
  const columns: OnlineUserColumn[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      id: 'user',
      header: t('monitor.user'),
      cell: ({ row: { original: user } }) => <UserCell nickname={user.nickname} username={user.username} />
    },
    textColumn('ip', t('workplace.ip')),
    textColumn('address', t('monitor.location')),
    {
      id: 'device',
      header: t('monitor.device'),
      cell: ({ row: { original: user } }) => <DeviceCell browser={user.browser} os={user.os} />
    },
    {
      accessorKey: 'loginTime',
      header: t('workplace.time'),
      cell: ({ row }) => <TimeCell value={row.original.loginTime} />
    },
    {
      accessorKey: 'lastActiveTime',
      header: t('monitor.lastActive'),
      cell: ({ row }) => (
        <TimeCell value={row.original.lastActiveTime} estimated={row.original.activeTimeExact === false} />
      )
    }
  ]

  if (showStatus) {
    columns.push({
      id: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell user={row.original} />
    })
  }

  if (canKickout) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <KickoutCell user={row.original} isCurrentSession={isCurrentSession} onKickout={onKickout} />
    })
  }

  return columns
}
