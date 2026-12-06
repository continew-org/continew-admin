import { useQuery } from '@tanstack/react-query'
import { CircleCheck } from 'lucide-react'

import { Skeleton } from '@/components/ui/skeleton'
import { usePermission } from '@/hooks/use-permission'
import { formatLocalMinute } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { listLogs, logKeys } from '@/lib/api/log'
import { useAuthStore } from '@/stores/auth/auth-provider'

export function ProfileStatusSidebar() {
  const { t, locale } = useI18n()
  const user = useAuthStore(state => state.user)
  const { hasPermission } = usePermission()
  const canViewLoginLog = hasPermission('monitor:log:list')

  const query = useQuery({
    queryKey: logKeys.list({
      page: 1,
      size: 1,
      module: '登录',
      createUserString: user?.username,
      sort: 't1.create_time,desc'
    }),
    queryFn: ({ signal }) =>
      listLogs(
        {
          page: 1,
          size: 1,
          module: '登录',
          createUserString: user?.username,
          sort: 't1.create_time,desc'
        },
        signal
      ),
    enabled: canViewLoginLog && Boolean(user?.username),
    staleTime: 60_000
  })

  const lastLoginTime = query.data?.list[0]?.createTime

  return (
    <aside>
      <h2 className="font-heading text-sm font-medium">{t('profile.history')}</h2>
      <div className="mt-4 flex items-start gap-2">
        <CircleCheck aria-hidden="true" className="mt-0.5 size-4 text-muted-foreground" />
        <div className="flex flex-col gap-1">
          <p className="text-sm font-medium">{t('profile.active')}</p>
          {query.isPending && canViewLoginLog ? (
            <Skeleton className="h-4 w-36" />
          ) : (
            <p className="text-xs text-muted-foreground">
              {t('profile.lastLogin', {
                time: canViewLoginLog ? formatLocalMinute(lastLoginTime, locale) || '—' : '—'
              })}
            </p>
          )}
        </div>
      </div>
    </aside>
  )
}
