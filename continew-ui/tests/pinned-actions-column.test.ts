import { useTable } from '@tanstack/react-table'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { beforeAll, describe, expect, it, vi } from 'vitest'

import { getPinnedCellStyle } from '@/lib/pinned-column-style'
import { dataTableFeatures } from '@/lib/data-table-features'
import { pinActionsColumn } from '@/lib/table-pin-actions'
import { createDictItemColumns } from '@/routes/(main)/(app)/system/dict/-components/dict-columns'

const columnFixtures = [
  { accessorKey: 'id', header: 'ID' },
  { id: 'actions', header: '操作', cell: () => '操作' }
]

function pinningState(columns: readonly { id?: string }[]) {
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

  it('uses a right-stuck opaque style for end-pinned columns', () => {
    const style = getPinnedCellStyle({
      getIsPinned: () => 'end',
      getSize: () => 120,
      getStart: () => 0
    })

    expect(style).toMatchObject({ position: 'sticky', right: 0, width: 120, zIndex: 20 })
    expect(style?.background).toContain('var(--card)')
  })

  it('returns no style for unpinned columns', () => {
    expect(
      getPinnedCellStyle({
        getIsPinned: () => false,
        getSize: () => 120,
        getStart: () => 0
      })
    ).toBeUndefined()
  })
})

describe('dictionary item row actions', () => {
  let t: (key: 'crud.edit' | 'crud.delete') => string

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
