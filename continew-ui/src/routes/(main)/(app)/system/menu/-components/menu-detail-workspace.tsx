import * as React from 'react'

import { cn } from 'cn'
import { ArrowRight, FileText, Folder, MousePointerClick, PenLine, Plus, Trash2, X } from 'lucide-react'

import { CopyButton } from '@/components/copy-button'
import { TypeBadge } from '@/components/data-badge'
import { QueryState } from '@/components/query-state'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { MENU_TYPE, MENU_TYPE_MAP, type MenuResp } from '@/lib/api/menu'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { resolveMenuIcon } from '@/navigation/menu-icons'

import {
  getMenuButtonCount,
  MENU_TYPE_TONES,
  menuSubtreeMatches,
  type NavStatusFilter,
  sortBySortOrder
} from './menu-tree'

/** Pins the header row while the rows scroll; the opaque card colour keeps scrolled rows from bleeding through. */
const STICKY_HEAD_CLASS = cn(
  'sticky top-0 z-10 bg-[linear-gradient(var(--muted),var(--muted)),linear-gradient(var(--card),var(--card))]',
  "after:absolute after:inset-x-0 after:-bottom-px after:h-px after:bg-border after:content-['']"
)

interface MenuDetailWorkspaceProps {
  readonly node: MenuResp | null
  readonly emptyTitle?: string
  readonly isLoading: boolean
  /** The tree's filters also narrow the lists here, so one search explains what both panels show. */
  readonly keyword: string
  readonly statusFilter: NavStatusFilter
  readonly onResetFilters: () => void
  readonly canCreate: boolean
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onSelectNode: (id: string | number) => void
  readonly onEdit: (node: MenuResp) => void
  readonly onDelete: (node: MenuResp) => void
  readonly onCreateChildMenu: (parent: MenuResp) => void
  readonly onCreateButton: (parent: MenuResp) => void
}

function MetaItem({
  label,
  value,
  mono = false,
  copyable = false
}: {
  readonly label: string
  readonly value: string | number | null | undefined
  readonly mono?: boolean
  readonly copyable?: boolean
}) {
  const text = value === null || value === undefined || value === '' ? EMPTY_PLACEHOLDER : String(value)
  const hasValue = text !== EMPTY_PLACEHOLDER

  return (
    <div className="flex min-w-0 flex-col gap-1">
      <span className="text-xs font-medium text-muted-foreground">{label}</span>
      <div className="flex min-w-0 items-center gap-1">
        <span
          title={hasValue ? text : undefined}
          className={cn('truncate text-sm text-foreground', mono && 'font-mono', !hasValue && 'text-muted-foreground')}
        >
          {text}
        </span>
        {copyable && hasValue && <CopyButton value={text} label={`复制${label}`} successMessage={`已复制${label}`} />}
      </div>
    </div>
  )
}

export function MenuDetailWorkspace({
  node,
  emptyTitle,
  isLoading,
  keyword,
  statusFilter,
  onResetFilters,
  canCreate,
  canUpdate,
  canDelete,
  onSelectNode,
  onEdit,
  onDelete,
  onCreateChildMenu,
  onCreateButton
}: MenuDetailWorkspaceProps) {
  if (isLoading) {
    return (
      <div className="flex flex-col gap-4">
        <Card className="gap-4 p-5">
          <div className="flex items-center justify-between border-b pb-4">
            <Skeleton className="h-7 w-40" />
            <Skeleton className="h-8 w-28" />
          </div>
          <div className="grid grid-cols-2 gap-4 xl:grid-cols-4">
            <Skeleton className="h-10 w-full" />
            <Skeleton className="h-10 w-full" />
            <Skeleton className="h-10 w-full" />
            <Skeleton className="h-10 w-full" />
          </div>
        </Card>
        <Card className="flex-1 gap-4 p-5">
          <Skeleton className="h-8 w-48" />
          <Skeleton className="h-52 w-full" />
        </Card>
      </div>
    )
  }

  if (!node) {
    return (
      <Card className="flex min-h-[360px] flex-1 items-center justify-center p-8 lg:h-full">
        <QueryState state="empty" title={emptyTitle ?? '请选择左侧目录或菜单查看配置'} />
      </Card>
    )
  }

  const isMenu = node.type === MENU_TYPE.MENU

  const sortedChildren = sortBySortOrder(node.children ?? [])
  // A menu that only owns buttons gets the compact permission table; any sub-page switches to the mixed list.
  const showButtonTable = isMenu && sortedChildren.every(child => child.type === MENU_TYPE.BUTTON)

  const q = keyword.trim().toLowerCase()
  const isFiltering = q !== '' || statusFilter !== 'all'
  const filteredRows = isFiltering
    ? sortedChildren.filter(child => menuSubtreeMatches(child, q, statusFilter))
    : sortedChildren

  const auditItems = [
    ['创建人', node.createUserString],
    ['创建时间', node.createTime],
    ['修改人', node.updateUserString],
    ['修改时间', node.updateTime]
  ] as const

  return (
    <div className="flex min-h-0 flex-col gap-4 lg:h-full">
      {/* 顶部选中节点属性摘要卡 */}
      <Card className="shrink-0 gap-0 overflow-hidden py-0">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b px-5 py-4">
          <div className="flex min-w-0 flex-wrap items-center gap-2.5">
            <span className="flex size-9 shrink-0 items-center justify-center rounded-lg border bg-muted/40 text-foreground">
              {React.createElement(node.icon ? resolveMenuIcon(node.icon) : isMenu ? FileText : Folder, {
                className: 'size-4.5'
              })}
            </span>
            <h2 className="truncate text-base font-semibold tracking-tight">{node.title}</h2>
            <TypeBadge tone={MENU_TYPE_TONES[node.type]} label={MENU_TYPE_MAP[node.type]} />
            <StatusCell status={node.status} />
            {node.isHidden && <Badge variant="outline">隐藏</Badge>}
            {node.isExternal && <Badge variant="outline">外链</Badge>}
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {canUpdate && (
              <Button type="button" size="sm" variant="outline" onClick={() => onEdit(node)}>
                <PenLine />
                编辑
              </Button>
            )}
            {canDelete && (
              <RowActionsMenu triggerVariant="outline">
                <DropdownMenuGroup>
                  <DropdownMenuItem variant="destructive" onClick={() => onDelete(node)}>
                    <Trash2 />
                    删除
                  </DropdownMenuItem>
                </DropdownMenuGroup>
              </RowActionsMenu>
            )}
          </div>
        </div>

        <div className="grid grid-cols-1 gap-x-6 gap-y-3.5 px-5 py-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetaItem label="路由地址" value={node.path} mono />
          <MetaItem label="排序" value={node.sort} />
          {node.redirect && <MetaItem label="重定向地址" value={node.redirect} mono />}
          {node.permission && <MetaItem label="权限标识" value={node.permission} mono copyable />}
          {node.name && <MetaItem label="组件名称（仅登记）" value={node.name} mono />}
          {node.component && <MetaItem label="组件路径（仅登记）" value={node.component} mono />}
          {isMenu && node.isCache && <MetaItem label="页面缓存（仅登记）" value="开启" />}
        </div>

        {auditItems.some(([, value]) => value) && (
          <div className="grid grid-cols-1 gap-x-6 gap-y-3.5 border-t bg-muted/20 px-5 py-3.5 sm:grid-cols-2 xl:grid-cols-4">
            {auditItems.map(([label, value]) => (
              <MetaItem key={label} label={label} value={value} />
            ))}
          </div>
        )}
      </Card>

      {/* 下方主区：按钮权限 或 直属下级 */}
      <Card className="flex min-h-[280px] flex-1 flex-col gap-0 overflow-hidden py-0">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b px-5 py-3.5">
          <div className="flex items-center gap-2">
            <h3 className="text-base font-semibold tracking-tight">{showButtonTable ? '按钮权限' : '直属下级'}</h3>
            <Badge variant="secondary" className="tabular-nums">
              {sortedChildren.length}
            </Badge>
          </div>

          {canCreate && (
            <div className="flex flex-wrap items-center gap-2">
              <Button
                type="button"
                size="sm"
                variant={isMenu ? 'outline' : 'default'}
                onClick={() => onCreateChildMenu(node)}
              >
                <Plus />
                新增子菜单
              </Button>
              {isMenu && (
                <Button type="button" size="sm" onClick={() => onCreateButton(node)}>
                  <Plus />
                  新增按钮权限
                </Button>
              )}
            </div>
          )}
        </div>

        {isFiltering && (
          <div className="flex items-center justify-between gap-3 border-b bg-muted/30 px-5 py-2 text-xs text-muted-foreground">
            <span>
              已按左侧筛选条件显示 {filteredRows.length} / {sortedChildren.length} 项
            </span>
            <Button type="button" size="xs" variant="ghost" onClick={onResetFilters}>
              <X />
              清除筛选
            </Button>
          </div>
        )}

        <div className="flex min-h-0 flex-1 flex-col *:data-[slot=table-container]:min-h-0 *:data-[slot=table-container]:flex-1">
          {filteredRows.length === 0 ? (
            <div className="flex flex-col items-center justify-center gap-3 py-14">
              <QueryState
                state="empty"
                className="p-0"
                title={
                  sortedChildren.length === 0
                    ? isMenu
                      ? '暂无按钮权限或子菜单'
                      : '当前目录下暂无下级菜单'
                    : '未匹配到符合条件的下级节点'
                }
              />
              {sortedChildren.length > 0 && (
                <Button type="button" size="sm" variant="outline" onClick={onResetFilters}>
                  重置筛选
                </Button>
              )}
            </div>
          ) : showButtonTable ? (
            <Table scrollArea className="min-w-[560px]">
              <TableHeader className="[&_tr]:border-b-0">
                <TableRow>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'px-4')}>按钮名称</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'px-4')}>权限标识</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-20 px-4 text-right')}>排序</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-24 px-4')}>状态</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-24 px-4 text-center')}>操作</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {filteredRows.map(btn => (
                  <TableRow key={btn.id}>
                    <TableCell className="px-4 font-medium">{btn.title}</TableCell>
                    <TableCell className="px-4">
                      {btn.permission ? (
                        <div className="inline-flex max-w-full items-center gap-1.5">
                          <code className="max-w-[260px] truncate rounded border bg-secondary/60 px-2 py-0.5 font-mono text-xs text-foreground">
                            {btn.permission}
                          </code>
                          <CopyButton
                            value={btn.permission}
                            label={`复制权限标识 ${btn.permission}`}
                            successMessage="已复制权限标识"
                          />
                        </div>
                      ) : (
                        <span className="text-muted-foreground">{EMPTY_PLACEHOLDER}</span>
                      )}
                    </TableCell>
                    <TableCell className="px-4 text-right tabular-nums">{btn.sort}</TableCell>
                    <TableCell className="px-4">
                      <StatusCell status={btn.status} />
                    </TableCell>
                    <TableCell className="px-4 text-center">
                      <RowActionsMenu showMenu={canUpdate || canDelete}>
                        {canUpdate && (
                          <DropdownMenuGroup>
                            <DropdownMenuItem onClick={() => onEdit(btn)}>
                              <PenLine />
                              编辑
                            </DropdownMenuItem>
                          </DropdownMenuGroup>
                        )}
                        {canUpdate && canDelete && <DropdownMenuSeparator />}
                        {canDelete && (
                          <DropdownMenuGroup>
                            <DropdownMenuItem variant="destructive" onClick={() => onDelete(btn)}>
                              <Trash2 />
                              删除
                            </DropdownMenuItem>
                          </DropdownMenuGroup>
                        )}
                      </RowActionsMenu>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          ) : (
            <Table scrollArea className="min-w-[680px]">
              <TableHeader className="[&_tr]:border-b-0">
                <TableRow>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'px-4')}>名称</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-20 px-4')}>类型</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'px-4')}>路由 / 权限标识</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-20 px-4 text-right')}>按钮数</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-24 px-4')}>状态</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-20 px-4 text-right')}>排序</TableHead>
                  <TableHead className={cn(STICKY_HEAD_CLASS, 'w-24 px-4 text-center')}>操作</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {filteredRows.map(child => {
                  const isButtonChild = child.type === MENU_TYPE.BUTTON
                  const ChildIcon = isButtonChild
                    ? MousePointerClick
                    : child.icon
                      ? resolveMenuIcon(child.icon)
                      : child.type === MENU_TYPE.DIRECTORY
                        ? Folder
                        : FileText

                  return (
                    <TableRow key={child.id}>
                      <TableCell className="px-4">
                        {isButtonChild ? (
                          <div className="inline-flex items-center gap-2 font-medium text-muted-foreground">
                            <ChildIcon className="size-4 shrink-0" />
                            <span>{child.title}</span>
                          </div>
                        ) : (
                          <button
                            type="button"
                            onClick={() => onSelectNode(child.id)}
                            className="inline-flex max-w-full items-center gap-2 text-left font-medium text-foreground hover:text-primary hover:underline"
                          >
                            <ChildIcon className="size-4 shrink-0 text-muted-foreground" />
                            <span className="truncate">{child.title}</span>
                          </button>
                        )}
                      </TableCell>
                      <TableCell className="px-4">
                        <TypeBadge tone={MENU_TYPE_TONES[child.type]} label={MENU_TYPE_MAP[child.type]} />
                      </TableCell>
                      <TableCell className="px-4">
                        {isButtonChild ? (
                          child.permission ? (
                            <div className="inline-flex max-w-full items-center gap-1.5">
                              <code className="max-w-[240px] truncate rounded border bg-secondary/60 px-2 py-0.5 font-mono text-xs text-foreground">
                                {child.permission}
                              </code>
                              <CopyButton
                                value={child.permission}
                                label={`复制权限标识 ${child.permission}`}
                                successMessage="已复制权限标识"
                              />
                            </div>
                          ) : (
                            <span className="text-muted-foreground">{EMPTY_PLACEHOLDER}</span>
                          )
                        ) : (
                          <span
                            title={child.path ?? undefined}
                            className="block max-w-[260px] truncate font-mono text-xs text-foreground"
                          >
                            {child.path || EMPTY_PLACEHOLDER}
                          </span>
                        )}
                      </TableCell>
                      <TableCell className="px-4 text-right tabular-nums">
                        {child.type === MENU_TYPE.MENU ? getMenuButtonCount(child) : EMPTY_PLACEHOLDER}
                      </TableCell>
                      <TableCell className="px-4">
                        <StatusCell status={child.status} />
                      </TableCell>
                      <TableCell className="px-4 text-right tabular-nums">{child.sort}</TableCell>
                      <TableCell className="px-4 text-center">
                        <RowActionsMenu showMenu={canUpdate || !isButtonChild || canDelete}>
                          {(canUpdate || !isButtonChild) && (
                            <DropdownMenuGroup>
                              {canUpdate && (
                                <DropdownMenuItem onClick={() => onEdit(child)}>
                                  <PenLine />
                                  编辑
                                </DropdownMenuItem>
                              )}
                              {!isButtonChild && (
                                <DropdownMenuItem onClick={() => onSelectNode(child.id)}>
                                  <ArrowRight />
                                  进入下级
                                </DropdownMenuItem>
                              )}
                              {canCreate && child.type !== MENU_TYPE.BUTTON && (
                                <DropdownMenuItem onClick={() => onCreateChildMenu(child)}>
                                  <Plus />
                                  新增子菜单
                                </DropdownMenuItem>
                              )}
                              {canCreate && child.type === MENU_TYPE.MENU && (
                                <DropdownMenuItem onClick={() => onCreateButton(child)}>
                                  <Plus />
                                  新增按钮权限
                                </DropdownMenuItem>
                              )}
                            </DropdownMenuGroup>
                          )}
                          {canDelete && (
                            <>
                              {(canUpdate || !isButtonChild) && <DropdownMenuSeparator />}
                              <DropdownMenuGroup>
                                <DropdownMenuItem variant="destructive" onClick={() => onDelete(child)}>
                                  <Trash2 />
                                  删除
                                </DropdownMenuItem>
                              </DropdownMenuGroup>
                            </>
                          )}
                        </RowActionsMenu>
                      </TableCell>
                    </TableRow>
                  )
                })}
              </TableBody>
            </Table>
          )}
        </div>
      </Card>
    </div>
  )
}
