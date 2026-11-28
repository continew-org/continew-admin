import { readFileSync } from 'node:fs'
import { parseEnv } from 'node:util'

import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, expect, it, vi } from 'vitest'

import { LoginForm } from '@/routes/(main)/auth/-components/login-form'

vi.mock('@tanstack/react-router', () => ({ useNavigate: () => vi.fn() }))
vi.mock('@/stores/auth/auth-provider', () => ({ useAuthStore: () => vi.fn() }))

afterEach(() => vi.unstubAllEnvs())

const setting = 'VITE_PUBLIC_DEMO_PASSWORD'

function configured(mode: 'development' | 'production'): string | undefined {
  return parseEnv(readFileSync(new URL(`../.env.${mode}`, import.meta.url), 'utf8'))[setting]
}

function passwordMatches(expected: string): boolean {
  const html = renderToStaticMarkup(createElement(LoginForm, {}))
  const input = html.match(/<input\b[^>]*>/g)?.find(tag => tag.includes('name="password"'))
  if (!input?.includes('type="password"')) throw Error('Password input missing')
  return input.match(/\bvalue="([^"]*)"/)?.[1] === expected
}

it('renders an empty password for the checked-in production configuration', () => {
  const value = configured('production')
  expect(Boolean(value)).toBe(false)
  vi.stubEnv(setting, value)
  expect(passwordMatches('')).toBe(true)
})

it.each([undefined, ''])('does not prefill an unconfigured build (%s)', value => {
  vi.stubEnv(setting, value)
  expect(passwordMatches('')).toBe(true)
})

it('renders only the public sample supplied by the demo build', () => {
  vi.stubEnv(setting, 'public demo fixture')
  expect(passwordMatches('public demo fixture')).toBe(true)
})

it('keeps the documented local development sample', () => {
  const value = configured('development')
  if (!value) throw Error('Local demo configuration missing')
  vi.stubEnv(setting, value)
  expect(passwordMatches(value)).toBe(true)
})
