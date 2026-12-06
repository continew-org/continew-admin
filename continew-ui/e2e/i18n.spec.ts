import { randomUUID } from 'node:crypto'

import { expect, type Locator, type Page, type Request, type Response } from '@playwright/test'

import { apiResponse, findTitleByPath, isApiPath, verifyLogout, type RouteNode } from './helpers'
import { DICT, INFO, ITEM, MENU, SUCCESS, success, test, type Id, type Language, type Owner } from './i18n-fixtures'

const PREFERENCE = '/api/user/profile/locale'
const LOGIN = '/api/auth/login'
const ROUTES = '/api/auth/user/route'
const EN_SWITCH = 'Change language, current: English'
const ZH_SWITCH = '切换语言，当前：简体中文'
const zh = 'zh-CN'
const en = 'en-US'

// 仅本文件使用英语浏览器；不复用 setup 的 cookies、匿名语言或账号偏好。
test.use({ locale: en, storageState: { cookies: [], origins: [] } })

function watchPreferences(page: Page): Request[] {
  const writes: Request[] = []
  page.on('request', request => {
    if (isApiPath(request.url(), PREFERENCE) && request.method() === 'PATCH') writes.push(request)
  })
  return writes
}

async function chooseAnonymousChinese(page: Page): Promise<void> {
  await page.goto('/auth/login')
  await expect(page.locator('html')).toHaveAttribute('lang', en)
  await expect(page.getByLabel('Password', { exact: true })).toBeVisible()
  const switcher = page.getByRole('button', { name: EN_SWITCH, exact: true })
  await switcher.focus()
  await page.keyboard.press('Enter')
  const english = page.getByRole('menuitemradio', { name: 'English', exact: true })
  const chinese = page.getByRole('menuitemradio', { name: '简体中文', exact: true })
  await expect(english).toBeChecked()
  await expect(chinese).toHaveAttribute('lang', zh)
  await page.keyboard.press('Home')
  await expect(chinese).toBeFocused()
  await expect(english).toBeChecked()
  await page.keyboard.press('Enter')
  await expect(page.locator('html')).toHaveAttribute('lang', zh)
  await expect(page.getByRole('button', { name: ZH_SWITCH, exact: true })).toBeVisible()
}

async function signIn(page: Page, owner: Owner, language: Language, saved: Language | null = null): Promise<Response> {
  const chinese = language === zh
  await page.getByRole('textbox', { name: chinese ? '用户名' : 'Username', exact: true }).fill(owner.username)
  await page.getByLabel(chinese ? '密码' : 'Password', { exact: true }).fill(owner.password)
  const [login, info] = await Promise.all([
    apiResponse(page, 'POST', LOGIN),
    apiResponse(page, 'GET', INFO),
    page.getByRole('button', { name: chinese ? '登录' : 'Sign in', exact: true }).click()
  ])
  expect(await login.request().headerValue('accept-language')).toBe(language)
  await success(login, language)
  expect(await info.request().headerValue('accept-language')).toBe(language)
  const profile = await success<{ id: Id; username: string; nickname: string; locale: Language | null }>(
    info,
    saved ?? language
  )
  expect(profile).toMatchObject({ id: owner.id, username: owner.username, nickname: owner.nickname, locale: saved })
  await expect(page).toHaveURL(/\/dashboard\/workplace$/)
  await expect(page.locator('html')).toHaveAttribute('lang', saved ?? language)
  return info
}

test('键盘选择的匿名语言与本人偏好分离，新浏览器登录恢复账号语言，退出恢复匿名语言', async ({
  page,
  browser,
  baseURL,
  records
}) => {
  const owner = await records.owner()
  const writes = watchPreferences(page)
  await chooseAnonymousChinese(page)
  const first = await signIn(page, owner, zh)
  expect(writes).toHaveLength(0)
  await expect(page.getByRole('heading', { name: '最新公告', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '用户菜单', exact: true }).click()
  await page.getByRole('menuitem', { name: '个人信息', exact: true }).click()
  await expect(page).toHaveURL(/\/dashboard\/profile$/)
  await page.getByRole('tab', { name: '个人信息', exact: true }).click()
  const personal = page.getByRole('tabpanel', { name: '个人信息', exact: true })
  await personal.getByRole('button', { name: ZH_SWITCH, exact: true }).click()
  const [patch] = await Promise.all([
    apiResponse(page, 'PATCH', PREFERENCE),
    page.getByRole('menuitemradio', { name: 'English', exact: true }).click()
  ])
  expect(patch.request().postDataJSON()).toEqual({ locale: en })
  expect(await patch.request().headerValue('accept-language')).toBe(zh)
  expect(
    (await patch.request().headerValue('authorization')) === (await first.request().headerValue('authorization'))
  ).toBe(true)
  await success(patch, zh)
  await expect(page.locator('html')).toHaveAttribute('lang', en)
  const translated = page.getByRole('tabpanel', { name: 'Personal information', exact: true })
  await expect(translated.getByText('Display language', { exact: true })).toBeVisible()
  await expect(translated.getByText(owner.nickname, { exact: true })).toBeVisible()
  await page.getByRole('tab', { name: 'Security', exact: true }).click()
  await page.getByRole('button', { name: 'Change password', exact: true }).click()
  await expect(page.getByLabel('Current password', { exact: true })).toHaveAttribute('aria-invalid', 'true')
  await expect(page.getByText('Enter your current password', { exact: true })).toBeVisible()
  expect(writes).toHaveLength(1)

  const other = await browser.newContext({ baseURL, locale: en, storageState: { cookies: [], origins: [] } })
  try {
    const fresh = await other.newPage()
    const otherWrites = watchPreferences(fresh)
    await chooseAnonymousChinese(fresh)
    const second = await signIn(fresh, owner, zh, en)
    expect(
      (await second.request().headerValue('authorization')) === (await first.request().headerValue('authorization'))
    ).toBe(false)
    await expect(fresh.getByRole('heading', { name: 'Latest notices', exact: true })).toBeVisible()
    await fresh.getByRole('button', { name: 'User menu', exact: true }).click()
    await verifyLogout(fresh, fresh.getByRole('menuitem', { name: /^Sign out\b/ }), second, owner.username, SUCCESS[en])
    await expect(fresh).toHaveURL(/\/auth\/login/)
    await expect(fresh.locator('html')).toHaveAttribute('lang', zh)
    await expect(fresh.getByRole('button', { name: '登录', exact: true })).toBeVisible()
    expect(otherWrites).toHaveLength(0)
  } finally {
    await other.close()
  }
})

interface EditTranslation {
  primary: string
  itemValue?: string
  previous: string
  next: string
  action: string
  inlineAction?: boolean
  drawer: string
  defaultField: RegExp
  englishField: string
  endpoint: string
  listPath: string
  showRow: () => Locator | Promise<Locator>
  /** Menu management identifies rows by the primary title; its table has no translation column. */
  expectEnglishCell?: boolean
}

function rowWithCell(page: Page, value: string): Locator {
  return page.getByRole('row').filter({ has: page.getByRole('cell', { name: value, exact: true }) })
}

async function editTranslation(page: Page, edit: EditTranslation): Promise<Request> {
  const row = await edit.showRow()
  await expect(row.getByText(edit.primary, { exact: true })).toBeVisible()
  if (edit.inlineAction) {
    await row.getByRole('button', { name: edit.action, exact: true }).click()
  } else {
    await row.getByRole('button', { name: 'More actions', exact: true }).click()
    await page.getByRole('menuitem', { name: edit.action, exact: true }).click()
  }
  const drawer = page.getByRole('dialog', { name: edit.drawer, exact: true })
  await expect(drawer.getByRole('textbox', { name: edit.defaultField })).toHaveValue(edit.primary)
  if (edit.itemValue !== undefined) await expect(drawer.locator('input[name="value"]')).toHaveValue(edit.itemValue)
  const english = drawer.getByRole('textbox', { name: edit.englishField, exact: true })
  await expect(english).toHaveValue(edit.previous)
  await english.fill(edit.next)
  const [put, reload] = await Promise.all([
    apiResponse(page, 'PUT', edit.endpoint),
    apiResponse(page, 'GET', edit.listPath),
    drawer.getByRole('button', { name: 'Save', exact: true }).click()
  ])
  expect(await put.request().headerValue('accept-language')).toBe(en)
  await success(put, en)
  await success(reload, en)
  await expect(drawer).not.toBeVisible()
  const refreshed = await edit.showRow()
  await expect(refreshed.getByText(edit.primary, { exact: true })).toBeVisible()
  if (edit.expectEnglishCell !== false) {
    if (edit.next) await expect(refreshed.getByRole('cell', { name: edit.next, exact: true })).toBeVisible()
    else await expect(refreshed.getByText(edit.previous, { exact: true })).toHaveCount(0)
  }
  return put.request()
}

test('英文菜单抽屉只编辑译名，清空后路由回退到原主标题', async ({ page, records }) => {
  const suffix = randomUUID().slice(0, 8)
  const primary = ` 主菜单${suffix} `
  const path = `/e2e-${suffix}`
  const id = await records.create(MENU, {
    parentId: 1000,
    type: 2,
    title: primary,
    titleEn: 'Initial title',
    path,
    name: `E2e${suffix}`,
    component: 'e2e/index',
    sort: 1,
    status: 1
  })
  // 出厂系统目录与菜单管理的列表、详情、修改按钮；另授予本次新建菜单以验证导航投影。
  const owner = await records.owner([1000, 1050, 1051, 1052, 1054, id])
  await page.goto('/auth/login')
  await signIn(page, owner, en)
  const tree = `${MENU}/tree`
  const [initial] = await Promise.all([apiResponse(page, 'GET', tree), page.goto('/system/menu')])
  await success(initial, en)
  const parent = page.getByRole('treeitem').filter({ hasText: '系统管理' }).first()
  await expect(parent).toBeVisible()
  const search = page.getByPlaceholder('Search names, routes or permissions')
  await search.fill(path)
  await expect(search).toHaveValue(path)
  const showRow = async () => {
    // 过滤会默认选中第一个菜单；回到父目录才能在其子菜单表格中编辑新菜单。
    await parent.click()
    return rowWithCell(page, path)
  }
  let previous = 'Initial title'
  for (const next of ['Edited title', '']) {
    const put = await editTranslation(page, {
      primary,
      previous,
      next,
      action: 'Edit',
      inlineAction: true,
      drawer: 'Edit menu',
      defaultField: /^Default title\s*\*$/,
      englishField: 'English title',
      endpoint: `${MENU}/${id}`,
      listPath: tree,
      showRow,
      expectEnglishCell: false
    })
    expect(put.postDataJSON()).toMatchObject({ title: primary, titleEn: next, path })
    expect(await records.read(`${MENU}/${id}`)).toMatchObject({ id, title: primary, titleEn: next || null, path })
    expect(findTitleByPath(await records.read<RouteNode[]>(ROUTES), path)).toBe(next || primary)
    expect(findTitleByPath(await records.read<RouteNode[]>(ROUTES, zh), path)).toBe(primary)
    previous = next
  }
})

test('英文字典项抽屉保持主标签和字符串值，清空后选项回退', async ({ page, records }) => {
  const code = `e2e_${randomUUID().slice(0, 8)}`
  const primary = ' 主标签 '
  const value = ' 007'
  const dictId = await records.create(DICT, { name: code, code })
  const id = await records.create(ITEM, {
    dictId,
    label: primary,
    labelEn: 'Initial label',
    value,
    color: 'purple',
    sort: 1,
    status: 1
  })
  const owner = await records.owner([1000, 1130, 1131, 1132, 1140, 1141, 1142, 1144])
  await page.goto('/auth/login')
  await signIn(page, owner, en)
  await page.goto('/system/dict')
  await page.getByPlaceholder('Search dictionaries').fill(code)
  await expect(page.getByRole('heading', { name: code, exact: true })).toBeVisible()
  let previous = 'Initial label'
  for (const next of ['Edited label', '']) {
    const put = await editTranslation(page, {
      primary,
      itemValue: value,
      previous,
      next,
      action: 'Edit',
      inlineAction: true,
      drawer: 'Edit dictionary item',
      defaultField: /^Default label\s*\*$/,
      englishField: 'English label',
      endpoint: `${ITEM}/${id}`,
      listPath: ITEM,
      showRow: () => rowWithCell(page, primary)
    })
    expect(put.postDataJSON()).toMatchObject({ label: primary, labelEn: next, value, dictId })
    expect(await records.read(`${ITEM}/${id}`)).toMatchObject({
      id,
      label: primary,
      labelEn: next || null,
      value,
      dictId
    })
    for (const locale of [en, zh] as const) {
      const options = await records.read<{ label: string; value: string; extra: string }[]>(
        `/api/system/common/dict/${code}`,
        locale
      )
      expect(options.map(({ label, value, extra }) => ({ label, value, extra }))).toEqual([
        { label: locale === en && next ? next : primary, value, extra: 'purple' }
      ])
    }
    previous = next
  }
})
