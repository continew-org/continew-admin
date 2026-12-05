import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { type ColumnVisibilityState, useTable } from '@tanstack/react-table'

import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { usePermission } from '@/hooks/use-permission'
import { type DataRuleResp, listDataRules } from '@/lib/api/data-rule'
import { dataTableFeatures } from '@/lib/data-table-features'
import { dataRuleKeys } from '@/lib/query-keys'

import { createDataRuleColumns, type DataRuleAction } from './data-rule-columns'
import { DataRuleDeleteDialog } from './data-rule-delete-dialog'
import { DataRuleFormDrawer } from './data-rule-form-drawer'

const EMPTY_ROWS: DataRuleResp[] = []
const DEFAULT_COLUMN_VISIBILITY: ColumnVisibilityState = {}

function filterRules(rules: DataRuleResp[], keyword: string) {
  const q = keyword.trim().toLowerCase()
  if (!q) return rules

  return rules.filter(rule =>
    [rule.name, rule.resourceName, rule.description ?? ''].some(text => text.toLowerCase().includes(q))
  )
}

export function DataRuleList() {
  const { hasPermission } = usePermission()
  const [columnVisibility, setColumnVisibility] = React.useState<ColumnVisibilityState>(DEFAULT_COLUMN_VISIBILITY)
  const [keyword, setKeyword] = React.useState('')

  // One state per overlay: a null value means it is closed, so "which record" and "is it open" cannot drift apart.
  const [formTarget, setFormTarget] = React.useState<{ ruleId: string | number | null } | null>(null)
  const [deletingRule, setDeletingRule] = React.useState<DataRuleResp | null>(null)

  const fullscreen = useFullscreenTransition()

  const query = useQuery({
    queryKey: dataRuleKeys.list(),
    queryFn: ({ signal }) => listDataRules(undefined, signal)
  })

  const rules = React.useMemo(() => filterRules(query.data ?? EMPTY_ROWS, keyword), [query.data, keyword])

  const handleRowAction = React.useCallback((action: DataRuleAction, rule: DataRuleResp) => {
    if (action === 'edit') {
      setFormTarget({ ruleId: rule.id })
      return
    }

    if (action === 'delete') {
      setDeletingRule(rule)
    }
  }, [])

  const columns = React.useMemo(() => createDataRuleColumns(handleRowAction), [handleRowAction])

  const table = useTable({
    features: dataTableFeatures,
    data: rules,
    columns,
    state: { columnVisibility },
    manualPagination: true,
    getRowId: row => String(row.id),
    onColumnVisibilityChange: setColumnVisibility
  })

  const filters = <TableSearch className="h-8" placeholder="搜索规则名称、资源" onSearch={setKeyword} />

  const actions = (
    <TableToolbar
      table={table}
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={() => setColumnVisibility(DEFAULT_COLUMN_VISIBILITY)}
      actions={
        hasPermission('system:dataRule:create') ? (
          <Button onClick={() => setFormTarget({ ruleId: null })}>
            <Plus />
            新增规则
          </Button>
        ) : undefined
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="数据规则"
        description="配置按数据资源过滤的数据规则，绑定到角色后生效"
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <TableFillArea fullscreen={fullscreen}>
          <DataTable
            table={table}
            isLoading={query.isPending}
            isError={query.isError}
            isShowingPreviousRows={query.isPlaceholderData}
            onRetry={() => void query.refetch()}
            fillHeight
            showPagination={false}
            skeletonWidths={['mx-auto w-4', 'w-24', 'w-20', 'w-40', 'w-24']}
          />
        </TableFillArea>
      </ListPageCard>

      <DataRuleFormDrawer
        ruleId={formTarget?.ruleId ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <DataRuleDeleteDialog rule={deletingRule} open={deletingRule !== null} onClose={() => setDeletingRule(null)} />
    </>
  )
}
