import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { ensureMenuLoaded, invalidateMenuRoutes, withCurrentMenu } from '@/hooks/use-menu'
import { getImageCaptcha } from '@/lib/api/captcha'
import { login, logout } from '@/lib/api/auth'
import { listMessages, listUserNotices, messageKeys } from '@/lib/api/message'
import { clearSession, getAccessToken, hydrateSession, setSession, watchSessionOwner } from '@/lib/auth-session'
import { downloadFile, getRaw, http, setForbiddenHandler } from '@/lib/http'
import {
  ANONYMOUS_LOCALE_KEY,
  getLocale,
  getLocaleState,
  initializeLocale,
  resetAccountLocale
} from '@/lib/i18n/locale'
import { getCachedMenu, menuQueryKey } from '@/lib/menu-cache'
import { queryClient } from '@/lib/query-client'
import { getAuthStore } from '@/stores/auth/auth-store'
import { bindSessionExpiry } from '@/stores/auth/auth-provider'
import { chooseLanguage } from '@/stores/auth/choose-language'
import { browserStorage, deferred } from './i18n-support'

const { notify } = vi.hoisted(() => ({ notify: vi.fn() }))
vi.mock('@/components/ui/toast', () => ({ toast: { add: notify } }))

const transport = vi.fn<typeof fetch>()
const envelope = (data: unknown, msg = '') => Response.json({ success: true, code: '0', msg, data })
const profile = (id: string, locale: string | null) => envelope({ id, locale, permissions: [], roles: [] })
const requestHeaders = (index: number) => new Headers(transport.mock.calls[index][1]?.headers)
const pathname = (input: RequestInfo | URL) => new URL(String(input), 'https://admin.example').pathname
const paths = () => transport.mock.calls.map(([url]) => pathname(url).replace(/^\/api/, ''))

beforeEach(() => {
  browserStorage()
  initializeLocale()
  getAuthStore().getState().clearLocalSession()
  queryClient.clear()
  transport.mockReset()
  notify.mockReset()
  vi.stubGlobal('fetch', transport)
})
afterEach(() => {
  vi.unstubAllGlobals()
})

const token = (sid: string, generation = 1) => `test.${btoa(JSON.stringify({ sid, generation }))}.test`

function browserLock() {
  const request = vi.fn((_key: string, _options: LockOptions, run: () => Promise<Response>) => run())
  vi.stubGlobal('navigator', { locks: { request } })
  return request
}

function session(owner: string, tenant = '0') {
  setSession({ accessToken: token(owner), tenantId: tenant })
}
async function restore(owner: string, locale: string | null, tenant = '0') {
  session(owner, tenant)
  transport.mockResolvedValueOnce(profile(owner, locale))
  await getAuthStore().getState().loadUser()
}

describe('admin requests and account locale', () => {
  it('never PATCHes from the login page, sets the captcha/login headers and sends no private headers to the Hub', async () => {
    await chooseLanguage('en-US', true)
    expect(transport).not.toHaveBeenCalled()
    transport
      .mockResolvedValueOnce(envelope({ isEnabled: false }))
      .mockResolvedValueOnce(envelope({ accessToken: 'one' }))
      .mockResolvedValueOnce(Response.json({ title: '工作台' }))
    await getImageCaptcha()
    await login({ clientId: 'web', authType: 'ACCOUNT', username: 'reader', password: 'test-ciphertext' })
    expect(await getRaw('/releases', { baseUrl: 'https://hub.example' })).toEqual({ title: '工作台' })
    expect(paths()).toEqual(['/captcha/image', '/auth/login', '/releases'])
    expect(navigator.locks).toBeUndefined()
    expect(transport.mock.calls[1][1]?.credentials).toBe('include')
    expect(requestHeaders(0).get('Accept-Language')).toBe('en-US')
    expect(requestHeaders(1).get('Accept-Language')).toBe('en-US')
    expect(transport.mock.calls[2][1]).toMatchObject({ credentials: 'omit' })
    expect([...requestHeaders(2)]).toEqual([])
  })
  it('keeps the sign-in page anonymous even when the previous account still has a valid token', async () => {
    await restore('a', 'en-US')
    resetAccountLocale()
    expect(getLocale()).toBe('zh-CN')
    await chooseLanguage('en-US', true)
    expect(paths()).toEqual(['/auth/user/info'])
    expect(window.localStorage.getItem(ANONYMOUS_LOCALE_KEY)).toBe('en-US')
    transport.mockResolvedValueOnce(profile('b', 'zh-CN')).mockResolvedValueOnce(envelope([]))
    session('b', '9')
    await ensureMenuLoaded()
    expect(getLocaleState().scope).toEqual({ owner: 'b', tenant: '9', locale: 'zh-CN' })
  })
  it('loads the profile before preloading a menu, pins the display query to that language and resumes the anonymous locale on logout', async () => {
    session('a')
    transport.mockResolvedValueOnce(profile('a', 'en-US')).mockResolvedValueOnce(envelope([{ id: 5, title: 'Teams' }]))
    expect(await ensureMenuLoaded()).toEqual([{ id: 5, title: 'Teams' }])
    expect(paths()).toEqual(['/auth/user/info', '/auth/user/route'])
    expect(requestHeaders(0).get('Accept-Language')).toBe('zh-CN')
    expect(requestHeaders(1).get('Accept-Language')).toBe('en-US')
    expect(String(transport.mock.calls[0][0])).not.toContain('locale=')
    expect(String(transport.mock.calls[1][0])).toContain('locale=en-US')
    expect(getCachedMenu({ owner: 'a', tenant: '0', locale: 'en-US' })).toEqual([{ id: 5, title: 'Teams' }])
    transport.mockResolvedValueOnce(envelope(null))
    getAuthStore().getState().logout()
    expect(paths()[2]).toBe('/auth/logout')
    expect(transport.mock.calls[2][1]?.credentials).toBe('omit')
    expect(requestHeaders(2).get('Authorization')).toBe(`Bearer ${token('a')}`)
    expect(requestHeaders(2).get('Accept-Language')).toBe('en-US')
    expect(window.localStorage.getItem('continew.session-owner')).toBe('')
    expect(window.localStorage.getItem('continew.access-token')).toBeNull()
    expect(window.localStorage.getItem('continew.tenant-id')).toBeNull()
    expect(getCachedMenu({ owner: 'a', tenant: '0', locale: 'en-US' })).toBeNull()
    expect(getLocale()).toBe('zh-CN')
    expect(window.localStorage.getItem(ANONYMOUS_LOCALE_KEY)).toBeNull()
  })
  it('shares one account PATCH across entry points, keeps the old header until confirmation and never stores it as anonymous', async () => {
    await restore('a', null)
    const gate = deferred<Response>()
    transport.mockReturnValueOnce(gate.promise)
    const change = chooseLanguage('en-US')
    await chooseLanguage('en-US')
    expect(paths()).toEqual(['/auth/user/info', '/user/profile/locale'])
    expect(transport.mock.calls[1][1]).toMatchObject({ method: 'PATCH', body: JSON.stringify({ locale: 'en-US' }) })
    expect(requestHeaders(1).get('Accept-Language')).toBe('zh-CN')
    expect(getLocaleState().saving).toBe(true)
    gate.resolve(envelope(null))
    await change
    expect(getLocale()).toBe('en-US')
    expect(getAuthStore().getState().user?.locale).toBe('en-US')
    expect(window.localStorage.getItem(ANONYMOUS_LOCALE_KEY)).toBeNull()
    transport.mockResolvedValueOnce(profile('a', 'zh-CN'))
    await getAuthStore().getState().loadUser()
    expect(getLocale()).toBe('zh-CN')
  })
  it('shows an explicit server rejection verbatim once, or the localized save fallback when no message exists', async () => {
    await restore('a', 'en-US')
    for (const [msg, expected] of [
      ['工作台', '工作台'],
      ['', 'Language wasn’t saved. Try again.']
    ]) {
      notify.mockClear()
      transport.mockResolvedValueOnce(Response.json({ success: false, code: '1', msg, data: null }))
      await chooseLanguage('zh-CN')
      expect(notify).toHaveBeenCalledExactlyOnceWith({ title: expected, type: 'error' })
      expect(getLocaleState()).toMatchObject({ locale: 'en-US', saving: false })
    }
    expect(paths()).toEqual(['/auth/user/info', '/user/profile/locale', '/user/profile/locale'])
  })
  it('keeps a rejected preference in its editor without bypassing the normal forbidden handler for other requests', async () => {
    const forbidden = vi.fn()
    setForbiddenHandler(forbidden)
    try {
      await restore('a', 'en-US')
      const rejected = () =>
        Response.json({ success: false, code: '403', msg: 'Restricted', data: null }, { status: 403 })
      transport.mockResolvedValueOnce(rejected()).mockResolvedValueOnce(rejected())
      await chooseLanguage('zh-CN')
      expect(forbidden).not.toHaveBeenCalled()
      expect(getLocale()).toBe('en-US')
      await expect(http.get('/private', { silent: true })).rejects.toThrow('Restricted')
      expect(forbidden).toHaveBeenCalledTimes(1)
    } finally {
      setForbiddenHandler(null)
    }
  })
  it('does not erase a different login persisted by another tab', async () => {
    await restore('a', 'en-US')
    window.localStorage.setItem('continew.access-token', 'another-session')
    window.localStorage.setItem('continew.tenant-id', 'other-tenant')
    clearSession()
    expect(getLocale()).toBe('zh-CN')
    expect(window.localStorage.getItem('continew.access-token')).toBe('another-session')
    expect(window.localStorage.getItem('continew.tenant-id')).toBe('other-tenant')
  })
  it('reconciles an unknown write result by GET, without a compensating PATCH', async () => {
    await restore('a', 'zh-CN')
    transport.mockRejectedValueOnce(new TypeError('connection closed')).mockResolvedValueOnce(profile('a', 'en-US'))
    await chooseLanguage('en-US')
    expect(paths()).toEqual(['/auth/user/info', '/user/profile/locale', '/auth/user/info'])
    expect(getLocale()).toBe('en-US')
    expect(notify).toHaveBeenCalledExactlyOnceWith({
      title: '未能确认语言是否保存，正在重新读取个人信息',
      type: 'warning'
    })
  })
  it('discards a late profile and PATCH across logout and a tenant change, including when both accounts have the same UI language', async () => {
    await restore('a', 'zh-CN')
    const read = deferred<Response>(),
      patch = deferred<Response>()
    transport.mockReturnValueOnce(read.promise).mockReturnValueOnce(patch.promise)
    const staleRead = getAuthStore().getState().loadUser(),
      staleWrite = chooseLanguage('en-US')
    getAuthStore().getState().clearLocalSession()
    await restore('b', 'zh-CN', '9')
    read.resolve(profile('a', 'en-US'))
    patch.resolve(envelope(null))
    await expect(staleRead).rejects.toMatchObject({ code: 'SESSION_CHANGED' })
    await staleWrite
    expect(getAuthStore().getState().user?.id).toBe('b')
    expect(getLocaleState().scope).toEqual({ owner: 'b', tenant: '9', locale: 'zh-CN' })
    expect(notify).not.toHaveBeenCalled()
  })
  it('rechecks the owner before consulting even a fresh memory-cache hit in a route guard', async () => {
    await restore('a', 'en-US')
    queryClient.setQueryData(menuQueryKey(getLocaleState().scope), [{ id: 4, title: 'Only A' }])
    const result = withCurrentMenu(routes => routes.map(route => route.title))
    session('b', '9')
    transport.mockResolvedValueOnce(profile('b', 'en-US')).mockResolvedValueOnce(envelope([{ id: 8, title: 'Only B' }]))
    await expect(result).resolves.toEqual(['Only B'])
  })
  it('retries navigation in the current language instead of consuming a superseded empty result', async () => {
    await restore('a', 'zh-CN')
    const stale = deferred<Response>()
    transport.mockReturnValueOnce(stale.promise)
    const read = vi.fn(routes => routes.map((route: { title: string }) => route.title))
    const pending = withCurrentMenu(read)
    await vi.waitFor(() => expect(paths().at(-1)).toBe('/auth/user/route'))
    transport.mockResolvedValueOnce(envelope(null))
    await chooseLanguage('en-US')
    transport.mockResolvedValueOnce(envelope([{ id: 7, title: '运营标题' }]))
    stale.resolve(envelope([{ id: 7, title: '旧标题' }]))
    await expect(pending).resolves.toEqual(['运营标题'])
    expect(read).toHaveBeenCalledOnce()
    expect(String(transport.mock.calls.at(-1)?.[0])).toContain('locale=en-US')
  })
  it('waits for a new projection after explicit invalidation of an inactive language', async () => {
    await restore('a', 'en-US')
    const key = menuQueryKey(getLocaleState().scope)
    queryClient.setQueryData(key, [{ id: 1, title: 'Before' }])
    await invalidateMenuRoutes()
    transport.mockResolvedValueOnce(envelope([{ id: 2, title: 'After' }]))
    await expect(withCurrentMenu(routes => routes.map(route => route.title))).resolves.toEqual(['After'])
  })
  it('reports an inconclusive profile read without repeating the locale write', async () => {
    await restore('a', 'en-US')
    transport.mockRejectedValueOnce(new TypeError('offline')).mockRejectedValueOnce(new TypeError('offline'))
    await chooseLanguage('zh-CN')
    expect(paths()).toEqual(['/auth/user/info', '/user/profile/locale', '/auth/user/info'])
    expect(getLocale()).toBe('en-US')
    expect(notify).toHaveBeenLastCalledWith({
      title: expect.stringContaining('Refresh after reconnecting'),
      type: 'error'
    })
  })
  it.each([
    ['captcha', getImageCaptcha],
    ['download', () => downloadFile('/export')]
  ] as const)('lets an anonymous tab restore a later remembered session after a %s 401', async (_kind, request) => {
    browserStorage()
    hydrateSession()
    expect(window.sessionStorage.getItem('continew.session-owner')).toBeNull()
    transport.mockResolvedValueOnce(new Response(null, { status: 401 }))
    await expect(request()).rejects.toMatchObject({ status: 401 })
    expect(window.sessionStorage.getItem('continew.session-owner')).toBeNull()
    window.localStorage.setItem('continew.access-token', token('remembered'))
    window.localStorage.setItem('continew.session-owner', 'remembered')
    hydrateSession()
    expect(getAccessToken()).toBe(token('remembered'))
  })
  it('detaches a replaced SID without evicting the same account’s persistent menu', async () => {
    const { localStorage, sessionStorage } = window
    vi.stubGlobal('window', Object.assign(new EventTarget(), { localStorage, sessionStorage }))
    await restore('same', 'en-US')
    transport.mockResolvedValueOnce(envelope([{ id: 1, title: 'Menu' }]))
    const routes = await ensureMenuLoaded()
    const scope = getLocaleState().scope
    localStorage.setItem('continew.session-owner', 'new-sid')
    localStorage.setItem('continew.access-token', token('new-sid'))
    const unbind = bindSessionExpiry(
      vi.fn(() => Promise.resolve()),
      vi.fn(),
      () => '/dashboard'
    )
    try {
      expect(getAuthStore().getState().status).toBe('anonymous')
      expect(getCachedMenu(scope)).toEqual(routes)
      expect(localStorage.getItem('continew.access-token')).toBe(token('new-sid'))
    } finally {
      unbind()
    }
  })
  it('does not write an old in-flight menu into the next owner’s memory or persistent partition', async () => {
    await restore('a', 'zh-CN')
    const gate = deferred<Response>()
    transport.mockReturnValueOnce(gate.promise)
    const pending = ensureMenuLoaded()
    await vi.waitFor(() => expect(paths()).toContain('/auth/user/route'))
    getAuthStore().getState().clearLocalSession()
    await restore('b', 'zh-CN')
    gate.resolve(envelope([{ id: 4, title: 'Private A' }]))
    await expect(pending).resolves.toEqual([])
    expect(getCachedMenu(getLocaleState().scope)).toBeNull()
    expect(queryClient.getQueryData(menuQueryKey(getLocaleState().scope))).toBeUndefined()
  })
  it.each([
    ['request', () => http.get('/private')],
    ['download', () => downloadFile('/private')]
  ] as const)('without Web Locks, expires only this tab after a %s gets 401', async (_kind, request) => {
    expect(navigator.locks).toBeUndefined()
    await restore('a', 'en-US')
    expect(requestHeaders(0).get('Authorization')).toBe(`Bearer ${token('a')}`)
    expect(getAccessToken()).toBe(token('a'))
    transport.mockResolvedValueOnce(new Response(null, { status: 401 }))
    await expect(request()).rejects.toMatchObject({ code: 'REFRESH_UNAVAILABLE', status: 401, notified: true })
    expect(paths()).toEqual(['/auth/user/info', '/private'])
    expect(getAccessToken()).toBeNull()
  })
  it.each(['fallback', 'provider'])(
    'preserves a peer sharing the same remembered session on no-locks expiry (%s)',
    async mode => {
      const shared = window.localStorage
      const selfWindow = Object.assign(new EventTarget(), {
        localStorage: shared,
        sessionStorage: window.sessionStorage
      })
      shared.setItem(ANONYMOUS_LOCALE_KEY, 'zh-CN')
      await restore('same', 'en-US', '9')
      transport.mockResolvedValueOnce(envelope([{ id: 5, title: 'Teams' }]))
      const menu = await ensureMenuLoaded()
      const scope = { owner: 'same', tenant: '9', locale: 'en-US' } as const
      expect(menu).toEqual([{ id: 5, title: 'Teams' }])
      expect(getCachedMenu(scope)).toEqual(menu)
      expect(queryClient.getQueryData(menuQueryKey(scope))).toEqual(menu)

      // Each module instance has its own bearer and profile; only localStorage is shared.
      browserStorage()
      const peerWindow = Object.assign(new EventTarget(), {
        localStorage: shared,
        sessionStorage: window.sessionStorage
      })
      vi.stubGlobal('window', peerWindow)
      vi.stubGlobal('self', peerWindow)
      vi.resetModules()
      const peer = await import('@/lib/auth-session')
      peer.hydrateSession()
      expect(peer.getAccessToken()).toBe(token('same'))
      const peerStore = (await import('@/stores/auth/auth-store')).getAuthStore()
      transport.mockResolvedValueOnce(profile('same', 'en-US'))
      await peerStore.getState().loadUser()
      const peerExpired = vi.fn(() => peerStore.getState().clearLocalSession())
      const stopPeer = peer.watchSessionOwner(peerExpired)
      const writes = vi.spyOn(shared, 'setItem')
      const removals = vi.spyOn(shared, 'removeItem')
      const navigate = vi.fn(() => Promise.resolve())
      const resetTabs = vi.fn()
      vi.stubGlobal('window', selfWindow)
      const stopSelf = mode === 'provider' ? bindSessionExpiry(navigate, resetTabs, () => '/private') : undefined
      try {
        transport.mockResolvedValueOnce(new Response(null, { status: 401 }))
        await expect(http.get('/private')).rejects.toMatchObject({ code: 'REFRESH_UNAVAILABLE', notified: true })
        if (mode === 'provider') {
          expect(getAuthStore().getState()).toMatchObject({
            status: 'anonymous',
            user: null,
            permissions: [],
            roles: []
          })
          expect(resetTabs).toHaveBeenCalledTimes(1)
          expect(navigate).toHaveBeenCalledExactlyOnceWith({
            to: '/auth/login',
            search: { redirect: '/private' },
            replace: true
          })
        }
        expect(selfWindow.sessionStorage.getItem('continew.session-owner')).toBe('')
        expect(getAccessToken()).toBeNull()
        expect(getLocaleState().scope).toBeNull()
        expect(queryClient.getQueryData(menuQueryKey(scope))).toBeUndefined()
        hydrateSession()
        expect(getAccessToken()).toBeNull()

        vi.stubGlobal('window', peerWindow)
        for (const [key] of [...writes.mock.calls, ...removals.mock.calls]) {
          peerWindow.dispatchEvent(Object.assign(new Event('storage'), { key, storageArea: shared }))
        }
        expect(peerExpired).not.toHaveBeenCalled()
        expect(writes).not.toHaveBeenCalled()
        expect(removals).not.toHaveBeenCalled()
        expect(shared.getItem('continew.session-owner')).toBe('same')
        expect(shared.getItem('continew.access-token')).toBe(token('same'))
        expect(shared.getItem('continew.tenant-id')).toBe('9')
        expect(shared.getItem(ANONYMOUS_LOCALE_KEY)).toBe('zh-CN')
        expect(getCachedMenu(scope)).toEqual(menu)
        expect(peerStore.getState()).toMatchObject({ status: 'authenticated', user: { id: 'same', locale: 'en-US' } })
        peer.hydrateSession()
        expect(peer.getAccessToken()).toBe(token('same'))
        expect(peer.getTenantId()).toBe('9')
        expect(paths()).toEqual(['/auth/user/info', '/auth/user/route', '/auth/user/info', '/private'])
      } finally {
        vi.stubGlobal('window', peerWindow)
        stopPeer()
        vi.stubGlobal('window', selfWindow)
        stopSelf?.()
      }
    }
  )
  it('uses the current language for 401 refresh and retry; explicitly supplied request headers win', async () => {
    const lock = browserLock()
    await restore('a', 'en-US')
    transport
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(envelope({ accessToken: token('a', 2), tenantId: '0' }))
      .mockResolvedValueOnce(envelope('ok'))
      .mockResolvedValueOnce(envelope(null))
    expect(await http.get('/private')).toBe('ok')
    await http.get('/private', { headers: { 'Accept-Language': 'zh-CN' } })
    expect(paths()).toEqual(['/auth/user/info', '/private', '/auth/refresh', '/private', '/private'])
    expect([1, 2, 3, 4].map(i => requestHeaders(i).get('Accept-Language'))).toEqual([
      'en-US',
      'en-US',
      'en-US',
      'zh-CN'
    ])
    expect(getAccessToken()).toBe(token('a', 2))
    expect(lock).toHaveBeenCalledExactlyOnceWith('continew.session-cookie', expect.any(Object), expect.any(Function))
    expect(transport.mock.calls[2][1]).toMatchObject({
      credentials: 'include',
      body: JSON.stringify({ expectedSessionId: 'a' })
    })
    expect(requestHeaders(3).get('X-Tenant-Id')).toBe('0')
  })
  it('never retries a locale PATCH with a different session’s refresh cookie or logs that session out', async () => {
    browserLock()
    setSession({ accessToken: token('a'), tenantId: '0' })
    transport.mockResolvedValueOnce(profile('a', 'en-US'))
    await getAuthStore().getState().loadUser()
    transport
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(envelope({ accessToken: token('b'), tenantId: '0' }))
    await chooseLanguage('zh-CN')
    expect(paths()).toEqual(['/auth/user/info', '/user/profile/locale', '/auth/refresh'])
    expect(getAccessToken()).toBeNull()
    expect(getLocaleState().scope).toBeNull()
  })
  it.each([
    ['b', '0'],
    ['a', '9']
  ])('isolates ordinary query consumers before publishing profile %s in tenant %s', async (owner, tenant) => {
    await restore('a', 'zh-CN')
    const query = { page: 1, size: 5 }
    const messages = {
      queryKey: messageKeys.recent(),
      queryFn: ({ signal }: { signal: AbortSignal }) => listMessages(query, signal)
    }
    const notices = {
      queryKey: messageKeys.recentNotices(),
      queryFn: ({ signal }: { signal: AbortSignal }) => listUserNotices(query, signal)
    }
    const previous = { list: [{ title: 'previous' }], total: 1 }
    queryClient.setQueryData(messages.queryKey, previous)
    const slow = deferred<Response>()
    transport.mockReturnValueOnce(slow.promise)
    const pending = queryClient.query(notices).catch(() => undefined)
    const info = deferred<Response>()
    transport
      .mockResolvedValueOnce(envelope({ accessToken: token('next'), tenantId: tenant }))
      .mockReturnValueOnce(info.promise)
    const login = getAuthStore().getState().socialLogin({ source: 'test' })
    await vi.waitFor(() => expect(paths().at(-1)).toBe('/auth/user/info'))
    expect(queryClient.getQueryData(messages.queryKey)).toBeUndefined()
    expect(transport.mock.calls[1][1]?.signal?.aborted).toBe(true)
    info.resolve(profile(owner, 'zh-CN'))
    await login
    const current = { list: [{ title: 'current' }], total: 1 }
    transport.mockResolvedValueOnce(envelope(current)).mockResolvedValueOnce(envelope(current))
    await expect(queryClient.query(messages)).resolves.toEqual(current)
    await expect(queryClient.query(notices)).resolves.toEqual(current)
    slow.resolve(envelope(previous))
    await pending
    expect(queryClient.getQueryData(notices.queryKey)).toEqual(current)
  })
  it.each(['offline', '429', '503'])('preserves the current session on temporary refresh failure: %s', async reason => {
    browserLock()
    await restore('a', 'en-US')
    transport.mockResolvedValueOnce(new Response(null, { status: 401 }))
    if (reason === 'offline') transport.mockRejectedValueOnce(new TypeError('offline'))
    else transport.mockResolvedValueOnce(new Response(null, { status: Number(reason) }))
    await expect(http.get('/private', { silent: true })).rejects.toThrow()
    expect(paths()).toEqual(['/auth/user/info', '/private', '/auth/refresh'])
    expect(getAccessToken()).toBe(token('a'))
    expect(getLocaleState().scope?.owner).toBe('a')
    transport.mockResolvedValueOnce(envelope('available'))
    await expect(http.get('/private')).resolves.toBe('available')
  })
  it.each([401, 403])('ends only the local session on a terminal refresh refusal (%i)', async status => {
    browserLock()
    await restore('a', 'en-US')
    transport
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(new Response(null, { status }))
    await expect(http.get('/private')).rejects.toMatchObject({ status })
    expect(getAccessToken()).toBeNull()
    expect(window.localStorage.getItem('continew.session-owner')).toBe('')
    expect(window.localStorage.getItem('continew.access-token')).toBeNull()
    expect(window.localStorage.getItem('continew.tenant-id')).toBeNull()
    expect(paths()).toEqual(['/auth/user/info', '/private', '/auth/refresh'])
  })
  it('does not adopt another tab’s remembered login on reload or send its refresh cookie on sign-out', async () => {
    session('first', '0')
    browserLock()
    const other = window.localStorage
    other.setItem('continew.session-owner', 'second')
    other.setItem('continew.access-token', token('second'))
    other.setItem('continew.tenant-id', '9')
    transport.mockResolvedValueOnce(envelope(null))
    await logout()
    expect(transport.mock.calls[0][1]?.credentials).toBe('omit')
    expect(requestHeaders(0).get('Authorization')).toBe(`Bearer ${token('first')}`)
    hydrateSession()
    expect(getAccessToken()).toBeNull()
    expect(other.getItem('continew.access-token')).toBe(token('second'))
  })
  it('detaches a session-only tab on another tab’s identity event without adopting or clearing its owner', () => {
    const { localStorage, sessionStorage } = window
    vi.stubGlobal('window', Object.assign(new EventTarget(), { localStorage, sessionStorage }))
    setSession({ accessToken: token('first'), tenantId: '0', persist: false })
    expect(localStorage.getItem('continew.access-token')).toBeNull()
    const expire = vi.fn(() => getAuthStore().getState().clearLocalSession())
    const off = watchSessionOwner(expire)
    const notify = () =>
      window.dispatchEvent(
        Object.assign(new Event('storage'), { key: 'continew.session-owner', storageArea: localStorage })
      )
    try {
      notify()
      expect(expire).not.toHaveBeenCalled()
      localStorage.setItem('continew.access-token', token('second'))
      localStorage.setItem('continew.session-owner', 'second')
      localStorage.setItem('continew.tenant-id', '9')
      notify()
      expect(expire).toHaveBeenCalledTimes(1)
      expect(getAccessToken()).toBeNull()
      expect(localStorage.getItem('continew.session-owner')).toBe('second')
      expect(localStorage.getItem('continew.access-token')).toBe(token('second'))
      expect(localStorage.getItem('continew.tenant-id')).toBe('9')
      hydrateSession()
      expect(getAccessToken()).toBeNull()
      expect(transport).not.toHaveBeenCalled()
    } finally {
      off()
    }
  })
  it.each([
    ['unknown', true],
    ['unknown', false],
    ['replaced', true],
    ['replaced', false]
  ] as const)('never uses a shared cookie to recover an %s owner (Web Locks: %s)', async (state, locks) => {
    if (locks) browserLock()
    setSession({ accessToken: state === 'unknown' ? 'opaque' : token('first'), tenantId: '0' })
    const other = window.localStorage
    if (state === 'replaced') {
      other.setItem('continew.session-owner', 'second')
      other.setItem('continew.access-token', token('second'))
      other.setItem('continew.tenant-id', '9')
    }
    transport.mockResolvedValueOnce(new Response(null, { status: 401 }))
    await expect(http.get('/private')).rejects.toMatchObject({ code: 'SESSION_CHANGED' })
    expect(paths()).toEqual(['/private'])
    expect(getAccessToken()).toBeNull()
    if (state === 'unknown' && !locks) {
      expect(other.getItem('continew.access-token')).toBe('opaque')
      expect(other.getItem('continew.tenant-id')).toBe('0')
      expect(other.getItem('continew.session-owner')).toBe('')
      hydrateSession()
      expect(getAccessToken()).toBeNull()
    }
    if (state === 'replaced') {
      expect(other.getItem('continew.session-owner')).toBe('second')
      expect(other.getItem('continew.access-token')).toBe(token('second'))
      expect(other.getItem('continew.tenant-id')).toBe('9')
    }
  })
  it('rechecks the shared owner after an in-flight refresh, before writing storage or retrying', async () => {
    browserLock()
    session('first')
    const ready = deferred<void>(),
      result = deferred<Response>()
    transport.mockResolvedValueOnce(new Response(null, { status: 401 })).mockImplementationOnce(() => {
      ready.resolve()
      return result.promise
    })
    const work = http.patch('/private', { change: 'pending' })
    await ready.promise
    window.localStorage.setItem('continew.session-owner', 'second')
    window.localStorage.setItem('continew.access-token', token('second'))
    result.resolve(envelope({ accessToken: token('first', 2), tenantId: '0' }))
    await expect(work).rejects.toMatchObject({ code: 'SESSION_CHANGED' })
    expect(paths()).toEqual(['/private', '/auth/refresh'])
    expect(window.localStorage.getItem('continew.access-token')).toBe(token('second'))
  })
  it.each(['login', 'refresh'] as const)(
    'holds the cookie lock through the delayed %s body and storage commit',
    async kind => {
      let queue = Promise.resolve()
      const lock = vi.fn((_key: string, _options: LockOptions, run: () => Promise<unknown>) => {
        const work = queue.then(run)
        queue = work.then(
          () => undefined,
          () => undefined
        )
        return work
      })
      vi.stubGlobal('navigator', { locks: { request: lock } })
      const first = deferred<void>(),
        second = deferred<void>()
      const entered = deferred<void>()
      const store = getAuthStore().getState()
      if (kind === 'refresh') setSession({ accessToken: token('first'), tenantId: '0', persist: false })
      let count = 0
      transport.mockImplementation(async (input, init) => {
        const path = pathname(input)
        if (path.endsWith('/private')) return count ? envelope('ok') : new Response(null, { status: 401 })
        if (path.endsWith('/auth/user/info')) {
          const id =
            new Headers(init?.headers).get('Authorization') === `Bearer ${token('second', 2)}` ? 'second' : 'first'
          return profile(id, 'en-US')
        }
        const current = ++count
        const id = current === 1 ? 'first' : 'second'
        if (current === 2) {
          expect(window.localStorage.getItem('continew.session-owner')).toBe('first')
          const storage = kind === 'refresh' ? window.sessionStorage : window.localStorage
          expect(storage.getItem('continew.access-token')).toBe(token('first', 2))
        }
        const response = envelope({ accessToken: token(id, 2), tenantId: '0' })
        const read = response.json.bind(response)
        vi.spyOn(response, 'json').mockImplementation(async () => {
          entered.resolve()
          await (current === 1 ? first : second).promise
          return read()
        })
        return response
      })
      const pending = kind === 'login' ? store.socialLogin({ source: 'first' }) : http.get('/private')
      await entered.promise
      const next = store.socialLogin({ source: 'second' })
      expect(lock).toHaveBeenCalledTimes(2)
      await Promise.resolve()
      expect(count).toBe(1)
      first.resolve()
      await pending
      second.resolve()
      await next
      expect(getAuthStore().getState().user?.id).toBe('second')
      expect(window.localStorage.getItem('continew.session-owner')).toBe('second')
      expect(window.localStorage.getItem('continew.access-token')).toBe(token('second', 2))
    }
  )
  it('rechecks both a queued sign-out and its shared cleanup without touching the next login', async () => {
    session('first')
    const gate = deferred<void>()
    let queue = gate.promise
    vi.stubGlobal('navigator', {
      locks: { request: (_key: string, _options: LockOptions, run: () => Promise<void>) => (queue = queue.then(run)) }
    })
    transport.mockResolvedValueOnce(envelope(null))
    const revoked = getAuthStore().getState().logout()
    expect(getAccessToken()).toBeNull()
    expect(window.localStorage.getItem('continew.access-token')).toBe(token('first'))
    window.localStorage.setItem('continew.session-owner', 'next')
    window.localStorage.setItem('continew.access-token', token('next'))
    window.localStorage.setItem('continew.tenant-id', '9')
    gate.resolve()
    await revoked
    await queue
    expect(paths()).toEqual(['/auth/logout'])
    expect(requestHeaders(0).get('Authorization')).toBe(`Bearer ${token('first')}`)
    expect(transport.mock.calls[0][1]?.credentials).toBe('omit')
    expect(window.localStorage.getItem('continew.access-token')).toBe(token('next'))
    expect(window.localStorage.getItem('continew.session-owner')).toBe('next')
    expect(window.localStorage.getItem('continew.tenant-id')).toBe('9')
  })
  it('reports unconfirmed server sign-out without keeping local credentials', async () => {
    session('first')
    transport.mockRejectedValueOnce(new TypeError('offline'))
    await expect(getAuthStore().getState().logout()).rejects.toThrow('offline')
    expect(getAccessToken()).toBeNull()
    expect(window.localStorage.getItem('continew.access-token')).toBeNull()
  })
  it('detects owner changes that predate registration of the provider effect', () => {
    const { localStorage, sessionStorage } = window
    vi.stubGlobal('window', Object.assign(new EventTarget(), { localStorage, sessionStorage }))
    session('first')
    localStorage.setItem('continew.session-owner', 'second')
    const detach = vi.fn(() => getAuthStore().getState().clearLocalSession('tab'))
    watchSessionOwner(detach)()
    expect(detach).toHaveBeenCalledOnce()
    expect(getAccessToken()).toBeNull()
    expect(localStorage.getItem('continew.session-owner')).toBe('second')
  })
  it('uses the active account language when logging out explicitly, without adding tenant or locale query parameters', async () => {
    await restore('a', 'en-US')
    const lock = browserLock()
    transport.mockResolvedValueOnce(envelope(null))
    await logout()
    expect(lock).toHaveBeenCalledTimes(1)
    expect(paths()[1]).toBe('/auth/logout')
    expect(requestHeaders(1).get('Authorization')).toBe(`Bearer ${token('a')}`)
    expect(transport.mock.calls[1][1]).toMatchObject({
      credentials: 'include',
      body: JSON.stringify({ expectedSessionId: 'a' })
    })
    expect(requestHeaders(1).get('Accept-Language')).toBe('en-US')
    expect(requestHeaders(1).has('X-Tenant-Id')).toBe(false)
    clearSession()
    expect(getLocale()).toBe('zh-CN')
  })
})
