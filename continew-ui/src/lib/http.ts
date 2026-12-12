import { toast } from '@/components/ui/toast'

import { getLocale } from './i18n/locale'
import { t, type MessageKey } from './i18n/messages'
import type { ApiResponse, LoginResp } from './api/types'
import {
  clearSession,
  getAccessToken,
  getAuthGeneration,
  getSessionId,
  getTenantId,
  matchesBrowserSession,
  ownsBrowserSession,
  setAccessToken,
  withSessionLock,
  type SessionClearScope
} from './auth-session'

/** Base used for the WebSocket endpoint, which does not share the `http` client. */
export const API_BASE_URL = (import.meta.env.VITE_API_PREFIX || import.meta.env.VITE_API_BASE_URL || '').replace(
  /\/+$/,
  ''
)
const BASE_URL = API_BASE_URL
const REQUEST_TIMEOUT_MS = 30_000

const LOGIN_PATH = '/auth/login'
const REFRESH_PATH = '/auth/refresh'
const LOGOUT_PATH = '/auth/logout'
const TENANT_FREE_PATHS = new Set([LOGIN_PATH, REFRESH_PATH, LOGOUT_PATH])

const STATUS_MESSAGE = {
  400: 'http.badRequest',
  401: 'http.expired',
  403: 'http.forbidden',
  404: 'http.notFound',
  408: 'http.timeout',
  500: 'http.server',
  502: 'http.gateway',
  503: 'http.unavailable',
  504: 'http.gatewayTimeout'
} as const satisfies Record<number, MessageKey>

function statusMessage(status: number) {
  const key = STATUS_MESSAGE[status as keyof typeof STATUS_MESSAGE]
  return key ? t(key) : undefined
}

export type Query = Record<string, string | number | boolean | null | undefined>
type ErrorDetails = { code?: string; status?: number; serverMessage?: string; unconfirmed?: boolean }
type MessagePayload = { msg?: string; message?: string }
type RefreshState = { generation: number; promise: Promise<string> }
type SessionExpiredHandler = (message: string, scope: SessionClearScope) => void
type ForbiddenHandler = () => void

export class ApiError extends Error {
  readonly code?: string
  readonly status?: number
  readonly serverMessage?: string
  readonly unconfirmed: boolean
  notified = false

  constructor(message: string, options: ErrorDetails = {}) {
    super(message)
    this.name = 'ApiError'
    this.code = options.code
    this.status = options.status
    this.serverMessage = options.serverMessage
    this.unconfirmed = options.unconfirmed ?? false
  }
}

export interface RequestOptions extends Omit<RequestInit, 'body' | 'method'> {
  body?: unknown
  query?: Query
  skipAuthRefresh?: boolean
  /** Keep in-place editors open when their own operation is denied. */
  redirectOnForbidden?: boolean
  silent?: boolean
}

let sessionExpiredHandler: SessionExpiredHandler | null = null
let forbiddenHandler: ForbiddenHandler | null = null
let sessionExpiredNotified = false
let refreshState: RefreshState | null = null

const timeoutSignal = () => AbortSignal.timeout(REQUEST_TIMEOUT_MS)

/** Revoke the captured bearer even after the tab has detached; never borrow a later login's cookie. */
export function revokeBrowserSession(): Promise<void> {
  const token = getAccessToken()
  if (!token) return Promise.resolve()
  const expectedSessionId = getSessionId(token)
  const mayRevokeCookie = Boolean(navigator.locks) && ownsBrowserSession(token)
  const headers = buildHeaders(LOGOUT_PATH, {})
  const signal = timeoutSignal()
  return withSessionLock(async () => {
    const useCookie = mayRevokeCookie && matchesBrowserSession(expectedSessionId)
    const response = await fetch(buildUrl(LOGOUT_PATH), {
      method: 'POST',
      credentials: useCookie ? 'include' : 'omit',
      headers,
      body: useCookie ? JSON.stringify({ expectedSessionId }) : undefined,
      signal
    })
    const payload = await readPayload<void>(response)
    if (!response.ok || !payload?.success) throw new ApiError(messageOf(payload, t('http.operation')))
  }, signal)
}

export function setSessionExpiredHandler(handler: SessionExpiredHandler | null) {
  sessionExpiredHandler = handler
}

export function setForbiddenHandler(handler: ForbiddenHandler | null) {
  forbiddenHandler = handler
}

function messageOf(payload: MessagePayload | null | undefined, fallback: string) {
  return payload?.msg || payload?.message || fallback
}

function fail(message: string, options: ErrorDetails = {}, silent = false) {
  const error = new ApiError(message, options)

  if (!silent) {
    error.notified = true
    toast.add({ title: message, type: 'error' })
  }

  return error
}

export function reportError(error: unknown, fallback = t('http.operation')) {
  if (error instanceof ApiError && error.notified) {
    return
  }

  toast.add({ title: error instanceof Error ? error.message : fallback, type: 'error' })
}

function sessionChangedError() {
  return new ApiError(t('http.changed'), { code: 'SESSION_CHANGED', status: 401 })
}

/** Discard work issued for a previous identity in this tab. */
export function assertGeneration(generation: number) {
  if (generation !== getAuthGeneration()) {
    throw sessionChangedError()
  }
}

/** A login or refresh that timed out in the lock queue must not send a request later. */
export async function withSessionRequestLock<T>(
  generation: number,
  work: (signal: AbortSignal) => Promise<T>
): Promise<T> {
  const signal = timeoutSignal()
  let acquired = false
  try {
    return await withSessionLock(() => {
      assertGeneration(generation)
      signal.throwIfAborted()
      acquired = true
      return work(signal)
    }, signal)
  } catch (error) {
    if (!acquired) {
      assertGeneration(generation)
      if (signal.aborted) throw new ApiError(t('http.timeout'), { status: 408 })
    }
    throw error
  }
}

function buildUrl(path: string, query?: Query, base = BASE_URL) {
  const url = `${base}${path}`

  if (!query) {
    return url
  }

  const search = new URLSearchParams()

  for (const [key, value] of Object.entries(query)) {
    if (value !== null && value !== undefined) {
      search.set(key, String(value))
    }
  }

  const queryString = search.toString()
  return queryString ? `${url}?${queryString}` : url
}

function buildHeaders(path: string, body?: unknown, extra?: HeadersInit) {
  const headers = new Headers(extra)
  if (!headers.has('Accept-Language')) headers.set('Accept-Language', getLocale())

  if (body !== undefined && !(body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  const accessToken = getAccessToken()
  if (accessToken) {
    headers.set('Authorization', `Bearer ${accessToken}`)
  }

  const tenantId = getTenantId()
  if (tenantId && !TENANT_FREE_PATHS.has(path)) {
    headers.set('X-Tenant-Id', tenantId)
  }

  const clientId = import.meta.env.VITE_CLIENT_ID
  if (clientId) {
    headers.set('X-Client-Id', clientId)
  }

  return headers
}

async function readPayload<T>(response: Response) {
  return (await response.json().catch(() => null)) as ApiResponse<T> | null
}

function toRequestBody(body: unknown): BodyInit | undefined {
  if (body === undefined) {
    return undefined
  }

  return body instanceof FormData ? body : JSON.stringify(body)
}

async function performRefresh(generation: number): Promise<string> {
  const expectedSessionId = getSessionId()
  if (!expectedSessionId || !ownsBrowserSession()) throw sessionChangedError()
  // A refresh can rotate the shared cookie before JavaScript sees the response.
  if (!navigator.locks) throw new ApiError(t('http.refreshUnavailable'), { code: 'REFRESH_UNAVAILABLE', status: 401 })
  const body = { expectedSessionId }
  return withSessionRequestLock(generation, async signal => {
    if (!ownsBrowserSession()) throw sessionChangedError()
    let response: Response
    try {
      response = await fetch(buildUrl(REFRESH_PATH), {
        method: 'POST',
        credentials: 'include',
        headers: buildHeaders(REFRESH_PATH, body),
        body: JSON.stringify(body),
        signal
      })
    } catch {
      throw new ApiError(t('http.network'))
    }
    const payload = await readPayload<LoginResp>(response)
    assertGeneration(generation)
    if (!ownsBrowserSession()) throw sessionChangedError()
    const accessToken = payload?.data?.accessToken
    if (!response.ok || !payload?.success || !accessToken) {
      throw new ApiError(messageOf(payload, statusMessage(response.status) ?? t('http.operation')), {
        status: response.status
      })
    }
    if (
      expectedSessionId !== getSessionId(accessToken) ||
      String(payload.data.tenantId ?? '') !== String(getTenantId() ?? '')
    )
      throw sessionChangedError()
    setAccessToken(accessToken)
    return accessToken
  })
}

function refreshAccessToken(generation: number): Promise<string> {
  if (generation !== getAuthGeneration()) {
    return Promise.reject(sessionChangedError())
  }

  if (refreshState?.generation === generation) {
    return refreshState.promise
  }

  const promise = performRefresh(generation).finally(() => {
    if (refreshState?.promise === promise) {
      refreshState = null
    }
  })
  refreshState = { generation, promise }
  return promise
}

function handleSessionExpired(
  generation: number,
  message: string,
  scope: SessionClearScope = navigator.locks ? 'session' : 'tab'
) {
  assertGeneration(generation)
  if (sessionExpiredNotified && !getAccessToken()) return
  sessionExpiredNotified = true
  if (sessionExpiredHandler) sessionExpiredHandler(message, scope)
  else clearSession(scope)
}

async function renewSession(generation: number) {
  assertGeneration(generation)

  try {
    await refreshAccessToken(generation)
  } catch (error) {
    assertGeneration(generation)

    if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
      const detach = error.code === 'REFRESH_UNAVAILABLE' || error.code === 'SESSION_CHANGED'
      handleSessionExpired(generation, error.message, detach ? 'tab' : 'session')
      error.notified = true
    }
    throw error
  }

  assertGeneration(generation)
}

async function throwSessionExpired(response: Response, generation: number, scope?: SessionClearScope): Promise<never> {
  assertGeneration(generation)

  const payload = await readPayload<unknown>(response)
  const message = messageOf(payload, t('http.expired'))

  // The session-expired handler already toasts once; the thrown error is pre-marked
  // `notified` so fail()/reportError() suppress the second toast downstream.
  handleSessionExpired(generation, message, scope)
  const error = new ApiError(message, { status: 401 })
  error.notified = true
  throw error
}

/** Options of an external GET; `baseUrl` is the service origin, the path is appended to it. */
export interface RawRequestOptions {
  readonly baseUrl: string
  readonly query?: Query
  readonly signal?: AbortSignal
  /** Exposes the X-Data-Source style hints the service sends alongside the body. */
  readonly onResponse?: (response: Response) => void
}

/**
 * Anonymous external GET: the response body is the payload itself.
 *
 * The Admin session never applies to another origin, so no Authorization / X-Tenant-Id header is
 * sent, cookies are omitted, and a 401/403 is a plain failure here — refreshing would only touch
 * a session this service does not know about. Timeout, AbortSignal merging and error reporting
 * behave like the envelope path; errors stay silent because the caller renders its own error state.
 */
export async function getRaw<T>(path: string, options: RawRequestOptions): Promise<T> {
  const { baseUrl, query, signal: callerSignal, onResponse } = options
  const timeout = timeoutSignal()
  const signal = callerSignal ? AbortSignal.any([callerSignal, timeout]) : timeout
  const base = baseUrl.replace(/\/+$/, '')

  let response: Response
  try {
    response = await fetch(buildUrl(path, query, base), { method: 'GET', credentials: 'omit', signal })
  } catch (error) {
    if (callerSignal?.aborted) {
      throw error
    }

    if (timeout.aborted) {
      throw fail(t('http.timeout'), { status: 408 }, true)
    }

    throw fail(t('http.network'), {}, true)
  }

  onResponse?.(response)

  // A failing response is reported by status: an HTML 502 or an empty 403 has no JSON body, and
  // reading it first would turn a clear HTTP error into a parse error.
  if (!response.ok) {
    throw fail(
      statusMessage(response.status) ?? t('http.request', { status: response.status }),
      { status: response.status },
      true
    )
  }

  // Reading the body is still cancellable: an abort or a timeout during the read must surface as
  // such instead of being reported as a malformed body.
  try {
    return (await response.json()) as T
  } catch (error) {
    if (callerSignal?.aborted) {
      throw error
    }

    if (timeout.aborted) {
      throw fail(t('http.timeout'), { status: 408 }, true)
    }

    // A truncated stream rejects with a TypeError too; only a real parse failure is a format error.
    if (error instanceof SyntaxError) {
      throw fail(t('http.invalidResponse', { status: response.status }), { status: response.status }, true)
    }

    throw fail(t('http.network'), { status: response.status }, true)
  }
}

async function send<T>(
  method: string,
  path: string,
  options: RequestOptions = {},
  isRetry = false,
  generation = getAuthGeneration()
): Promise<T> {
  assertGeneration(generation)

  const { body, query, skipAuthRefresh, redirectOnForbidden = true, silent, headers, ...init } = options
  const timeout = timeoutSignal()
  // A caller-provided signal cancels the request too, but the request timeout still applies.
  const signal = init.signal ? AbortSignal.any([init.signal, timeout]) : timeout

  let response: Response
  try {
    response = await fetch(buildUrl(path, query), {
      ...init,
      method,
      credentials: init.credentials ?? 'include',
      headers: buildHeaders(path, body, headers),
      body: toRequestBody(body),
      signal
    })
  } catch (error) {
    // React Query aborts the previous request when its key changes or the view unmounts. That is
    // not a network failure, so it must not surface an error toast.
    if (init.signal?.aborted) {
      throw error
    }

    assertGeneration(generation)
    throw fail(t('http.network'), { unconfirmed: true }, silent)
  }

  assertGeneration(generation)
  if (response.status === 401 && path !== LOGIN_PATH) {
    if (skipAuthRefresh || path === REFRESH_PATH || isRetry || !getAccessToken()) {
      return throwSessionExpired(response, generation)
    }

    await renewSession(generation)
    return send<T>(method, path, options, true, generation)
  }

  if (response.status === 403 && redirectOnForbidden) {
    forbiddenHandler?.()
  }

  const payload = await readPayload<T>(response)
  assertGeneration(generation)
  const message = messageOf(payload, statusMessage(response.status) ?? t('http.request', { status: response.status }))

  if (!payload) {
    throw fail(
      message,
      { status: response.status, unconfirmed: response.ok || response.status >= 500 || response.status === 408 },
      silent
    )
  }

  if (!payload.success || (path === LOGIN_PATH && !response.ok)) {
    throw fail(message, { code: payload.code, status: response.status, serverMessage: payload.msg }, silent)
  }

  if (path === LOGIN_PATH) {
    sessionExpiredNotified = false
  }

  return payload.data
}

function readDownloadFilename(header: string | null) {
  if (!header) {
    return null
  }

  const raw = /filename\*=UTF-8''([^;]+)/i.exec(header)?.[1] ?? /filename="?([^";]+)"?/i.exec(header)?.[1]

  if (!raw) {
    return null
  }

  try {
    return decodeURIComponent(raw)
  } catch {
    return raw
  }
}

async function fetchDownload(path: string, query?: Query) {
  try {
    return await fetch(buildUrl(path, query), {
      credentials: 'include',
      headers: buildHeaders(path),
      signal: timeoutSignal()
    })
  } catch {
    throw fail(t('http.network'))
  }
}

export async function downloadFile(path: string, query?: Query) {
  const generation = getAuthGeneration()
  let response = await fetchDownload(path, query)

  if (response.status === 401) {
    if (!getAccessToken()) return throwSessionExpired(response, generation)
    await renewSession(generation)
    response = await fetchDownload(path, query)

    if (response.status === 401) {
      return throwSessionExpired(response, generation)
    }
  }

  if (response.status === 403) {
    forbiddenHandler?.()
  }

  if (!response.ok) {
    throw fail(statusMessage(response.status) ?? t('http.download', { status: response.status }), {
      status: response.status
    })
  }

  if (response.headers.get('Content-Type')?.includes('application/json')) {
    const payload = await readPayload<unknown>(response)
    throw fail(messageOf(payload, t('http.export')), { code: payload?.code, status: response.status })
  }

  const url = URL.createObjectURL(await response.blob())
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = readDownloadFilename(response.headers.get('Content-Disposition')) ?? 'download'
  document.body.append(anchor)
  anchor.click()
  anchor.remove()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}

export const http = {
  get: <T>(path: string, options?: RequestOptions) => send<T>('GET', path, options),
  post: <T>(path: string, body?: unknown, options?: RequestOptions) => send<T>('POST', path, { ...options, body }),
  put: <T>(path: string, body?: unknown, options?: RequestOptions) => send<T>('PUT', path, { ...options, body }),
  patch: <T>(path: string, body?: unknown, options?: RequestOptions) => send<T>('PATCH', path, { ...options, body }),
  del: <T>(path: string, options?: RequestOptions) => send<T>('DELETE', path, options)
}
