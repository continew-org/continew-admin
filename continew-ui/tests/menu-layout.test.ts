import { describe, expect, it } from 'vitest'

import type { RouteResp } from '@/lib/api/types'
import {
  findMenuTrail,
  firstMenuLeaf,
  isMenuRootActive,
  isPathAllowed,
  toMenuGroups,
  toMenuRoots,
  toMenuTree,
  toPathname
} from '@/navigation/menu'
import { ANALYSIS_PATH, HOME_PATH } from '@/navigation/route-titles'

function route(id: number, path?: string | null, options: Partial<RouteResp> = {}): RouteResp {
  return { id, path, type: 2, parentId: 0, title: path || String(id), name: path || '', component: '', ...options }
}

const routes = [
  route(1, '/system', {
    type: 1,
    title: '系统管理',
    children: [
      route(2, '/system/user'),
      route(3, '/system/log', { type: 1, children: [route(4, '/system/log/sms?tab=send')] }),
      route(5, '/system/hidden', { isHidden: true }),
      route(6, '', { type: 3 })
    ]
  }),
  route(7, 'https://example.org', { isExternal: true })
]

const dashboardPages = [HOME_PATH, ANALYSIS_PATH]

const navigationOnlyRoutes = [
  route(20, '/system', {
    type: 1,
    title: '系统管理',
    children: [
      route(21, '/system/nav', {
        title: '导航父菜单',
        navigationOnly: true,
        children: [route(22, '/system/page', { title: '真实页面' }), route(23, '/system/other', { title: '兄弟页面' })]
      }),
      route(24, '/system/nav-leaf', { title: '无子导航', navigationOnly: true }),
      route(25, '/system/hidden-page', { title: '隐藏真实页', isHidden: true })
    ]
  }),
  route(30, '/top-nav', {
    title: '顶层导航父菜单',
    navigationOnly: true,
    children: [
      route(31, '/top-page', { title: '顶层真实页面' }),
      route(32, '/top-empty', { title: '空导航子项', navigationOnly: true })
    ]
  }),
  route(40, '/empty-nav', { title: '空顶层导航', navigationOnly: true })
]

interface LayoutItem {
  url: string
  subItems?: LayoutItem[]
}

function collectItemUrls(items: readonly LayoutItem[]): string[] {
  return items.flatMap(item => [item.url, ...(item.subItems ? collectItemUrls(item.subItems) : [])])
}

describe('navigation-only route ancestors', () => {
  it('renders a top-level type-2 navigation-only node as a labelled group without a page link', () => {
    const groups = toMenuGroups(navigationOnlyRoutes)
    expect(groups.map(group => group.label)).toEqual(['仪表盘', '系统管理', '顶层导航父菜单'])

    const topNavGroup = groups[2]
    expect(topNavGroup.items.map(item => item.id)).toEqual(['31'])
    expect(topNavGroup.items[0]?.url).toBe('/top-page')

    const systemGroup = groups[1]
    expect(systemGroup.items).toMatchObject([
      {
        id: '21',
        url: '',
        subItems: [
          { id: '22', url: '/system/page' },
          { id: '23', url: '/system/other' }
        ]
      }
    ])
    expect(collectItemUrls(groups.flatMap(group => group.items))).not.toContain('/system/nav')
    expect(collectItemUrls(groups.flatMap(group => group.items))).not.toContain('/system/nav-leaf')
    expect(collectItemUrls(groups.flatMap(group => group.items))).not.toContain('/empty-nav')
  })

  it('keeps navigation-only ancestors as non-clickable roots', () => {
    const roots = toMenuRoots(toMenuGroups(navigationOnlyRoutes))
    const topNavRoot = roots.find(root => root.id === '30')
    expect(topNavRoot?.link).toBeUndefined()
    expect(topNavRoot?.items.map(item => item.url)).toEqual(['/top-page'])

    const systemRoot = roots.find(root => root.id === '20')
    expect(systemRoot?.items[0]).toMatchObject({ id: '21', url: '' })
  })

  it('matches only the real leaf path while keeping the navigation trail', () => {
    expect(findMenuTrail(navigationOnlyRoutes, '/system/page').map(node => node.id)).toEqual([20, 21, 22])
    expect(findMenuTrail(navigationOnlyRoutes, '/system/nav')).toEqual([])
    expect(findMenuTrail(navigationOnlyRoutes, '/system/nav-leaf')).toEqual([])
    expect(findMenuTrail(navigationOnlyRoutes, '/top-nav')).toEqual([])
    expect(isPathAllowed(navigationOnlyRoutes, '/system/page')).toBe(true)
    expect(isPathAllowed(navigationOnlyRoutes, '/system/hidden-page')).toBe(true)
    expect(isPathAllowed(navigationOnlyRoutes, '/system/nav')).toBe(false)
    expect(isPathAllowed(navigationOnlyRoutes, '/top-nav')).toBe(false)
  })
})

describe('menu layout projections', () => {
  it('shows dashboard pages directly under a labelled group even without backend routes', () => {
    const groups = toMenuGroups([])
    expect(groups.map(group => group.label)).toEqual(['仪表盘'])
    expect(groups[0].items.map(item => item.url)).toEqual(dashboardPages)
  })

  it('keeps the dashboard first without regrouping loose pages or nested backend directories', () => {
    const groups = toMenuGroups(routes)
    expect(groups.map(group => group.label)).toEqual(['仪表盘', undefined, '系统管理'])
    expect(groups[1].items).toMatchObject([{ id: '7', external: true }])
    expect(groups[2].items).toMatchObject([{ id: '2' }, { id: '3', subItems: [{ id: '4' }] }])
  })

  it('turns both directories into non-link parents in the classic sidebar', () => {
    const [tree] = toMenuTree(toMenuGroups(routes))
    expect(tree.items.map(item => [item.id, item.subItems?.map(child => child.url)])).toEqual([
      ['app-dashboard', dashboardPages],
      ['7', undefined],
      ['1', ['/system/user', '/system/log/sms?tab=send']]
    ])
    expect(tree.items.filter(item => item.subItems).map(item => item.url)).toEqual(['', ''])
  })

  it('keeps horizontal and split-layout roots selectable with the same active and first pages', () => {
    const roots = toMenuRoots(toMenuGroups(routes))
    expect(roots.map(root => root.id)).toEqual(['app-dashboard', '7', '1'])
    expect(roots[0].items.map(item => item.url)).toEqual(dashboardPages)
    expect(firstMenuLeaf(roots[0].items)?.url).toBe(HOME_PATH)
    expect(roots[1].link?.external).toBe(true)
    expect(roots.filter(root => isMenuRootActive(root, ANALYSIS_PATH))).toEqual([roots[0]])
    expect(roots.filter(root => isMenuRootActive(root, '/system/log/sms'))).toEqual([roots[2]])
  })

  it('drops unusable entries without a path while keeping pathless directories that have children', () => {
    const malformed = [
      route(10, null, { type: 1, title: '空目录' }),
      route(11, undefined, { title: '缺路径菜单' }),
      route(12, null, {
        type: 1,
        title: '分组',
        children: [route(13, '/group/page'), route(14, null, { title: '无路径页面' })]
      }),
      route(15, null, {
        type: 1,
        title: '嵌套',
        children: [route(16, null, { type: 1, title: '子目录', children: [route(17, '/nested/page')] })]
      }),
      route(18, '/plain-dir', { type: 1, title: '独立目录' })
    ]

    const groups = toMenuGroups(malformed)
    expect(groups.map(group => group.label)).toEqual(['仪表盘', undefined, '分组', '嵌套'])
    expect(groups[1].items.map(item => item.id)).toEqual(['18'])
    expect(groups[2].items.map(item => item.id)).toEqual(['13'])
    expect(groups[3].items).toMatchObject([{ id: '16', url: '', subItems: [{ id: '17', url: '/nested/page' }] }])

    const roots = toMenuRoots(groups)
    expect(firstMenuLeaf(roots[3].items)?.url).toBe('/nested/page')
    expect(roots.filter(root => isMenuRootActive(root, '/nested/page')).map(root => root.id)).toEqual(['15'])
    expect(() => toMenuTree(groups)).not.toThrow()
    expect(toPathname(null)).toBe('')
    expect(toPathname(undefined)).toBe('')
    expect(toPathname('/a?tab=1')).toBe('/a')
    expect(findMenuTrail(malformed, '/nested/page').map(node => node.id)).toEqual([15, 16, 17])
    expect(isPathAllowed(malformed, '/nested/page')).toBe(true)
    expect(isPathAllowed(malformed, '/missing')).toBe(false)
  })
})
