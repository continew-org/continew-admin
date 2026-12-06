import { expect, test } from '@playwright/test'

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
  listCardTitle,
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
