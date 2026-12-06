import type { CSSProperties } from 'react'

type PinnableColumn = {
  getIsPinned: () => false | 'start' | 'end'
  getStart: (position?: 'start' | 'end') => number
  getAfter: (position?: 'start' | 'end') => number
  getSize: () => number
}

type PinnedCellStyle = CSSProperties & { '--table-pin-shadow': string }

export function getPinnedCellStyle(column: PinnableColumn): PinnedCellStyle | undefined {
  const position = column.getIsPinned()
  if (!position) return undefined

  const size = column.getSize()
  const isBoundary = position === 'start' ? column.getAfter('start') === 0 : column.getStart('end') === 0

  return {
    position: 'sticky',
    left: position === 'start' ? column.getStart('start') : undefined,
    right: position === 'end' ? column.getAfter('end') : undefined,
    width: size,
    minWidth: size,
    maxWidth: size,
    '--table-pin-shadow': isBoundary ? `var(--table-pin-${position}-shadow, none)` : 'none'
  }
}

export type { PinnableColumn }
