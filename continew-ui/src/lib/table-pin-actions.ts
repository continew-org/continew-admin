import type { ColumnPinningState } from '@tanstack/react-table'

/** Every business list names its operation column `actions`; this keeps the contract in one place. */
export const ACTIONS_COLUMN_ID = 'actions'

/** Pin only the action column to the logical end region; other columns stay in their declared order. */
export function pinActionsColumn(columns: readonly { id?: string }[]): ColumnPinningState {
  return {
    start: [],
    end: columns.some(column => column.id === ACTIONS_COLUMN_ID) ? [ACTIONS_COLUMN_ID] : []
  }
}
