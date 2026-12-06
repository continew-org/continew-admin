import { createFileRoute, Navigate, notFound, useRouterState, type RegisteredRouter } from '@tanstack/react-router'

import { Construction } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Spinner } from '@/components/ui/spinner'
import { useI18n } from '@/lib/i18n'
import { useMenuRoutes } from '@/hooks/use-menu'
import { findMenuByPath, toPathname } from '@/navigation/menu'

export const Route = createFileRoute('/(main)/(app)/$')({
  component: PlaceholderPage
})

function PlaceholderPage() {
  const { t } = useI18n()
  // The router's location can already point at the next route while this placeholder is still
  // mounted; the last committed match belongs to the page that is actually rendering.
  const pathname = useRouterState({
    select: state => state.matches.at(-1)?.pathname ?? state.location.pathname
  })
  const { data, isPending, isError, fetchStatus, refetch } = useMenuRoutes()
  const entry = findMenuByPath(data ?? [], pathname)
  if (!entry) {
    if (fetchStatus === 'paused') {
      return <QueryState state="error" title={t('http.network')} onRetry={() => void refetch()} />
    }
    if (isPending || fetchStatus !== 'idle') return <Spinner className="mx-auto my-8" />
    if (isError) return <QueryState state="error" onRetry={() => void refetch()} />
    throw notFound()
  }

  if (entry.redirect && toPathname(entry.redirect) !== pathname) {
    return <Navigate<RegisteredRouter, string, string> href={entry.redirect} replace />
  }

  const component = entry.component && entry.component !== 'Layout' ? entry.component : undefined
  const pagePath = component ? `src/routes/(main)/(app)/${component.replace(/\/index$/, '')}/route.tsx` : undefined

  return (
    <div className="flex h-full items-center justify-center">
      <Card className="w-full max-w-md">
        <CardHeader>
          <Construction className="size-8 text-muted-foreground" />
          <CardTitle>{entry.title}</CardTitle>
          <CardDescription>
            {pagePath ? t('shell.missingPagePath', { path: pagePath }) : t('shell.missingPage')}
          </CardDescription>
        </CardHeader>
      </Card>
    </div>
  )
}
