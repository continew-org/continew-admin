import { createFileRoute } from '@tanstack/react-router'

import { useI18n } from '@/lib/i18n'

export const Route = createFileRoute('/(main)/(app)/dashboard/$')({
  component: DashboardNotFound
})

function DashboardNotFound() {
  const { t } = useI18n()
  return (
    <div className="flex h-full flex-col items-center justify-center space-y-2 text-center">
      <h1 className="text-2xl font-semibold">{t('shell.notFound')}</h1>
      <p className="text-muted-foreground">{t('shell.futureSection')}</p>
    </div>
  )
}
