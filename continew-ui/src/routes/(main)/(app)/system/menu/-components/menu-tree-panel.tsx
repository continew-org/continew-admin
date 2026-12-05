import * as React from 'react'

import { Highlight, HighlightItem } from '@animate-ui/react/primitives/effects/highlight'
import { motionTokens, useTempoTransition } from '@animate-ui/react/utils/motion'
import { cn } from 'cn'
import {
  ChevronRight,
  ChevronsDownUp,
  ChevronsUpDown,
  ExternalLink,
  EyeOff,
  FileText,
  Folder,
  PenLine,
  Plus,
  Search,
  Trash2,
  X
} from 'lucide-react'
import { LayoutGroup, motion } from 'motion/react'

import { QueryState } from '@/components/query-state'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { InputGroup, InputGroupAddon, InputGroupButton, InputGroupInput } from '@/components/ui/input-group'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsIndicator, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useI18n } from '@/lib/i18n'
import { menuDisplayTitle } from '@/lib/translated-name'
import { MENU_TYPE, type MenuResp } from '@/lib/api/menu'
import { resolveMenuIcon } from '@/navigation/menu-icons'

import {
  collectExpandableIds,
  type FilteredNavNode,
  type FlatNavRow,
  flattenNavTree,
  isMenuDisabled,
  type NavStatusFilter
} from './menu-tree'

interface MenuTreePanelProps {
  readonly filteredTree: readonly FilteredNavNode[]
  readonly hasRawData: boolean
  readonly keyword: string
  readonly onKeywordChange: (keyword: string) => void
  readonly statusFilter: NavStatusFilter
  readonly onStatusFilterChange: (status: NavStatusFilter) => void
  readonly isLoading: boolean
  readonly isError: boolean
  readonly onRetry: () => void
  readonly selectedId: string | number | null
  readonly expandedIds: ReadonlySet<string>
  readonly onToggleExpand: (id: string) => void
  readonly onToggleExpandAll: (allDirIds: string[]) => void
  readonly onSelect: (id: string | number) => void
  readonly canCreate: boolean
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onCreateChildMenu: (parent: MenuResp) => void
  readonly onCreateButton: (parent: MenuResp) => void
  readonly onEdit: (node: MenuResp) => void
  readonly onDelete: (node: MenuResp) => void
}

export function MenuTreePanel({
  filteredTree,
  hasRawData,
  keyword,
  onKeywordChange,
  statusFilter,
  onStatusFilterChange,
  isLoading,
  isError,
  onRetry,
  selectedId,
  expandedIds,
  onToggleExpand,
  onToggleExpandAll,
  onSelect,
  canCreate,
  canUpdate,
  canDelete,
  onCreateChildMenu,
  onCreateButton,
  onEdit,
  onDelete
}: MenuTreePanelProps) {
  const { t, locale } = useI18n()
  const layoutGroupId = React.useId()
  const selectionTransition = useTempoTransition(motionTokens.spring.selection)
  const itemRefs = React.useRef<Record<string, HTMLDivElement | null>>({})

  const expandableIds = React.useMemo(() => collectExpandableIds(filteredTree), [filteredTree])
  const forceExpand = keyword.trim().length > 0 || statusFilter !== 'all'
  const visibleRows = React.useMemo(
    () => flattenNavTree(filteredTree, expandedIds, forceExpand),
    [expandedIds, filteredTree, forceExpand]
  )

  const isAllExpanded = expandableIds.length > 0 && expandableIds.every(id => expandedIds.has(id))
  const hasSelectedInVisible = visibleRows.some(
    row => selectedId !== null && String(row.node.id) === String(selectedId)
  )

  const handleRowKeyDown = (event: React.KeyboardEvent<HTMLDivElement>, index: number, row: FlatNavRow) => {
    const idStr = String(row.node.id)
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      const next = visibleRows[index + 1]
      if (next) {
        onSelect(next.node.id)
        itemRefs.current[String(next.node.id)]?.focus()
      }
      return
    }
    if (event.key === 'ArrowUp') {
      event.preventDefault()
      const prev = visibleRows[index - 1]
      if (prev) {
        onSelect(prev.node.id)
        itemRefs.current[String(prev.node.id)]?.focus()
      }
      return
    }
    if (event.key === 'ArrowRight' && row.hasNavChildren && !row.isExpanded && !forceExpand) {
      event.preventDefault()
      onToggleExpand(idStr)
      return
    }
    if (event.key === 'ArrowLeft') {
      if (row.hasNavChildren && row.isExpanded && !forceExpand) {
        event.preventDefault()
        onToggleExpand(idStr)
      } else if (row.node.parentId) {
        event.preventDefault()
        onSelect(row.node.parentId)
        itemRefs.current[String(row.node.parentId)]?.focus()
      }
      return
    }
    if (event.key === 'Enter' || event.key === ' ') {
      if (event.target === event.currentTarget) {
        event.preventDefault()
        onSelect(row.node.id)
      }
    }
  }

  return (
    <Card className="flex min-h-0 flex-col gap-0 overflow-hidden py-0 lg:h-full">
      <div className="flex flex-col gap-2.5 border-b p-3">
        <InputGroup className="h-8">
          <InputGroupAddon align="inline-start">
            <Search className="size-3.5" />
          </InputGroupAddon>
          <InputGroupInput
            aria-label={t('menu.searchNav')}
            placeholder={t('menu.search')}
            value={keyword}
            onChange={event => onKeywordChange(event.target.value)}
            className="h-full text-sm max-[769px]:text-base!"
          />
          {keyword && (
            <InputGroupAddon align="inline-end">
              <InputGroupButton
                type="button"
                size="icon-xs"
                aria-label={t('crud.clearSearch')}
                onClick={() => onKeywordChange('')}
              >
                <X className="size-3.5" />
              </InputGroupButton>
            </InputGroupAddon>
          )}
        </InputGroup>

        <div className="flex items-center justify-between gap-2">
          <Tabs
            value={statusFilter}
            onValueChange={value => onStatusFilterChange(value as NavStatusFilter)}
            className="min-w-0 flex-1 gap-0"
          >
            <TabsList className="relative grid h-7 w-full grid-cols-3 bg-muted group-data-horizontal/tabs:h-7">
              <TabsIndicator className="top-0.5 bottom-0.5 z-0 h-auto rounded-md border border-border/50 bg-background shadow-xs dark:border-input dark:bg-card" />
              {[
                ['all', t('crud.all')],
                ['1', t('crud.enabled')],
                ['2', t('crud.disabled')]
              ].map(([value, label]) => (
                <TabsTrigger
                  key={value}
                  value={value}
                  className="relative z-10 py-0.5 text-xs text-muted-foreground hover:text-foreground dark:text-muted-foreground data-active:bg-transparent data-active:font-medium data-active:text-foreground data-active:shadow-none dark:data-active:border-transparent dark:data-active:bg-transparent dark:data-active:text-foreground"
                >
                  {label}
                </TabsTrigger>
              ))}
            </TabsList>
          </Tabs>

          <Button
            type="button"
            variant="outline"
            size="icon-sm"
            aria-label={isAllExpanded ? t('crud.collapseAll') : t('crud.expandAll')}
            title={isAllExpanded ? t('crud.collapseAll') : t('crud.expandAll')}
            disabled={expandableIds.length === 0 || forceExpand}
            onClick={() => onToggleExpandAll(expandableIds)}
          >
            {isAllExpanded ? <ChevronsDownUp className="size-4" /> : <ChevronsUpDown className="size-4" />}
          </Button>
        </div>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto p-2 max-lg:max-h-[340px]">
        {isLoading ? (
          <div className="flex flex-col gap-1.5 p-1">
            {Array.from({ length: 8 }, (_, idx) => (
              <Skeleton key={idx} className="h-8 w-full rounded-lg" />
            ))}
          </div>
        ) : isError ? (
          <QueryState state="error" className="py-10" onRetry={onRetry} />
        ) : visibleRows.length === 0 ? (
          <div className="flex flex-col items-center justify-center gap-3 py-10">
            <QueryState
              state="empty"
              className="p-0"
              title={hasRawData && (keyword || statusFilter !== 'all') ? t('menu.noMatches') : t('menu.noData')}
            />
            {hasRawData && (keyword || statusFilter !== 'all') && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                onClick={() => {
                  onKeywordChange('')
                  onStatusFilterChange('all')
                }}
              >
                {t('menu.resetFilters')}
              </Button>
            )}
          </div>
        ) : (
          <Highlight
            mode="parent"
            controlledItems
            click={false}
            forceUpdateBounds
            exitDelay={0}
            containerClassName="flex flex-col gap-0.5"
            className="rounded-lg bg-muted/75"
          >
            <LayoutGroup id={layoutGroupId}>
              <div role="tree" aria-label={t('menu.navTree')} className="flex flex-col gap-0.5">
                {visibleRows.map((row, index) => {
                  const idStr = String(row.node.id)
                  const isSelected = selectedId !== null && String(selectedId) === idStr
                  const displayTitle = menuDisplayTitle(row.node, locale)
                  const isFocusable = isSelected || (!hasSelectedInVisible && index === 0)
                  const Icon = row.node.icon
                    ? resolveMenuIcon(row.node.icon)
                    : row.node.type === MENU_TYPE.DIRECTORY
                      ? Folder
                      : FileText
                  const hasMenuActions = canUpdate || canCreate || canDelete

                  return (
                    <HighlightItem key={idStr} id={idStr}>
                      <div
                        ref={el => {
                          itemRefs.current[idStr] = el
                        }}
                        role="treeitem"
                        tabIndex={isFocusable ? 0 : -1}
                        aria-level={row.depth + 1}
                        aria-expanded={row.hasNavChildren ? row.isExpanded : undefined}
                        aria-selected={isSelected}
                        onClick={() => onSelect(row.node.id)}
                        onKeyDown={event => handleRowKeyDown(event, index, row)}
                        style={{ paddingLeft: `${row.depth * 14 + 8}px` }}
                        className={cn(
                          'group/tree relative z-0 flex h-9 cursor-pointer items-center gap-1 rounded-lg pr-1.5 text-sm transition-colors outline-none',
                          'focus-visible:ring-2 focus-visible:ring-ring',
                          isSelected
                            ? 'font-medium text-primary'
                            : isMenuDisabled(row.node)
                              ? 'text-muted-foreground/80 hover:text-foreground'
                              : 'text-foreground/85 hover:text-foreground'
                        )}
                      >
                        {isSelected && (
                          <motion.span
                            layoutId="menu-mgmt-selected"
                            aria-hidden
                            transition={selectionTransition}
                            className="pointer-events-none absolute inset-0 -z-10 rounded-lg bg-primary/10 ring-1 ring-primary/20 dark:bg-primary/15"
                          />
                        )}

                        {row.hasNavChildren ? (
                          <button
                            type="button"
                            tabIndex={-1}
                            aria-label={
                              row.isExpanded
                                ? t('menu.collapseNode', { name: displayTitle })
                                : t('menu.expandNode', { name: displayTitle })
                            }
                            onClick={event => {
                              event.stopPropagation()
                              onToggleExpand(idStr)
                            }}
                            className="relative z-10 flex size-5 shrink-0 items-center justify-center rounded-sm text-muted-foreground hover:bg-muted/80 hover:text-foreground"
                          >
                            <ChevronRight
                              className={cn(
                                'size-3.5 transition-transform duration-150',
                                row.isExpanded && 'rotate-90'
                              )}
                            />
                          </button>
                        ) : (
                          <span className="w-5 shrink-0" aria-hidden="true" />
                        )}

                        <span className="relative z-10 flex min-w-0 flex-1 items-center gap-2 text-left">
                          <Icon
                            className={cn('size-4 shrink-0', isSelected ? 'text-primary' : 'text-muted-foreground')}
                          />
                          <span className={cn('truncate', row.node.type === MENU_TYPE.DIRECTORY && 'font-medium')}>
                            {displayTitle}
                          </span>
                        </span>

                        <div className="relative z-10 flex shrink-0 items-center gap-1.5 pl-1">
                          {row.node.isHidden && (
                            <span title={t('menu.hiddenHint')} className="flex">
                              <EyeOff
                                role="img"
                                className="size-3.5 text-muted-foreground/75"
                                aria-label={t('menu.hiddenHint')}
                              />
                            </span>
                          )}
                          {row.node.isExternal && (
                            <span title={t('menu.external')} className="flex">
                              <ExternalLink
                                role="img"
                                className="size-3.5 text-muted-foreground/75"
                                aria-label={t('menu.external')}
                              />
                            </span>
                          )}
                          {isMenuDisabled(row.node) && (
                            <span
                              role="img"
                              title={t('crud.disabled')}
                              className="inline-flex h-5 items-center rounded-full bg-destructive/10 px-1.5 text-[11px] font-medium text-destructive"
                              aria-label={t('crud.disabled')}
                            >
                              {t('crud.disabled')}
                            </span>
                          )}
                          {row.node.type === MENU_TYPE.MENU && row.buttonCount > 0 && (
                            <span
                              title={t('menu.buttonCount', { count: row.buttonCount })}
                              className={cn(
                                'inline-flex h-5 min-w-5 items-center justify-center rounded-full px-1.5 text-xs font-medium tabular-nums',
                                isSelected ? 'bg-primary/15 text-primary' : 'bg-secondary text-muted-foreground'
                              )}
                            >
                              {row.buttonCount}
                            </span>
                          )}

                          {hasMenuActions && (
                            <div
                              className={cn(
                                'flex w-6 shrink-0 items-center justify-end transition-opacity duration-150',
                                'opacity-0 group-focus-within/tree:opacity-100 group-hover/tree:opacity-100',
                                'has-[[aria-expanded=true]]:opacity-100 has-[[data-popup-open]]:opacity-100'
                              )}
                              onClick={event => event.stopPropagation()}
                            >
                              <RowActionsMenu triggerSize="icon-xs" showMenu={hasMenuActions}>
                                <DropdownMenuGroup>
                                  {canUpdate && (
                                    <DropdownMenuItem onClick={() => onEdit(row.node)}>
                                      <PenLine />
                                      {row.node.type === MENU_TYPE.DIRECTORY ? t('menu.editDirectory') : t('menu.edit')}
                                    </DropdownMenuItem>
                                  )}
                                  {canCreate && row.node.type !== MENU_TYPE.BUTTON && (
                                    <DropdownMenuItem onClick={() => onCreateChildMenu(row.node)}>
                                      <Plus />
                                      {t('menu.addChild')}
                                    </DropdownMenuItem>
                                  )}
                                  {canCreate && row.node.type === MENU_TYPE.MENU && (
                                    <DropdownMenuItem onClick={() => onCreateButton(row.node)}>
                                      <Plus />
                                      {t('menu.addButton')}
                                    </DropdownMenuItem>
                                  )}
                                </DropdownMenuGroup>
                                {canDelete && (
                                  <>
                                    <DropdownMenuSeparator />
                                    <DropdownMenuGroup>
                                      <DropdownMenuItem variant="destructive" onClick={() => onDelete(row.node)}>
                                        <Trash2 />
                                        {t('menu.delete')}
                                      </DropdownMenuItem>
                                    </DropdownMenuGroup>
                                  </>
                                )}
                              </RowActionsMenu>
                            </div>
                          )}
                        </div>
                      </div>
                    </HighlightItem>
                  )
                })}
              </div>
            </LayoutGroup>
          </Highlight>
        )}
      </div>
    </Card>
  )
}
