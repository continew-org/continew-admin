import { constants, publicEncrypt, randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

import { expect, test as base, type APIResponse, type BrowserContext, type Response } from '@playwright/test'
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
export async function success<T>(response: APIResponse | Response, locale: Language): Promise<T> {
  expect(response.status(), new URL(response.url()).pathname).toBe(200)
  const { success: ok, code, msg, data } = (await response.json()) as ApiEnvelope<T>
  expect({ ok, code, msg }).toEqual({ ok: true, code: '0', msg: SUCCESS[locale] })
  return data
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
  records: async ({ playwright, baseURL }, use) => {
    if (!baseURL) throw new Error('未配置 E2E baseURL')
    const state = JSON.parse(await readFile(AUTH_STATE_FILE, 'utf8')) as Awaited<
      ReturnType<BrowserContext['storageState']>
    >
    const storage = state.origins.find(({ origin }) => origin === new URL(baseURL).origin)?.localStorage
    const token = storage?.find(entry => entry.name === 'continew.access-token')?.value
    if (!token) throw new Error('未找到当前测试站点的 setup 认证态')
    const api = await playwright.request.newContext({
      baseURL,
      extraHTTPHeaders: { Authorization: `Bearer ${token}`, 'X-Tenant-Id': '0' }
    })
    const created: { path: Resource; id: Id }[] = []
    const create: Records['create'] = async (path, body) => {
      const { id } = await success<{ id: Id }>(
        await api.post(path, { params: { locale: 'en-US' }, data: body }),
        'en-US'
      )
      expect(String(id)).toMatch(/^[1-9]\d*$/)
      created.push({ path, id })
      return id
    }
    const read: Records['read'] = async <T>(path: string, locale: Language = 'en-US') =>
      success<T>(await api.get(path, { params: { locale } }), locale)
    const owner: Records['owner'] = async (menuIds = []) => {
      const username = `e2e_${randomUUID().slice(0, 8)}`
      const password = `Qa9!${randomUUID().slice(0, 16)}`
      const roleId = await create(ROLE, { name: username, code: username, sort: 1 })
      if (menuIds.length) {
        await success(
          await api.put(`${ROLE}/${roleId}/permission`, { params: { locale: 'en-US' }, data: { menuIds } }),
          'en-US'
        )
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
      try {
        // 只回收本用例 POST 成功返回的 ID，子记录和账号先于字典、角色。
        for (const { path, id } of created.reverse()) {
          await success(await api.delete(path, { params: { locale: 'en-US' }, data: { ids: [id] } }), 'en-US')
        }
      } finally {
        await api.dispose()
      }
    }
  }
})
