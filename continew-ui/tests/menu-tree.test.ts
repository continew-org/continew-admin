import { describe, expect, it } from 'vitest'

import type { MenuResp } from '@/lib/api/menu'

import {
  buildFilteredNavTree,
  collectExpandableIds,
  countDescendants,
  flattenNavTree,
  isValidParent,
  menuSubtreeMatches,
  nextSortValue,
  pickFallbackMenuId,
  pickFirstFilteredMenuId,
  resolveCreateTarget
} from '../src/routes/(main)/(app)/system/menu/-components/menu-tree'

function menu(id: number, type: MenuResp['type'], options: Partial<MenuResp> = {}): MenuResp {
  return {
    id,
    parentId: null,
    title: `m${id}`,
    type,
    path: null,
    name: null,
    component: null,
    redirect: null,
    icon: null,
    isExternal: false,
    isCache: false,
    isHidden: false,
    permission: null,
    sort: id,
    status: 1,
    ...options
  }
}

const tree: MenuResp[] = [
  menu(1, 1, {
    title: '系统管理',
    children: [
      menu(2, 2, {
        title: '用户管理',
        titleEn: 'Users',
        path: '/system/user',
        sort: 2,
        children: [menu(3, 3, { title: '删除', permission: 'system:user:delete' })]
      }),
      menu(4, 2, { title: '角色管理', path: '/system/role', sort: 1, status: 2 })
    ]
  }),
  menu(5, 1, { title: '监控', sort: 2 })
]

describe('nextSortValue', () => {
  it('goes one past the largest sibling of the same type even when sort values have gaps', () => {
    const siblings = [menu(1, 2, { sort: 1 }), menu(2, 2, { sort: 5 }), menu(3, 3, { sort: 99 })]
    expect(nextSortValue(siblings, 2)).toBe(6)
    expect(nextSortValue([], 2)).toBe(1)
  })
})

describe('buildFilteredNavTree', () => {
  it('drops buttons from the tree, counts them on their menu and orders by sort', () => {
    const result = buildFilteredNavTree(tree, '', 'all')
    const children = result[0].children
    expect(children.map(item => item.node.id)).toEqual([4, 2])
    expect(children[1].buttonCount).toBe(1)
    expect(children[1].children).toEqual([])
  })

  it('keeps ancestors of a menu that matches through its button permission', () => {
    const result = buildFilteredNavTree(tree, 'user:delete', 'all')
    expect(result.map(item => item.node.id)).toEqual([1])
    expect(result[0].children.map(item => item.node.id)).toEqual([2])
  })

  it('matches a menu by its English title and keeps the ancestor path', () => {
    const result = buildFilteredNavTree(tree, 'users', 'all')
    expect(result.map(item => item.node.id)).toEqual([1])
    expect(result[0].children.map(item => item.node.id)).toEqual([2])
  })

  it('filters by status and still keeps the parent path', () => {
    const result = buildFilteredNavTree(tree, '', '2')
    expect(result.map(item => item.node.id)).toEqual([1])
    expect(result[0].children.map(item => item.node.id)).toEqual([4])
  })
})

describe('flattenNavTree', () => {
  const nav = buildFilteredNavTree(tree, '', 'all')

  it('only descends into expanded branches unless forced open', () => {
    expect(collectExpandableIds(nav)).toEqual(['1'])
    expect(flattenNavTree(nav, new Set(), false).map(row => row.node.id)).toEqual([1, 5])
    expect(flattenNavTree(nav, new Set(['1']), false).map(row => [row.node.id, row.depth])).toEqual([
      [1, 0],
      [4, 1],
      [2, 1],
      [5, 0]
    ])
    expect(flattenNavTree(nav, new Set(), true)).toHaveLength(4)
  })

  it('prefers the first menu page over a directory as the filtered default', () => {
    expect(pickFirstFilteredMenuId(nav)).toBe(4)
  })
})

describe('pickFallbackMenuId', () => {
  it('moves to the first remaining sibling by sort order', () => {
    expect(pickFallbackMenuId(tree, 4)).toBe(2)
  })

  it('falls back to the parent directory when no navigable sibling is left', () => {
    const onlyChild: MenuResp[] = [menu(1, 1, { children: [menu(2, 2), menu(3, 3, { parentId: 2 })] })]
    expect(pickFallbackMenuId(onlyChild, 2)).toBe(1)
  })

  it('returns null when no navigable node remains', () => {
    expect(pickFallbackMenuId([menu(1, 1)], 1)).toBeNull()
  })
})

describe('buildFilteredNavTree with status filter', () => {
  it('surfaces a disabled button under an enabled menu', () => {
    const withDisabledButton: MenuResp[] = [
      menu(1, 2, { title: '用户管理', children: [menu(2, 3, { title: '删除', status: 2 })] })
    ]
    const result = buildFilteredNavTree(withDisabledButton, '', '2')
    expect(result.map(item => item.node.id)).toEqual([1])
  })

  it('requires the button to satisfy both filters at once', () => {
    const nodes: MenuResp[] = [
      menu(1, 2, {
        children: [menu(2, 3, { title: '删除', status: 2 }), menu(3, 3, { title: '新增', status: 1 })]
      })
    ]
    expect(buildFilteredNavTree(nodes, '新增', '2')).toEqual([])
    expect(menuSubtreeMatches(nodes[0], '新增', '1')).toBe(true)
  })
})

describe('isValidParent', () => {
  const dir = menu(1, 1)
  const page = menu(2, 2)
  const button = menu(3, 3)

  it('keeps directories in directories, menus under directories or menus, and buttons under menus', () => {
    expect(isValidParent(null, 1)).toBe(true)
    expect(isValidParent(page, 1)).toBe(false)
    expect(isValidParent(null, 2)).toBe(true)
    expect(isValidParent(page, 2)).toBe(true)
    expect(isValidParent(button, 2)).toBe(false)
    expect(isValidParent(null, 3)).toBe(false)
    expect(isValidParent(dir, 3)).toBe(false)
    expect(isValidParent(page, 3)).toBe(true)
  })
})

describe('resolveCreateTarget', () => {
  it('creates a root directory when nothing is selected', () => {
    expect(resolveCreateTarget(null)).toEqual({ parentId: null, defaultType: 1 })
  })

  it('creates inside a selected directory and beside a selected menu', () => {
    expect(resolveCreateTarget(menu(1, 1))).toEqual({ parentId: 1, defaultType: 2 })
    expect(resolveCreateTarget(menu(2, 2, { parentId: 1 }))).toEqual({ parentId: 1, defaultType: 2 })
    expect(resolveCreateTarget(menu(3, 2, { parentId: null }))).toEqual({ parentId: null, defaultType: 1 })
  })
})

describe('countDescendants', () => {
  it('counts nested nav nodes and buttons separately', () => {
    expect(countDescendants(tree[0])).toEqual({ navCount: 2, buttonCount: 1 })
    expect(countDescendants(tree[1])).toEqual({ navCount: 0, buttonCount: 0 })
  })
})
