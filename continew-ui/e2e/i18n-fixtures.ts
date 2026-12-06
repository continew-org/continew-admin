import { constants, publicEncrypt, randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

import { expect, test as base, type BrowserContext, type Response } from '@playwright/test'
import { loadEnv } from 'vite'

import { AUTH_STATE_FILE, E2E_USERNAME, type ApiEnvelope } from './helpers'

export type Id = number | string
export type Language = 'en-US' | 'zh-CN'
export const SUCCESS = { 'zh-CN': '操作成功', 'en-US': 'Operation successful' } as const
export const INFO = '/api/auth/user/info'
const USER = '/api/system/user'
const ROLE = '/api/system/role'
export const MENU = '/api/system/menu'
export const DICT = '/api/system/dict'
export const ITEM = `${DICT}/item`
type Resource = typeof USER | typeof ROLE | typeof MENU | typeof DICT | typeof ITEM

export interface Owner {
  id: Id
  username: string
  password: string
  nickname: string
}

interface Records {
  create: (path: Resource, body: object) => Promise<Id>
  read: <T>(path: string, locale?: Language) => Promise<T>
  owner: (menuIds?: Id[]) => Promise<Owner>
}

/** 只核对响应包装，不把成功响应中的 token 或用户资料输出到断言报告。 */
function checked<T>(status: number, url: string, envelope: ApiEnvelope<T>, locale: Language): T {
  expect(status, new URL(url).pathname).toBe(200)
  const { success: ok, code, msg, data } = envelope
  expect({ ok, code, msg }).toEqual({ ok: true, code: '0', msg: SUCCESS[locale] })
  return data
}

export async function success<T>(response: Response, locale: Language): Promise<T> {
  return checked(response.status(), response.url(), (await response.json()) as ApiEnvelope<T>, locale)
}

function encryptPassword(password: string): string {
  const root = fileURLToPath(new URL('../', import.meta.url))
  const key = loadEnv('development', root, 'VITE_APP_RSA_PUBLIC_KEY').VITE_APP_RSA_PUBLIC_KEY
  if (!key) throw new Error('测试账号需要使用与 Vite 相同的 RSA 公钥')
  return publicEncrypt(
    {
      key: key.includes('-----BEGIN') ? key : `-----BEGIN PUBLIC KEY-----\n${key}\n-----END PUBLIC KEY-----`,
      padding: constants.RSA_PKCS1_PADDING
    },
    Buffer.from(password)
  ).toString('base64')
}

/** setup 只用于创建夹具；测试页面始终使用新账号和空的浏览器上下文。 */
export const test = base.extend<{ records: Records }>({
  records: async ({ baseURL }, use) => {
    if (!baseURL) throw new Error('未配置 E2E baseURL')
    const state = JSON.parse(await readFile(AUTH_STATE_FILE, 'utf8')) as Awaited<
      ReturnType<BrowserContext['storageState']>
    >
    const storage = state.origins.find(({ origin }) => origin === new URL(baseURL).origin)?.localStorage
    const token = storage?.find(entry => entry.name === 'continew.access-token')?.value
    if (!token) throw new Error('未找到当前测试站点的 setup 认证态')
    const origin = new URL(baseURL).origin
    const request = async <T>(method: string, path: string, locale: Language, body?: object): Promise<T> => {
      const url = new URL(path, origin)
      if (url.origin !== origin || !url.pathname.startsWith('/api/')) throw new Error('夹具请求必须使用当前测试后端')
      url.searchParams.set('locale', locale)
      // Node fetch 不进入 Playwright 的网络 trace；禁止自动跟随重定向。
      const response = await fetch(url, {
        method,
        headers: { Authorization: `Bearer ${token}`, 'X-Tenant-Id': '0', 'Content-Type': 'application/json' },
        body: body === undefined ? undefined : JSON.stringify(body),
        redirect: 'error',
        signal: AbortSignal.timeout(30_000)
      })
      return checked(response.status, response.url, (await response.json()) as ApiEnvelope<T>, locale)
    }
    const created: { path: Resource; id: Id }[] = []
    const create: Records['create'] = async (path, body) => {
      const { id } = await request<{ id: Id }>('POST', path, 'en-US', body)
      expect(String(id)).toMatch(/^[1-9]\d*$/)
      created.push({ path, id })
      return id
    }
    const read: Records['read'] = async <T>(path: string, locale: Language = 'en-US') => request<T>('GET', path, locale)
    const owner: Records['owner'] = async (menuIds = []) => {
      const username = `e2e_${randomUUID().slice(0, 8)}`
      const password = `Qa9!${randomUUID().slice(0, 16)}`
      const roleId = await create(ROLE, { name: username, code: username, sort: 1 })
      if (menuIds.length) {
        await request('PUT', `${ROLE}/${roleId}/permission`, 'en-US', { menuIds })
      }
      const nickname = '系统管理'
      const id = await create(USER, {
        username,
        nickname,
        password: encryptPassword(password),
        roleIds: [roleId],
        deptId: 1,
        gender: 1
      })
      return { id, username, nickname, password }
    }
    try {
      expect((await read<{ username: string }>(INFO)).username).toBe(E2E_USERNAME)
      await use({ create, read, owner })
    } finally {
      // 只回收本用例 POST 成功返回的 ID，子记录和账号先于字典、角色。
      for (const { path, id } of created.reverse()) {
        await request('DELETE', path, 'en-US', { ids: [id] })
      }
    }
  }
})
