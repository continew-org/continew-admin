import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  RouterContextProvider
} from '@tanstack/react-router'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

import { Route } from '@/routes/(main)/(app)/$'

const menu = vi.hoisted(() => vi.fn())
vi.mock('@/hooks/use-menu', async original => ({
  ...(await original<typeof import('@/hooks/use-menu')>()),
  useMenuRoutes: menu
}))

async function openPlaceholder() {
  const root = createRootRoute()
  const page = createRoute({ ...Route.options, getParentRoute: () => root, path: '$' })
  const router = createRouter({
    routeTree: root.addChildren([page]),
    history: createMemoryHistory({ initialEntries: ['/extension'] })
  })
  await router.load()
  expect(router.state.matches.at(-1)?.status).toBe('success')
  return () =>
    renderToStaticMarkup(createElement(RouterContextProvider, { router }, createElement(page.options.component!)))
}

describe('placeholder menu resolution', () => {
  it('waits for a missing cached entry, then renders the permitted page when the refresh succeeds', async () => {
    menu.mockReturnValue({ data: [], isPending: false, isError: false, fetchStatus: 'fetching' })
    const render = await openPlaceholder()
    expect(render()).toContain('data-slot="spinner"')
    menu.mockReturnValue({
      data: [{ path: '/extension', title: 'Extension menu' }],
      isPending: false,
      isError: false,
      fetchStatus: 'idle'
    })
    expect(render()).toContain('Extension menu')
  })
  it('offers a retry instead of a spinner when an offline menu read is paused', async () => {
    menu.mockReturnValue({
      data: [],
      isPending: false,
      isError: false,
      fetchStatus: 'paused',
      refetch: vi.fn()
    })
    const render = await openPlaceholder()
    expect(render()).toContain('重新加载')
  })
  it.each([{ data: undefined }, { data: [] }])(
    'offers a retry after a failed menu read with cached data $data',
    async ({ data }) => {
      menu.mockReturnValue({ data, isPending: false, isError: true, fetchStatus: 'idle', refetch: vi.fn() })
      const render = await openPlaceholder()
      expect(render()).toContain('重新加载')
    }
  )
  it('reports not found only after a successful, settled menu misses the path', async () => {
    menu.mockReturnValue({ data: [], isPending: false, isError: false, fetchStatus: 'idle' })
    const render = await openPlaceholder()
    expect(render).toThrow(expect.objectContaining({ isNotFound: true }))
  })
})
