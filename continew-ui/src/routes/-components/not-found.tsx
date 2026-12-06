import { Link } from '@tanstack/react-router'

import { FileQuestionMark } from 'lucide-react'

import { useI18n } from '@/lib/i18n'
import { Button } from '@/components/ui/button'

import { StatusPage } from './status-page'
import { HOME_PATH } from '@/navigation/route-titles'

export function NotFound() {
  const { t } = useI18n()
  return (
    <StatusPage
      icon={FileQuestionMark}
      title={t('shell.notFound')}
      description={t('shell.notFoundDescription')}
      actions={
        <Button nativeButton={false} render={<Link to={HOME_PATH} replace />}>
          {t('shell.returnHome')}
        </Button>
      }
    />
  )
}
