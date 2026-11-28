import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { PaginationArrow } from '@/components/pagination-arrow'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { chooseAnonymousLocale, resetAccountLocale } from '@/lib/i18n/locale'
import { translator } from '@/lib/i18n/messages'
import { dictKeys } from '@/lib/query-keys'
import { createDeptColumns } from '@/routes/(main)/(app)/system/dept/-components/dept-columns'
import { createDictItemColumns } from '@/routes/(main)/(app)/system/dict/-components/dict-columns'
import { fileTypeLabel } from '@/routes/(main)/(app)/system/file/-components/file-display'
import { createMenuColumns } from '@/routes/(main)/(app)/system/menu/-components/menu-columns'
import { useNoticeDicts } from '@/routes/(main)/(app)/system/notice/-components/use-notice-dicts'
import { createRoleColumns } from '@/routes/(main)/(app)/system/role/-components/role-columns'
import { createUserColumns } from '@/routes/(main)/(app)/system/user/-components/user-columns'
import { genderLabel, userLabel } from '@/routes/(main)/(app)/system/user/-components/user-display'

afterEach(() => {
  resetAccountLocale()
  chooseAnonymousLocale('zh-CN')
})

describe('management screens', () => {
  it.each([
    ['zh-CN', '菜单名称', '英文标题', '英文标签', '昵称', '角色名称', '部门名称'],
    ['en-US', 'Menu name', 'English title', 'English label', 'Nickname', 'Role name', 'Department name']
  ] as const)(
    'builds table headers in %s without changing column identity',
    (locale, menu, englishTitle, englishLabel, nickname, role, dept) => {
      const t = translator(locale)
      const action = vi.fn()
      const opts = { canUpdate: true, canDelete: true, onAction: action }
      expect(createMenuColumns(action, t)).toEqual(
        expect.arrayContaining([
          expect.objectContaining({ accessorKey: 'title', header: menu }),
          expect.objectContaining({ accessorKey: 'titleEn', header: englishTitle })
        ])
      )
      expect(createDictItemColumns(opts, 0, t)).toContainEqual(
        expect.objectContaining({ accessorKey: 'labelEn', header: englishLabel })
      )
      expect(createUserColumns(action, 0, [], t)).toContainEqual(
        expect.objectContaining({ accessorKey: 'nickname', header: nickname })
      )
      expect(createRoleColumns(action, t)).toContainEqual(
        expect.objectContaining({ accessorKey: 'name', header: role })
      )
      expect(createDeptColumns(action, t)).toContainEqual(
        expect.objectContaining({ accessorKey: 'name', header: dept })
      )
    }
  )

  it('localizes application-owned options but leaves user names and dictionary records untouched', () => {
    const client = new QueryClient()
    client.setQueryData(dictKeys.code('notice_method_enum', 'en-US'), [{ value: 1, label: '系统消息' }])
    function Options() {
      const { t } = useI18n()
      const dicts = useNoticeDicts()
      return createElement(
        'p',
        null,
        [
          dicts.scopeOptions[0].label,
          dicts.methodOptions[0].label,
          genderLabel(2, t),
          fileTypeLabel(3, t),
          userLabel({ username: 'reader', nickname: '系统消息' })
        ].join(' | ')
      )
    }
    const view = createElement(QueryClientProvider, { client }, createElement(Options))
    chooseAnonymousLocale('zh-CN')
    expect(renderToStaticMarkup(view)).toContain('所有人 | 系统消息 | 女 | 文档 | 系统消息(reader)')
    chooseAnonymousLocale('en-US')
    expect(renderToStaticMarkup(view)).toContain('Everyone | 系统消息 | Female | Document | 系统消息(reader)')
  })

  it('uses localized pagination labels without changing disabled link semantics', () => {
    const arrow = createElement(PaginationArrow, { direction: 'previous', disabled: true, onClick: vi.fn() })
    chooseAnonymousLocale('en-US')
    expect(renderToStaticMarkup(arrow)).toContain('aria-label="Previous page"')
    expect(renderToStaticMarkup(arrow)).toContain('aria-disabled="true"')
    chooseAnonymousLocale('zh-CN')
    expect(renderToStaticMarkup(arrow)).toContain('aria-label="上一页"')
  })

  it('formats local date-time values without shifting date, clock time or missing values', () => {
    const raw = '2026-03-08 02:30:05'
    expect(formatLocalDateTime(raw, 'zh-CN')).toBe(raw)
    expect(formatLocalDateTime(raw, 'en-US')).toBe('Mar 8, 2026, 2:30:05 AM')
    expect(formatLocalDateTime('2026-03-08 14:30', 'en-US')).toBe('Mar 8, 2026, 2:30 PM')
    expect(formatLocalDateTime(null, 'en-US')).toBe('')
    expect(formatLocalDateTime('not a date', 'en-US')).toBe('not a date')
  })
})
