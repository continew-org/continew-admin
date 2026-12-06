import type { ReactTable, RowData } from '@tanstack/react-table'

import { cn } from 'cn'

import { QueryState } from '@/components/query-state'
import { TablePagination } from '@/components/table-pagination'
import { TableSkeletonRows } from '@/components/table-skeleton-rows'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useI18n } from '@/lib/i18n'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { getPinnedCellStyle } from '@/lib/pinned-column-style'

interface DataTableProps<TRow extends RowData> {
  readonly table: ReactTable<DataTableFeatures, TRow>
  readonly isLoading: boolean
  readonly isError: boolean
  /** The rows on screen belong to the previous query while the next page loads. */
  readonly isShowingPreviousRows: boolean
  readonly onRetry?: () => void
  /** One skeleton width per column, so a screen can imitate its own cell shapes. */
  readonly skeletonWidths?: readonly string[]
  readonly emptyTitle?: string
  /** Extra table classes for a screen that needs a denser or wider layout. */
  readonly className?: string
  /** Tree tables scroll their own container and pin the header while the rows move. */
  readonly stickyHeader?: boolean
  /** Tree tables render every row, so they opt out of the footer. */
  readonly showPagination?: boolean
  /** Layout classes for the wrapper, used by the tree screens for their scroll height. */
  readonly containerClassName?: string
  /** Fill the remaining height and scroll the rows inside the table instead of the page. */
  readonly fillHeight?: boolean
}

/**
 * The business table shell: header and body, loading, empty and error states, and the pagination
 * footer. Screens keep their columns, queries and toolbars; the shared density and state blocks
 * live here so every list looks the same.
 */
export function DataTable<TRow extends RowData>({
  table,
  isLoading,
  isError,
  isShowingPreviousRows,
  onRetry,
  skeletonWidths,
  emptyTitle: emptyTitleProp,
  className,
  stickyHeader = false,
  showPagination = true,
  containerClassName,
  fillHeight = false
}: DataTableProps<TRow>) {
  const { t } = useI18n()
  const emptyTitle = emptyTitleProp ?? t('shell.noData')
  // The final row model applies filtering, sorting, expansion and pagination. Reading the expanded
  // model alone skipped pagination, so a client-paginated table rendered every row on every page.
  const rows = table.getRowModel().rows
  const columnCount = table.getVisibleLeafColumns().length
  const rowCount = table.getRowCount()
  const hasFooter = showPagination && rowCount > 0
  // A table that scrolls inside the card must pin its header; force it for fill-height tables.
  const isSticky = stickyHeader || fillHeight

  return (
    // The pagination footer owns the bottom padding; without a footer the shell supplies the same
    // 16px itself.
    <div
      className={cn(
        'flex flex-1 flex-col',
        fillHeight && 'min-h-0',
        fillHeight && '*:data-[slot=table-container]:min-h-0 *:data-[slot=table-container]:flex-1',
        !hasFooter && 'pb-4',
        containerClassName
      )}
    >
      <Table
        scrollArea
        className={cn(
          "**:data-[slot='table-cell']:px-4 **:data-[slot='table-head']:px-4",
          isShowingPreviousRows && !isError && 'opacity-60 transition-opacity',
          className
        )}
      >
        {/* The sticky cells below draw their own edges, so the row must not add them. */}
        <TableHeader className={cn(!isSticky && '[&_tr]:border-t', isSticky && '[&_tr]:border-b-0')}>
          {table.getHeaderGroups().map(headerGroup => (
            <TableRow key={headerGroup.id}>
              {headerGroup.headers.map(header => (
                <TableHead
                  key={header.id}
                  pinned={header.column.getIsPinned()}
                  style={getPinnedCellStyle(header.column)}
                  className={cn(
                    // A tinted band separates the header from the rows; `bg-background` would match
                    // the card in light mode, where `--card` and `--background` are the same colour.
                    'bg-muted py-4 font-normal',
                    header.column.id === 'actions' && 'text-center',
                    // A collapsed table paints its borders as one grid below the sticky cell, so the
                    // header draws its edges itself: the bottom one sits on the collapsed border it
                    // replaces, the top one just inside the cell where the scroll port cannot clip it.
                    isSticky &&
                      cn(
                        // A sticky cell must paint an opaque fill of its own: `--muted` is translucent
                        // in the dark palette, so scrolled rows would bleed through the header. Keep
                        // the muted tint by stacking it over the opaque card colour underneath.
                        'sticky top-0 z-10 bg-[linear-gradient(var(--muted),var(--muted)),linear-gradient(var(--table-surface,var(--card)),var(--table-surface,var(--card)))]',
                        "before:pointer-events-none before:absolute before:inset-x-0 before:top-0 before:-bottom-px before:border-y before:border-border before:content-['']"
                      )
                  )}
                >
                  {header.isPlaceholder ? null : <table.FlexRender header={header} />}
                </TableHead>
              ))}
            </TableRow>
          ))}
        </TableHeader>

        <TableBody className={cn(fillHeight && '[&_tr:last-child]:border-b')}>
          {rows.length ? (
            rows.map(row => (
              <TableRow key={row.id} data-state={row.getIsSelected() ? 'selected' : undefined}>
                {row.getVisibleCells().map(cell => (
                  <TableCell
                    key={cell.id}
                    pinned={cell.column.getIsPinned()}
                    style={getPinnedCellStyle(cell.column)}
                    className={cn('py-3.5', cell.column.id === 'actions' && 'text-center')}
                  >
                    <table.FlexRender cell={cell} />
                  </TableCell>
                ))}
              </TableRow>
            ))
          ) : isLoading ? (
            <TableSkeletonRows table={table} widths={skeletonWidths} />
          ) : (
            <TableRow className="hover:bg-transparent">
              <TableCell colSpan={columnCount} className="h-32">
                <QueryState
                  state={isError ? 'error' : 'empty'}
                  title={isError ? t('shell.dataFailed') : emptyTitle}
                  onRetry={isError ? onRetry : undefined}
                />
              </TableCell>
            </TableRow>
          )}
        </TableBody>
      </Table>

      {showPagination ? <TablePagination table={table} showTopBorder={!fillHeight} /> : null}
    </div>
  )
}
