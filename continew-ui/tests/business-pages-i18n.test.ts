import { useForm } from '@tanstack/react-form'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, expect, it } from 'vitest'

import { dashboardKeys } from '@/lib/api/dashboard'
import { getJobTriggerTypeOptions } from '@/lib/api/job'
import { messageKeys } from '@/lib/api/message'
import { formatLocalDate, formatLocalDateTime, formatLocalMinute } from '@/lib/display-date'
import { displayOption } from '@/routes/(main)/(app)/system/config/-components/use-option-form'
import { filterMenuTree, findMenuRecord } from '@/routes/(main)/(app)/system/menu/-components/menu-list'
import type { MenuResp } from '@/lib/api/menu'
import { chooseAnonymousLocale } from '@/lib/i18n/locale'
import { translator } from '@/lib/i18n/messages'
import { Route as AnalysisRoute } from '@/routes/(main)/(app)/dashboard/analysis/route'
import { AccessKeyCell } from '@/routes/(main)/(app)/open/app/-components/app-display'
import { SitePreview } from '@/routes/(main)/(app)/system/config/-components/site-preview'
import { OperationReasonCell } from '@/routes/(main)/(app)/schedule/log/-components/job-log-display'
import { NoticeList } from '@/routes/(main)/(app)/user/message/-components/notice-list'

afterEach(() => {
  chooseAnonymousLocale('zh-CN')
})

it('changes the copy action, not the application-provided value next to it', () => {
  const cell = createElement(AccessKeyCell, { accessKey: '复制 Access Key' })
  chooseAnonymousLocale('en-US')
  const english = renderToStaticMarkup(cell)
  expect(english).toContain('aria-label="Copy access key"')
  expect(english).toContain('>复制 Access Key</span>')
  chooseAnonymousLocale('zh-CN')
  expect(renderToStaticMarkup(cell)).toContain('aria-label="复制 Access Key"')
})

it('renders translated analysis metrics without relabeling the source series or changing counts', () => {
  const client = new QueryClient()
  client.setQueryData(dashboardKeys.overviewPv(), { total: 10205, today: 12, growth: 20 })
  client.setQueryData(dashboardKeys.os(), [{ name: '终端分布', value: 4 }])
  client.setQueryData(dashboardKeys.accessTrend(7), [])
  const view = createElement(QueryClientProvider, { client }, createElement(AnalysisRoute.options.component!))
  chooseAnonymousLocale('en-US')
  const english = renderToStaticMarkup(view)
  expect(english).toContain('>Total page views<')
  expect(english).toContain('>10,205<')
  expect(english).toContain('>No traffic data<')
  expect(english).toContain('>Operating systems</h2>')
  expect(english).toContain('>终端分布</span>')
  chooseAnonymousLocale('zh-CN')
  expect(renderToStaticMarkup(view)).toContain('>终端分布</h2>')
})

it('resolves a filtered English parent against the complete menu, without invoking a mutation', () => {
  const leaf: MenuResp = {
    id: 'leaf',
    parentId: 'parent',
    title: '明细',
    type: 2,
    path: '/detail',
    name: null,
    component: null,
    redirect: null,
    icon: null,
    isExternal: false,
    isCache: false,
    isHidden: false,
    permission: null,
    sort: 1,
    status: 1
  }
  const parent: MenuResp = {
    ...leaf,
    id: 'parent',
    parentId: null,
    type: 1,
    title: '目录',
    titleEn: 'Folder',
    children: [leaf]
  }
  const raw = [parent]
  const [row] = filterMenuTree(raw, 'Folder')
  expect(row.children).toEqual([])
  expect(findMenuRecord(raw, row.id)?.children).toEqual([leaf])
  expect(findMenuRecord(raw, leaf.id)).toBe(leaf)
  expect(findMenuRecord(raw, 'missing')).toBeNull()
})

it('localizes only unchanged built-in option metadata, never stored values or operator copy', () => {
  const option = {
    id: 1,
    code: 'SITE_TITLE',
    name: '系统名称',
    description: '显示在浏览器标题栏和登录界面的系统名称',
    value: '系统名称'
  }
  expect(displayOption(option, 'en-US')).toEqual({
    ...option,
    name: 'Site name',
    description: 'Name shown in the browser title bar and on the sign-in page.'
  })
  expect(displayOption(option, 'zh-CN')).toBe(option)
  const changed = { ...option, name: '系统图标', description: '运营说明' }
  expect(displayOption(changed, 'en-US')).toEqual(changed)
  for (const code of ['CUSTOM', 'site_title']) {
    const custom = { ...option, code }
    expect(displayOption(custom, 'en-US')).toEqual(custom)
  }
})

it('translates the configuration preview heading but preserves the configured site name', () => {
  function Preview() {
    const form = useForm({
      defaultValues: {
        SITE_TITLE: '效果预览',
        SITE_DESCRIPTION: '',
        SITE_FAVICON: '',
        SITE_LOGO: '',
        SITE_COPYRIGHT: '',
        SITE_BEIAN: ''
      }
    })
    return createElement(SitePreview<typeof form.state>, { store: form.store })
  }
  chooseAnonymousLocale('en-US')
  const markup = renderToStaticMarkup(createElement(Preview))
  expect(markup).toContain('>Preview</h2>')
  expect(markup).toContain('>效果预览</h3>')
  expect(markup).toContain('Workplace view')
})

it('distinguishes notice titles and publisher names from the message center’s read status', () => {
  const client = new QueryClient()
  client.setQueryData(messageKeys.noticeList({ page: 1, size: 10, sort: 'publishTime,desc' }), {
    list: [
      {
        id: 1,
        title: '未读',
        createUserString: '我的公告',
        type: '1',
        isRead: false,
        publishTime: '2026-03-08 02:30:00'
      }
    ],
    total: 1
  })
  chooseAnonymousLocale('en-US')
  const markup = renderToStaticMarkup(createElement(QueryClientProvider, { client }, createElement(NoticeList)))
  expect(markup).toContain('>My notices<')
  expect(markup).toContain('>Unread</span>')
  expect(markup).toContain('>未读</span>')
  expect(markup).toContain('>我的公告<')
  expect(markup).toContain('Mar 8, 2026, 2:30:00 AM')
})

it('keeps local clock times and date buckets independent of the browser time zone', () => {
  expect(formatLocalMinute('2026-03-08 02:30:05', 'zh-CN', true)).toBe('03-08 02:30')
  expect(formatLocalMinute('2026-03-08 02:30:05', 'en-US', true)).toBe('Mar 8, 2:30 AM')
  expect(formatLocalDate('2026-03-08', 'en-US')).toBe('Mar 8, 2026')
  expect(formatLocalDate('2026-03-08', 'zh-CN', true)).toBe('03-08')
  expect(formatLocalDate('2026-02-30', 'en-US')).toBe('2026-02-30')
  for (const value of ['2025-02-30 09:00:00', '2024-02-29 24:00:00', '2025-01-01 01:02:70']) {
    expect(formatLocalDateTime(value, 'en-US')).toBe(value)
    expect(formatLocalMinute(value, 'en-US')).toBe(value)
    expect(formatLocalMinute(value, 'zh-CN', true)).toBe(value)
  }
})

it('retains scheduler values and shows unknown execution reasons verbatim', () => {
  expect(getJobTriggerTypeOptions(translator('en-US'))).toEqual([
    { value: '2', label: 'Fixed interval' },
    { value: '3', label: 'CRON' }
  ])
  chooseAnonymousLocale('en-US')
  expect(renderToStaticMarkup(createElement(OperationReasonCell, { reason: 1 }))).toContain('>Job timed out</span>')
  expect(renderToStaticMarkup(createElement(OperationReasonCell, { reason: 87 }))).toContain('>87</span>')
  chooseAnonymousLocale('zh-CN')
  expect(renderToStaticMarkup(createElement(OperationReasonCell, { reason: 1 }))).toContain('>任务执行超时</span>')
})
