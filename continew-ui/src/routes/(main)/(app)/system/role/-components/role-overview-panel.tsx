import { useQuery } from '@tanstack/react-query'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Skeleton } from '@/components/ui/skeleton'
import { usePermission } from '@/hooks/use-permission'
import { deptKeys, getDeptTree, type DeptResp } from '@/lib/api/dept'
import type { RoleResp } from '@/lib/api/role'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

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
        <h3 className="text-sm font-medium">基本信息</h3>
        <DetailGrid>
          <DetailField label="角色名称">{record.name}</DetailField>
          <DetailField label="角色编码">
            <span className="font-mono text-xs">{record.code || EMPTY_PLACEHOLDER}</span>
          </DetailField>
          <DetailField label="数据权限">
            <DataScopeBadge scope={record.dataScope} />
          </DetailField>
          <DetailField label="排序">{record.sort}</DetailField>
          {isCustomScope && (
            <>
              <DetailField label="权限部门" className="sm:col-span-2">
                {scopeDeptNames.length ? scopeDeptNames.join('、') : EMPTY_PLACEHOLDER}
              </DetailField>
              <DetailField label="父子联动">
                {record.deptCheckStrictly ? '独立选择（不联动）' : '勾选父部门时自动勾选全部子部门'}
              </DetailField>
            </>
          )}
          <DetailField label="类型">
            <span className="flex flex-wrap items-center gap-1.5">
              <Badge variant="outline">角色</Badge>
              {record.isSystem && <Badge variant="outline">内置</Badge>}
            </span>
          </DetailField>
          <DetailField label="描述" className="sm:col-span-2">
            {record.description || EMPTY_PLACEHOLDER}
          </DetailField>
        </DetailGrid>
      </section>

      <section className="flex flex-col gap-3 border-t pt-4">
        <h3 className="text-sm font-medium">配置摘要</h3>
        <DetailGrid>
          <DetailField label="功能权限">
            <span className="tabular-nums">{record.menuIds.length} 个菜单 / 按钮节点</span>
          </DetailField>
          <DetailField label="自定义部门">
            {isCustomScope ? <span className="tabular-nums">{record.deptIds.length} 个</span> : '不适用'}
          </DetailField>
        </DetailGrid>
      </section>

      <section className="flex flex-col gap-3 border-t pt-4">
        <h3 className="text-sm font-medium">审计信息</h3>
        <DetailGrid>
          <DetailField label="创建人">{record.createUserString || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label="创建时间">{record.createTime || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label="修改人">{record.updateUserString || EMPTY_PLACEHOLDER}</DetailField>
          <DetailField label="修改时间">{record.updateTime || EMPTY_PLACEHOLDER}</DetailField>
        </DetailGrid>
      </section>
    </div>
  )
}
