import { useRouterState, type RegisteredRouter } from '@tanstack/react-router'

import { getLocale } from '@/lib/i18n/locale'
import { translate } from '@/lib/i18n/messages'
import type { RouteResp } from '@/lib/api/types'
import { findMenuByPath } from './menu'
import { formatSegmentTitle, STATIC_ROUTE_ICONS, staticRouteTitle } from './route-titles'

export interface RouteInfo {
  title: string
  icon: string
}

/**
 * Title and icon for a pathname: static routes first, then the backend menu. Real routes outside
 * the menu fall back to a title generated from the last segment; unknown paths (404s) return null.
 */
export function resolveRouteInfo(
  pathname: string,
  menuRoutes: readonly RouteResp[],
  router: RegisteredRouter,
  locale = getLocale()
) {
  const staticPath = pathname.replace(/\/+$/, '')
  const title = staticRouteTitle(staticPath, locale)
  if (title) return { title, icon: STATIC_ROUTE_ICONS[staticPath] ?? 'common' }

  const entry = findMenuByPath(menuRoutes, pathname)
  if (entry?.title) {
    return { title: entry.title, icon: entry.icon ?? 'common' }
  }

  if (!(pathname in router.routesByPath)) {
    return null
  }

  const segment = pathname.split('/').filter(Boolean).pop()
  return { title: segment ? formatSegmentTitle(segment) : translate(locale, 'nav.newTab'), icon: 'common' }
}

export function usePathname() {
  return useRouterState({ select: state => state.location.pathname })
}
