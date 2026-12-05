import { useShallow } from 'zustand/react/shallow'

import { useI18n } from '@/lib/i18n'
import {
  BREADCRUMB_STYLE_OPTIONS,
  HEADER_MENU_ALIGN_OPTIONS,
  NAVBAR_STYLE_OPTIONS,
  NAVIGATION_STYLE_OPTIONS,
  PREFERENCES_BUTTON_POSITION_OPTIONS,
  SIDEBAR_COLLAPSIBLE_VALUES,
  SIDEBAR_VARIANT_VALUES,
  TABBAR_STYLE_OPTIONS
} from '@/lib/preferences/layout'
import { usePreferencesStore } from '@/stores/preferences/preferences-provider'

import {
  PreferenceBlock,
  PreferenceNumber,
  PreferenceSegmented,
  PreferenceSwitch,
  PreferenceText
} from './preference-controls'
import {
  ContentModePicker,
  LayoutModePicker,
  RadiusPicker,
  SemanticColorFields,
  ThemeColorGrid,
  ThemeModePicker,
  TransitionPicker
} from './preference-pickers'

const SIDEBAR_VARIANT_LABELS = {
  inset: 'preferences.inset',
  sidebar: 'preferences.side',
  floating: 'preferences.floating'
} as const
const SIDEBAR_COLLAPSIBLE_LABELS = { icon: 'preferences.icon', offcanvas: 'preferences.drawer' } as const

export function AppearancePreferences() {
  const { t } = useI18n()
  const { dark, layout, semiDarkSidebar } = usePreferencesStore(
    useShallow(state => ({
      dark: state.resolvedThemeMode === 'dark',
      layout: state.values.layout,
      semiDarkSidebar: state.values.semi_dark_sidebar
    }))
  )
  const twoColumn = layout === 'sidebar-mixed-nav' || layout === 'header-mixed-nav'

  return (
    <>
      <PreferenceBlock title={t('preferences.theme')}>
        <ThemeModePicker />
        <PreferenceSwitch
          field="semi_dark_sidebar"
          label={t('preferences.darkSidebar')}
          disabled={dark || layout === 'header-nav' || layout === 'full-content'}
        />
        <PreferenceSwitch
          field="semi_dark_sidebar_sub"
          label={t('preferences.darkSubSidebar')}
          disabled={dark || !twoColumn || !semiDarkSidebar}
        />
        <PreferenceSwitch field="semi_dark_header" label={t('preferences.darkHeader')} disabled={dark} />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.palettes')}>
        <ThemeColorGrid />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.colors')}>
        <SemanticColorFields />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.radius')}>
        <RadiusPicker />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.font')}>
        <PreferenceNumber field="font_size" label={t('preferences.fontSize')} />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.other')}>
        <PreferenceSwitch field="color_weak_mode" label={t('preferences.colorWeak')} />
        <PreferenceSwitch field="color_gray_mode" label={t('preferences.gray')} />
      </PreferenceBlock>
    </>
  )
}

export function LayoutPreferences() {
  const { t } = useI18n()
  const v = usePreferencesStore(
    useShallow(state => ({
      layout: state.values.layout,
      contentLayout: state.values.content_layout,
      sidebarEnable: state.values.sidebar_enable,
      headerVisible: state.values.header_visible,
      tabbarEnable: state.values.tabbar_enable,
      breadcrumbEnable: state.values.breadcrumb_enable,
      footerEnable: state.values.footer_enable,
      transitionEnable: state.values.transition_enable,
      collapsible: state.values.sidebar_collapsible
    }))
  )
  const full = v.layout === 'full-content'
  const hasSidebar = !full && v.layout !== 'header-nav'
  const twoColumn = v.layout === 'sidebar-mixed-nav' || v.layout === 'header-mixed-nav'
  const hasHeaderMenu = ['header-nav', 'mixed-nav', 'header-mixed-nav'].includes(v.layout)
  const sidebarOff = !hasSidebar || !v.sidebarEnable
  // Mixed two-column never renders a breadcrumb (see base-layout).
  const noBreadcrumb = v.layout === 'header-mixed-nav'
  const breadcrumbOff = noBreadcrumb || !v.breadcrumbEnable

  return (
    <>
      <PreferenceBlock title={t('preferences.layout')}>
        <LayoutModePicker />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.content')}>
        <ContentModePicker />
        <PreferenceNumber
          field="content_compact_width"
          label={t('preferences.contentWidth')}
          disabled={v.contentLayout !== 'centered'}
        />
        <PreferenceNumber field="content_padding" label={t('preferences.padding')} />
      </PreferenceBlock>
      <PreferenceBlock title={t('shell.sidebar')}>
        <PreferenceSwitch field="sidebar_enable" label={t('preferences.showSidebar')} disabled={!hasSidebar} />
        <PreferenceSegmented
          field="sidebar_variant"
          label={t('preferences.style')}
          disabled={sidebarOff || twoColumn}
          options={SIDEBAR_VARIANT_VALUES.map(value => ({ value, labelKey: SIDEBAR_VARIANT_LABELS[value] }))}
        />
        <PreferenceSegmented
          field="sidebar_collapsible"
          label={t('preferences.collapseMode')}
          disabled={sidebarOff || twoColumn}
          options={SIDEBAR_COLLAPSIBLE_VALUES.map(value => ({ value, labelKey: SIDEBAR_COLLAPSIBLE_LABELS[value] }))}
        />
        <PreferenceSwitch
          field="sidebar_collapsed_button"
          label={t('preferences.showCollapse')}
          disabled={sidebarOff || twoColumn}
        />
        <PreferenceSwitch
          field="sidebar_expand_on_hover"
          label={t('preferences.hoverExpand')}
          hint={t('preferences.hoverHint')}
          disabled={sidebarOff || twoColumn || v.collapsible !== 'icon'}
        />
        <PreferenceSwitch
          field="sidebar_collapsed_show_title"
          label={t('preferences.collapsedTitles')}
          disabled={sidebarOff || twoColumn || v.collapsible !== 'icon'}
        />
        <PreferenceSwitch
          field="sidebar_draggable"
          label={t('preferences.resize')}
          disabled={sidebarOff || twoColumn}
        />
        <PreferenceSwitch
          field="sidebar_fixed_button"
          label={t('preferences.showPin')}
          disabled={sidebarOff || !twoColumn}
        />
        <PreferenceSwitch
          field="sidebar_auto_activate_child"
          label={t('preferences.autoChild')}
          hint={t('preferences.autoChildHint')}
          disabled={!twoColumn && v.layout !== 'mixed-nav'}
        />
        <PreferenceNumber field="sidebar_width" label={t('preferences.width')} disabled={sidebarOff} />
        <PreferenceNumber
          field="sidebar_mixed_width"
          label={t('preferences.primaryWidth')}
          disabled={sidebarOff || !twoColumn}
        />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.header')}>
        <PreferenceSwitch field="header_visible" label={t('preferences.showHeader')} disabled={full} />
        <PreferenceSegmented
          field="navbar_style"
          label={t('preferences.mode')}
          options={NAVBAR_STYLE_OPTIONS}
          disabled={full || !v.headerVisible}
        />
        <PreferenceSegmented
          field="header_menu_align"
          label={t('preferences.menuPosition')}
          options={HEADER_MENU_ALIGN_OPTIONS}
          disabled={!hasHeaderMenu || !v.headerVisible}
        />
        <PreferenceNumber field="header_height" label={t('preferences.height')} disabled={full || !v.headerVisible} />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.navigation')}>
        <PreferenceSegmented
          field="navigation_style"
          label={t('preferences.navStyle')}
          options={NAVIGATION_STYLE_OPTIONS}
          disabled={full}
        />
        <PreferenceSwitch
          field="navigation_split"
          label={t('preferences.split')}
          hint={t('preferences.splitHint')}
          disabled={v.layout !== 'mixed-nav'}
        />
        <PreferenceSwitch field="navigation_accordion" label={t('preferences.accordion')} disabled={!hasSidebar} />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.breadcrumb')}>
        <PreferenceSwitch
          field="breadcrumb_enable"
          label={t('preferences.showBreadcrumb')}
          disabled={full || noBreadcrumb || !v.headerVisible}
        />
        <PreferenceSwitch
          field="breadcrumb_hide_only_one"
          label={t('preferences.hideSingle')}
          disabled={breadcrumbOff}
        />
        <PreferenceSwitch
          field="breadcrumb_show_icon"
          label={t('preferences.breadcrumbIcons')}
          disabled={breadcrumbOff}
        />
        <PreferenceSwitch field="breadcrumb_show_home" label={t('preferences.homeButton')} disabled={breadcrumbOff} />
        <PreferenceSegmented
          field="breadcrumb_style"
          label={t('preferences.breadcrumbStyle')}
          options={BREADCRUMB_STYLE_OPTIONS}
          disabled={breadcrumbOff}
        />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.tabs')}>
        <PreferenceSwitch field="tabbar_enable" label={t('preferences.showTabs')} disabled={full} />
        <PreferenceSwitch field="tabbar_persist" label={t('preferences.persistTabs')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch
          field="tabbar_visit_history"
          label={t('preferences.visitHistory')}
          hint={t('preferences.visitHint')}
          disabled={!v.tabbarEnable}
        />
        <PreferenceNumber
          field="tabbar_max_count"
          label={t('preferences.maxTabs')}
          suffix={t('preferences.tabsUnit')}
          disabled={!v.tabbarEnable}
        />
        <PreferenceSwitch field="tabbar_draggable" label={t('preferences.dragTabs')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch field="tabbar_wheelable" label={t('preferences.scrollTabs')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch
          field="tabbar_middle_click_close"
          label={t('preferences.middleClose')}
          disabled={!v.tabbarEnable}
        />
        <PreferenceSwitch field="tabbar_show_icon" label={t('preferences.tabIcons')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch field="tabbar_show_more" label={t('preferences.more')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch field="tabbar_show_refresh" label={t('preferences.refresh')} disabled={!v.tabbarEnable} />
        <PreferenceSwitch field="tabbar_show_maximize" label={t('preferences.maximize')} disabled={!v.tabbarEnable} />
        <PreferenceSegmented
          field="tabbar_style"
          label={t('preferences.tabStyle')}
          options={TABBAR_STYLE_OPTIONS}
          disabled={!v.tabbarEnable}
        />
        <PreferenceNumber field="tabbar_height" label={t('preferences.height')} disabled={!v.tabbarEnable} />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.widgets')}>
        <PreferenceSwitch field="widget_global_search" label={t('preferences.enableSearch')} />
        <PreferenceSwitch field="widget_theme_toggle" label={t('preferences.enableTheme')} />
        <PreferenceSwitch field="widget_fullscreen" label={t('preferences.enableFullscreen')} />
        <PreferenceSwitch field="widget_notification" label={t('preferences.enableNotifications')} />
        <PreferenceSwitch field="widget_lock_screen" label={t('preferences.enableLock')} />
        <PreferenceSwitch field="widget_sidebar_toggle" label={t('preferences.enableSidebarToggle')} />
        <PreferenceSwitch field="widget_refresh" label={t('preferences.enableRefresh')} />
        <PreferenceSegmented
          field="app_preferences_button_position"
          label={t('preferences.buttonPosition')}
          options={PREFERENCES_BUTTON_POSITION_OPTIONS}
        />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.footer')}>
        <PreferenceSwitch
          field="footer_enable"
          label={t('preferences.showFooter')}
          hint={t('preferences.footerHint')}
          disabled={full}
        />
        <PreferenceSwitch
          field="footer_fixed"
          label={t('preferences.fixedFooter')}
          disabled={full || !v.footerEnable}
        />
      </PreferenceBlock>
      <PreferenceBlock title={t('preferences.animation')}>
        <PreferenceSwitch field="animation_enable" label={t('preferences.enableAnimation')} />
        <PreferenceSwitch field="transition_progress" label={t('preferences.progress')} />
        <PreferenceSwitch field="transition_loading" label={t('preferences.loading')} />
        <PreferenceSwitch field="transition_enable" label={t('preferences.transitions')} />
        {v.transitionEnable && <TransitionPicker />}
      </PreferenceBlock>
    </>
  )
}

export function ShortcutPreferences() {
  const { t } = useI18n()
  const enabled = usePreferencesStore(state => state.values.shortcut_enable)

  return (
    <PreferenceBlock title={t('preferences.global')}>
      <PreferenceSwitch field="shortcut_enable" label={t('preferences.shortcuts')} />
      <PreferenceSwitch
        field="shortcut_search"
        label={t('preferences.search')}
        hint="Ctrl / ⌘ + J"
        disabled={!enabled}
      />
      <PreferenceSwitch field="shortcut_logout" label={t('preferences.signOut')} hint="Alt + Q" disabled={!enabled} />
      <PreferenceSwitch field="shortcut_lock_screen" label={t('shell.lock')} hint="Alt + L" disabled={!enabled} />
      <PreferenceSwitch field="shortcut_escape" label={t('preferences.escape')} hint="Esc" disabled={!enabled} />
    </PreferenceBlock>
  )
}

export function GeneralPreferences() {
  const { t } = useI18n()
  const watermark = usePreferencesStore(state => state.values.app_watermark)

  return (
    <PreferenceBlock title={t('preferences.general')}>
      <PreferenceSwitch
        field="app_dynamic_title"
        label={t('preferences.dynamicTitle')}
        hint={t('preferences.titleHint')}
      />
      <PreferenceSwitch field="app_watermark" label={t('preferences.watermark')} />
      <PreferenceText
        field="app_watermark_content"
        label={t('preferences.watermarkText')}
        placeholder={t('preferences.watermarkHint')}
        disabled={!watermark}
      />
      <PreferenceSwitch field="app_enable_check_updates" label={t('preferences.checkUpdates')} />
      <PreferenceSwitch field="app_enable_copy_preferences" label={t('preferences.copyButton')} />
    </PreferenceBlock>
  )
}
