import { expect, test, type Locator } from '@playwright/test'

import {
  AUTH_STATE_FILE,
  E2E_USERNAME,
  apiResponse,
  collectSidebarTitles,
  findTitleByPath,
  isApiPath,
  loginViaUi,
  verifyLogout,
  type ApiEnvelope,
  type PageData,
  type RouteNode
} from './helpers'
import {
  appTabbar,
  cardAction,
  tabbarViewport,
  listCardTitle,
  pinnedCells,
  roleWorkbenchSearch,
  tableViewport,
  sidebar,
  sidebarMenuItem,
  tableBodyRows,
  userMenuLogoutItem,
  userMenuTrigger
} from './selectors'

const MENU_API = '/api/auth/user/route'
const NOTICE_LIST_API = '/api/system/notice'
const USER_INFO_API = '/api/auth/user/info'
const REFRESH_API = '/api/auth/refresh'

async function expectCenteredActions(table: Locator, visibleHeader = true) {
  const measurements = await table.evaluate(element => {
    const header = element.querySelector('thead [data-pinned="end"]')!
    const headerRect = header.getBoundingClientRect()
    const walker = document.createTreeWalker(header, NodeFilter.SHOW_TEXT)
    const textRects: DOMRect[] = []
    while (walker.nextNode()) {
      if (!walker.currentNode.textContent?.trim()) continue
      const range = document.createRange()
      range.selectNodeContents(walker.currentNode)
      textRects.push(range.getBoundingClientRect())
    }
    const textLeft = Math.min(...textRects.map(rect => rect.left))
    const textRight = Math.max(...textRects.map(rect => rect.right))
    const rows = [...element.querySelectorAll('tbody [data-pinned="end"]')].flatMap(cell => {
      const buttons = [...cell.querySelectorAll('button')].map(button => button.getBoundingClientRect())
      if (!buttons.length) return []
      const rect = cell.getBoundingClientRect()
      return [
        {
          leftGap: Math.min(...buttons.map(button => button.left)) - rect.left,
          rightGap: rect.right - Math.max(...buttons.map(button => button.right))
        }
      ]
    })
    return { headerOffset: (textLeft + textRight - headerRect.left - headerRect.right) / 2, rows }
  })
  if (visibleHeader) expect(Math.abs(measurements.headerOffset)).toBeLessThan(1)
  expect(measurements.rows.length).toBeGreaterThan(0)
  for (const row of measurements.rows) {
    expect(row.leftGap).toBeGreaterThanOrEqual(0)
    expect(row.rightGap).toBeGreaterThanOrEqual(0)
    expect(Math.abs(row.leftGap - row.rightGap)).toBeLessThan(1)
  }
}

test.describe('流程一：登录', () => {
  test('登录成功进入首页，侧栏渲染当前账号有权限的菜单', async ({ page }) => {
    const menuResponsePromise = page.waitForResponse(
      r => isApiPath(r.url(), MENU_API) && r.request().method() === 'GET'
    )
    await loginViaUi(page)

    // 业务断言基准来自后端菜单接口的实返数据：按钮型与隐藏项已过滤，不硬编码菜单名
    const menuResponse = await menuResponsePromise
    expect(menuResponse.ok()).toBeTruthy()
    // 浏览器拿到的是全局响应封装，应用侧的 RouteResp[] 在 data 字段里
    const menuPayload = (await menuResponse.json()) as ApiEnvelope<RouteNode[]>
    expect(menuPayload.success).toBe(true)
    const routes = menuPayload.data
    const titles = collectSidebarTitles(routes)
    expect(titles.length).toBeGreaterThan(0)

    const sidebarLocator = sidebar(page)
    for (const title of titles) {
      await expect(sidebarMenuItem(sidebarLocator, title)).toBeVisible()
    }
    await expect(page).not.toHaveURL(/\/auth\/login/)
  })
})

test.describe('只读流程（共享认证态）', () => {
  test.use({ storageState: AUTH_STATE_FILE })

  test('流程二：业务列表页数据加载成功', async ({ page }) => {
    const listResponsePromise = page.waitForResponse(
      r => isApiPath(r.url(), NOTICE_LIST_API) && r.request().method() === 'GET'
    )
    await page.goto('/system/notice')

    // 先等接口成功响应，再按响应的 total/list 分支断言（初始化脚本里该表可能无数据）
    const listResponse = await listResponsePromise
    expect(listResponse.ok()).toBeTruthy()
    const payload = (await listResponse.json()) as ApiEnvelope<PageData<{ id: number | string }>>
    expect(payload.success).toBe(true)

    if (payload.data.total > 0) {
      expect(payload.data.list.length).toBeGreaterThan(0)
      await expect(tableBodyRows(page).first()).toBeVisible()
      await expect(page.getByText(new RegExp(`共\\s*${payload.data.total}\\s*条`))).toBeVisible()
    } else {
      await expect(page.getByText('暂无数据')).toBeVisible()
    }
    // 两个分支都必须排除错误态
    await expect(page.getByText('数据加载失败')).toHaveCount(0)
  })

  test('部门修改直接显示，更多菜单保留添加下级和内置保护', async ({ page }) => {
    await page.goto('/system/dept')
    const row = tableBodyRows(page).first()
    const edit = row.getByRole('button', { name: '修改部门', exact: true })
    await expect(edit).toBeVisible()
    await expect(edit).toHaveAttribute('title', '修改部门')
    await expectCenteredActions(page.getByRole('table'))
    await edit.focus()
    await page.keyboard.press('Enter')
    const drawer = page.getByRole('dialog', { name: '修改部门', exact: true })
    await expect(drawer).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(drawer).toHaveCount(0)
    await row.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '修改部门', exact: true })).toHaveCount(0)
    await expect(page.getByRole('menuitem', { name: '内置部门', exact: true })).toBeDisabled()
    await page.getByRole('menuitem', { name: '添加下级', exact: true }).click()
    await expect(page.getByRole('dialog', { name: '新增部门', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')
  })

  for (const width of [390, 1024]) {
    test(`用户管理横向滚动时仅操作固定右侧（${width}px）`, async ({ page }) => {
      await page.setViewportSize({ width, height: 900 })
      await page.goto('/system/user')
      const row = tableBodyRows(page).first()
      await expect(row.getByRole('button', { name: '用户详情', exact: true })).toBeVisible()
      const end = pinnedCells(row, 'end')
      await expect(pinnedCells(row, 'start')).toHaveCount(0)
      await expect(end).toHaveCount(1)
      await expectCenteredActions(page.getByRole('table'))
      const nickname = page.getByRole('columnheader', { name: '昵称', exact: true })
      const before = await nickname.boundingBox()
      const endBefore = await end.boundingBox()
      const viewport = tableViewport(page)
      await viewport.evaluate(element => {
        element.scrollLeft = (element.scrollWidth - element.clientWidth) / 2
      })
      await expect.poll(() => viewport.evaluate(element => element.scrollLeft)).toBeGreaterThan(0)
      const scrollLeft = await viewport.evaluate(element => element.scrollLeft)
      expect((await nickname.boundingBox())?.x).toBeCloseTo(before!.x - scrollLeft, 0)
      expect((await end.boundingBox())?.x).toBeCloseTo(endBefore!.x, 0)
      await expect(end).toHaveCSS('position', 'sticky')
      const actionHeader = page.getByRole('columnheader', { name: '操作', exact: true })
      await expect(actionHeader).toHaveCSS('z-index', '20')
      const shadow = () => end.evaluate(element => getComputedStyle(element, '::after').boxShadow)
      await expect.poll(shadow).not.toBe('none')
      const headerShadow = await actionHeader.evaluate(element => getComputedStyle(element, '::after').boxShadow)
      expect(headerShadow).toBe(await shadow())
      const edge = await end.evaluate(element => {
        const style = getComputedStyle(element, '::after')
        return {
          width: Number.parseFloat(style.width),
          right: Number.parseFloat(style.right),
          cellWidth: element.getBoundingClientRect().width,
          pointerEvents: style.pointerEvents
        }
      })
      expect(edge.width).toBe(12)
      expect(edge.right).toBeCloseTo(edge.cellWidth, 0)
      expect(edge.pointerEvents).toBe('none')
      await viewport.evaluate(element => {
        element.scrollLeft = element.scrollWidth
      })
      await expect.poll(shadow).toBe('none')
      expect(await actionHeader.evaluate(element => getComputedStyle(element, '::after').boxShadow)).toBe('none')
      await viewport.evaluate(element => {
        element.scrollLeft = 0
      })
      await expect.poll(shadow).not.toBe('none')
      await row.getByRole('button', { name: '用户详情', exact: true }).click()
      await expect(page.getByRole('dialog', { name: '用户详情', exact: true })).toBeVisible()
      await page.keyboard.press('Escape')
      if (width === 1024) {
        await page.setViewportSize({ width: 2560, height: 900 })
        await expect.poll(() => viewport.evaluate(element => element.scrollWidth - element.clientWidth)).toBe(0)
        await expect.poll(shadow).toBe('none')
        await expectCenteredActions(page.getByRole('table'))
        await page.getByRole('button', { name: '切换语言，当前：简体中文', exact: true }).click()
        await page.getByRole('menuitemradio', { name: 'English', exact: true }).click()
        await expect(page.getByRole('columnheader', { name: 'Actions', exact: true })).toBeVisible()
        await expectCenteredActions(page.getByRole('table'))
      }
    })
  }

  test('菜单直属下级与按钮权限均直接修改，导航与删除保留在更多中', async ({ page }) => {
    await page.setViewportSize({ width: 1024, height: 900 })
    await page.goto('/system/menu')
    const child = page.getByRole('row').filter({ has: page.getByRole('button', { name: '用户管理', exact: true }) })
    await expect(child.getByRole('button', { name: '修改', exact: true })).toBeVisible()
    await expectCenteredActions(page.getByRole('table'))
    await child.getByRole('button', { name: '修改', exact: true }).click()
    await expect(page.getByRole('dialog').locator('input[name="title"]')).toHaveValue('用户管理')
    await page.keyboard.press('Escape')
    await child.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '修改', exact: true })).toHaveCount(0)
    await expect(page.getByRole('menuitem', { name: '删除', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')
    await child.getByRole('button', { name: '用户管理', exact: true }).click()
    const buttonColumn = page.getByRole('columnheader', { name: '按钮名称', exact: true })
    const buttonTable = page.getByRole('table').filter({ has: buttonColumn })
    await expect(buttonColumn).toBeVisible()
    await expectCenteredActions(buttonTable)
    const buttonRow = tableBodyRows(buttonTable).first()
    const title = await buttonRow.getByRole('cell').first().innerText()
    await buttonRow.getByRole('button', { name: '修改', exact: true }).click()
    await expect(page.getByRole('dialog').locator('input[name="title"]')).toHaveValue(title)
    await page.keyboard.press('Escape')
    await buttonRow.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '修改', exact: true })).toHaveCount(0)
    await expect(page.getByRole('menuitem', { name: '删除', exact: true })).toBeVisible()
  })

  test('本地与对象存储修改直出，默认存储不显示危险操作', async ({ page }) => {
    const storages = [
      {
        id: 901001,
        name: '默认本地存储',
        code: 'local',
        type: 1,
        status: 1,
        bucketName: '/tmp/e2e-storage',
        isDefault: true
      },
      {
        id: 901002,
        name: '对象存储测试',
        code: 'object',
        type: 2,
        status: 1,
        bucketName: 'example-bucket',
        endpoint: 'object.example.test',
        isDefault: false
      }
    ]
    await page.route(
      url => url.pathname.startsWith('/api/system/storage/'),
      async route => {
        const path = new URL(route.request().url()).pathname
        if (route.request().method() !== 'GET') return route.fallback()
        if (path.endsWith('/list')) return route.fulfill({ json: { success: true, data: storages } })
        const storage = storages.find(item => path === `/api/system/storage/${item.id}`)
        if (storage) return route.fulfill({ json: { success: true, data: storage } })
        return route.fallback()
      }
    )
    await page.setViewportSize({ width: 1024, height: 900 })
    await page.goto('/system/config')
    await page.getByRole('tab', { name: '存储配置', exact: true }).click()
    await expect(page.getByRole('table')).toHaveCount(2)
    for (const [index, storage] of storages.entries()) {
      const row = page.getByRole('table').nth(index).locator('tbody tr').first()
      const edit = row.getByRole('button', { name: '修改', exact: true })
      await expect(edit).toBeVisible()
      await expectCenteredActions(page.getByRole('table').nth(index))
      const fits = await pinnedCells(row, 'end').evaluate(element => {
        const cell = element.getBoundingClientRect()
        return [...element.querySelectorAll('button')].every(button => {
          const rect = button.getBoundingClientRect()
          return rect.left >= cell.left && rect.right <= cell.right
        })
      })
      expect(fits).toBe(true)
      await edit.click()
      const drawer = page.getByRole('dialog', { name: index === 0 ? '修改本地存储' : '修改对象存储', exact: true })
      await expect(drawer.locator('input[name="name"]')).toHaveValue(storage.name)
      await page.keyboard.press('Escape')
      await expect(drawer).toHaveCount(0)
      const more = row.getByRole('button', { name: '更多操作', exact: true })
      if (storage.isDefault) {
        await expect(more).toHaveCount(0)
      } else {
        await more.click()
        await expect(page.getByRole('menuitem', { name: '修改', exact: true })).toHaveCount(0)
        await expect(page.getByRole('menuitem', { name: '删除', exact: true })).toBeVisible()
        await page.keyboard.press('Escape')
      }
    }
  })

  test('短信操作整体居中，默认配置没有空菜单，修改仍可直接打开', async ({ page }) => {
    const configurations = [false, true].map((isDefault, index) => ({
      id: 901021 + index,
      name: isDefault ? '默认短信测试' : '短信对齐测试',
      supplier: 'alibaba',
      accessKey: 'e2e-placeholder',
      templateId: 'e2e-template',
      isDefault,
      status: 1
    }))
    await page.route(
      url => url.pathname === USER_INFO_API,
      async route => {
        const response = await route.fetch()
        const payload = (await response.json()) as ApiEnvelope<{ permissions: string[] }>
        payload.data.permissions = ['system:smsConfig:list', 'system:smsConfig:update', 'system:smsConfig:setDefault']
        await route.fulfill({ response, json: payload })
      }
    )
    await page.route(
      url => url.pathname.startsWith('/api/system/sms/config'),
      async route => {
        if (route.request().method() !== 'GET') return route.fallback()
        const path = new URL(route.request().url()).pathname
        if (path === '/api/system/sms/config') {
          return route.fulfill({ json: { success: true, data: { list: configurations, total: 2 } } })
        }
        const record = configurations.find(item => path === `/api/system/sms/config/${item.id}`)
        return record ? route.fulfill({ json: { success: true, data: record } }) : route.fallback()
      }
    )
    await page.setViewportSize({ width: 390, height: 900 })
    await page.goto('/system/config?tab=sms')
    const rows = tableBodyRows(page)
    await expect(rows).toHaveCount(2)
    await expectCenteredActions(page.getByRole('table'))
    await rows.first().getByRole('button', { name: '修改', exact: true }).click()
    const drawer = page.getByRole('dialog', { name: '修改短信配置', exact: true })
    await expect(drawer.locator('input[name="name"]')).toHaveValue(configurations[0].name)
    await page.keyboard.press('Escape')
    await expect(drawer).toHaveCount(0)
    await rows.first().getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '设为默认', exact: true })).toBeVisible()
    await expect(page.getByRole('menuitem', { name: '修改', exact: true })).toHaveCount(0)
    await page.keyboard.press('Escape')
    await expect(rows.nth(1).getByRole('button', { name: '更多操作', exact: true })).toHaveCount(0)
    await expect(rows.nth(1).getByRole('button', { name: '修改', exact: true })).toBeVisible()
  })

  test('文件列表操作居中，网格菜单位置和功能不受影响', async ({ page }) => {
    const files = [
      {
        id: 901031,
        name: 'example.txt',
        originalName: '对齐验证.txt',
        type: 3,
        size: 128,
        url: '',
        parentPath: '/',
        path: '/example.txt',
        extension: 'txt',
        contentType: 'text/plain',
        sha256: null,
        metadata: null,
        thumbnailName: null,
        thumbnailSize: null,
        thumbnailMetadata: null,
        thumbnailUrl: null,
        storageId: 1,
        storageName: '测试存储',
        createTime: '2026-01-01 00:00:00',
        updateTime: '2026-01-01 00:00:00'
      }
    ]
    await page.route(
      url => url.pathname === '/api/system/file',
      async route => {
        if (route.request().method() !== 'GET') return route.fallback()
        return route.fulfill({ json: { success: true, data: { list: files, total: 1 } } })
      }
    )
    await page.goto('/system/file')
    await page.getByRole('button', { name: '列表', exact: true }).click()
    const row = tableBodyRows(page).first()
    await expect(row.getByRole('button', { name: '更多操作', exact: true })).toBeVisible()
    await expectCenteredActions(page.getByRole('table'), false)
    await row.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '重命名', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')
    await page.getByRole('button', { name: '网格', exact: true }).click()
    await expect(page.getByRole('table')).toHaveCount(0)
    await expect(page.getByRole('button', { name: '对齐验证.txt', exact: true })).toBeVisible()
    const action = cardAction(page).filter({ has: page.getByRole('button', { name: '更多操作', exact: true }) })
    await expect(action).toHaveCount(1)
    await expect(action.getByRole('button', { name: '更多操作', exact: true })).toBeVisible()
    const rightGap = await action.evaluate(element => {
      const button = element.querySelector('button')!
      return element.getBoundingClientRect().right - button.getBoundingClientRect().right
    })
    expect(Math.abs(rightGap)).toBeLessThan(1)
    await action.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '重命名', exact: true })).toBeVisible()
  })

  test('仅有修改权限时直出修改，恢复详情权限后仍以详情为主操作', async ({ page }) => {
    type ClientRow = { id: string | number; clientId: string; disabled?: boolean }
    let canGet = false
    let canUpdate = true
    let clients: ClientRow[] = []
    await page.route(
      url => url.pathname === USER_INFO_API,
      async route => {
        const response = await route.fetch()
        const payload = (await response.json()) as ApiEnvelope<{ permissions: string[] }>
        payload.data.permissions = [
          'system:client:list',
          ...(canGet ? ['system:client:get'] : []),
          ...(canUpdate ? ['system:client:update'] : [])
        ]
        await route.fulfill({ response, json: payload })
      }
    )
    await page.route(
      url => url.pathname.startsWith('/api/system/client'),
      async route => {
        if (route.request().method() !== 'GET') return route.fallback()
        const path = new URL(route.request().url()).pathname
        if (path === '/api/system/client') {
          const response = await route.fetch()
          const payload = (await response.json()) as ApiEnvelope<PageData<ClientRow>>
          expect(payload.data.list.length).toBeGreaterThan(0)
          const sample = payload.data.list[0]
          clients = [
            { ...sample, id: 901011, clientId: 'e2e-editable', disabled: false },
            { ...sample, id: 901012, clientId: 'e2e-locked', disabled: true }
          ]
          await route.fulfill({ response, json: { ...payload, data: { ...payload.data, list: clients, total: 2 } } })
          return
        }
        const client = clients.find(item => path === `/api/system/client/${item.id}`)
        if (client) return route.fulfill({ json: { success: true, data: client } })
        return route.fallback()
      }
    )
    await page.goto('/system/config?tab=client')
    const editable = page.getByRole('row').filter({ has: page.getByText('e2e-editable', { exact: true }) })
    const locked = page.getByRole('row').filter({ has: page.getByText('e2e-locked', { exact: true }) })
    await expect(editable.getByRole('button', { name: '修改客户端', exact: true })).toBeEnabled()
    await expect(locked.getByRole('button', { name: '修改客户端', exact: true })).toBeDisabled()
    await expectCenteredActions(page.getByRole('table'))
    await expect(editable.getByRole('button', { name: '更多操作', exact: true })).toHaveCount(0)
    await expect(editable.getByRole('button', { name: '客户端详情', exact: true })).toHaveCount(0)
    await editable.getByRole('button', { name: '修改客户端', exact: true }).click()
    await expect(page.getByRole('dialog', { name: '修改客户端', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')

    canGet = true
    await page.reload()
    await expect(editable.getByRole('button', { name: '客户端详情', exact: true })).toBeVisible()
    await expectCenteredActions(page.getByRole('table'))
    await expect(editable.getByRole('button', { name: '修改客户端', exact: true })).toHaveCount(0)
    await editable.getByRole('button', { name: '更多操作', exact: true }).click()
    await expect(page.getByRole('menuitem', { name: '修改客户端', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')

    canGet = false
    canUpdate = false
    await page.reload()
    await expect(editable).toBeVisible()
    await expect(pinnedCells(editable, 'end').getByRole('button')).toHaveCount(0)
  })

  test('菜单固定列表头的阴影与底部分隔线互不干扰', async ({ page }) => {
    await page.setViewportSize({ width: 1024, height: 900 })
    await page.goto('/system/menu')
    const header = page.getByRole('columnheader', { name: '操作', exact: true })
    await expect(header).toHaveAttribute('data-pinned', 'end')
    const viewport = tableViewport(page)
    await viewport.evaluate(element => {
      element.scrollLeft = (element.scrollWidth - element.clientWidth) / 2
    })
    await expect.poll(() => viewport.evaluate(element => element.scrollLeft)).toBeGreaterThan(0)
    const cell = pinnedCells(tableBodyRows(page).first(), 'end')
    const shadow = () => cell.evaluate(element => getComputedStyle(element, '::after').boxShadow)
    await expect.poll(shadow).not.toBe('none')
    const edge = await header.evaluate(element => {
      const rect = element.getBoundingClientRect()
      const after = getComputedStyle(element, '::after')
      const before = getComputedStyle(element, '::before')
      return {
        height: Number.parseFloat(after.height),
        width: Number.parseFloat(after.width),
        right: Number.parseFloat(after.right),
        cellHeight: rect.height,
        cellWidth: rect.width,
        background: after.backgroundColor,
        shadow: after.boxShadow,
        pointerEvents: after.pointerEvents,
        separatorHeight: Number.parseFloat(before.height),
        separatorPointerEvents: before.pointerEvents
      }
    })
    expect(edge.height).toBeCloseTo(edge.cellHeight + 1, 0)
    expect(edge.width).toBe(12)
    expect(edge.right).toBeCloseTo(edge.cellWidth, 0)
    expect(edge.background).toBe('rgba(0, 0, 0, 0)')
    expect(edge.shadow).toBe(await shadow())
    expect(edge.pointerEvents).toBe('none')
    expect(edge.separatorHeight).toBe(1)
    expect(edge.separatorPointerEvents).toBe('none')
    await viewport.evaluate(element => {
      element.scrollLeft = element.scrollWidth
    })
    await expect.poll(() => header.evaluate(element => getComputedStyle(element, '::after').boxShadow)).toBe('none')
  })

  test('移动端标签栏横向溢出时不被原生滚动条压缩', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await page.emulateMedia({ reducedMotion: 'reduce' })
    await page.goto('/system/role')
    await expect(roleWorkbenchSearch(page)).toBeVisible()
    await page.goto('/system/user')
    await expect(listCardTitle(page)).toHaveText('用户管理')
    const bar = appTabbar(page)
    const viewport = tabbarViewport(page)
    const activeLink = bar.getByRole('link', { name: '用户管理', exact: true })
    await expect(bar).toHaveAttribute('data-style', 'card')
    await expect(bar.getByRole('button', { name: '向左滚动页签', exact: true })).toBeVisible()
    await expect(viewport).toHaveCSS('scrollbar-width', 'none')
    const expectedHeight = await bar.evaluate(element => element.clientHeight - 8)
    await expect.poll(async () => (await activeLink.boundingBox())?.height).toBe(expectedHeight - 2)

    await viewport.evaluate(element => element.style.setProperty('scrollbar-width', 'auto', 'important'))
    await expect
      .poll(() => viewport.evaluate(element => getComputedStyle(element, '::-webkit-scrollbar').display))
      .toBe('none')
    expect(await viewport.evaluate(element => element.getBoundingClientRect().height - element.clientHeight)).toBe(0)
    await expect.poll(async () => (await activeLink.boundingBox())?.height).toBe(expectedHeight - 2)
    // 激活页签的自动滚动是异步的，先把视口钉回起点，箭头的禁用态与滚动才不依赖时机
    await viewport.evaluate(element => {
      element.scrollLeft = 0
    })
    const scrollLeftButton = bar.getByRole('button', { name: '向左滚动页签', exact: true })
    const scrollRightButton = bar.getByRole('button', { name: '向右滚动页签', exact: true })
    await expect(scrollLeftButton).toBeDisabled()
    await scrollRightButton.click()
    await expect.poll(() => viewport.evaluate(element => element.scrollLeft)).toBeGreaterThan(0)
    await expect(scrollLeftButton).toBeEnabled()
    await scrollLeftButton.click()
    await expect.poll(() => viewport.evaluate(element => element.scrollLeft)).toBe(0)
    await bar.getByRole('link', { name: '角色管理', exact: true }).click()
    await expect(page).toHaveURL(/\/system\/role$/)
    await expect(roleWorkbenchSearch(page)).toBeVisible()
    await bar.getByRole('button', { name: '关闭 用户管理', exact: true }).click()
    await expect(activeLink).toHaveCount(0)
  })

  test('切换在线用户范围时使用服务端筛选并同步状态列', async ({ page }) => {
    const loadError = page.getByText('数据加载失败', { exact: true })
    const listAfter = async (action: () => Promise<unknown>) => {
      const [response] = await Promise.all([
        page.waitForResponse(r => isApiPath(r.url(), '/api/monitor/online') && r.request().method() === 'GET'),
        action()
      ])
      expect(response.ok()).toBe(true)
      const payload = (await response.json()) as ApiEnvelope<PageData<unknown>>
      expect(payload.success, payload.msg).toBe(true)
      const result = payload.data.total > 0 ? page.getByText(`共 ${payload.data.total} 条`) : page.getByText('暂无数据')
      await expect(result).toBeVisible()
      await expect(loadError).toHaveCount(0)
      return new URL(response.url()).searchParams
    }

    const onlineParams = await listAfter(() => page.goto('/monitor/online'))
    expect(onlineParams.get('online')).toBe('true')
    const loginTime = onlineParams.get('loginTime') ?? ''
    const fullDayRange = /^(\d{4}-\d{2}-\d{2}) 00:00:00,(\d{4}-\d{2}-\d{2}) 23:59:59$/
    expect(loginTime).toMatch(fullDayRange)
    const dateButton = page.getByRole('button', { name: loginTime.replace(fullDayRange, '$1 - $2'), exact: true })
    const status = page.getByRole('columnheader', { name: '状态', exact: true })
    await expect(dateButton).toBeVisible()
    await expect(status).toHaveCount(0)

    const keyword = 'adm'
    const search = page.getByPlaceholder('搜索用户名、昵称')
    const filteredParams = await listAfter(() => search.fill(keyword))
    expect(filteredParams.get('online')).toBe('true')
    expect(filteredParams.get('nickname')).toBe(keyword)
    expect(filteredParams.get('loginTime')).toBe(loginTime)

    const allParams = await listAfter(() => page.getByRole('button', { name: '全部会话' }).click())
    expect(allParams.has('online')).toBe(false)
    expect(allParams.get('page')).toBe('1')
    expect(allParams.get('nickname')).toBe(keyword)
    expect(allParams.get('loginTime')).toBe(loginTime)
    await expect(search).toHaveValue(keyword)
    await expect(dateButton).toBeVisible()
    await expect(status).toBeVisible()

    await page.getByRole('button', { name: '仅看在线' }).click()
    await expect(status).toHaveCount(0)
    await expect(search).toHaveValue(keyword)
    await expect(dateButton).toBeVisible()
    await expect(loadError).toHaveCount(0)
  })

  test('流程四：深层路由刷新后仍正常渲染', async ({ page }) => {
    const menuResponsePromise = page.waitForResponse(
      r => isApiPath(r.url(), MENU_API) && r.request().method() === 'GET'
    )
    await page.goto('/system/notice')

    // 菜单标题从后端实返数据按 path 推导，不用硬编码菜单名做「对应菜单链接」断言
    const menuResponse = await menuResponsePromise
    expect(menuResponse.ok()).toBeTruthy()
    const menuPayload = (await menuResponse.json()) as ApiEnvelope<RouteNode[]>
    expect(menuPayload.success).toBe(true)
    const routes = menuPayload.data
    const menuTitle = findTitleByPath(routes, '/system/notice')
    expect(menuTitle).not.toBeNull()

    await expect(listCardTitle(page)).toHaveText(menuTitle as string)
    await expect(page.getByRole('table')).toBeVisible()

    // 深层路径直接 reload：URL 不变、主体重新渲染、对应菜单链接存在且处于选中态
    await page.reload()
    await expect(listCardTitle(page)).toHaveText(menuTitle as string)
    await expect(page).toHaveURL(/\/system\/notice$/)

    const activeLink = sidebar(page).getByRole('link', { name: menuTitle as string })
    await expect(activeLink).toBeVisible()
    // Base UI 的 state.active=true 渲染为 data-active=""（选中态）
    await expect(activeLink).toHaveAttribute('data-active', '')
  })
})

test.describe('流程三：会话刷新', () => {
  test('access token 失效后自动续期，页面不掉线', async ({ page }) => {
    const loginInfo = apiResponse(page, 'GET', USER_INFO_API)
    await loginViaUi(page)
    const signedIn = await loginInfo
    const previous = await signedIn.request().headerValue('authorization')
    expect(previous?.startsWith('Bearer ')).toBe(true)
    const owner = (await signedIn.json()) as ApiEnvelope<{ id: string | number; username: string }>
    expect(owner).toMatchObject({ success: true, data: { username: E2E_USERNAME } })
    expect(String(owner.data.id)).toMatch(/^[1-9]\d*$/)

    // 仅首个出站资料请求不带有效凭据，浏览器保存的会话归属和刷新 Cookie 保持原样。
    let invalidateNext = true
    await page.route(
      url => url.pathname === USER_INFO_API,
      route => {
        if (route.request().method() !== 'GET' || !invalidateNext) return route.fallback()
        invalidateNext = false
        return route.fallback({
          headers: { ...route.request().headers(), authorization: 'Bearer e2e-invalidated-token' }
        })
      }
    )
    const [denied, refresh, retry] = await Promise.all([
      apiResponse(page, 'GET', USER_INFO_API),
      apiResponse(page, 'POST', REFRESH_API),
      page.waitForResponse(
        r => isApiPath(r.url(), USER_INFO_API) && r.request().method() === 'GET' && r.status() === 200
      ),
      page.reload()
    ])
    expect(denied.status()).toBe(401)
    expect(await denied.json()).toMatchObject({ code: '401', success: false })
    expect(refresh.status()).toBe(200)
    const refreshed = (await refresh.json()) as ApiEnvelope<{ accessToken: string }>
    expect(refreshed.success).toBe(true)
    expect(Boolean(refreshed.data.accessToken)).toBe(true)
    const renewed = `Bearer ${refreshed.data.accessToken}`
    expect(renewed !== previous).toBe(true)
    expect((await retry.request().headerValue('authorization')) === renewed).toBe(true)
    expect(await retry.json()).toMatchObject({ success: true, data: { id: owner.data.id, username: E2E_USERNAME } })
    await expect(page).toHaveURL(/\/dashboard/)
    await expect(page).not.toHaveURL(/\/auth\/login/)
    await expect(userMenuTrigger(page)).toBeVisible()
  })
})

test.describe('流程五：登出', () => {
  test('登出回登录页，再访问受保护路由被挡回', async ({ page }) => {
    const info = apiResponse(page, 'GET', USER_INFO_API)
    await loginViaUi(page)
    await userMenuTrigger(page).click()
    await verifyLogout(page, userMenuLogoutItem(page), await info, E2E_USERNAME, '操作成功')

    await expect(page).toHaveURL(/\/auth\/login/)

    // 再访问受保护路由：auth-guard 的 requireAuth 挡回登录页
    await page.goto('/dashboard')
    await expect(page).toHaveURL(/\/auth\/login/)
  })
})
