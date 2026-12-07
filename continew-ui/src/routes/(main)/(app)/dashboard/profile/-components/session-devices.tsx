import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Laptop, LogOut, Smartphone } from 'lucide-react'

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import { listDict } from '@/lib/api/common'
import {
  listMySessions,
  mySessionKeys,
  revokeMySession,
  revokeOtherSessions,
  type MySessionResp
} from '@/lib/api/my-session'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { formatLocalDateTime } from '@/lib/display-date'
import { dictKeys } from '@/lib/query-keys'

/** Client types shown with a phone icon: the built-in dictionary values plus the client config presets. */
const MOBILE_CLIENT_TYPES = new Set(['ANDROID', 'XCX', 'APP', 'MINI'])

/** Fallbacks to the raw client type code when the dictionary has no matching item. */
function useClientTypeLabels() {
  const { locale } = useI18n()
  const { data } = useQuery({
    queryKey: dictKeys.code('client_type', locale),
    queryFn: ({ signal }) => listDict('client_type', locale, signal)
  })
  return React.useMemo(() => Object.fromEntries((data ?? []).map(item => [item.value, item.label] as const)), [data])
}

function StatusBadge({ session }: { session: MySessionResp }) {
  const { t } = useI18n()
  if (session.idleExpired) {
    return <Badge variant="destructive">{t('monitor.idleTimeout')}</Badge>
  }
  if (session.online === null || session.online === undefined) {
    return <span>{EMPTY_PLACEHOLDER}</span>
  }
  return (
    <Badge variant={session.online ? 'default' : 'secondary'}>
      {session.online ? t('monitor.online') : t('monitor.idle')}
    </Badge>
  )
}

function SessionRow({
  session,
  clientTypeLabels,
  onRevoke
}: {
  session: MySessionResp
  clientTypeLabels: Record<string, string>
  onRevoke: (session: MySessionResp) => void
}) {
  const { t, locale } = useI18n()
  const device = [session.browser, session.os].filter(Boolean).join(' / ')
  const lastActivePrefix = session.activeTimeExact === false ? t('monitor.approx') : ''
  return (
    <li className="flex flex-col gap-3 rounded-md border p-3 sm:flex-row sm:items-center sm:justify-between">
      <div className="flex min-w-0 items-start gap-3">
        <span className="mt-0.5 text-muted-foreground">
          {MOBILE_CLIENT_TYPES.has(session.clientType) ? <Smartphone /> : <Laptop />}
        </span>
        <div className="flex min-w-0 flex-col gap-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-medium">{clientTypeLabels[session.clientType] ?? session.clientType}</span>
            {session.current && <Badge variant="secondary">{t('profile.devices.current')}</Badge>}
            <StatusBadge session={session} />
          </div>
          {device && (
            <span className="truncate text-sm text-muted-foreground" title={device}>
              {device}
            </span>
          )}
          <span className="text-xs text-muted-foreground">
            {t('profile.devices.meta', {
              ip: session.ip || EMPTY_PLACEHOLDER,
              address: session.address || EMPTY_PLACEHOLDER,
              loginTime: formatLocalDateTime(session.loginTime, locale),
              lastActive: session.lastActiveTime
                ? lastActivePrefix + formatLocalDateTime(session.lastActiveTime, locale)
                : EMPTY_PLACEHOLDER
            })}
          </span>
        </div>
      </div>
      {!session.current && (
        <Button className="self-end sm:self-center" size="sm" variant="outline" onClick={() => onRevoke(session)}>
          <LogOut data-icon="inline-start" />
          {t('profile.devices.revoke')}
        </Button>
      )}
    </li>
  )
}

export function SessionDevices() {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const clientTypeLabels = useClientTypeLabels()
  const [revokeTarget, setRevokeTarget] = React.useState<MySessionResp | null>(null)
  const [othersOpen, setOthersOpen] = React.useState(false)
  const [pendingAction, setPendingAction] = React.useState(false)

  const query = useQuery({
    queryKey: mySessionKeys.list(),
    queryFn: ({ signal }) => listMySessions(signal)
  })

  const refresh = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: mySessionKeys.all })
  }, [queryClient])

  const handleRevoke = async () => {
    if (revokeTarget === null) return
    setPendingAction(true)
    try {
      await revokeMySession(revokeTarget.sessionId)
      setRevokeTarget(null)
      refresh()
      toast.add({ title: translateNow('profile.devices.revoked'), type: 'success' })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setPendingAction(false)
    }
  }

  const handleRevokeOthers = async () => {
    setPendingAction(true)
    try {
      const count = await revokeOtherSessions()
      setOthersOpen(false)
      refresh()
      toast.add({ title: translateNow('profile.devices.othersRevoked', { count }), type: 'success' })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setPendingAction(false)
    }
  }

  const sessions = query.data ?? []
  const hasOthers = sessions.some(session => !session.current)

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-heading text-base font-medium">{t('profile.devices.title')}</h2>
        <Button disabled={!hasOthers} size="sm" variant="outline" onClick={() => setOthersOpen(true)}>
          <LogOut data-icon="inline-start" />
          {t('profile.devices.revokeOthers')}
        </Button>
      </div>
      <p className="text-sm text-muted-foreground">{t('profile.devices.help')}</p>
      {query.isPending ? (
        <div className="flex flex-col gap-2">
          <Skeleton className="h-20 w-full" />
          <Skeleton className="h-20 w-full" />
        </div>
      ) : query.isError ? (
        <p className="text-sm text-muted-foreground">{t('profile.devices.error')}</p>
      ) : sessions.length === 0 ? (
        <p className="text-sm text-muted-foreground">{t('profile.devices.empty')}</p>
      ) : (
        <ul className="flex flex-col gap-2">
          {sessions.map(session => (
            <SessionRow
              key={session.sessionId}
              clientTypeLabels={clientTypeLabels}
              session={session}
              onRevoke={setRevokeTarget}
            />
          ))}
        </ul>
      )}

      <AlertDialog
        open={revokeTarget !== null}
        onOpenChange={nextOpen => {
          // Closing mid-request would leave the call in flight with no way to report it.
          if (!nextOpen && !pendingAction) {
            setRevokeTarget(null)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-destructive/10 text-destructive">
              <LogOut />
            </AlertDialogMedia>
            <AlertDialogTitle>{t('profile.devices.revokeConfirmTitle')}</AlertDialogTitle>
            <AlertDialogDescription>{t('profile.devices.revokeConfirm')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={pendingAction}>{t('crud.cancel')}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" disabled={pendingAction} onClick={() => void handleRevoke()}>
              {pendingAction ? (
                <>
                  <Spinner />
                  {t('profile.devices.revoking')}
                </>
              ) : (
                t('crud.confirm')
              )}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog
        open={othersOpen}
        onOpenChange={nextOpen => {
          if (!nextOpen && !pendingAction) {
            setOthersOpen(false)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-destructive/10 text-destructive">
              <LogOut />
            </AlertDialogMedia>
            <AlertDialogTitle>{t('profile.devices.revokeOthersConfirmTitle')}</AlertDialogTitle>
            <AlertDialogDescription>{t('profile.devices.revokeOthersConfirm')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={pendingAction}>{t('crud.cancel')}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" disabled={pendingAction} onClick={() => void handleRevokeOthers()}>
              {pendingAction ? (
                <>
                  <Spinner />
                  {t('profile.devices.revoking')}
                </>
              ) : (
                t('crud.confirm')
              )}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
