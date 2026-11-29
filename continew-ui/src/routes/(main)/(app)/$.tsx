import { createFileRoute, Navigate, notFound, type RegisteredRouter } from '@tanstack/react-router'

import { Construction } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Spinner } from '@/components/ui/spinner'
import { useI18n } from '@/lib/i18n'
import { useMenuRoutes, withCurrentMenu } from '@/hooks/use-menu'
import { findMenuByPath, toPathname } from '@/navigation/menu'

export const Route = createFileRoute('/(main)/(app)/$')({
  loader: ({ location }) =>
    withCurrentMenu(routes => {
      const entry = findMenuByPath(routes, location.pathname)

      if (!entry) {
        throw notFound()
      }

      return { pathname: location.pathname }
    }),
  component: PlaceholderPage
})

function PlaceholderPage() {
  const { t } = useI18n()
  const { pathname } = Route.useLoaderData()
  const { data, isPending, isError, refetch } = useMenuRoutes()
  if (isPending) return <Spinner className="mx-auto my-8" />
  if (isError && !data) return <QueryState state="error" onRetry={() => void refetch()} />
  const entry = findMenuByPath(data ?? [], pathname)
  if (!entry) throw notFound()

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
