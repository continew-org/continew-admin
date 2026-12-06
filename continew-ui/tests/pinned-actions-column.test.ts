import { useTable, type ColumnDef, type RowData } from '@tanstack/react-table'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { beforeAll, describe, expect, it, vi } from 'vitest'

import { DataTable } from '@/components/data-table'
import { TableCell, TableHead } from '@/components/ui/table'
import type { ClientResp } from '@/lib/api/client'
import type { DeptResp } from '@/lib/api/dept'
import type { JobResp } from '@/lib/api/job'
import type { MenuResp } from '@/lib/api/menu'
import type { NoticeResp } from '@/lib/api/notice'
import type { PackageResp } from '@/lib/api/package'
import type { SmsConfigResp } from '@/lib/api/sms'
import type { StorageResp } from '@/lib/api/storage'
import type { TenantResp } from '@/lib/api/tenant'
import type { LabelKey, Translator } from '@/lib/i18n/messages'
import { getPinnedCellStyle, type PinnableColumn } from '@/lib/pinned-column-style'
import { dataTableFeatures, type DataTableFeatures } from '@/lib/data-table-features'
import { pinActionsColumn } from '@/lib/table-pin-actions'
import { createJobColumns } from '@/routes/(main)/(app)/schedule/job/-components/job-columns'
import { createClientColumns } from '@/routes/(main)/(app)/system/config/-components/client/columns'
import { createSmsColumns } from '@/routes/(main)/(app)/system/config/-components/sms/columns'
import {
  createLocalStorageColumns,
  createOssStorageColumns
} from '@/routes/(main)/(app)/system/config/-components/storage/columns'
import { createDeptColumns } from '@/routes/(main)/(app)/system/dept/-components/dept-columns'
import { createDictItemColumns } from '@/routes/(main)/(app)/system/dict/-components/dict-columns'
import { MenuDetailWorkspace } from '@/routes/(main)/(app)/system/menu/-components/menu-detail-workspace'
import { createNoticeColumns } from '@/routes/(main)/(app)/system/notice/-components/notice-columns'
import { createTenantColumns } from '@/routes/(main)/(app)/tenant/management/-components/tenant-columns'
import { createPackageColumns } from '@/routes/(main)/(app)/tenant/package/-components/package-columns'

const permissionState = vi.hoisted(() => ({ codes: [] as string[] }))
vi.mock('@/hooks/use-permission', () => ({
  usePermission: () => ({
    hasPermission: (code: string) => permissionState.codes.includes(code),
    hasAnyPermission: (codes: string[]) => codes.some(code => permissionState.codes.includes(code))
  })
}))

const columnFixtures = [
  { accessorKey: 'id', header: 'ID' },
  { id: 'actions', header: '操作', cell: () => '操作' }
]

function pinningState(columns: readonly ColumnDef<DataTableFeatures, { id: number }>[]) {
  function Probe() {
    const table = useTable({
      features: dataTableFeatures,
      data: [{ id: 1 }],
      columns,
      enableColumnPinning: false,
      initialState: { columnPinning: pinActionsColumn(columns) }
    })

    return createElement(
      'div',
      null,
      createElement('div', { 'data-testid': 'pinning' }, JSON.stringify(table.state.columnPinning)),
      createElement(
        'div',
        { 'data-testid': 'cells' },
        table
          .getRowModel()
          .rows[0].getVisibleCells()
          .map(cell => cell.column.id)
          .join(',')
      )
    )
  }

  return renderToStaticMarkup(createElement(Probe))
}

describe('pinned action column', () => {
  it('pins actions to the end and keeps it last in the visible cells', () => {
    const html = pinningState(columnFixtures)

    expect(html).toContain('&quot;start&quot;:[],&quot;end&quot;:[&quot;actions&quot;]')
    expect(html).toContain('>id,actions<')
  })

  it('leaves tables without an actions column untouched', () => {
    const html = pinningState([{ accessorKey: 'id', header: 'ID' }])

    expect(html).toContain('&quot;start&quot;:[],&quot;end&quot;:[]')
    expect(html).toContain('>id<')
  })

  const pinnedColumn: PinnableColumn = {
    getIsPinned: () => 'end',
    getSize: () => 96,
    getStart: () => 0,
    getAfter: () => 0
  }

  it('uses the cumulative end offset instead of overlapping right-pinned columns', () => {
    const style = getPinnedCellStyle({ ...pinnedColumn, getAfter: () => 96 })

    expect(style).toMatchObject({ position: 'sticky', right: 96, width: 96 })
    expect(style?.['--table-pin-shadow']).toBe('var(--table-pin-end-shadow, none)')
    expect(style).not.toHaveProperty('boxShadow')
  })

  it('only gives the outer boundary of a pinned region a shadow', () => {
    expect(getPinnedCellStyle({ ...pinnedColumn, getStart: () => 96 })?.['--table-pin-shadow']).toBe('none')
    expect(
      getPinnedCellStyle({ ...pinnedColumn, getIsPinned: () => 'start', getAfter: () => 160 })?.['--table-pin-shadow']
    ).toBe('none')
    expect(getPinnedCellStyle({ ...pinnedColumn, getIsPinned: () => 'start', getStart: () => 64 })).toMatchObject({
      left: 64,
      '--table-pin-shadow': 'var(--table-pin-start-shadow, none)'
    })
  })

  it('returns no style for unpinned columns', () => {
    expect(getPinnedCellStyle({ ...pinnedColumn, getIsPinned: () => false })).toBeUndefined()
  })

  it('leaves user information scrollable while pinning actions', () => {
    const state = pinActionsColumn([{ id: 'index' }, { id: 'nickname' }, { id: 'actions' }])
    expect(state).toEqual({ start: [], end: ['actions'] })
  })

  it.each([false, true])('resolves visible left offsets with nickname hidden=%s', hideNickname => {
    function Probe() {
      const columns = [
        { id: 'index', size: 64 },
        { id: 'nickname', size: 160 },
        { id: 'username' },
        { id: 'actions', size: 96 }
      ]
      const table = useTable({
        features: dataTableFeatures,
        data: [{ id: 1 }],
        columns,
        initialState: { columnPinning: { start: ['index', 'nickname'], end: ['actions'] } },
        state: { columnVisibility: { nickname: !hideNickname } }
      })
      const styles = Object.fromEntries(
        table.getVisibleLeafColumns().map(column => [column.id, getPinnedCellStyle(column)])
      )
      return createElement('script', { type: 'application/json' }, JSON.stringify(styles))
    }
    const html = renderToStaticMarkup(createElement(Probe))
    const styles = JSON.parse(html.slice(html.indexOf('>') + 1, html.lastIndexOf('</script>')))
    expect(styles.index).toMatchObject({ left: 0, width: 64 })
    expect(styles.index?.['--table-pin-shadow']).toBe(hideNickname ? 'var(--table-pin-start-shadow, none)' : 'none')
    if (hideNickname) {
      expect(styles).not.toHaveProperty('nickname')
    } else {
      expect(styles.nickname).toMatchObject({ left: 64, width: 160 })
    }
    expect(styles.username).toBeUndefined()
    expect(styles.actions).toMatchObject({ right: 0, width: 96 })
  })

  it('shares opaque surfaces with plain action cells and keeps headers above the body', () => {
    const cell = renderToStaticMarkup(createElement(TableCell, { pinned: 'end' }, 'Actions'))
    const header = renderToStaticMarkup(createElement(TableHead, { pinned: 'end', className: 'z-10' }, 'Actions'))
    expect(cell).toContain('data-pinned="end"')
    expect(cell).toContain('var(--table-row-tint,transparent)')
    expect(cell).toContain('var(--table-surface,var(--card))')
    expect(cell).toContain('z-1 ')
    expect(header).toContain('var(--table-header-tint,var(--muted))')
    expect(header).toContain('z-20 ')
    expect(header).not.toContain('z-10 ')
    for (const html of [cell, header]) {
      expect(html).toContain('after:right-full')
      expect(html).toContain('after:pointer-events-none')
      expect(html).toContain('after:top-0 after:-bottom-px')
      expect(html).toContain('after:shadow-[var(--table-pin-shadow,var(--table-pin-end-shadow,none))]')
    }
  })

  it('draws the start edge outside the cell and leaves unpinned cells undecorated', () => {
    const pinned = renderToStaticMarkup(createElement(TableCell, { pinned: 'start' }, 'Name'))
    const unpinned = renderToStaticMarkup(createElement(TableCell, null, 'Name'))
    expect(pinned).toContain('after:left-full')
    expect(pinned).toContain('after:shadow-[var(--table-pin-shadow,var(--table-pin-start-shadow,none))]')
    expect(unpinned).not.toContain('after:')
  })
})

function classTokens(html: string) {
  return html.match(/\bclass="([^"]*)"/)?.[1].split(/\s+/) ?? []
}

describe('DataTable action alignment', () => {
  function renderTable({
    isLoading = false,
    pinned = false,
    widths
  }: {
    isLoading?: boolean
    pinned?: boolean
    widths?: readonly string[]
  } = {}) {
    function Probe() {
      const table = useTable({
        features: dataTableFeatures,
        data: isLoading ? [] : [{ id: 1, name: 'Name' }],
        columns: [
          { accessorKey: 'id', header: 'ID' },
          { accessorKey: 'name', header: 'Name' },
          { id: 'actions', header: 'Actions', cell: () => 'Edit' }
        ],
        initialState: { columnPinning: pinned ? { start: ['id'], end: ['actions'] } : { start: [], end: [] } }
      })
      return createElement(DataTable, {
        table,
        isLoading,
        isError: false,
        isShowingPreviousRows: false,
        showPagination: false,
        skeletonWidths: widths
      })
    }
    return renderToStaticMarkup(createElement(Probe))
  }

  it.each([false, true])('centers only the actions header and body cell with pinning=%s', pinned => {
    const html = renderTable({ pinned })
    const headers = html.match(/<th\b[^>]*>/g) ?? []
    const cells = html.match(/<td\b[^>]*>/g) ?? []

    expect(headers).toHaveLength(3)
    expect(cells).toHaveLength(3)
    for (const tags of [headers, cells]) {
      expect(classTokens(tags[0])).not.toContain('text-center')
      expect(classTokens(tags[1])).not.toContain('text-center')
      expect(classTokens(tags[2])).toContain('text-center')
      expect(classTokens(tags[2])).not.toContain('text-left')
      expect(tags[2].includes('data-pinned="end"')).toBe(pinned)
    }
    expect(classTokens(headers[0])).toContain('text-left')
    expect(classTokens(headers[1])).toContain('text-left')
  })

  it.each([
    { name: 'default widths', widths: undefined, ordinary: ['w-24', 'w-24'] },
    { name: 'explicit widths', widths: ['w-7', 'w-40', 'w-52'], ordinary: ['w-7', 'w-40'] },
    { name: 'fallback widths', widths: ['w-16'], ordinary: ['w-16', 'w-16'] },
    { name: 'caller-centered index', widths: ['mx-auto w-7', 'w-40', 'w-52'], ordinary: ['mx-auto w-7', 'w-40'] }
  ])('centers a compact action skeleton and preserves $name', ({ widths, ordinary }) => {
    const html = renderTable({ isLoading: true, pinned: true, widths })
    const skeletons = html.match(/<div\b[^>]*data-slot="skeleton"[^>]*>/g) ?? []
    const cells = html.match(/<td\b[^>]*>/g) ?? []
    const expectedWidths = [...ordinary, 'mx-auto w-8']

    expect(skeletons).toHaveLength(15)
    expect(cells).toHaveLength(15)
    skeletons.forEach((skeleton, index) => {
      const tokens = classTokens(skeleton)
      expect(tokens).toContain('h-4')
      expect(tokens.filter(token => token.startsWith('w-') || token === 'mx-auto').sort()).toEqual(
        expectedWidths[index % 3].split(' ').sort()
      )
      expect(cells[index].includes('data-pinned="end"')).toBe(index % 3 === 2)
    })
  })
})

describe('department row actions', () => {
  let t: Translator

  beforeAll(async () => {
    const { translator } = await import('@/lib/i18n/messages')
    t = translator('zh-CN')
  })

  function renderActions(canUpdate: boolean, canCreate: boolean, canDelete: boolean) {
    permissionState.codes = [
      ...(canUpdate ? ['system:dept:update'] : []),
      ...(canCreate ? ['system:dept:create'] : []),
      ...(canDelete ? ['system:dept:delete'] : [])
    ]
    const dept: DeptResp = {
      id: 1,
      parentId: null,
      name: '部门',
      status: 1,
      sort: 1,
      isSystem: true,
      description: null
    }
    function DeptRow() {
      const table = useTable({
        features: dataTableFeatures,
        data: [dept],
        columns: createDeptColumns(vi.fn(), t)
      })
      const cell = table
        .getRowModel()
        .rows[0].getVisibleCells()
        .find(cell => cell.column.id === 'actions')!
      return createElement(table.FlexRender, { cell })
    }
    return renderToStaticMarkup(createElement(DeptRow))
  }

  it.each([
    [false, false, false],
    [false, false, true],
    [false, true, false],
    [false, true, true],
    [true, false, false],
    [true, false, true],
    [true, true, false],
    [true, true, true]
  ])('respects update=%s, create=%s and delete=%s', (canUpdate, canCreate, canDelete) => {
    const html = renderActions(canUpdate, canCreate, canDelete)
    expect(html.includes('aria-label="修改部门"')).toBe(canUpdate)
    expect(html.includes('title="修改部门"')).toBe(canUpdate)
    expect(html.includes('aria-label="更多操作"')).toBe(canCreate || canDelete)
  })
})

describe('dictionary item row actions', () => {
  let t: Translator

  beforeAll(async () => {
    const { translator } = await import('@/lib/i18n/messages')
    t = translator('zh-CN')
  })

  function renderActions(canUpdate: boolean, canDelete: boolean) {
    function DictRow() {
      const table = useTable({
        features: dataTableFeatures,
        data: [
          {
            id: 1,
            label: '公告分类',
            labelEn: null,
            value: 'notice_type',
            color: null,
            status: 1 as const,
            sort: 1,
            description: null,
            dictId: 1
          }
        ],
        columns: createDictItemColumns({ canUpdate, canDelete, onAction: vi.fn() }, 0, t)
      })

      return createElement(
        'div',
        null,
        table
          .getRowModel()
          .rows[0].getVisibleCells()
          .map(cell => createElement('div', { key: cell.id }, createElement(table.FlexRender, { cell })))
      )
    }

    return renderToStaticMarkup(createElement(DictRow))
  }

  it('shows edit inline and keeps delete in the menu when both permissions are present', () => {
    const html = renderActions(true, true)

    expect(html).toContain('aria-label="修改"')
    expect(html).toContain('title="修改"')
    expect(html).toContain('aria-label="更多操作"')
    expect(html).not.toContain('>修改</button>')
  })

  it('keeps the more menu available when update is not permitted', () => {
    const html = renderActions(false, true)

    expect(html).toContain('aria-label="更多操作"')
    expect(html).not.toContain('aria-label="修改"')
  })

  it('shows only the inline edit button when delete is not permitted', () => {
    const html = renderActions(true, false)

    expect(html).toContain('aria-label="修改"')
    expect(html).not.toContain('aria-label="更多操作"')
  })
})

describe('inline row action permissions', () => {
  let t: Translator

  beforeAll(async () => {
    const { translator } = await import('@/lib/i18n/messages')
    t = translator('zh-CN')
  })

  function expectPrimary(html: string, key: LabelKey, visible: boolean) {
    expect(html.includes(`aria-label="${t(key)}"`)).toBe(visible)
    expect(html.includes(`title="${t(key)}"`)).toBe(visible)
  }

  function expectMore(html: string, visible: boolean) {
    expect(html.includes(`aria-label="${t('crud.moreActions')}"`)).toBe(visible)
  }

  function renderActions<T extends RowData>(columns: ColumnDef<DataTableFeatures, T>[], row: T) {
    function ActionCell() {
      const table = useTable({ features: dataTableFeatures, data: [row], columns })
      const cell = table
        .getRowModel()
        .rows[0].getVisibleCells()
        .find(cell => cell.column.id === 'actions')
      return cell ? createElement(table.FlexRender, { cell }) : null
    }
    return renderToStaticMarkup(createElement(ActionCell))
  }

  describe.each([false, true])('SMS row actions with default=%s', isDefault => {
    it.each([
      ['no permissions', [], false, false, false],
      ['edit only', ['update'], true, false, false],
      ['set default only', ['setDefault'], false, true, false],
      ['delete only', ['delete'], false, true, true],
      ['edit and set default', ['update', 'setDefault'], true, true, false],
      ['edit and delete', ['update', 'delete'], true, true, true],
      ['set default and delete', ['setDefault', 'delete'], false, true, true],
      ['all permissions', ['update', 'setDefault', 'delete'], true, true, true]
    ] as const)('%s', (_, permissions, canUpdate, normalMenu, defaultMenu) => {
      permissionState.codes = permissions.map(permission => `system:smsConfig:${permission}`)
      const sms: SmsConfigResp = {
        id: 1,
        name: 'test',
        supplier: 'test',
        accessKey: 'test',
        templateId: 'test',
        isDefault,
        status: 1
      }
      const html = renderActions(createSmsColumns({ supplierMap: {}, onAction: vi.fn() }, 0, t), sms)
      const hasMenu = isDefault ? defaultMenu : normalMenu
      const buttons = html.match(/<button\b[^>]*>[\s\S]*?<\/button>/g) ?? []

      expectPrimary(html, 'crud.edit', canUpdate)
      expectMore(html, hasMenu)
      expect(buttons).toHaveLength(Number(canUpdate) + Number(hasMenu))
      for (const button of buttons) {
        expect(classTokens(button)).toContain('size-7')
      }
      if (canUpdate) {
        expect(classTokens(html)).toEqual(expect.arrayContaining(['inline-flex', 'items-center']))
        expect(buttons[0]).toContain(`aria-label="${t('crud.edit')}"`)
        expect(buttons[0]).toContain('lucide-pen-line')
        expect(buttons[0].replace(/<[^>]*>/g, '')).toBe('')
      } else if (!hasMenu) {
        expect(html).toBe('')
      }
    })
  })

  describe.each([
    { name: 'local storage', type: 1, createColumns: createLocalStorageColumns },
    { name: 'object storage', type: 2, createColumns: createOssStorageColumns }
  ] as const)('$name row actions', ({ type, createColumns }) => {
    const secondary = ['setDefault', 'updateStatus', 'delete']

    it.each([
      ['no permissions', [], false, false, false],
      ['update only', ['update'], false, true, false],
      ['set default only', ['setDefault'], false, false, true],
      ['update status only', ['updateStatus'], false, false, true],
      ['delete only', ['delete'], false, false, true],
      ['update and secondary', ['update', ...secondary], false, true, true],
      ['default with secondary', secondary, true, false, false],
      ['default with all permissions', ['update', ...secondary], true, true, false]
    ] as const)('%s', (_, permissions, isDefault, canUpdate, hasMenu) => {
      permissionState.codes = permissions.map(permission => `system:storage:${permission}`)
      const storage: StorageResp = {
        id: 1,
        name: 'test',
        code: 'test',
        status: 1,
        type,
        bucketName: 'test',
        isDefault
      }
      const cell = createColumns({ onAction: vi.fn() }, t).find(column => column.id === 'actions')!
      const html = renderToStaticMarkup(cell.cell(storage))

      expectPrimary(html, 'crud.edit', canUpdate)
      expectMore(html, hasMenu)
      expect(html.match(/<button\b/g) ?? []).toHaveLength(Number(canUpdate) + Number(hasMenu))
    })
  })

  describe.each([
    { name: 'direct children', parentType: 1, childType: 2 },
    { name: 'button permissions', parentType: 2, childType: 3 }
  ] as const)('menu $name table', ({ parentType, childType }) => {
    it.each([
      [false, false],
      [false, true],
      [true, false],
      [true, true]
    ])('respects update=%s and delete=%s', (canUpdate, canDelete) => {
      const child: MenuResp = {
        id: 2,
        parentId: 1,
        title: 'child',
        type: childType,
        path: childType === 3 ? null : '/test/child',
        name: childType === 3 ? null : 'TestChild',
        component: childType === 3 ? null : 'test/child',
        redirect: null,
        icon: null,
        isExternal: false,
        isCache: false,
        isHidden: false,
        permission: childType === 3 ? 'test:action' : null,
        sort: 1,
        status: 1,
        children: []
      }
      const node: MenuResp = {
        ...child,
        id: 1,
        parentId: null,
        title: 'parent',
        type: parentType,
        path: '/test',
        name: 'Test',
        component: parentType === 1 ? null : 'test/index',
        permission: null,
        children: [child]
      }
      const html = renderToStaticMarkup(
        createElement(MenuDetailWorkspace, {
          node,
          isLoading: false,
          keyword: '',
          statusFilter: 'all',
          canCreate: false,
          canUpdate,
          canDelete,
          onResetFilters: vi.fn(),
          onSelectNode: vi.fn(),
          onEdit: vi.fn(),
          onDelete: vi.fn(),
          onCreateChildMenu: vi.fn(),
          onCreateButton: vi.fn()
        })
      )
      const table = html.match(/<table\b[\s\S]*?<\/table>/)?.[0] ?? ''

      expect(table).toContain(child.title)
      expect(table).toContain(t(childType === 3 ? 'menu.buttonName' : 'menu.routeOrPermission'))
      expectPrimary(table, 'crud.edit', canUpdate)
      expectMore(table, childType === 2 || canDelete)
    })
  })

  type CrudPermissions = { canGet: boolean; canUpdate: boolean; canDelete: boolean }

  function setPermissions(prefix: string, { canGet, canUpdate, canDelete }: CrudPermissions) {
    permissionState.codes = [
      ...(canGet ? [`${prefix}:get`] : []),
      ...(canUpdate ? [`${prefix}:update`] : []),
      ...(canDelete ? [`${prefix}:delete`] : [])
    ]
  }

  const notice: NoticeResp = {
    id: 1,
    title: 'test',
    type: '1',
    noticeScope: 1,
    noticeMethods: [1],
    isTiming: false,
    publishTime: null,
    isTop: false,
    status: 1,
    isRead: false
  }
  const client: ClientResp = {
    id: 1,
    clientId: 'test',
    clientType: 'PC',
    authType: ['ACCOUNT'],
    activeTimeout: 1800,
    timeout: 3600,
    isConcurrent: true,
    status: 1
  }
  const tenant: TenantResp = {
    id: 1,
    name: 'test',
    code: 'test',
    domain: null,
    expireTime: null,
    description: null,
    status: 1,
    adminUser: 2,
    adminUsername: 'test',
    packageId: 1,
    packageName: 'test',
    createUserString: null,
    createTime: '2026-01-01 00:00:00',
    updateUserString: null,
    updateTime: null
  }
  const pkg: PackageResp = {
    id: 1,
    name: 'test',
    sort: 1,
    menuCheckStrictly: true,
    description: null,
    status: 1,
    createUserString: null,
    createTime: '2026-01-01 00:00:00',
    updateUserString: null,
    updateTime: null
  }
  const job: JobResp = {
    id: 1,
    groupName: 'test',
    jobName: 'test',
    description: null,
    triggerType: 2,
    triggerInterval: '60',
    executorType: 1,
    executorInfo: 'testExecutor',
    taskType: 1,
    argsStr: null,
    argsType: null,
    routeKey: 1,
    blockStrategy: 1,
    executorTimeout: 30,
    maxRetryTimes: 0,
    retryInterval: 1,
    parallelNum: 1,
    jobStatus: 1,
    nextTriggerAt: null,
    createDt: '2026-01-01 00:00:00',
    updateDt: null
  }

  function renderClient(permissions: CrudPermissions, disabled = false) {
    setPermissions('system:client', permissions)
    return renderActions(
      createClientColumns(
        { clientTypeMap: {}, authTypeMap: {}, replacedRangeMap: {}, logoutModeMap: {}, onAction: vi.fn() },
        0,
        t
      ),
      { ...client, disabled }
    )
  }

  describe.each([
    {
      name: 'notice',
      detailKey: 'notice.details',
      editKey: 'notice.edit',
      render: (permissions: CrudPermissions) => {
        setPermissions('system:notice', permissions)
        return renderActions(
          createNoticeColumns(
            { typeOptions: [], scopeOptions: [], methodOptions: [], statusOptions: [] },
            vi.fn(),
            0,
            t
          ),
          notice
        )
      }
    },
    { name: 'client', detailKey: 'client.details', editKey: 'client.edit', render: renderClient },
    {
      name: 'tenant',
      detailKey: 'tenant.details',
      editKey: 'tenant.edit',
      render: (permissions: CrudPermissions) =>
        renderActions(
          createTenantColumns({ ...permissions, rowOffset: 0, canUpdateAdminPassword: false, onAction: vi.fn() }, t),
          tenant
        )
    },
    {
      name: 'package',
      detailKey: 'tenant.packageDetails',
      editKey: 'tenant.editPackage',
      render: (permissions: CrudPermissions) =>
        renderActions(createPackageColumns({ ...permissions, rowOffset: 0, onAction: vi.fn() }, t), pkg)
    },
    {
      name: 'job',
      detailKey: 'job.details',
      editKey: 'crud.edit',
      render: (permissions: CrudPermissions) =>
        renderActions(
          createJobColumns(
            {
              ...permissions,
              rowOffset: 0,
              canTrigger: false,
              canViewLogs: false,
              onAction: vi.fn(),
              onToggleStatus: vi.fn().mockResolvedValue(undefined)
            },
            t
          ),
          job
        )
    }
  ] as const)('$name detail-first row actions', ({ detailKey, editKey, render }) => {
    it.each([
      { canGet: true, canUpdate: true, canDelete: false, hasMenu: true },
      { canGet: true, canUpdate: false, canDelete: false, hasMenu: false },
      { canGet: false, canUpdate: true, canDelete: false, hasMenu: false },
      { canGet: false, canUpdate: true, canDelete: true, hasMenu: true },
      { canGet: false, canUpdate: false, canDelete: true, hasMenu: true },
      { canGet: false, canUpdate: false, canDelete: false, hasMenu: false }
    ])('respects get=$canGet, update=$canUpdate and delete=$canDelete', ({ hasMenu, ...permissions }) => {
      const html = render(permissions)

      expectPrimary(html, detailKey, permissions.canGet)
      expectPrimary(html, editKey, !permissions.canGet && permissions.canUpdate)
      expectMore(html, hasMenu)
      expect(html.match(/<button\b/g) ?? []).toHaveLength(
        Number(permissions.canGet || permissions.canUpdate) + Number(hasMenu)
      )
    })
  })

  it('disables the fallback edit action for a locked client', () => {
    const html = renderClient({ canGet: false, canUpdate: true, canDelete: false }, true)

    expectPrimary(html, 'client.edit', true)
    expectPrimary(html, 'client.details', false)
    expectMore(html, false)
    const buttons = html.match(/<button\b[^>]*>/g) ?? []
    expect(buttons).toHaveLength(1)
    expect(buttons[0]).toContain('disabled=""')
  })
})
