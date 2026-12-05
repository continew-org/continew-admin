import { useI18n } from '@/lib/i18n'
import * as React from 'react'
import { Highlight } from '@animate-ui/react/primitives/sidebar'
import {
  type CssTiming,
  motionTokens,
  toCssTiming,
  useShouldReduceMotion,
  useTempoTransition
} from '@animate-ui/react/utils/motion'
import { mergeProps } from '@base-ui/react/merge-props'
import { useRender } from '@base-ui/react/use-render'
import { cva, type VariantProps } from 'class-variance-authority'
import { cn } from 'cn'

import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Separator } from '@/components/ui/separator'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { useIsMobile } from '@/hooks/use-mobile'
import { PanelLeftIcon } from 'lucide-react'

const SIDEBAR_COOKIE_NAME = 'sidebar_state'
const SIDEBAR_COOKIE_MAX_AGE = 60 * 60 * 24 * 7
const SIDEBAR_WIDTH = '16rem'
const SIDEBAR_WIDTH_MOBILE = '18rem'
const SIDEBAR_WIDTH_ICON = '3rem'
const SIDEBAR_KEYBOARD_SHORTCUT = 'b'

type SidebarContextProps = {
  state: 'expanded' | 'collapsed'
  open: boolean
  setOpen: (open: boolean) => void
  openMobile: boolean
  setOpenMobile: React.Dispatch<React.SetStateAction<boolean>>
  isMobile: boolean
  toggleSidebar: () => void
}

const SidebarContext = React.createContext<SidebarContextProps | null>(null)

function useSidebar() {
  const context = React.useContext(SidebarContext)

  if (!context) {
    throw new Error('useSidebar must be used within a SidebarProvider.')
  }

  return context
}

function SidebarProvider({
  defaultOpen = true,
  open: openProp,
  onOpenChange: setOpenProp,
  className,
  style,
  children,
  ...props
}: React.ComponentProps<'div'> & {
  defaultOpen?: boolean
  open?: boolean
  onOpenChange?: (open: boolean) => void
}) {
  const isMobile = useIsMobile()
  const [openMobile, setOpenMobile] = React.useState(false)

  // This is the internal state of the sidebar; `open` and `onOpenChange` control it from outside.
  const [uncontrolledOpen, setUncontrolledOpen] = React.useState(defaultOpen)
  const open = openProp ?? uncontrolledOpen
  const setOpen = React.useCallback(
    (value: boolean | ((value: boolean) => boolean)) => {
      const openState = typeof value === 'function' ? value(open) : value

      if (setOpenProp) {
        setOpenProp(openState)
      } else {
        setUncontrolledOpen(openState)
      }

      // This sets the cookie to keep the sidebar state.
      document.cookie = `${SIDEBAR_COOKIE_NAME}=${openState}; path=/; max-age=${SIDEBAR_COOKIE_MAX_AGE}`
    },
    [setOpenProp, open]
  )

  // Helper to toggle the sidebar.
  const toggleSidebar = React.useCallback(() => {
    return isMobile ? setOpenMobile(open => !open) : setOpen(open => !open)
  }, [isMobile, setOpen])

  // Adds a keyboard shortcut to toggle the sidebar.
  React.useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === SIDEBAR_KEYBOARD_SHORTCUT && (event.metaKey || event.ctrlKey)) {
        event.preventDefault()
        toggleSidebar()
      }
    }

    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [toggleSidebar])

  const state = open ? 'expanded' : 'collapsed'

  const contextValue = React.useMemo<SidebarContextProps>(
    () => ({
      state,
      open,
      setOpen,
      isMobile,
      openMobile,
      setOpenMobile,
      toggleSidebar
    }),
    [state, open, setOpen, isMobile, openMobile, toggleSidebar]
  )

  return (
    <SidebarContext.Provider value={contextValue}>
      {/* Inset frame uses the muted surface: the blue theme sets --sidebar and --background to
          the same white, which would hide the content card's rounded corner. */}
      <div
        data-slot="sidebar-wrapper"
        style={
          {
            '--sidebar-width': SIDEBAR_WIDTH,
            '--sidebar-width-icon': SIDEBAR_WIDTH_ICON,
            ...style
          } as React.CSSProperties
        }
        className={cn('group/sidebar-wrapper flex min-h-svh w-full has-data-[variant=inset]:bg-muted', className)}
        {...props}
      >
        {children}
      </div>
    </SidebarContext.Provider>
  )
}

function Sidebar({
  side = 'left',
  variant = 'sidebar',
  collapsible = 'offcanvas',
  peek = false,
  className,
  children,
  dir,
  ...props
}: React.ComponentProps<'div'> & {
  side?: 'left' | 'right'
  variant?: 'sidebar' | 'floating' | 'inset'
  collapsible?: 'offcanvas' | 'icon' | 'none'
  /** Collapsed icon rail shown at full width as an overlay; the gap (and the content) stays put. */
  peek?: boolean
}) {
  const { t } = useI18n()
  const { isMobile, state, openMobile, setOpenMobile } = useSidebar()

  if (collapsible === 'none') {
    return (
      <div
        data-slot="sidebar"
        className={cn('flex h-full w-(--sidebar-width) flex-col bg-sidebar text-sidebar-foreground', className)}
        {...props}
      >
        {children}
      </div>
    )
  }

  if (isMobile) {
    return (
      <Sheet open={openMobile} onOpenChange={setOpenMobile} {...props}>
        <SheetContent
          dir={dir}
          data-sidebar="sidebar"
          data-slot="sidebar"
          data-mobile="true"
          className="w-(--sidebar-width) bg-sidebar p-0 text-sidebar-foreground [&>button]:hidden"
          style={
            {
              '--sidebar-width': SIDEBAR_WIDTH_MOBILE
            } as React.CSSProperties
          }
          side={side}
        >
          <SheetHeader className="sr-only">
            <SheetTitle>{t('shell.sidebar')}</SheetTitle>
            <SheetDescription>{t('shell.sidebarDescription')}</SheetDescription>
          </SheetHeader>
          <div className="flex h-full w-full flex-col">{children}</div>
        </SheetContent>
      </Sheet>
    )
  }

  return (
    <div
      className="group peer hidden text-sidebar-foreground md:block"
      data-state={state}
      data-collapsible={state === 'collapsed' && !peek ? collapsible : ''}
      data-peek={peek || undefined}
      data-variant={variant}
      data-side={side}
      data-slot="sidebar"
    >
      {/* This is what handles the sidebar gap on desktop */}
      <div
        data-slot="sidebar-gap"
        className={cn(
          'relative w-(--sidebar-width) bg-transparent transition-[width] duration-200 ease-linear',
          'group-data-[collapsible=offcanvas]:w-0',
          'group-data-[side=right]:rotate-180',
          variant === 'floating' || variant === 'inset'
            ? 'group-data-peek:w-[calc(var(--sidebar-width-icon)+(--spacing(4)))] group-data-[collapsible=icon]:w-[calc(var(--sidebar-width-icon)+(--spacing(4)))]'
            : 'group-data-peek:w-(--sidebar-width-icon) group-data-[collapsible=icon]:w-(--sidebar-width-icon)'
        )}
      />
      <div
        data-slot="sidebar-container"
        data-side={side}
        className={cn(
          'fixed inset-y-0 z-10 hidden h-svh w-(--sidebar-width) transition-[left,right,width] duration-200 ease-linear group-data-peek:z-45 data-[side=left]:left-0 data-[side=left]:group-data-[collapsible=offcanvas]:left-[calc(var(--sidebar-width)*-1)] data-[side=right]:right-0 data-[side=right]:group-data-[collapsible=offcanvas]:right-[calc(var(--sidebar-width)*-1)] md:flex group-data-peek:[&>[data-slot=sidebar-inner]]:shadow-xl',
          // Adjust the padding for floating and inset variants.
          variant === 'floating' || variant === 'inset'
            ? 'p-2 group-data-[collapsible=icon]:w-[calc(var(--sidebar-width-icon)+(--spacing(4))+2px)]'
            : 'group-data-[collapsible=icon]:w-(--sidebar-width-icon) group-data-[side=left]:border-r group-data-[side=right]:border-l',
          className
        )}
        {...props}
      >
        <div
          data-sidebar="sidebar"
          data-slot="sidebar-inner"
          className="flex size-full flex-col bg-sidebar group-data-[variant=floating]:rounded-lg group-data-[variant=floating]:shadow-sm group-data-[variant=floating]:ring-1 group-data-[variant=floating]:ring-sidebar-border"
        >
          {children}
        </div>
      </div>
    </div>
  )
}

function SidebarTrigger({ className, onClick, ...props }: React.ComponentProps<typeof Button>) {
  const { t } = useI18n()
  const { toggleSidebar } = useSidebar()

  return (
    <Button
      data-sidebar="trigger"
      data-slot="sidebar-trigger"
      variant="ghost"
      size="icon-sm"
      className={cn(className)}
      onClick={event => {
        onClick?.(event)
        toggleSidebar()
      }}
      {...props}
    >
      <PanelLeftIcon />
      <span className="sr-only">{t('shell.toggleSidebar')}</span>
    </Button>
  )
}

function SidebarRail({ className, ...props }: React.ComponentProps<'button'>) {
  const { t } = useI18n()
  const { toggleSidebar } = useSidebar()

  return (
    <button
      data-sidebar="rail"
      data-slot="sidebar-rail"
      aria-label={t('shell.toggleSidebar')}
      tabIndex={-1}
      onClick={toggleSidebar}
      title={t('shell.toggleSidebar')}
      className={cn(
        'absolute inset-y-0 z-20 hidden w-4 transition-all ease-linear group-data-[side=left]:-right-4 group-data-[side=right]:left-0 after:absolute after:inset-y-0 after:start-1/2 after:w-[2px] hover:after:bg-sidebar-border sm:flex ltr:-translate-x-1/2 rtl:-translate-x-1/2',
        'in-data-[side=left]:cursor-w-resize in-data-[side=right]:cursor-e-resize',
        '[[data-side=left][data-state=collapsed]_&]:cursor-e-resize [[data-side=right][data-state=collapsed]_&]:cursor-w-resize',
        'group-data-[collapsible=offcanvas]:translate-x-0 group-data-[collapsible=offcanvas]:after:left-full hover:group-data-[collapsible=offcanvas]:bg-sidebar',
        '[[data-side=left][data-collapsible=offcanvas]_&]:-right-2',
        '[[data-side=right][data-collapsible=offcanvas]_&]:-left-2',
        className
      )}
      {...props}
    />
  )
}

function SidebarInset({ className, ...props }: React.ComponentProps<'main'>) {
  return (
    <main
      data-slot="sidebar-inset"
      className={cn(
        'relative flex w-full flex-1 flex-col bg-background md:peer-data-[variant=inset]:m-2 md:peer-data-[variant=inset]:ml-0 md:peer-data-[variant=inset]:rounded-xl md:peer-data-[variant=inset]:shadow-sm md:peer-data-[variant=inset]:peer-data-[state=collapsed]:ml-2',
        className
      )}
      {...props}
    />
  )
}

function SidebarInput({ className, ...props }: React.ComponentProps<typeof Input>) {
  return (
    <Input
      data-slot="sidebar-input"
      data-sidebar="input"
      className={cn('h-8 w-full bg-background shadow-none', className)}
      {...props}
    />
  )
}

function SidebarHeader({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <div
      data-slot="sidebar-header"
      data-sidebar="header"
      className={cn('flex flex-col gap-2 p-2', className)}
      {...props}
    />
  )
}

function SidebarFooter({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <div
      data-slot="sidebar-footer"
      data-sidebar="footer"
      className={cn('flex flex-col gap-2 p-2', className)}
      {...props}
    />
  )
}

function SidebarSeparator({ className, ...props }: React.ComponentProps<typeof Separator>) {
  return (
    <Separator
      data-slot="sidebar-separator"
      data-sidebar="separator"
      className={cn('mx-2 w-auto bg-sidebar-border', className)}
      {...props}
    />
  )
}

const MENU_ITEM_SELECTOR = '[data-sidebar="menu-button"], [data-sidebar="menu-sub-button"]'
const DISABLED_ITEM_SELECTOR = ':disabled, [aria-disabled="true"], [data-disabled]'

/**
 * Places an absolutely-positioned `copy` over `to`'s box inside `to`'s host, optionally gliding
 * from `start`'s box first. Null `start` or `timing` positions without animating.
 */
function glideCopy(
  copy: HTMLElement,
  start: DOMRect | null,
  to: HTMLElement,
  timing: CssTiming | { duration: number; easing: string } | null
): Animation | null {
  const end = to.getBoundingClientRect()
  const host = to.parentElement!
  copy.style.width = `${end.width}px`
  copy.style.height = `${end.height}px`
  host.append(copy)
  const base = (copy.offsetParent ?? host).getBoundingClientRect()
  copy.style.left = `${end.left - base.left}px`
  copy.style.top = `${end.top - base.top}px`
  if (!timing || !start || !start.width || !start.height) return null
  return copy.animate(
    [
      {
        transform: `translate(${start.left - end.left}px, ${start.top - end.top}px) scale(${start.width / end.width}, ${start.height / end.height})`
      },
      { transform: 'none' }
    ],
    timing
  )
}

/**
 * The active item paints its own fill, so a page change made outside the sidebar (tab bar,
 * breadcrumb, browser history) would make the fill jump. A copy of it glides in from the previous
 * item instead. An item the pointer or keyboard is on already shows the hover or focus surface,
 * so those changes are left alone.
 */
function useActiveItemGlide(timing: CssTiming | null) {
  const timingRef = React.useRef(timing)
  React.useLayoutEffect(() => {
    timingRef.current = timing
  })
  // `Highlight` merges this ref without forwarding a returned cleanup, so detaching arrives as a
  // call with `null` and the previous root is torn down here.
  const teardownRef = React.useRef<(() => void) | null>(null)

  return React.useCallback((root: HTMLDivElement | null) => {
    teardownRef.current?.()
    teardownRef.current = null
    if (!root) return

    let glide: { animation: Animation; copy: HTMLElement } | null = null
    const observer = new MutationObserver(records => {
      let from: Element | null = null
      let to: HTMLElement | null = null
      for (const record of records) {
        const item = record.target
        if (!(item instanceof HTMLElement) || !item.matches(MENU_ITEM_SELECTOR)) continue
        if (item.hasAttribute('data-active')) to = item
        else if (record.oldValue !== null) from = item
      }

      const timing = timingRef.current
      if (!timing || !from || !to || to.matches(':hover, :focus-visible')) return

      // A glide still in flight starts the next one from where its copy is now.
      const start = (glide?.copy ?? from).getBoundingClientRect()
      glide?.animation.cancel()
      const end = to.getBoundingClientRect()
      const host = to.parentElement
      // An item inside a closed group has no box to glide from or to.
      if (!host || !start.width || !start.height || !end.width || !end.height) return

      const fill = getComputedStyle(to, '::before')
      const copy = document.createElement('span')
      copy.setAttribute('aria-hidden', 'true')
      copy.style.cssText = `position:absolute;z-index:-1;pointer-events:none;transform-origin:0 0;border-radius:${fill.borderRadius};background-color:${fill.backgroundColor}`
      const animation = glideCopy(copy, start, to, timing)
      if (!animation) {
        copy.remove()
        return
      }
      to.setAttribute('data-sidebar-glide-target', '')
      const current = { animation, copy }
      glide = current
      const settle = () => {
        copy.remove()
        to.removeAttribute('data-sidebar-glide-target')
        if (glide === current) glide = null
      }
      animation.onfinish = settle
      animation.oncancel = settle
    })
    observer.observe(root, { subtree: true, attributeFilter: ['data-active'], attributeOldValue: true })

    teardownRef.current = () => {
      observer.disconnect()
      glide?.animation.cancel()
    }
  }, [])
}

/**
 * The library paints its hover surface through a React-mounted copy per item, so a fast pointer
 * sweep commits one render plus a forced layout for every item crossed. A single shared pill moved
 * with WAAPI keeps the same look without touching React per hover.
 */
function useHoverSurface(reduce: boolean) {
  const reduceRef = React.useRef(reduce)
  React.useLayoutEffect(() => {
    reduceRef.current = reduce
  })
  const teardownRef = React.useRef<(() => void) | null>(null)

  return React.useCallback((root: HTMLDivElement | null) => {
    teardownRef.current?.()
    teardownRef.current = null
    if (!root) return

    let surface: HTMLElement | null = null
    let glide: Animation | null = null
    let fade: Animation | null = null
    let hoverTarget: HTMLElement | null = null
    let current: HTMLElement | null = null
    let radiusOf = new WeakMap<HTMLElement, string>()

    const getRadius = (el: HTMLElement) => {
      let radius = radiusOf.get(el)
      if (radius === undefined) {
        radius = getComputedStyle(el).borderRadius
        radiusOf.set(el, radius)
      }
      return radius
    }

    const radiusObserver = new MutationObserver(() => {
      radiusOf = new WeakMap()
      if (surface && current?.isConnected) {
        surface.style.borderRadius = getRadius(current)
      }
    })
    radiusObserver.observe(document.documentElement, {
      attributeFilter: ['data-radius', 'data-navigation-style']
    })

    const clearHoverTarget = () => {
      hoverTarget?.removeAttribute('data-sidebar-hover-target')
      hoverTarget = null
    }

    const setHoverTarget = (to: HTMLElement) => {
      if (hoverTarget === to) return
      clearHoverTarget()
      to.setAttribute('data-sidebar-hover-target', '')
      hoverTarget = to
    }

    const glideTo = (to: HTMLElement) => {
      const host = to.parentElement
      if (!host) return
      const start = surface?.getBoundingClientRect()
      const end = to.getBoundingClientRect()
      if (!end.width || !end.height) return
      fade?.cancel()
      fade = null
      clearHoverTarget()
      if (!surface) {
        surface = document.createElement('span')
        surface.setAttribute('aria-hidden', 'true')
        surface.style.cssText =
          'position:absolute;z-index:-1;pointer-events:none;transform-origin:0 0;background-color:var(--sidebar-accent)'
      }
      surface.style.borderRadius = getRadius(to)
      surface.style.opacity = '1'
      glide?.cancel()
      const animation = glideCopy(
        surface,
        reduceRef.current ? null : (start ?? null),
        to,
        reduceRef.current ? null : { duration: 150, easing: 'cubic-bezier(0.2, 0, 0, 1)' }
      )
      glide = animation
      if (!animation) {
        setHoverTarget(to)
        return
      }
      const settle = () => {
        if (glide === animation && current === to) {
          setHoverTarget(to)
        }
      }
      animation.onfinish = settle
      animation.oncancel = settle
    }

    const fadeOut = (leaving: HTMLElement | null) => {
      glide?.cancel()
      glide = null
      clearHoverTarget()
      const el = surface
      if (!el) return
      // Active items keep their own ::before fill, so drop the hover pill immediately instead of fading over it.
      if (reduceRef.current || leaving?.hasAttribute('data-active')) {
        surface = null
        el.remove()
        return
      }
      fade?.cancel()
      fade = el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 100, fill: 'forwards' })
      fade.onfinish = () => {
        if (surface === el) surface = null
        el.remove()
      }
    }

    const over = (event: PointerEvent) => {
      const item = (event.target as Element).closest?.(MENU_ITEM_SELECTOR)
      if (!(item instanceof HTMLElement) || item.matches(DISABLED_ITEM_SELECTOR)) {
        if (current) {
          const prev = current
          current = null
          fadeOut(prev)
        }
        return
      }
      if (item === current) return
      current = item
      glideTo(item)
    }
    const out = (event: PointerEvent) => {
      const next = (event.relatedTarget as Element | null)?.closest?.(MENU_ITEM_SELECTOR)
      if (next && !next.matches(DISABLED_ITEM_SELECTOR)) return
      const prev = current
      current = null
      fadeOut(prev)
    }

    root.addEventListener('pointerover', over)
    root.addEventListener('pointerout', out)
    teardownRef.current = () => {
      radiusObserver.disconnect()
      root.removeEventListener('pointerover', over)
      root.removeEventListener('pointerout', out)
      clearHoverTarget()
      glide?.cancel()
      fade?.cancel()
      surface?.remove()
    }
  }, [])
}

/** The active glide follows no pointer, so it keeps the library tempo to stay visible. */
function SidebarHighlight(props: React.ComponentProps<typeof Highlight>) {
  const reduce = useShouldReduceMotion()
  const timing = toCssTiming(useTempoTransition(motionTokens.spring.highlight))
  const glideRef = useActiveItemGlide(reduce ? null : timing)
  const surfaceRef = useHoverSurface(reduce)
  const ref = React.useCallback(
    (node: HTMLDivElement | null) => {
      glideRef(node)
      surfaceRef(node)
    },
    [glideRef, surfaceRef]
  )

  return <Highlight animateOnHover={false} data-sidebar-hover-surface="" {...props} ref={ref} />
}
function SidebarContent({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <SidebarHighlight
      data-slot="sidebar-content"
      data-sidebar="content"
      className={cn(
        'no-scrollbar flex min-h-0 flex-1 flex-col gap-0 overflow-auto overscroll-contain group-data-[collapsible=icon]:overflow-x-hidden',
        className
      )}
      {...props}
    />
  )
}

function SidebarGroup({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <div
      data-slot="sidebar-group"
      data-sidebar="group"
      className={cn('relative flex w-full min-w-0 flex-col p-2', className)}
      {...props}
    />
  )
}

function SidebarGroupLabel({
  className,
  render,
  ...props
}: useRender.ComponentProps<'div'> & React.ComponentProps<'div'>) {
  return useRender({
    defaultTagName: 'div',
    props: mergeProps<'div'>(
      {
        className: cn(
          'flex h-8 shrink-0 items-center rounded-md px-2 text-xs font-medium text-sidebar-foreground/70 ring-sidebar-ring outline-hidden transition-[margin,opacity] duration-200 ease-linear group-data-[collapsible=icon]:-mt-8 group-data-[collapsible=icon]:opacity-0 focus-visible:ring-2 [&>svg]:size-4 [&>svg]:shrink-0',
          className
        )
      },
      props
    ),
    render,
    state: {
      slot: 'sidebar-group-label',
      sidebar: 'group-label'
    }
  })
}

function SidebarGroupAction({
  className,
  render,
  ...props
}: useRender.ComponentProps<'button'> & React.ComponentProps<'button'>) {
  return useRender({
    defaultTagName: 'button',
    props: mergeProps<'button'>(
      {
        className: cn(
          'absolute top-3.5 right-3 flex aspect-square w-5 items-center justify-center rounded-md p-0 text-sidebar-foreground ring-sidebar-ring outline-hidden transition-transform group-data-[collapsible=icon]:hidden after:absolute after:-inset-2 hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 md:after:hidden [&>svg]:size-4 [&>svg]:shrink-0',
          className
        )
      },
      props
    ),
    render,
    state: {
      slot: 'sidebar-group-action',
      sidebar: 'group-action'
    }
  })
}

function SidebarGroupContent({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <div
      data-slot="sidebar-group-content"
      data-sidebar="group-content"
      className={cn('w-full text-sm', className)}
      {...props}
    />
  )
}

function SidebarMenu({ className, ...props }: React.ComponentProps<'ul'>) {
  return (
    <ul
      data-slot="sidebar-menu"
      data-sidebar="menu"
      className={cn('flex w-full min-w-0 flex-col gap-0', className)}
      {...props}
    />
  )
}

function SidebarMenuItem({ className, ...props }: React.ComponentProps<'li'>) {
  return (
    <li
      data-slot="sidebar-menu-item"
      data-sidebar="menu-item"
      className={cn('group/menu-item relative isolate', className)}
      {...props}
    />
  )
}

const sidebarMenuButtonVariants = cva(
  'peer/menu-button group/menu-button relative isolate flex w-full items-center gap-2 overflow-hidden rounded-md p-2 text-left text-sm ring-sidebar-ring outline-hidden transition-[width,height,padding] group-has-data-[sidebar=menu-action]/menu-item:pr-8 group-data-[collapsible=icon]:size-8! group-data-[collapsible=icon]:p-2! hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 active:bg-sidebar-accent active:text-sidebar-accent-foreground disabled:pointer-events-none disabled:opacity-50 aria-disabled:pointer-events-none aria-disabled:opacity-50 data-open:hover:bg-sidebar-accent data-open:hover:text-sidebar-accent-foreground data-active:before:absolute data-active:before:inset-0 data-active:before:-z-10 data-active:before:rounded-md data-active:before:bg-sidebar-accent data-active:font-medium data-active:text-sidebar-accent-foreground [&_svg]:size-4 [&_svg]:shrink-0 [&>span:last-child]:truncate',
  {
    variants: {
      variant: {
        default: 'hover:bg-sidebar-accent hover:text-sidebar-accent-foreground',
        outline:
          'bg-background shadow-[0_0_0_1px_var(--sidebar-border)] hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:shadow-[0_0_0_1px_var(--sidebar-accent)]'
      },
      size: {
        default: 'h-8 text-sm',
        sm: 'h-7 text-xs',
        lg: 'h-12 text-sm group-data-[collapsible=icon]:p-0!'
      }
    },
    defaultVariants: {
      variant: 'default',
      size: 'default'
    }
  }
)

function SidebarMenuButton({
  render,
  isActive = false,
  variant = 'default',
  size = 'default',
  tooltip,
  className,
  ...props
}: useRender.ComponentProps<'button'> &
  React.ComponentProps<'button'> & {
    isActive?: boolean
    tooltip?: string | React.ComponentProps<typeof TooltipContent>
  } & VariantProps<typeof sidebarMenuButtonVariants>) {
  const { isMobile, state } = useSidebar()
  const comp = useRender({
    defaultTagName: 'button',
    props: mergeProps<'button'>(
      {
        className: cn(sidebarMenuButtonVariants({ variant, size }), className)
      },
      props
    ),
    render: !tooltip ? render : <TooltipTrigger render={render} />,
    state: {
      slot: 'sidebar-menu-button',
      sidebar: 'menu-button',
      size,
      active: isActive
    }
  })

  if (!tooltip) {
    return comp
  }

  if (typeof tooltip === 'string') {
    tooltip = {
      children: tooltip
    }
  }

  return (
    <Tooltip>
      {comp}
      <TooltipContent side="right" align="center" hidden={state !== 'collapsed' || isMobile} {...tooltip} />
    </Tooltip>
  )
}

function SidebarMenuAction({
  className,
  render,
  showOnHover = false,
  ...props
}: useRender.ComponentProps<'button'> &
  React.ComponentProps<'button'> & {
    showOnHover?: boolean
  }) {
  return useRender({
    defaultTagName: 'button',
    props: mergeProps<'button'>(
      {
        className: cn(
          'absolute top-1.5 right-1 flex aspect-square w-5 items-center justify-center rounded-md p-0 text-sidebar-foreground ring-sidebar-ring outline-hidden transition-transform group-data-[collapsible=icon]:hidden peer-hover/menu-button:text-sidebar-accent-foreground peer-data-[size=default]/menu-button:top-1.5 peer-data-[size=lg]/menu-button:top-2.5 peer-data-[size=sm]/menu-button:top-1 after:absolute after:-inset-2 hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 md:after:hidden [&>svg]:size-4 [&>svg]:shrink-0',
          showOnHover &&
            'group-focus-within/menu-item:opacity-100 group-hover/menu-item:opacity-100 peer-data-active/menu-button:text-sidebar-accent-foreground aria-expanded:opacity-100 md:opacity-0',
          className
        )
      },
      props
    ),
    render,
    state: {
      slot: 'sidebar-menu-action',
      sidebar: 'menu-action'
    }
  })
}

function SidebarMenuBadge({ className, ...props }: React.ComponentProps<'div'>) {
  return (
    <div
      data-slot="sidebar-menu-badge"
      data-sidebar="menu-badge"
      className={cn(
        'pointer-events-none absolute right-1 flex h-5 min-w-5 items-center justify-center rounded-md px-1 text-xs font-medium text-sidebar-foreground tabular-nums select-none group-data-[collapsible=icon]:hidden peer-hover/menu-button:text-sidebar-accent-foreground peer-data-[size=default]/menu-button:top-1.5 peer-data-[size=lg]/menu-button:top-2.5 peer-data-[size=sm]/menu-button:top-1 peer-data-active/menu-button:text-sidebar-accent-foreground',
        className
      )}
      {...props}
    />
  )
}

function SidebarMenuSkeleton({
  className,
  showIcon = false,
  ...props
}: React.ComponentProps<'div'> & {
  showIcon?: boolean
}) {
  // Random width between 50 to 90%.
  const [width] = React.useState(() => {
    return `${Math.floor(Math.random() * 40) + 50}%`
  })

  return (
    <div
      data-slot="sidebar-menu-skeleton"
      data-sidebar="menu-skeleton"
      className={cn('flex h-8 items-center gap-2 rounded-md px-2', className)}
      {...props}
    >
      {showIcon && <Skeleton className="size-4 rounded-md" data-sidebar="menu-skeleton-icon" />}
      <Skeleton
        className="h-4 max-w-(--skeleton-width) flex-1"
        data-sidebar="menu-skeleton-text"
        style={
          {
            '--skeleton-width': width
          } as React.CSSProperties
        }
      />
    </div>
  )
}

function SidebarMenuSub({ className, ...props }: React.ComponentProps<'ul'>) {
  return (
    <ul
      data-slot="sidebar-menu-sub"
      data-sidebar="menu-sub"
      className={cn(
        'mx-3.5 flex min-w-0 translate-x-px flex-col gap-1 border-l border-sidebar-border px-2.5 py-0.5 group-data-[collapsible=icon]:hidden',
        className
      )}
      {...props}
    />
  )
}

function SidebarMenuSubItem({ className, ...props }: React.ComponentProps<'li'>) {
  return (
    <li
      data-slot="sidebar-menu-sub-item"
      data-sidebar="menu-sub-item"
      className={cn('group/menu-sub-item relative isolate', className)}
      {...props}
    />
  )
}

function SidebarMenuSubButton({
  render,
  size = 'md',
  isActive = false,
  className,
  ...props
}: useRender.ComponentProps<'a'> &
  React.ComponentProps<'a'> & {
    size?: 'sm' | 'md'
    isActive?: boolean
  }) {
  return useRender({
    defaultTagName: 'a',
    props: mergeProps<'a'>(
      {
        className: cn(
          'relative isolate flex h-7 min-w-0 -translate-x-px items-center gap-2 overflow-hidden rounded-md px-2 text-sidebar-foreground ring-sidebar-ring outline-hidden group-data-[collapsible=icon]:hidden hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 active:bg-sidebar-accent active:text-sidebar-accent-foreground disabled:pointer-events-none disabled:opacity-50 aria-disabled:pointer-events-none aria-disabled:opacity-50 data-[size=md]:text-sm data-[size=sm]:text-xs data-active:text-sidebar-accent-foreground data-active:before:absolute data-active:before:inset-0 data-active:before:-z-10 data-active:before:rounded-md data-active:before:bg-sidebar-accent [&>span:last-child]:truncate [&>svg]:size-4 [&>svg]:shrink-0 [&>svg]:text-sidebar-accent-foreground',
          className
        )
      },
      props
    ),
    render,
    state: {
      slot: 'sidebar-menu-sub-button',
      sidebar: 'menu-sub-button',
      size,
      active: isActive
    }
  })
}

export {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupAction,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarHighlight,
  SidebarInput,
  SidebarInset,
  SidebarMenu,
  SidebarMenuAction,
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSkeleton,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
  SidebarProvider,
  SidebarRail,
  SidebarSeparator,
  SidebarTrigger,
  useSidebar
}
