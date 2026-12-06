import * as React from 'react'

import { cn } from 'cn'
import { KeyRound, PenLine, SlidersHorizontal, Trash2, UserRound, Users } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsContent, TabsIndicator, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { usePermission } from '@/hooks/use-permission'
import type { RoleResp } from '@/lib/api/role'
import { useI18n } from '@/lib/i18n'

import { DataScopeBadge, BuiltInBadge } from './role-badge'
import { RoleDataPermissionPanel } from './role-data-permission-panel'
import { RoleMembersPanel } from './role-members-panel'
import { RoleOverviewPanel } from './role-overview-panel'
import { RolePermissionPanel } from './role-permission-panel'
import type { RoleTab } from './role-workbench'

interface RoleDetailWorkspaceProps {
  readonly role: RoleResp | null
  readonly emptyTitle?: string
  readonly isLoading: boolean
  readonly isError: boolean
  readonly onRetry: () => void
  readonly activeTab: RoleTab
  readonly onTabChange: (tab: RoleTab) => void
  readonly dirtyTabs: Readonly<Record<RoleTab, boolean>>
  readonly discardVersion: number
  readonly onDirtyChange: (tab: RoleTab, dirty: boolean) => void
  readonly onEdit: (role: RoleResp) => void
  readonly onDelete: (role: RoleResp) => void
}

interface RoleTabItem {
  readonly value: RoleTab
  readonly label: string
  readonly icon: React.ReactNode
}

function WorkspaceSkeleton() {
  return (
    <Card className="flex min-h-0 flex-col gap-4 p-5 lg:h-full">
      <div className="flex items-center justify-between border-b pb-4">
        <div className="flex items-center gap-3">
          <Skeleton className="size-10 rounded-lg" />
          <div className="flex flex-col gap-2">
            <Skeleton className="h-5 w-36" />
            <Skeleton className="h-3 w-24" />
          </div>
        </div>
        <Skeleton className="h-8 w-24" />
      </div>
      <Skeleton className="h-9 w-64" />
      <Skeleton className="h-64 w-full" />
    </Card>
  )
}

export function RoleDetailWorkspace({
  role,
  emptyTitle,
  isLoading,
  isError,
  onRetry,
  activeTab,
  onTabChange,
  dirtyTabs,
  discardVersion,
  onDirtyChange,
  onEdit,
  onDelete
}: RoleDetailWorkspaceProps) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()

  const canEdit = hasPermission('system:role:update')
  const canDelete = hasPermission('system:role:delete')
  const canViewOverview = hasPermission('system:role:get')
  const canManagePermission = hasPermission('system:role:updatePermission')
  const canManageData = hasPermission('system:role:dataPermission')
  const canViewMembers = hasPermission('system:role:list')
  const canAssign = hasPermission('system:role:assign')
  const canUnassign = hasPermission('system:role:unassign')

  const tabItems = React.useMemo(() => {
    const items: RoleTabItem[] = []
    if (canViewOverview) items.push({ value: 'overview', label: t('role.overview'), icon: <UserRound /> })
    if (canManagePermission) items.push({ value: 'permission', label: t('role.permissions'), icon: <KeyRound /> })
    if (canManageData) items.push({ value: 'data', label: t('role.scope'), icon: <SlidersHorizontal /> })
    if (canViewMembers && !role?.isSystem)
      items.push({ value: 'members', label: t('role.membersTab'), icon: <Users /> })
    return items
  }, [canManageData, canManagePermission, canViewMembers, role?.isSystem, canViewOverview, t])

  const effectiveTab = tabItems.some(item => item.value === activeTab) ? activeTab : tabItems[0]?.value

  const [visitedTabs, setVisitedTabs] = React.useState<ReadonlySet<RoleTab>>(() => new Set([activeTab]))

  React.useEffect(() => {
    if (effectiveTab === undefined) return
    setVisitedTabs(previous => (previous.has(effectiveTab) ? previous : new Set(previous).add(effectiveTab)))
  }, [effectiveTab])

  const handlePermissionDirty = React.useCallback(
    (dirty: boolean) => onDirtyChange('permission', dirty),
    [onDirtyChange]
  )
  const handleDataDirty = React.useCallback((dirty: boolean) => onDirtyChange('data', dirty), [onDirtyChange])

  if (isLoading) {
    return <WorkspaceSkeleton />
  }

  if (isError) {
    return (
      <Card className="flex min-h-[360px] flex-1 items-center justify-center p-6 lg:h-full">
        <QueryState state="error" onRetry={onRetry} />
      </Card>
    )
  }

  if (!role) {
    return (
      <Card className="flex min-h-[360px] flex-1 items-center justify-center p-8 lg:h-full">
        <QueryState state="empty" title={emptyTitle ?? t('role.selectPrompt')} />
      </Card>
    )
  }

  if (effectiveTab === undefined) {
    return (
      <Card className="flex min-h-[360px] flex-1 items-center justify-center p-8 lg:h-full">
        <QueryState state="empty" title={t('role.noConfigAccess')} />
      </Card>
    )
  }

  return (
    <Card className="flex min-h-0 flex-col gap-0 overflow-hidden py-0 lg:h-full">
      <div className="flex shrink-0 flex-wrap items-start justify-between gap-3 border-b px-5 py-4">
        <div className="flex min-w-0 items-start gap-3">
          <span className="flex size-10 shrink-0 items-center justify-center rounded-lg border bg-muted/40 text-foreground">
            <UserRound className="size-5" />
          </span>
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="truncate text-base font-semibold tracking-tight">{role.name}</h2>
              {role.isSystem && <BuiltInBadge />}
              <DataScopeBadge scope={role.dataScope} />
            </div>
            <p className="mt-0.5 truncate font-mono text-xs text-muted-foreground">{role.code}</p>
            {role.description && <p className="mt-1 line-clamp-1 text-xs text-muted-foreground">{role.description}</p>}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {canEdit && !role.isSystem && (
            <Button type="button" size="sm" variant="outline" onClick={() => onEdit(role)}>
              <PenLine />
              {t('crud.edit')}
            </Button>
          )}
          {canDelete && !role.isSystem && (
            <Button
              type="button"
              size="sm"
              variant="outline"
              className="text-destructive hover:text-destructive"
              onClick={() => onDelete(role)}
            >
              <Trash2 />
              {t('crud.delete')}
            </Button>
          )}
        </div>
      </div>

      <Tabs
        value={effectiveTab}
        onValueChange={value => onTabChange(value as RoleTab)}
        className="min-h-0 flex-1 gap-0"
      >
        <div className="shrink-0 overflow-x-auto border-b px-5">
          <TabsList variant="line" className="h-10 w-max gap-4 *:data-[slot=tabs-trigger]:flex-none">
            {tabItems.map(item => (
              <TabsTrigger key={item.value} value={item.value} className="gap-2 after:hidden">
                {item.icon}
                {item.label}
                {dirtyTabs[item.value] && (
                  <span className="size-1.5 rounded-full bg-amber-500" aria-label={t('role.unsavedDot')} />
                )}
              </TabsTrigger>
            ))}
            <TabsIndicator />
          </TabsList>
        </div>

        {tabItems.map(item => (
          <TabsContent
            key={item.value}
            value={item.value}
            keepMounted
            className={cn('flex min-h-0 flex-1 flex-col overflow-hidden', item.value !== effectiveTab && 'hidden')}
          >
            {!visitedTabs.has(item.value) ? null : item.value === 'overview' ? (
              <RoleOverviewPanel role={role} />
            ) : item.value === 'permission' ? (
              <RolePermissionPanel
                key={`${role.id}-permission`}
                role={role}
                discardVersion={discardVersion}
                canUpdate={canManagePermission}
                onDirtyChange={handlePermissionDirty}
              />
            ) : item.value === 'data' ? (
              <RoleDataPermissionPanel
                key={`${role.id}-data`}
                role={role}
                discardVersion={discardVersion}
                canUpdate={canManageData}
                onDirtyChange={handleDataDirty}
              />
            ) : (
              <RoleMembersPanel role={role} canAssign={canAssign} canUnassign={canUnassign} />
            )}
          </TabsContent>
        ))}
      </Tabs>
    </Card>
  )
}
