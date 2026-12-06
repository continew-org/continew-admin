import { type ErrorComponentProps, Link } from '@tanstack/react-router'

import { TriangleAlert } from 'lucide-react'

import { useI18n } from '@/lib/i18n'
import { Button } from '@/components/ui/button'

import { StatusPage } from './status-page'
import { HOME_PATH } from '@/navigation/route-titles'

export function RootError({ error, reset }: ErrorComponentProps) {
  const { t } = useI18n()
  return (
    <StatusPage
      icon={TriangleAlert}
      iconClassName="text-destructive"
      title={t('shell.pageError')}
      description={t('shell.pageErrorDescription')}
      actions={
        <>
          <Button onClick={reset}>{t('crud.retry')}</Button>
          <Button nativeButton={false} variant="outline" render={<Link to={HOME_PATH} replace />}>
            {t('shell.returnHome')}
          </Button>
        </>
      }
    >
      {import.meta.env.DEV ? (
        <p className="text-sm wrap-break-word text-destructive">
          {error instanceof Error ? error.message : String(error)}
        </p>
      ) : null}
    </StatusPage>
  )
}
