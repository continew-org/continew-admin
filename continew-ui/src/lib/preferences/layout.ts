// Sidebar Variant
const SIDEBAR_VARIANT_OPTIONS = [
  { label: 'Sidebar', value: 'sidebar' },
  { label: 'Inset', value: 'inset' },
  { label: 'Floating', value: 'floating' }
] as const
export const SIDEBAR_VARIANT_VALUES = SIDEBAR_VARIANT_OPTIONS.map(v => v.value)
export type SidebarVariant = (typeof SIDEBAR_VARIANT_VALUES)[number]

// Sidebar Collapsible
const SIDEBAR_COLLAPSIBLE_OPTIONS = [
  { label: 'Icon', value: 'icon' },
  { label: 'Offcanvas', value: 'offcanvas' }
] as const
export const SIDEBAR_COLLAPSIBLE_VALUES = SIDEBAR_COLLAPSIBLE_OPTIONS.map(v => v.value)
export type SidebarCollapsible = (typeof SIDEBAR_COLLAPSIBLE_VALUES)[number]

// Content Layout
const CONTENT_LAYOUT_OPTIONS = [
  { label: 'Centered', value: 'centered' },
  { label: 'Full Width', value: 'full-width' }
] as const
export const CONTENT_LAYOUT_VALUES = CONTENT_LAYOUT_OPTIONS.map(v => v.value)
export type ContentLayout = (typeof CONTENT_LAYOUT_VALUES)[number]

// Navbar Style: sticky, scroll, auto (hide once scrolled past the header), auto-scroll (hide while scrolling down)
export const NAVBAR_STYLE_OPTIONS = [
  { labelKey: 'preferences.sticky', value: 'sticky' },
  { labelKey: 'preferences.scroll', value: 'scroll' },
  { labelKey: 'preferences.autoHide', value: 'auto' },
  { labelKey: 'preferences.hideDown', value: 'auto-scroll' }
] as const
export const NAVBAR_STYLE_VALUES = NAVBAR_STYLE_OPTIONS.map(v => v.value)
export type NavbarStyle = (typeof NAVBAR_STYLE_VALUES)[number]

// Radius, as a share of the default corner token: 0 squares everything, 1 keeps the design default.
export const RADIUS_OPTIONS = [
  { label: '0', value: '0' },
  { label: '25%', value: '0.25' },
  { label: '50%', value: '0.5' },
  { label: '75%', value: '0.75' },
  { label: '100%', value: '1' }
] as const
export const RADIUS_VALUES = RADIUS_OPTIONS.map(v => v.value)
export type Radius = (typeof RADIUS_VALUES)[number]

// Layout mode
export const LAYOUT_MODE_OPTIONS = [
  { labelKey: 'preferences.classic', value: 'sidebar-tree-nav', descriptionKey: 'preferences.classicHint' },
  { labelKey: 'preferences.vertical', value: 'sidebar-nav', descriptionKey: 'preferences.verticalHint' },
  { labelKey: 'preferences.twoColumns', value: 'sidebar-mixed-nav', descriptionKey: 'preferences.twoColumnsHint' },
  { labelKey: 'preferences.horizontal', value: 'header-nav', descriptionKey: 'preferences.horizontalHint' },
  { labelKey: 'preferences.sidebarNav', value: 'header-sidebar-nav', descriptionKey: 'preferences.sidebarNavHint' },
  { labelKey: 'preferences.mixedVertical', value: 'mixed-nav', descriptionKey: 'preferences.mixedVerticalHint' },
  { labelKey: 'preferences.mixedColumns', value: 'header-mixed-nav', descriptionKey: 'preferences.mixedColumnsHint' },
  { labelKey: 'preferences.contentOnly', value: 'full-content', descriptionKey: 'preferences.contentOnlyHint' }
] as const
export const LAYOUT_MODE_VALUES = LAYOUT_MODE_OPTIONS.map(v => v.value)
export type LayoutMode = (typeof LAYOUT_MODE_VALUES)[number]

export const HEADER_MENU_ALIGN_OPTIONS = [
  { labelKey: 'preferences.left', value: 'start' },
  { labelKey: 'preferences.center', value: 'center' },
  { labelKey: 'preferences.right', value: 'end' }
] as const
export const HEADER_MENU_ALIGN_VALUES = HEADER_MENU_ALIGN_OPTIONS.map(v => v.value)

export const BREADCRUMB_STYLE_OPTIONS = [
  { labelKey: 'preferences.normal', value: 'normal' },
  { labelKey: 'preferences.background', value: 'background' }
] as const
export const BREADCRUMB_STYLE_VALUES = BREADCRUMB_STYLE_OPTIONS.map(v => v.value)

export const NAVIGATION_STYLE_OPTIONS = [
  { labelKey: 'preferences.rounded', value: 'rounded' },
  { labelKey: 'preferences.plain', value: 'plain' }
] as const
export const NAVIGATION_STYLE_VALUES = NAVIGATION_STYLE_OPTIONS.map(v => v.value)

export const TABBAR_STYLE_OPTIONS = [
  { labelKey: 'preferences.chrome', value: 'chrome' },
  { labelKey: 'preferences.plain', value: 'plain' },
  { labelKey: 'preferences.card', value: 'card' },
  { labelKey: 'preferences.brisk', value: 'brisk' }
] as const
export const TABBAR_STYLE_VALUES = TABBAR_STYLE_OPTIONS.map(v => v.value)
export type TabbarStyle = (typeof TABBAR_STYLE_VALUES)[number]

export const TRANSITION_NAME_OPTIONS = [
  { labelKey: 'preferences.fade', value: 'fade' },
  { labelKey: 'preferences.slide', value: 'fade-slide' },
  { labelKey: 'preferences.rise', value: 'fade-up' },
  { labelKey: 'preferences.sink', value: 'fade-down' },
  { labelKey: 'preferences.shake', value: 'fade-shake' }
] as const
export const TRANSITION_NAME_VALUES = TRANSITION_NAME_OPTIONS.map(v => v.value)
export type TransitionName = (typeof TRANSITION_NAME_VALUES)[number]

export const PREFERENCES_BUTTON_POSITION_OPTIONS = [
  { labelKey: 'preferences.auto', value: 'auto' },
  { labelKey: 'preferences.header', value: 'header' },
  { labelKey: 'preferences.fixed', value: 'fixed' },
  { labelKey: 'shell.userMenu', value: 'user-dropdown' }
] as const
export const PREFERENCES_BUTTON_POSITION_VALUES = PREFERENCES_BUTTON_POSITION_OPTIONS.map(v => v.value)
