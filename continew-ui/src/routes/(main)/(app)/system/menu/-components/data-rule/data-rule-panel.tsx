import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { type ColumnVisibilityState, useTable } from '@tanstack/react-table'

import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { usePermission } from '@/hooks/use-permission'
import { type DataResourceResp, type DataRuleResp, listDataRules } from '@/lib/api/data-rule'
import { dataTableFeatures } from '@/lib/data-table-features'
import { useI18n } from '@/lib/i18n'
import { dataRuleKeys } from '@/lib/query-keys'
import { pinActionsColumn } from '@/lib/table-pin-actions'

import { createDataRuleColumns, type DataRuleAction } from './data-rule-columns'
import { DataRuleDeleteDialog } from './data-rule-delete-dialog'
import { DataRuleFormDrawer } from './data-rule-form-drawer'

const EMPTY_ROWS: DataRuleResp[] = []
// The panel is always opened from a menu node, so the resource column would duplicate the title.
const COLUMN_VISIBILITY: ColumnVisibilityState = { resourceName: false }

interface DataRulePanelProps {
  readonly resource: DataResourceResp
}

export function DataRulePanel({ resource }: DataRulePanelProps) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const [formTarget, setFormTarget] = React.useState<{ ruleId: string | number | null } | null>(null)
  const [deletingRule, setDeletingRule] = React.useState<DataRuleResp | null>(null)

  const query = useQuery({
    queryKey: dataRuleKeys.list(resource.id),
    queryFn: ({ signal }) => listDataRules(resource.id, signal)
  })

  const handleRowAction = React.useCallback((action: DataRuleAction, rule: DataRuleResp) => {
    if (action === 'edit') {
      setFormTarget({ ruleId: rule.id })
      return
    }

    if (action === 'delete') {
      setDeletingRule(rule)
    }
  }, [])

  const columns = React.useMemo(() => createDataRuleColumns(handleRowAction, t), [handleRowAction, t])

  const table = useTable({
    features: dataTableFeatures,
    data: query.data ?? EMPTY_ROWS,
    columns,
    enableColumnPinning: false,
    initialState: { columnPinning: pinActionsColumn(columns), columnSizing: { actions: 96 } },
    state: { columnVisibility: COLUMN_VISIBILITY },
    manualPagination: true,
    getRowId: row => String(row.id)
  })

  return (
    <>
      <Card className="shrink-0 gap-0 overflow-hidden py-0">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b px-5 py-3.5">
          <div className="flex min-w-0 items-center gap-2">
            <h3 className="text-base font-semibold tracking-tight">{t('dataRule.title')}</h3>
            <Badge variant="secondary" className="tabular-nums">
              {query.data?.length ?? 0}
            </Badge>
            <span className="truncate text-xs text-muted-foreground">
              {t('dataRule.hint', { name: resource.name })}
            </span>
          </div>

          {hasPermission('system:dataRule:create') && (
            <Button type="button" size="sm" onClick={() => setFormTarget({ ruleId: null })}>
              <Plus />
              {t('dataRule.create')}
            </Button>
          )}
        </div>

        <DataTable
          table={table}
          isLoading={query.isPending}
          isError={query.isError}
          isShowingPreviousRows={query.isPlaceholderData}
          onRetry={() => void query.refetch()}
          showPagination={false}
          skeletonWidths={['mx-auto w-4', 'w-24', 'w-40', 'w-24']}
        />
      </Card>

      <DataRuleFormDrawer
        ruleId={formTarget?.ruleId ?? null}
        fixedResourceId={resource.id}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <DataRuleDeleteDialog rule={deletingRule} open={deletingRule !== null} onClose={() => setDeletingRule(null)} />
    </>
  )
}
