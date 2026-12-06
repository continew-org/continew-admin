import { useRouter } from '@tanstack/react-router'

import { useMenuRoutes } from '@/hooks/use-menu'
import { useI18n } from '@/lib/i18n'
import { resolveRouteInfo, usePathname, type RouteInfo } from '@/navigation/route-info'

export { resolveRouteInfo, usePathname }

/** Route info for the current page; re-renders only when the pathname or the menu changes. */
export function useCurrentRouteInfo(): RouteInfo | null {
  const { locale } = useI18n()
  const router = useRouter()
  const pathname = usePathname()
  const { data: menuRoutes } = useMenuRoutes()

  return resolveRouteInfo(pathname, menuRoutes ?? [], router, locale)
}
