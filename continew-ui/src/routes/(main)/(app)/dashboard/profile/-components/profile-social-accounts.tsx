import { useI18n } from '@/lib/i18n'
import { useQuery } from '@tanstack/react-query'

import { Badge } from '@/components/ui/badge'
import { Skeleton } from '@/components/ui/skeleton'
import { listSocialBindings, profileKeys } from '@/lib/api/profile'

export function ProfileSocialAccounts() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: profileKeys.social(),
    queryFn: ({ signal }) => listSocialBindings(signal)
  })

  return (
    <div className="flex flex-col gap-2">
      <h2 className="font-heading text-base font-medium">{t('profile.social')}</h2>
      {query.isPending ? (
        <Skeleton className="h-5 w-32" />
      ) : query.isError ? (
        <p className="text-sm text-muted-foreground">{t('profile.socialError')}</p>
      ) : !query.data?.length ? (
        <p className="text-sm text-muted-foreground">{t('profile.socialEmpty')}</p>
      ) : (
        <div className="flex flex-wrap gap-2">
          {query.data.map(item => (
            <Badge key={item.source} className="rounded-sm" variant="secondary">
              {item.description || item.source}
            </Badge>
          ))}
        </div>
      )}
    </div>
  )
}
