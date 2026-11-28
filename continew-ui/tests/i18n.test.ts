import { QueryClient } from '@tanstack/react-query'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { LocalFieldError } from '@/components/local-field-error'
import type { RouteResp, UserInfoResp } from '@/lib/api/types'
import {
  ANONYMOUS_LOCALE_KEY,
  acceptProfileLocale,
  anonymousLocale,
  chooseAnonymousLocale,
  getLocale,
  getLocaleState,
  initializeLocale,
  localeRevision,
  resetAccountLocale,
  saveAccountLocale,
  subscribeLocale,
  type LocaleScope
} from '@/lib/i18n/locale'
import { messages, t, translate } from '@/lib/i18n/messages'
import { clearCachedMenu, getCachedMenu, menuQueryKey, setCachedMenu } from '@/lib/menu-cache'
import { dictKeys } from '@/lib/query-keys'
import { toMenuGroups } from '@/navigation/menu'
import { toProfileRecord } from '@/routes/(main)/(app)/dashboard/profile/-components/profile-record'
import { browserStorage, deferred } from './i18n-support'

beforeEach(() => {
  browserStorage()
  initializeLocale()
})
afterEach(() => {
  vi.unstubAllGlobals()
})

describe('product resources', () => {
  it('registers every domain exactly once and provides identical named parameters in both languages', () => {
    const domains = import.meta.glob<{ [name: string]: Record<string, readonly [string, string]> }>(
      '../src/lib/i18n/resources/*.ts',
      { eager: true }
    )
    const keys = Object.values(domains).flatMap(module => Object.values(module).flatMap(domain => Object.keys(domain)))
    expect(keys.sort()).toEqual(Object.keys(messages).sort())
    const params = (text: string) => [...text.matchAll(/\{(\w+)\}/g)].map(match => match[1]).sort()
    for (const [key, pair] of Object.entries(messages)) {
      expect(key).toMatch(/^[a-z][a-zA-Z0-9]*(?:\.[a-z][a-zA-Z0-9]*)+$/)
      expect(pair, key).toHaveLength(2)
      for (const text of pair) {
        expect(text.trim(), key).not.toBe('')
        expect(text.replace(/\{\w+\}/g, ''), key).not.toMatch(/[{}]/)
      }
      expect(params(pair[1]), key).toEqual(params(pair[0]))
    }
  })
  it('interpolates once without interpreting a nickname, menu title or literal braces as product copy', () => {
    expect(translate('en-US', 'workplace.hello', { name: '系统管理 {name} $&' })).toBe('Hello, 系统管理 {name} $&')
    const node = { type: 2, title: '工作台', id: 7, path: '/custom' } as RouteResp
    const groups = toMenuGroups([node], 'en-US')
    expect(groups[0].items[0].title).toBe('Workbench')
    expect(groups[1].items[0]).toMatchObject({ title: '工作台', url: '/custom' })
    const user: UserInfoResp = {
      id: '7',
      username: 'reader',
      nickname: '系统管理',
      gender: 2,
      email: '',
      phone: '',
      avatar: null,
      description: '工作台',
      pwdResetTime: '',
      pwdExpired: false,
      createTime: '',
      registrationDate: '',
      deptId: 4,
      deptName: '个人信息',
      roles: ['reader'],
      roleNames: ['管理员'],
      permissions: []
    }
    expect(toProfileRecord(user, 'en-US')).toMatchObject({
      name: '系统管理',
      bio: '工作台',
      department: '个人信息',
      roleNames: ['管理员'],
      pronouns: 'Female'
    })
  })
  it('renders the same already-existing local validation issue in the active language', () => {
    const field = createElement(LocalFieldError, {
      id: 'confirm-error',
      errors: [{ message: 'validation.passwordMismatch' }]
    })
    expect(renderToStaticMarkup(field)).toContain('两次输入的新密码不一致')
    chooseAnonymousLocale('en-US')
    expect(renderToStaticMarkup(field)).toContain('The new passwords don’t match')
  })
})

describe('locale selection and races', () => {
  it('prefers supported stored choice, then supported browser languages, then Chinese', () => {
    expect(anonymousLocale('ZH_cn', ['en-GB'])).toBe('zh-CN')
    expect(anonymousLocale('fr', ['fr-CA', 'en-GB', 'zh-CN'])).toBe('en-US')
    expect(anonymousLocale(null, ['de'])).toBe('zh-CN')
  })
  it('keeps anonymous and account choices separate, including reload and the next tenant', async () => {
    const storage = browserStorage(['en-GB'])
    initializeLocale()
    expect(document.documentElement.lang).toBe('en-US')
    chooseAnonymousLocale('zh-CN')
    initializeLocale()
    acceptProfileLocale(localeRevision(), '12', '0', null)
    expect(getLocale()).toBe('zh-CN')
    const notify = vi.fn()
    const off = subscribeLocale(notify)
    await saveAccountLocale('en-US', () => Promise.resolve())
    expect(document.documentElement.lang).toBe('en-US')
    expect(t('nav.home')).toBe('Home')
    expect(notify).toHaveBeenCalledTimes(2)
    off()
    resetAccountLocale()
    expect(storage.getItem(ANONYMOUS_LOCALE_KEY)).toBe('zh-CN')
    expect(getLocaleState()).toEqual({ scope: null, locale: 'zh-CN', saving: false })
    acceptProfileLocale(localeRevision(), '12', '91')
    expect(getLocale()).toBe('zh-CN')
  })
  it('keeps the choice for this visit when storage is unavailable', () => {
    vi.spyOn(window.localStorage, 'setItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    expect(chooseAnonymousLocale('en-US')).toBe(false)
    expect(document.documentElement.lang).toBe('en-US')
    resetAccountLocale()
    expect(getLocale()).toBe('en-US')
  })
  it('commits only after confirmation and ignores both duplicate clicks and stale profile reads', async () => {
    acceptProfileLocale(localeRevision(), '12', '0', null)
    const oldRead = localeRevision(),
      gate = deferred<void>(),
      save = vi.fn(() => gate.promise)
    const write = saveAccountLocale('en-US', save)
    expect(getLocaleState()).toMatchObject({ saving: true, locale: 'zh-CN' })
    const concurrentRead = localeRevision()
    await expect(saveAccountLocale('en-US', save)).resolves.toBe(false)
    expect(save).toHaveBeenCalledTimes(1)
    expect(acceptProfileLocale(oldRead, '12', '0', null)).toBe(false)
    expect(acceptProfileLocale(concurrentRead, '12', '0', null)).toBe(false)
    gate.resolve()
    await expect(write).resolves.toBe(true)
    expect(acceptProfileLocale(concurrentRead, '12', '0', null)).toBe(false)
    expect(getLocale()).toBe('en-US')
  })
  it('retains the old choice on rejection; late confirmation and rejection cannot affect a replacement account', async () => {
    acceptProfileLocale(localeRevision(), '12', '0', 'zh-CN')
    await expect(saveAccountLocale('en-US', () => Promise.reject(Error('denied')))).rejects.toThrow('denied')
    expect(getLocaleState()).toMatchObject({ saving: false, locale: 'zh-CN' })
    for (const failed of [false, true]) {
      const gate = deferred<void>()
      const write = saveAccountLocale('en-US', () => gate.promise)
      resetAccountLocale()
      acceptProfileLocale(localeRevision(), '13', '1', 'zh-CN')
      if (failed) gate.reject(Error('stale'))
      else gate.resolve()
      await expect(write).resolves.toBe(false)
      expect(getLocaleState().scope).toEqual({ owner: '13', tenant: '1', locale: 'zh-CN' })
    }
  })
})

describe('localized query data', () => {
  const scope: LocaleScope = { owner: '4', tenant: '0', locale: 'zh-CN' }
  const en: LocaleScope = { ...scope, locale: 'en-US' }
  const routes = [{ id: 8, title: '组织' }] as RouteResp[]
  it('requires owner, tenant and language for memory and disk; ignores old unowned arrays', () => {
    const client = new QueryClient()
    window.localStorage.setItem('continew.menu-cache', JSON.stringify(routes))
    expect(getCachedMenu(scope)).toBeNull()
    expect(getCachedMenu(null)).toBeNull()
    client.setQueryData(menuQueryKey(scope), routes)
    setCachedMenu(scope, routes)
    for (const other of [en, { ...scope, owner: '5' }, { ...scope, tenant: '1' }]) {
      expect(client.getQueryData(menuQueryKey(other))).toBeUndefined()
      expect(getCachedMenu(other)).toBeNull()
    }
    const other = { ...scope, owner: '5' }
    setCachedMenu(other, [{ ...routes[0], title: 'Other owner' }])
    expect(getCachedMenu(scope)).toEqual(routes)
    expect(getCachedMenu(other)?.[0].title).toBe('Other owner')
    clearCachedMenu(other)
    expect(getCachedMenu(other)).toBeNull()
    setCachedMenu(en, [{ ...routes[0], title: 'Teams' }])
    expect(getCachedMenu(scope)).toEqual(routes)
    expect(getCachedMenu(en)?.[0].title).toBe('Teams')
    clearCachedMenu()
    expect(getCachedMenu(en)).toBeNull()
    expect(getCachedMenu(scope)).toBeNull()
  })
  it('partitions dictionary displays by locale and invalidates both without touching administration results', async () => {
    const client = new QueryClient()
    const zh = dictKeys.code('notice_type', 'zh-CN'),
      en = dictKeys.code('notice_type', 'en-US'),
      admin = dictKeys.itemList()
    client.setQueryData(zh, '公告')
    client.setQueryData(en, 'Notice')
    client.setQueryData(admin, 'primary')
    await client.invalidateQueries({ queryKey: dictKeys.displays() })
    expect(client.getQueryData(zh)).toBe('公告')
    expect(client.getQueryData(en)).toBe('Notice')
    expect(client.getQueryState(zh)?.isInvalidated).toBe(true)
    expect(client.getQueryState(en)?.isInvalidated).toBe(true)
    expect(client.getQueryState(admin)?.isInvalidated).toBe(false)
  })
})
