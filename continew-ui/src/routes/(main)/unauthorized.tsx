import { createFileRoute, Link } from '@tanstack/react-router'

import { Lock } from 'lucide-react'

import { useI18n } from '@/lib/i18n'
import { Button } from '@/components/ui/button'
import { StatusPage } from '@/routes/-components/status-page'
import { HOME_PATH } from '@/navigation/route-titles'

/** Shown when an API call is rejected with 403; the HTTP layer navigates here. */
export const Route = createFileRoute('/(main)/unauthorized')({
  component: UnauthorizedPage
})

function UnauthorizedPage() {
  const { t } = useI18n()
  return (
    <StatusPage
      icon={Lock}
      title={t('shell.forbidden')}
      description={t('shell.forbiddenDescription')}
      actions={
        <Button nativeButton={false} render={<Link to={HOME_PATH} />}>
          {t('shell.returnHome')}
        </Button>
      }
    />
  )
}
