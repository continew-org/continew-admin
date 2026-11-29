import { useMemo } from 'react'

import { CancelledError, queryOptions, useQuery } from '@tanstack/react-query'

import { getUserRoutes } from '@/lib/api/auth'
import type { RouteResp } from '@/lib/api/types'
import { getAuthGeneration } from '@/lib/auth-session'
import { ApiError } from '@/lib/http'
import { useI18n } from '@/lib/i18n'
import { getLocaleState, type LocaleScope } from '@/lib/i18n/locale'
import { clearCachedMenu, getCachedMenu, MENU_QUERY_KEY, menuQueryKey, setCachedMenu } from '@/lib/menu-cache'
import { DEFAULT_STALE_TIME_MS, queryClient } from '@/lib/query-client'
import { toMenuGroups } from '@/navigation/menu'
import { getAuthStore } from '@/stores/auth/auth-store'

export { MENU_QUERY_KEY }

function menuQueryOptions(scope: LocaleScope | null) {
  const generation = getAuthGeneration()
  return queryOptions({
    queryKey: menuQueryKey(scope),
    enabled: scope !== null,
    queryFn: async ({ signal }) => {
      if (!scope || scope !== getLocaleState().scope || generation !== getAuthGeneration()) throw new CancelledError()
      const routes = await getUserRoutes(scope.locale, signal)
      if (signal.aborted || scope !== getLocaleState().scope || generation !== getAuthGeneration())
        throw new CancelledError()
      setCachedMenu(scope, routes)
      return routes
    },
    staleTime: DEFAULT_STALE_TIME_MS,
    initialData: () => getCachedMenu(scope) ?? undefined,
    initialDataUpdatedAt: 0,
    retry: (failures, error) => !(error instanceof CancelledError) && failures < 1,
    refetchOnMount: true
  })
}

let menuRevision = 0

/** Menu mutations must invalidate both display languages, including the on-disk copy. */
export async function invalidateMenuRoutes() {
  menuRevision++
  const cancelled = queryClient.cancelQueries({ queryKey: MENU_QUERY_KEY })
  clearCachedMenu()
  await Promise.all([cancelled, queryClient.invalidateQueries({ queryKey: MENU_QUERY_KEY })])
}

export function useMenuRoutes() {
  const { scope } = useI18n()
  return useQuery(menuQueryOptions(scope))
}

/** Restore the authenticated owner and their saved language before consulting either menu cache. */
export async function ensureMenuLoaded(): Promise<RouteResp[]> {
  const generation = getAuthGeneration()
  try {
    if (!getLocaleState().scope) await getAuthStore().getState().loadUser()
    const scope = getLocaleState().scope
    if (!scope || generation !== getAuthGeneration()) return []
    const options = menuQueryOptions(scope)
    const cached = queryClient.getQueryData<RouteResp[]>(options.queryKey) ?? getCachedMenu(scope)
    if (cached && !queryClient.getQueryState(options.queryKey)?.isInvalidated) {
      void queryClient.query(options).catch(() => undefined)
      return cached
    }
    const routes = await queryClient.query(options)
    return generation === getAuthGeneration() && getLocaleState().scope === scope ? routes : []
  } catch (error) {
    if (error instanceof ApiError || error instanceof CancelledError) return []
    throw error
  }
}

/** Even a memory-cache hit crosses an await. Consume permission data in the same generation as the read. */
export async function withCurrentMenu<T>(read: (routes: RouteResp[]) => T): Promise<T> {
  for (;;) {
    const generation = getAuthGeneration()
    const scope = getLocaleState().scope
    const revision = menuRevision
    const routes = await ensureMenuLoaded()
    if (generation === getAuthGeneration() && scope === getLocaleState().scope && revision === menuRevision)
      return read(routes)
  }
}

export function useMenuGroups() {
  const { data, isPending, isError, refetch } = useMenuRoutes()
  const { locale } = useI18n()
  return { groups: useMemo(() => toMenuGroups(data ?? [], locale), [data, locale]), isPending, isError, refetch }
}
