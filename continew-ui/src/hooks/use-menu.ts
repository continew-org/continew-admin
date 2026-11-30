import { useMemo } from 'react'

import { CancelledError, type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

import { getUserRoutes } from '@/lib/api/auth'
import type { RouteResp } from '@/lib/api/types'
import { ApiError } from '@/lib/http'
import { getAccessToken } from '@/lib/auth-session'
import { clearCachedMenu, getCachedMenu, setCachedMenu } from '@/lib/menu-cache'
import { DEFAULT_STALE_TIME_MS, queryClient } from '@/lib/query-client'
import { menuKeys, roleKeys } from '@/lib/query-keys'
import { toMenuGroups } from '@/navigation/menu'
import { useAuthStore } from '@/stores/auth/auth-provider'

/** Shared menu data for sidebar rendering and navigation permission checks. */
export const MENU_QUERY_KEY = ['auth', 'menu'] as const

export const menuQueryOptions = queryOptions({
  queryKey: MENU_QUERY_KEY,
  queryFn: async ({ signal }) => {
    const routes = await getUserRoutes(signal)
    setCachedMenu(routes)
    return routes
  },
  staleTime: DEFAULT_STALE_TIME_MS,
  initialData: () => getCachedMenu() ?? undefined,
  initialDataUpdatedAt: 0
})

/**
 * Call after the menu table changes: drops the persisted sidebar routes and invalidates the sidebar
 * menu, the management tree, menu details and the role permission tree, which all derive from it.
 * Invalidate instead of refetch so inactive queries refresh on their next mount.
 */
export function refreshMenus(client: QueryClient) {
  clearCachedMenu()
  return Promise.all([
    client.invalidateQueries({ queryKey: MENU_QUERY_KEY }),
    client.invalidateQueries({ queryKey: menuKeys.all }),
    client.invalidateQueries({ queryKey: roleKeys.permissions() })
  ])
}

export function useMenuRoutes() {
  const status = useAuthStore(state => state.status)
  return useQuery({
    ...menuQueryOptions,
    enabled: status === 'authenticated' && Boolean(getAccessToken())
  })
}

/**
 * Ensures menu data is present before the shell renders and returns it.
 *
 * If cached menu data already exists (from memory or localStorage), this resolves
 * immediately so the shell mounts without delay. Stale data revalidates in the
 * background; fresh in-memory data is reused without another request.
 *
 * Only when there is no cached data at all (first login/cold start) will it await
 * the network request to prevent flashing empty static menus.
 */
export async function ensureMenuLoaded(): Promise<RouteResp[]> {
  const cached = queryClient.getQueryData<RouteResp[]>(MENU_QUERY_KEY) ?? getCachedMenu()
  if (cached) {
    if (!queryClient.getQueryData(MENU_QUERY_KEY)) {
      queryClient.setQueryData(MENU_QUERY_KEY, cached, { updatedAt: 0 })
    }
    void queryClient.query(menuQueryOptions).catch(() => {})
    return cached
  }

  try {
    return await queryClient.query(menuQueryOptions)
  } catch (error) {
    if (!(error instanceof ApiError) && !(error instanceof CancelledError)) {
      throw error
    }
    return queryClient.getQueryData<RouteResp[]>(MENU_QUERY_KEY) ?? []
  }
}

/**
 * Sidebar groups: the app's own static routes first, then the menu the backend allows
 * this user to see. The static entries do not wait for the request, so `/dashboard`
 * stays reachable even when the menu call fails or the user has no roles.
 */
export function useMenuGroups() {
  const { data, isPending } = useMenuRoutes()

  return {
    groups: useMemo(() => toMenuGroups(data ?? []), [data]),
    isPending
  }
}
