import { FileText, Folder } from 'lucide-react'

import type { TypeTone } from '@/components/data-badge'
import type { TreeNodeData } from '@/components/ui/tree'
import { MENU_STATUS, MENU_TYPE, type MenuResp, type MenuType } from '@/lib/api/menu'
import { getLocale, type Locale } from '@/lib/i18n/locale'
import { t } from '@/lib/i18n/messages'
import { menuDisplayTitle } from '@/lib/translated-name'
import { resolveMenuIcon } from '@/navigation/menu-icons'

export const MENU_TYPE_TONES: Record<MenuType, TypeTone> = {
  [MENU_TYPE.DIRECTORY]: 'blue',
  [MENU_TYPE.MENU]: 'teal',
  [MENU_TYPE.BUTTON]: 'violet'
}

/**
 * Whether `parent` (`null` = root) may own a node of `type`: directories nest only in directories,
 * menus sit in a directory or another menu (sub-pages such as the config tabs), buttons only in menus.
 */
export function isValidParent(parent: MenuResp | null, type: MenuType): boolean {
  if (type === MENU_TYPE.BUTTON) return parent?.type === MENU_TYPE.MENU
  if (type === MENU_TYPE.DIRECTORY) return parent === null || parent.type === MENU_TYPE.DIRECTORY
  return parent === null || parent.type !== MENU_TYPE.BUTTON
}

/** Why `isValidParent` fails, phrased for the parent field. */
export function parentErrorMessage(type: MenuType): string {
  if (type === MENU_TYPE.BUTTON) return t('menu.parentButton')
  if (type === MENU_TYPE.DIRECTORY) return t('menu.parentDirectory')
  return t('menu.parentNotButton')
}

/**
 * Builds the parent picker's node mapper for a node type. Buttons are never offered as a parent;
 * directories stay visible for a button only as non-selectable containers, so its menus remain reachable.
 */
export function createParentNodeMapper(type: MenuType, locale: Locale = getLocale()) {
  const map = (nodes: MenuResp[], disabledIds: ReadonlySet<string>): TreeNodeData<MenuResp>[] =>
    nodes
      .filter(
        node => node.type !== MENU_TYPE.BUTTON && (type !== MENU_TYPE.DIRECTORY || node.type === MENU_TYPE.DIRECTORY)
      )
      .map(node => ({
        id: String(node.id),
        parentId: node.parentId ? String(node.parentId) : null,
        label: menuDisplayTitle(node, locale),
        icon: node.icon ? resolveMenuIcon(node.icon) : node.type === MENU_TYPE.DIRECTORY ? Folder : FileText,
        disabled: disabledIds.has(String(node.id)) || !isValidParent(node, type),
        data: node,
        children: node.children?.length ? map(node.children, disabledIds) : undefined
      }))
  return map
}

/** Where the page-level "add" button creates: beside the selected node, or at the root when nothing is selected. */
export function resolveCreateTarget(selected: MenuResp | null): {
  parentId: string | number | null
  defaultType: MenuType
} {
  const parentId =
    selected === null ? null : selected.type === MENU_TYPE.DIRECTORY ? selected.id : (selected.parentId ?? null)
  return { parentId, defaultType: parentId === null ? MENU_TYPE.DIRECTORY : MENU_TYPE.MENU }
}

/** Descendant counts for the cascade-delete warning: nav nodes (directories and menus) and buttons. */
export function countDescendants(node: MenuResp): { navCount: number; buttonCount: number } {
  let navCount = 0
  let buttonCount = 0
  function walk(list: readonly MenuResp[]) {
    for (const child of list) {
      if (child.type === MENU_TYPE.BUTTON) buttonCount += 1
      else navCount += 1
      if (child.children?.length) walk(child.children)
    }
  }
  walk(node.children ?? [])
  return { navCount, buttonCount }
}

export function getMenuButtonCount(node: MenuResp): number {
  return (node.children ?? []).filter(child => child.type === MENU_TYPE.BUTTON).length
}

export function findMenuNodeById(nodes: readonly MenuResp[], id: string | number | null | undefined): MenuResp | null {
  if (id === null || id === undefined) return null
  const target = String(id)
  for (const node of nodes) {
    if (String(node.id) === target) return node
    if (node.children?.length) {
      const found = findMenuNodeById(node.children, target)
      if (found) return found
    }
  }
  return null
}

/** Next `sort` for a new node: one past the largest sibling value of the same type, so gaps never cause duplicates. */
export function nextSortValue(siblings: readonly MenuResp[], type: MenuType): number {
  return siblings.reduce((max, sibling) => (sibling.type === type ? Math.max(max, sibling.sort ?? 0) : max), 0) + 1
}

/** Picks the first visible top-level nav node (`type = 1` or `2`, sorted by `sort`). */
export function pickInitialMenuId(
  nodes: readonly MenuResp[],
  excludeId?: string | number | null
): string | number | null {
  const skipped = excludeId != null ? String(excludeId) : null
  const sorted = sortBySortOrder(nodes)
  const firstTop = sorted.find(node => node.type !== MENU_TYPE.BUTTON && (!skipped || String(node.id) !== skipped))
  return firstTop ? firstTop.id : null
}

/** Picks a neighbor sibling, parent directory, or first available nav node after deleting the selected node. */
export function pickFallbackMenuId(nodes: readonly MenuResp[], deletedId: string | number): string | number | null {
  const deletedKey = String(deletedId)

  function findContext(
    list: readonly MenuResp[],
    parent: MenuResp | null
  ): { siblings: readonly MenuResp[]; parent: MenuResp | null } | null {
    for (const node of list) {
      if (String(node.id) === deletedKey) return { siblings: list, parent }
      if (node.children?.length) {
        const found = findContext(node.children, node)
        if (found) return found
      }
    }
    return null
  }

  const ctx = findContext(nodes, null)
  if (ctx) {
    const navSiblings = sortBySortOrder(ctx.siblings).filter(
      item => item.type !== MENU_TYPE.BUTTON && String(item.id) !== deletedKey
    )
    if (navSiblings.length > 0) return navSiblings[0].id
    if (ctx.parent && ctx.parent.type !== MENU_TYPE.BUTTON) return ctx.parent.id
  }

  return pickInitialMenuId(nodes, deletedId)
}

export function findAncestorIds(nodes: readonly MenuResp[], targetId: string | number): string[] {
  const target = String(targetId)
  for (const node of nodes) {
    if (String(node.id) === target) return []
    if (node.children?.length) {
      const sub = findAncestorIds(node.children, target)
      if (sub.length > 0 || node.children.some(child => String(child.id) === target)) {
        return [String(node.id), ...sub]
      }
    }
  }
  return []
}

export type NavStatusFilter = 'all' | '1' | '2'

export interface FilteredNavNode {
  node: MenuResp
  buttonCount: number
  children: FilteredNavNode[]
}

export function sortBySortOrder(nodes: readonly MenuResp[]): MenuResp[] {
  return [...nodes].sort((a, b) => (a.sort ?? 0) - (b.sort ?? 0))
}

export function menuMatchesStatus(node: MenuResp, statusFilter: NavStatusFilter): boolean {
  return statusFilter === 'all' || node.status === Number(statusFilter)
}

/** `lowerKeyword` must already be trimmed and lower-cased; an empty keyword matches everything. */
export function menuMatchesKeyword(node: MenuResp, lowerKeyword: string): boolean {
  if (!lowerKeyword) return true
  return (
    node.title.toLowerCase().includes(lowerKeyword) ||
    Boolean(node.titleEn?.toLowerCase().includes(lowerKeyword)) ||
    Boolean(node.path?.toLowerCase().includes(lowerKeyword)) ||
    Boolean(node.permission?.toLowerCase().includes(lowerKeyword))
  )
}

/** The node itself satisfies both the status and the keyword filter. */
export function menuMatchesFilter(node: MenuResp, lowerKeyword: string, statusFilter: NavStatusFilter): boolean {
  return menuMatchesStatus(node, statusFilter) && menuMatchesKeyword(node, lowerKeyword)
}

/** The node or any descendant, buttons included, satisfies the filter. */
export function menuSubtreeMatches(node: MenuResp, lowerKeyword: string, statusFilter: NavStatusFilter): boolean {
  return (
    menuMatchesFilter(node, lowerKeyword, statusFilter) ||
    (node.children ?? []).some(child => menuSubtreeMatches(child, lowerKeyword, statusFilter))
  )
}

/**
 * Strips `type = 3` button nodes from the navigation tree while counting them on each menu,
 * preserving ancestor paths when keyword/status filtering matches nested menus or their buttons.
 */
export function buildFilteredNavTree(
  nodes: readonly MenuResp[],
  keyword: string,
  statusFilter: NavStatusFilter
): FilteredNavNode[] {
  const q = keyword.trim().toLowerCase()

  function visit(node: MenuResp): FilteredNavNode | null {
    if (node.type === MENU_TYPE.BUTTON) return null

    const rawChildren = sortBySortOrder(node.children ?? [])
    const navChildren = rawChildren.map(visit).filter((item): item is FilteredNavNode => item !== null)
    const buttons = rawChildren.filter(child => child.type === MENU_TYPE.BUTTON)

    const selfMatches =
      menuMatchesFilter(node, q, statusFilter) || buttons.some(button => menuMatchesFilter(button, q, statusFilter))

    if (selfMatches || navChildren.length > 0) {
      return { node, buttonCount: buttons.length, children: navChildren }
    }
    return null
  }

  return sortBySortOrder(nodes)
    .map(visit)
    .filter((item): item is FilteredNavNode => item !== null)
}

export function collectFilteredNavIds(nodes: readonly FilteredNavNode[]): Set<string> {
  const ids = new Set<string>()
  function walk(list: readonly FilteredNavNode[]) {
    for (const item of list) {
      ids.add(String(item.node.id))
      if (item.children.length > 0) walk(item.children)
    }
  }
  walk(nodes)
  return ids
}

/** Ids of the nodes that own nav children, i.e. the ones the expand/collapse controls act on. */
export function collectExpandableIds(nodes: readonly FilteredNavNode[]): string[] {
  const ids: string[] = []
  for (const item of nodes) {
    if (item.children.length > 0) {
      ids.push(String(item.node.id), ...collectExpandableIds(item.children))
    }
  }
  return ids
}

export interface FlatNavRow {
  node: MenuResp
  depth: number
  hasNavChildren: boolean
  isExpanded: boolean
  buttonCount: number
}

/** Flattens the visible part of the nav tree in display order; `forceExpand` opens every branch. */
export function flattenNavTree(
  nodes: readonly FilteredNavNode[],
  expandedIds: ReadonlySet<string>,
  forceExpand: boolean,
  depth = 0
): FlatNavRow[] {
  const rows: FlatNavRow[] = []
  for (const item of nodes) {
    const hasNavChildren = item.children.length > 0
    const isExpanded = hasNavChildren && (forceExpand || expandedIds.has(String(item.node.id)))
    rows.push({ node: item.node, depth, hasNavChildren, isExpanded, buttonCount: item.buttonCount })
    if (isExpanded) {
      rows.push(...flattenNavTree(item.children, expandedIds, forceExpand, depth + 1))
    }
  }
  return rows
}

/** First menu page (`type = 2`) in display order, else the first node; the whole tree is visible under a filter. */
export function pickFirstFilteredMenuId(nodes: readonly FilteredNavNode[]): string | number | null {
  let firstNode: string | number | null = null
  function walk(list: readonly FilteredNavNode[]): string | number | null {
    for (const item of list) {
      if (firstNode === null) firstNode = item.node.id
      if (item.node.type === MENU_TYPE.MENU) return item.node.id
      if (item.children.length > 0) {
        const hit = walk(item.children)
        if (hit !== null) return hit
      }
    }
    return null
  }
  return walk(nodes) ?? firstNode
}

/** Status the tree dims and badges as unavailable. */
export function isMenuDisabled(node: MenuResp): boolean {
  return node.status === MENU_STATUS.DISABLED
}
