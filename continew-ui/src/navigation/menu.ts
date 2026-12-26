import type { LucideIcon } from 'lucide-react'

import { getLocale, type Locale } from '@/lib/i18n/locale'
import type { RouteResp } from '@/lib/api/types'

import { resolveMenuIcon } from './menu-icons'
import {
  ANALYSIS_PATH,
  DASHBOARD_PATH,
  HOME_PATH,
  STATIC_ROUTE_ICONS,
  STATIC_ROUTE_KEYS,
  staticRouteTitle
} from './route-titles'

export interface MenuItem {
  id: string
  title: string
  /** Backend path, used verbatim as the URL. */
  url: string
  icon?: LucideIcon
  /** External links open in a new tab instead of going through the router. */
  external?: boolean
  subItems?: MenuItem[]
}

export interface MenuGroup {
  id: string
  label?: string
  icon?: LucideIcon
  items: MenuItem[]
}

/**
 * A top-level navigation entry for the horizontal and two-column layouts: a labelled group
 * becomes one root with its items, and every loose item becomes a root of its own.
 */
export interface MenuRoot {
  id: string
  title: string
  icon?: LucideIcon
  /** Set when the root is a page itself instead of a container. */
  link?: MenuItem
  items: MenuItem[]
}

/** Backend menu type: 1 directory, 2 menu, 3 button. */
const TYPE_MENU = 2
const TYPE_BUTTON = 3

/** The backend stores paths with an optional query string, for example `?tab=site`. */
export function toPathname(path: string | null | undefined) {
  if (!path) return ''
  const queryIndex = path.indexOf('?')
  return queryIndex === -1 ? path : path.slice(0, queryIndex)
}

/** Buttons carry a permission code instead of a page, and hidden nodes are details. */
function isVisible(node: RouteResp) {
  return node.type !== TYPE_BUTTON && !node.isHidden
}

/**
 * Whether a node is a container for its children. Real menus stay pages even with children,
 * while navigation-only ancestors act as groups regardless of their backend type.
 */
function isGroupNode(node: RouteResp) {
  return Boolean(node.children?.length) && (node.type !== TYPE_MENU || Boolean(node.navigationOnly))
}

function toMenuItem(node: RouteResp): MenuItem {
  return {
    id: String(node.id),
    title: node.title,
    url: node.navigationOnly ? '' : (node.path ?? ''),
    icon: resolveMenuIcon(node.icon),
    external: Boolean(node.isExternal)
  }
}

/** Nested directories are flattened: the sidebar renders a single sub-item level. */
function toMenuSubItems(nodes: readonly RouteResp[]): MenuItem[] {
  return nodes.filter(isVisible).flatMap(node => {
    if (isGroupNode(node)) {
      const subItems = toMenuSubItems(node.children ?? [])
      if (subItems.length > 0) return subItems
      if (node.navigationOnly) return []
    }

    if (node.navigationOnly) return []
    return node.path ? [toMenuItem(node)] : []
  })
}

/** The dashboard is a top-level directory for every signed-in user, independent of `sys_menu`. */
function dashboardGroup(locale: Locale): MenuGroup {
  return {
    id: 'app-dashboard',
    label: staticRouteTitle(DASHBOARD_PATH, locale),
    icon: resolveMenuIcon(STATIC_ROUTE_ICONS[DASHBOARD_PATH]),
    items: [HOME_PATH, ANALYSIS_PATH].map(url => ({
      id: 'app' + url.replaceAll('/', '-'),
      title: staticRouteTitle(url, locale)!,
      url,
      icon: resolveMenuIcon(STATIC_ROUTE_ICONS[url])
    }))
  }
}

/**
 * Converts the backend menu tree into sidebar groups.
 *
 * A top-level directory becomes a labelled group, a menu becomes a link item, and a
 * directory nested inside a group becomes a collapsible parent item. Menus that sit
 * at the top level are collected into an unlabelled group before the backend directories.
 */
export function toMenuGroups(nodes: readonly RouteResp[], locale = getLocale()): MenuGroup[] {
  const groups: MenuGroup[] = []
  const looseItems: MenuItem[] = []

  for (const node of nodes.filter(isVisible)) {
    if (!isGroupNode(node)) {
      if (!node.navigationOnly && node.path) looseItems.push(toMenuItem(node))
      continue
    }

    const items = (node.children ?? []).filter(isVisible).flatMap(child => {
      if (isGroupNode(child)) {
        const subItems = toMenuSubItems(child.children ?? [])
        if (subItems.length > 0) return [{ ...toMenuItem(child), subItems }]
        if (child.navigationOnly) return []
      }

      if (child.navigationOnly) return []
      return child.path ? [toMenuItem(child)] : []
    })

    if (items.length > 0) {
      groups.push({ id: String(node.id), label: node.title, icon: resolveMenuIcon(node.icon), items })
    }
  }

  if (looseItems.length > 0) {
    groups.unshift({ id: 'root', items: looseItems })
  }

  return [dashboardGroup(locale), ...groups]
}

/** Finds the full trail of menu entries leading to a pathname, for breadcrumb navigation. */
export function findMenuTrail(nodes: readonly RouteResp[], pathname: string): RouteResp[] {
  for (const node of nodes) {
    if (!node.navigationOnly && toPathname(node.path) === pathname) {
      return [node]
    }

    if (node.children?.length) {
      const match = findMenuTrail(node.children, pathname)
      if (match.length > 0) {
        return [node, ...match]
      }
    }
  }

  return []
}

/** Finds the menu entry behind a pathname, so placeholders can show its title. */
export function findMenuByPath(nodes: readonly RouteResp[], pathname: string) {
  return findMenuTrail(nodes, pathname).at(-1)
}

/** Normalizes a pathname for menu matching: no query string, no trailing slash. */
function normalizePathname(pathname: string) {
  const path = toPathname(pathname).replace(/\/+$/, '')
  return path || '/'
}

/**
 * Whether the current user may open `pathname`.
 *
 * App-owned static pages stay reachable for everyone; every other page has to be present in
 * the menu the backend already filtered by permission. The check walks the raw nodes, so a
 * menu hidden from the sidebar (but still routable) also counts as reachable.
 */
export function isPathAllowed(nodes: readonly RouteResp[], pathname: string) {
  const path = normalizePathname(pathname)
  return Object.hasOwn(STATIC_ROUTE_KEYS, path) || Boolean(findMenuByPath(nodes, path))
}

/**
 * Classic tree menu: every labelled group becomes a collapsible parent holding its pages,
 * after the loose pages. The sidebar renders one sub level, so nested pages are lifted up.
 */
export function toMenuTree(groups: readonly MenuGroup[]): MenuGroup[] {
  const items = groups.flatMap<MenuItem>(group =>
    group.label
      ? [
          {
            id: group.id,
            title: group.label,
            url: '',
            icon: group.icon,
            subItems: group.items.flatMap(item => (item.subItems?.length ? item.subItems : [item]))
          }
        ]
      : group.items
  )

  return [{ id: 'tree', items }]
}

export function toMenuRoots(groups: readonly MenuGroup[]): MenuRoot[] {
  return groups.flatMap(group => {
    if (group.label) {
      return [{ id: group.id, title: group.label, icon: group.icon, items: group.items }]
    }

    return group.items.map(item =>
      item.subItems?.length
        ? { id: item.id, title: item.title, icon: item.icon, items: item.subItems }
        : { id: item.id, title: item.title, icon: item.icon, link: item, items: [] }
    )
  })
}

/** Whether a menu item, or one of its sub-items, is the page at `pathname`. */
export function isMenuItemActive(item: MenuItem, pathname: string): boolean {
  return toPathname(item.url) === pathname || Boolean(item.subItems?.some(sub => isMenuItemActive(sub, pathname)))
}

export function isMenuRootActive(root: MenuRoot, pathname: string) {
  return root.link ? isMenuItemActive(root.link, pathname) : root.items.some(item => isMenuItemActive(item, pathname))
}

/** The first page under a root or item, for "open the first child" navigation. */
export function firstMenuLeaf(items: readonly MenuItem[]): MenuItem | undefined {
  for (const item of items) {
    if (item.subItems?.length) {
      const leaf = firstMenuLeaf(item.subItems)
      if (leaf) return leaf
    } else {
      return item
    }
  }
  return undefined
}
