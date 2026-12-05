import type { CSSProperties } from 'react'

type PinnableColumn = {
  getIsPinned: () => false | 'start' | 'end'
  getStart: (position?: 'start' | 'end') => number
  getSize: () => number
}

/** Opaque backgrounds keep scrolled rows from bleeding through a sticky cell in the dark palette. */
const PINNED_BACKGROUND = 'linear-gradient(var(--muted), var(--muted)), linear-gradient(var(--card), var(--card))'

/**
 * Styles for TanStack's logical pinned columns. The action column uses `end`, which maps to the
 * right edge in this LTR app; `start` is included for completeness.
 */
export function getPinnedCellStyle(column: PinnableColumn, isHeader = false): CSSProperties | undefined {
  const position = column.getIsPinned()
  if (!position) return undefined

  const size = column.getSize()
  const base: CSSProperties = {
    position: 'sticky',
    zIndex: isHeader ? 30 : 20,
    background: PINNED_BACKGROUND,
    width: size,
    minWidth: size,
    maxWidth: size
  }

  if (position === 'end') {
    return {
      ...base,
      right: 0,
      boxShadow: '-8px 0 12px -12px var(--border)'
    }
  }

  return {
    ...base,
    left: column.getStart('start'),
    boxShadow: '8px 0 12px -12px var(--border)'
  }
}

export type { PinnableColumn }
