import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useRouter } from '@tanstack/react-router'
import { Bell, CheckCheck, CircleUser, Lock, LogOut, MessageSquare, RotateCw, Settings } from 'lucide-react'
import { useShallow } from 'zustand/react/shallow'

import { cn } from 'cn'

import { LanguageItems } from '@/components/language-switcher'
import { useBreakpoint } from '@/hooks/use-breakpoint'
import { Avatar, AvatarBadge, AvatarFallback, AvatarImage } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuShortcut,
  DropdownMenuTrigger
} from '@/components/ui/dropdown-menu'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { useLogout } from '@/hooks/use-logout'
import { formatLocalMinute } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { listMessages, listUserNotices, messageKeys, readAllMessages } from '@/lib/api/message'
import { reportError } from '@/lib/http'
import { getInitials } from '@/lib/utils'
import { NoticeViewDrawer } from '@/routes/(main)/(app)/system/notice/-components/notice-view-drawer'
import { MessageDetailDrawer } from '@/routes/(main)/(app)/user/message/-components/message-detail-drawer'
import { MessageTypeBadge, UnreadDot } from '@/routes/(main)/(app)/user/message/-components/message-display'
import { useUnreadCounts } from '@/routes/(main)/(app)/user/message/-components/use-messages'
import { useAuthStore } from '@/stores/auth/auth-provider'
import { usePreferencesStore } from '@/stores/preferences/preferences-provider'

import { useShellStore } from '../shell-store'

export function HeaderIconButton({
  label,
  onClick,
  children,
  ...props
}: React.ComponentProps<typeof Button> & { label: string }) {
  return (
    <Tooltip>
      <TooltipTrigger
        render={<Button variant="ghost" size="icon-sm" aria-label={label} onClick={onClick} {...props} />}
      >
        {children}
      </TooltipTrigger>
      <TooltipContent side="bottom" sideOffset={8}>
        {label}
      </TooltipContent>
    </Tooltip>
  )
}

export function RefreshButton() {
  const { t } = useI18n()
  const router = useRouter()
  const loadUser = useAuthStore(state => state.loadUser)
  const refresh = useShellStore(state => state.refresh)

  return (
    <HeaderIconButton
      label={t('shell.refreshPage')}
      onClick={async () => {
        try {
          await loadUser()
          refresh()
          await router.invalidate()
        } catch (error) {
          reportError(error)
        }
      }}
    >
      <RotateCw />
    </HeaderIconButton>
  )
}

export function PreferencesButton() {
  const { t } = useI18n()
  const setOpen = useShellStore(state => state.setPreferencesOpen)

  return (
    <HeaderIconButton label={t('shell.preferences')} onClick={() => setOpen(true)}>
      <Settings />
    </HeaderIconButton>
  )
}

export function LockScreenButton() {
  const { t } = useI18n()
  const setOpen = useShellStore(state => state.setLockSetupOpen)

  return (
    <HeaderIconButton label={t('shell.lock')} onClick={() => setOpen(true)}>
      <Lock />
    </HeaderIconButton>
  )
}

const RECENT_SIZE = 5

function RecentRow({
  unread,
  title,
  meta,
  time,
  onClick
}: {
  unread: boolean
  title: string
  meta: React.ReactNode
  time?: string | null
  onClick: () => void
}) {
  const { locale } = useI18n()
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex w-full items-center gap-2 rounded-md px-3 py-2 text-left text-sm hover:bg-accent"
    >
      <UnreadDot unread={unread} />
      <span className={cn('min-w-0 flex-1 truncate', unread ? 'font-medium' : 'text-muted-foreground')}>{title}</span>
      {meta}
      <span className="shrink-0 text-xs text-muted-foreground tabular-nums">
        {formatLocalMinute(time, locale, true)}
      </span>
    </button>
  )
}

function RecentState({
  isPending,
  isError,
  isEmpty,
  emptyText
}: Record<'isPending' | 'isError' | 'isEmpty', boolean> & { emptyText: string }) {
  const { t } = useI18n()
  const text = isPending ? t('shell.loading') : isError ? t('shell.loadFailed') : isEmpty ? emptyText : null
  return text ? <p className="px-3 py-6 text-center text-xs text-muted-foreground">{text}</p> : null
}

/**
 * Notification bell: unread messages plus unread notices on the badge, and the latest of each in
 * the popover. The lists only load while it is open; the badge follows the message socket.
 */
export function NotificationButton() {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const [open, setOpen] = React.useState(false)
  const [tab, setTab] = React.useState<'message' | 'notice'>('message')
  const [messageId, setMessageId] = React.useState<string | number | null>(null)
  const [noticeId, setNoticeId] = React.useState<string | number | null>(null)
  const [isReading, setIsReading] = React.useState(false)
  const { messageCount, noticeCount, total } = useUnreadCounts()
  const messages = useQuery({
    queryKey: messageKeys.recent(),
    queryFn: ({ signal }) => listMessages({ page: 1, size: RECENT_SIZE, sort: 'createTime,desc' }, signal),
    enabled: open && tab === 'message'
  })
  const notices = useQuery({
    queryKey: messageKeys.recentNotices(),
    queryFn: ({ signal }) => listUserNotices({ page: 1, size: RECENT_SIZE, sort: 'publishTime,desc' }, signal),
    enabled: open && tab === 'notice'
  })
  const label = total > 0 ? t('shell.unread', { count: total }) : t('shell.notifications')

  const readAll = async () => {
    setIsReading(true)
    try {
      await readAllMessages()
      void queryClient.invalidateQueries({ queryKey: messageKeys.unread() })
      void queryClient.invalidateQueries({ queryKey: messageKeys.lists() })
    } catch (error) {
      reportError(error)
    } finally {
      setIsReading(false)
    }
  }

  return (
    <>
      <Popover open={open} onOpenChange={setOpen}>
        <Tooltip>
          <TooltipTrigger
            render={
              <PopoverTrigger
                render={<Button variant="ghost" size="icon-sm" aria-label={label} className="relative" />}
              />
            }
          >
            <Bell />
            {total > 0 && (
              <span className="absolute top-0.5 right-0.5 flex h-3.5 min-w-3.5 items-center justify-center rounded-full bg-destructive px-1 text-[10px] leading-none font-medium text-white tabular-nums">
                {total > 99 ? '99+' : total}
              </span>
            )}
          </TooltipTrigger>
          <TooltipContent side="bottom" sideOffset={8}>
            {label}
          </TooltipContent>
        </Tooltip>
        <PopoverContent align="end" className="w-96 p-0">
          <Tabs value={tab} onValueChange={value => setTab(value as 'message' | 'notice')} className="gap-0">
            <TabsList variant="line" className="w-full justify-start gap-4 border-b px-3">
              <TabsTrigger value="message" className="flex-none">
                {t('shell.messages')}
                {messageCount > 0 ? ` ${messageCount}` : ''}
              </TabsTrigger>
              <TabsTrigger value="notice" className="flex-none">
                {t('shell.notices')}
                {noticeCount > 0 ? ` ${noticeCount}` : ''}
              </TabsTrigger>
            </TabsList>
            <TabsContent value="message" className="max-h-80 overflow-y-auto p-1">
              <RecentState
                isPending={messages.isPending}
                isError={messages.isError}
                isEmpty={messages.data?.list.length === 0}
                emptyText={t('shell.noMessages')}
              />
              {messages.data?.list.map(message => (
                <RecentRow
                  key={message.id}
                  unread={!message.isRead}
                  title={message.title}
                  meta={<MessageTypeBadge type={message.type} />}
                  time={message.createTime}
                  onClick={() => {
                    setOpen(false)
                    setMessageId(message.id)
                  }}
                />
              ))}
            </TabsContent>
            <TabsContent value="notice" className="max-h-80 overflow-y-auto p-1">
              <RecentState
                isPending={notices.isPending}
                isError={notices.isError}
                isEmpty={notices.data?.list.length === 0}
                emptyText={t('shell.noNotices')}
              />
              {notices.data?.list.map(notice => (
                <RecentRow
                  key={notice.id}
                  unread={!notice.isRead}
                  title={notice.title}
                  meta={
                    notice.isTop ? <span className="shrink-0 text-xs text-primary">{t('shell.pinned')}</span> : null
                  }
                  time={notice.publishTime}
                  onClick={() => {
                    setOpen(false)
                    setNoticeId(notice.id)
                  }}
                />
              ))}
            </TabsContent>
          </Tabs>
          <div className="flex items-center justify-between border-t px-3 py-2">
            {tab === 'message' ? (
              <Button
                variant="ghost"
                size="sm"
                disabled={messageCount === 0 || isReading}
                onClick={() => void readAll()}
              >
                <CheckCheck />
                {t('shell.markRead')}
              </Button>
            ) : (
              <span />
            )}
            <Button
              variant="ghost"
              size="sm"
              render={<Link to="/user/message" search={{ tab }} />}
              onClick={() => setOpen(false)}
            >
              {t('shell.viewAll')}
            </Button>
          </div>
        </PopoverContent>
      </Popover>
      <MessageDetailDrawer messageId={messageId} open={messageId !== null} onClose={() => setMessageId(null)} />
      <NoticeViewDrawer noticeId={noticeId} open={noticeId !== null} onClose={() => setNoticeId(null)} source="self" />
    </>
  )
}

/** Current user menu: identity, department, roles, lock, preferences and logout. */
export function UserMenu({ showPreferences }: { showPreferences: boolean }) {
  const { t } = useI18n()
  const user = useAuthStore(state => state.user)
  const compact = useBreakpoint(640, 'max')
  const logout = useLogout()
  const setPreferencesOpen = useShellStore(state => state.setPreferencesOpen)
  const setLockSetupOpen = useShellStore(state => state.setLockSetupOpen)
  const { lockScreen, shortcutLock, shortcutLogout } = usePreferencesStore(
    useShallow(state => ({
      lockScreen: state.values.widget_lock_screen,
      shortcutLock: state.values.shortcut_enable && state.values.shortcut_lock_screen,
      shortcutLogout: state.values.shortcut_enable && state.values.shortcut_logout
    }))
  )

  const name = user?.nickname || user?.username || ''
  const email = user?.email ?? ''

  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        aria-label={t('shell.userMenu')}
        render={<button type="button" className="rounded-full focus-visible:ring-2 focus-visible:ring-ring" />}
      >
        <Avatar>
          <AvatarImage src={user?.avatar ?? undefined} alt={name} />
          <AvatarFallback>{getInitials(name)}</AvatarFallback>
          <AvatarBadge className="bg-green-600 dark:bg-green-800" />
        </Avatar>
      </DropdownMenuTrigger>
      <DropdownMenuContent className="min-w-56 space-y-1 rounded-lg" side="bottom" align="end" sideOffset={4}>
        <div className="flex items-center gap-2 px-1 py-1.5">
          <Avatar className="size-9 rounded-lg">
            <AvatarImage src={user?.avatar ?? undefined} alt={name} />
            <AvatarFallback>{getInitials(name)}</AvatarFallback>
          </Avatar>
          <div className="grid min-w-0 flex-1 text-left text-sm leading-tight">
            <span className="truncate font-semibold">{name}</span>
            <span className="truncate text-xs text-muted-foreground">{email}</span>
          </div>
        </div>
        {user?.deptName || user?.roleNames?.length ? (
          <div className="flex flex-wrap items-center gap-1 px-2 pb-1 text-xs text-muted-foreground">
            {user.deptName ? <span className="truncate">{user.deptName}</span> : null}
            {user.roleNames?.map(role => (
              <span key={role} className="rounded-sm border px-1">
                {role}
              </span>
            ))}
          </div>
        ) : null}
        <DropdownMenuSeparator />
        {compact && (
          <>
            <LanguageItems />
            <DropdownMenuSeparator />
          </>
        )}
        <DropdownMenuGroup>
          <DropdownMenuItem render={<Link to="/dashboard/profile" />}>
            <CircleUser />
            {t('profile.personal')}
          </DropdownMenuItem>
          <DropdownMenuItem render={<Link to="/user/message" />}>
            <MessageSquare />
            {t('nav.messages')}
          </DropdownMenuItem>
          {showPreferences && (
            <DropdownMenuItem onClick={() => setPreferencesOpen(true)}>
              <Settings />
              {t('shell.preferences')}
            </DropdownMenuItem>
          )}
          {lockScreen && (
            <DropdownMenuItem onClick={() => setLockSetupOpen(true)}>
              <Lock />
              {t('shell.lock')}
              {shortcutLock && <DropdownMenuShortcut>Alt L</DropdownMenuShortcut>}
            </DropdownMenuItem>
          )}
        </DropdownMenuGroup>
        <DropdownMenuSeparator />
        <DropdownMenuItem onClick={() => void logout()}>
          <LogOut />
          {t('shell.logout')}
          {shortcutLogout && <DropdownMenuShortcut>Alt Q</DropdownMenuShortcut>}
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
