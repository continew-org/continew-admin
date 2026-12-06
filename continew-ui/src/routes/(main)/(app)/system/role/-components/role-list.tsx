import * as React from 'react'

import { useQuery } from '@tanstack/react-query'

import { cn } from 'cn'
import { Maximize2, Minimize2, Plus, RefreshCw } from 'lucide-react'

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { useAvailableHeight } from '@/hooks/use-available-height'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { usePermission } from '@/hooks/use-permission'
import { listRoles, roleKeys, type RoleResp } from '@/lib/api/role'
import { useI18n } from '@/lib/i18n'

import { RoleDeleteDialog } from './role-delete-dialog'
import { RoleDetailWorkspace } from './role-detail-workspace'
import { RoleFormDrawer } from './role-form-drawer'
import { RoleListPanel } from './role-list-panel'
import { type RoleTab, filterRoles, pickFallbackRoleId } from './role-workbench'

const DEFAULT_SORT = 'sort,asc,id,desc'
const EMPTY_ROLES: RoleResp[] = []
const EMPTY_DIRTY: Record<RoleTab, boolean> = {
  overview: false,
  permission: false,
  data: false,
  members: false
}

type PendingIntent =
  | { readonly kind: 'role'; readonly role: RoleResp }
  | { readonly kind: 'tab'; readonly tab: RoleTab }
  | { readonly kind: 'create' }

interface RoleListProps {
  /** The selected role id, kept in the URL by the route so a refresh or a shared link restores it. */
  readonly selectedId: string | null
  readonly onSelectedIdChange: (id: string | null) => void
  readonly activeTab: RoleTab
  readonly onTabChange: (tab: RoleTab) => void
}

export function RoleList({ selectedId, onSelectedIdChange, activeTab, onTabChange }: RoleListProps) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canCreate = hasPermission('system:role:create')

  const fullscreen = useFullscreenTransition()
  const workbenchRef = React.useRef<HTMLDivElement>(null)
  const remeasureWorkbench = useAvailableHeight(workbenchRef, '--role-workbench-height')

  const [keyword, setKeyword] = React.useState('')
  const [dirtyTabs, setDirtyTabs] = React.useState<Record<RoleTab, boolean>>(EMPTY_DIRTY)
  const [discardVersion, setDiscardVersion] = React.useState(0)
  const [pendingIntent, setPendingIntent] = React.useState<PendingIntent | null>(null)
  // `undefined` means the form is closed; `null` opens it in create mode, a role opens it for edit.
  const [formTarget, setFormTarget] = React.useState<RoleResp | null | undefined>(undefined)
  const [deletingRole, setDeletingRole] = React.useState<RoleResp | null>(null)

  const query = useQuery({
    queryKey: roleKeys.fullList(),
    queryFn: ({ signal }) => listRoles({ sort: DEFAULT_SORT }, signal)
  })

  const roles = query.data ?? EMPTY_ROLES

  React.useLayoutEffect(() => {
    remeasureWorkbench()
  }, [remeasureWorkbench, query.isPending, roles.length])

  const filteredRoles = React.useMemo(() => filterRoles(roles, keyword), [keyword, roles])

  const selectedRole = React.useMemo(
    () => roles.find(role => selectedId !== null && String(role.id) === selectedId) ?? null,
    [roles, selectedId]
  )

  // Filtering narrows the list without stealing the selection: a role hidden by the keyword keeps its
  // open tab and any unsaved edits until the user picks another row.
  const effectiveRole = selectedRole ?? filteredRoles[0] ?? null

  // A stale id in the URL (deleted role, old link) is canonicalized to the first row; a filtered-out id is not.
  React.useEffect(() => {
    if (query.isPending || query.isError) return
    if (roles.length === 0) {
      if (selectedId !== null) onSelectedIdChange(null)
      return
    }
    if (selectedId !== null && !roles.some(role => String(role.id) === selectedId)) {
      onSelectedIdChange(String(roles[0].id))
    }
  }, [onSelectedIdChange, query.isError, query.isPending, roles, selectedId])

  const resetDirtyTabs = React.useCallback(() => setDirtyTabs(EMPTY_DIRTY), [])

  // A URL change from the outside (back/forward, a shared link) starts a new role with a clean slate.
  const lastSelectedIdRef = React.useRef<string | null>(null)
  React.useEffect(() => {
    if (lastSelectedIdRef.current === selectedId) return
    lastSelectedIdRef.current = selectedId
    resetDirtyTabs()
  }, [resetDirtyTabs, selectedId])

  const hasDirty = Object.values(dirtyTabs).some(Boolean)

  const handleDirtyChange = React.useCallback((tab: RoleTab, dirty: boolean) => {
    setDirtyTabs(previous => (previous[tab] === dirty ? previous : { ...previous, [tab]: dirty }))
  }, [])

  const handleSelectRole = (role: RoleResp) => {
    if (effectiveRole && String(effectiveRole.id) === String(role.id)) return
    if (hasDirty) {
      setPendingIntent({ kind: 'role', role })
      return
    }
    resetDirtyTabs()
    onSelectedIdChange(String(role.id))
  }

  const handleTabChange = (tab: RoleTab) => {
    if (tab === activeTab) return
    if (hasDirty) {
      setPendingIntent({ kind: 'tab', tab })
      return
    }
    onTabChange(tab)
  }

  const requestCreate = () => {
    if (hasDirty) {
      setPendingIntent({ kind: 'create' })
      return
    }
    setFormTarget(null)
  }

  const confirmDiscard = () => {
    setDiscardVersion(current => current + 1)
    resetDirtyTabs()

    if (pendingIntent?.kind === 'role') {
      onSelectedIdChange(String(pendingIntent.role.id))
    } else if (pendingIntent?.kind === 'tab') {
      onTabChange(pendingIntent.tab)
    } else if (pendingIntent?.kind === 'create') {
      setFormTarget(null)
    }

    setPendingIntent(null)
  }

  // 列表刷新完成前选中新 id 会被 URL 规范化 effect 改回旧角色，因此等新角色进入列表后再切换
  const handleCreated = async (roleId: string | number) => {
    const result = await query.refetch()
    resetDirtyTabs()
    if (result.data?.some(role => String(role.id) === String(roleId))) {
      onSelectedIdChange(String(roleId))
    }
  }

  const handleDeleted = (deleted: RoleResp) => {
    if (selectedId !== null && String(deleted.id) === selectedId) {
      resetDirtyTabs()
      onSelectedIdChange(pickFallbackRoleId(roles, deleted.id))
    }
  }

  return (
    <>
      {fullscreen.isFullscreen && <div ref={fullscreen.spacerRef} style={{ height: fullscreen.reservedHeight }} />}

      <div
        ref={fullscreen.fullscreenRef}
        className={cn(
          'flex min-h-0 flex-1 flex-col gap-4',
          fullscreen.isFullscreen && 'h-screen bg-background p-4 md:p-6'
        )}
      >
        <div className="flex shrink-0 flex-wrap items-center justify-between gap-3">
          <div className="min-w-0">
            <h1 className="font-heading text-xl font-semibold tracking-tight">{t('role.page')}</h1>
            <p className="mt-0.5 text-xs text-muted-foreground">{t('role.workbenchHint')}</p>
          </div>

          <div className="flex items-center gap-2">
            {canCreate && (
              <Button type="button" size="sm" onClick={requestCreate}>
                <Plus />
                {t('role.create')}
              </Button>
            )}

            <Button
              type="button"
              variant="outline"
              size="icon-sm"
              aria-label={t('role.refresh')}
              title={t('tabs.refresh')}
              disabled={query.isFetching && !query.isPending}
              onClick={() => void query.refetch()}
            >
              <RefreshCw className={cn(query.isFetching && !query.isPending && 'animate-spin')} />
            </Button>

            <Button
              type="button"
              variant="outline"
              size="icon-sm"
              aria-label={fullscreen.isFullscreen ? t('shell.exitFullscreen') : t('shell.fullscreen')}
              title={fullscreen.isFullscreen ? t('shell.exitFullscreen') : t('shell.fullscreen')}
              onClick={fullscreen.toggleFullscreen}
            >
              {fullscreen.isFullscreen ? <Minimize2 /> : <Maximize2 />}
            </Button>
          </div>
        </div>

        <div
          ref={workbenchRef}
          className={cn(
            'grid min-h-0 flex-1 grid-cols-1 gap-4 lg:grid-cols-[296px_minmax(0,1fr)] xl:grid-cols-[320px_minmax(0,1fr)]',
            !fullscreen.isFullscreen && 'lg:h-(--role-workbench-height) lg:max-h-(--role-workbench-height) lg:flex-none'
          )}
        >
          <RoleListPanel
            roles={filteredRoles}
            hasRawData={roles.length > 0}
            selectedId={effectiveRole?.id ?? null}
            keyword={keyword}
            onKeywordChange={setKeyword}
            isLoading={query.isPending}
            isError={query.isError}
            onRetry={() => void query.refetch()}
            onSelect={handleSelectRole}
            canCreate={canCreate}
            onCreate={requestCreate}
          />

          <RoleDetailWorkspace
            role={effectiveRole}
            emptyTitle={roles.length > 0 && keyword.trim() !== '' ? t('role.noFilteredRoles') : undefined}
            isLoading={query.isPending}
            isError={query.isError}
            onRetry={() => void query.refetch()}
            activeTab={activeTab}
            onTabChange={handleTabChange}
            dirtyTabs={dirtyTabs}
            discardVersion={discardVersion}
            onDirtyChange={handleDirtyChange}
            onEdit={role => setFormTarget(role)}
            onDelete={setDeletingRole}
          />
        </div>
      </div>

      <RoleFormDrawer
        roleId={formTarget === undefined ? null : (formTarget?.id ?? null)}
        open={formTarget !== undefined}
        onClose={() => setFormTarget(undefined)}
        onCreated={handleCreated}
      />

      <RoleDeleteDialog
        role={deletingRole}
        open={deletingRole !== null}
        onClose={() => setDeletingRole(null)}
        onDeleted={handleDeleted}
      />

      <AlertDialog
        open={pendingIntent !== null}
        onOpenChange={open => {
          if (!open) setPendingIntent(null)
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('role.discardTitle')}</AlertDialogTitle>
            <AlertDialogDescription>{t('role.discardDescription')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('crud.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={confirmDiscard}>{t('role.discardContinue')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
