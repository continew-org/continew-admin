import { useQuery } from '@tanstack/react-query'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Skeleton } from '@/components/ui/skeleton'
import { usePermission } from '@/hooks/use-permission'
import { deptKeys, getDeptTree, type DeptResp } from '@/lib/api/dept'
import type { RoleResp } from '@/lib/api/role'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { useI18n } from '@/lib/i18n'

import { DataScopeBadge } from './role-badge'
import { useRoleDetail } from './use-role-detail'

interface RoleOverviewPanelProps {
  readonly role: RoleResp
}

/** Flattens the department tree so a custom scope's ids render as readable names. */
function collectDeptNames(nodes: DeptResp[], acc: Map<string, string>) {
  for (const node of nodes) {
    acc.set(String(node.id), node.name)
    if (node.children?.length) {
      collectDeptNames(node.children, acc)
    }
  }
  return acc
}

export function RoleOverviewPanel({ role }: RoleOverviewPanelProps) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const detail = useRoleDetail(role.id)

  const canReadDepts = hasPermission('system:dept:list')
  const depts = useQuery({
    queryKey: deptKeys.trees(),
    queryFn: ({ signal }) => getDeptTree(undefined, signal),
    enabled: canReadDepts && detail.data?.dataScope === 5
  })

  if (detail.isPending || detail.fetchStatus !== 'idle') {
    return (
      <div className="grid grid-cols-1 gap-4 p-4 sm:grid-cols-2 md:p-5">
        {Array.from({ length: 8 }, (_, index) => (
          <div key={index} className="flex flex-col gap-1.5">
            <Skeleton className="h-3.5 w-16" />
            <Skeleton className="h-5 w-32" />
          </div>
        ))}
      </div>
    )
  }

  if (detail.isError || !detail.data) {
    return <QueryState state="error" className="p-6" onRetry={() => void detail.refetch()} />
  }

  const record = detail.data
  const deptNameMap = collectDeptNames(depts.data ?? [], new Map<string, string>())
  const scopeDeptNames = (record.deptIds ?? []).map(id => deptNameMap.get(String(id)) ?? String(id))
  const isCustomScope = record.dataScope === 5

  return (
    <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto p-4 md:p-5">
      <section className="flex flex-col gap-3">
        <h3 className="text-sm font-medium">{t('role.basicInfo')}</h3>
        <DetailGrid>
          <DetailField label={t('role.name')}>{record.name}</DetailField>
          <DetailField label={t('role.code')}>
            <span className="font-mono text-xs">{record.code || EMPTY_PLACEHOLDER}</span>
          </DetailField>
          <DetailField label={t('role.scope')}>
            <DataScopeBadge scope={record.dataScope} />
          </DetailField>
          <DetailField label={t('crud.sort')}>{record.sort}</DetailField>
          {isCustomScope && (
            <>
              <DetailField label={t('role.scopeDepts')} className="sm:col-span-2">
                {scopeDeptNames.length ? scopeDeptNames.join(t('role.listSeparator')) : EMPTY_PLACEHOLDER}
              </DetailField>
              <DetailField label={t('role.cascade')}>
                {record.deptCheckStrictly ? t('role.independent') : t('role.deptCascadeHint')}
              </DetailField>
            </>
          )}
          <DetailField label={t('crud.type')}>
            <span className="flex flex-wrap items-center gap-1.5">
              <Badge variant="outline">{t('role.roleType')}</Badge>
              {record.isSystem && <Badge variant="outline">{t('crud.builtIn')}</Badge>}
            </span>
          </DetailField>
          <DetailField label={t('crud.description')} className="sm:col-span-2">
            {record.description || EMPTY_PLACEHOLDER}
          </DetailField>
        </DetailGrid>
      </section>

      <section className="flex flex-col gap-3 border-t pt-4">
        <h3 className="text-sm font-medium">{t('role.configSummary')}</h3>
        <DetailGrid>
          <DetailField label={t('role.permissions')}>
            <span className="tabular-nums">{t('role.menuNodeCount', { count: record.menuIds.length })}</span>
          </DetailField>
          <DetailField label={t('role.customDepts')}>
            {isCustomScope ? (
              <span className="tabular-nums">{t('role.itemCount', { count: record.deptIds.length })}</span>
            ) : (
              t('role.notApplicable')
            )}
          </DetailField>
        </DetailGrid>
      </section>

      <section className="flex flex-col gap-3 border-t pt-4">
        <h3 className="text-sm font-medium">{t('role.auditInfo')}</h3>
        <DetailGrid>
          <DetailField label={t('crud.createdBy')}>{record.createUserString || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label={t('crud.createdAt')}>{record.createTime || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label={t('crud.updatedBy')}>{record.updateUserString || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label={t('crud.updatedAt')}>{record.updateTime || EMPTY_PLACEHOLDER}</DetailField>
        </DetailGrid>
      </section>
    </div>
  )
}
