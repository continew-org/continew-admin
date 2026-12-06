import { ChevronDown, Languages } from 'lucide-react'

import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuTrigger
} from '@/components/ui/dropdown-menu'
import { useI18n } from '@/lib/i18n'
import { LOCALES, LOCALE_NAMES, normalizeLocale } from '@/lib/i18n/locale'
import { chooseLanguage } from '@/stores/auth/choose-language'

export function LanguageItems() {
  const { locale, t } = useI18n()
  return (
    <DropdownMenuRadioGroup
      aria-label={t('locale.label')}
      value={locale}
      onValueChange={value => {
        const next = normalizeLocale(value)
        if (next) chooseLanguage(next)
      }}
    >
      {LOCALES.map(tag => (
        <DropdownMenuRadioItem key={tag} lang={tag} value={tag} closeOnClick>
          {LOCALE_NAMES[tag]}
        </DropdownMenuRadioItem>
      ))}
    </DropdownMenuRadioGroup>
  )
}

export function LanguageSwitcher({ showName = false, className }: { showName?: boolean; className?: string }) {
  const { locale, t } = useI18n()
  const label = t('locale.change', { name: LOCALE_NAMES[locale] })
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={
          <Button
            type="button"
            variant={showName ? 'outline' : 'ghost'}
            size={showName ? 'sm' : 'icon-sm'}
            className={className}
            aria-label={label}
            title={label}
          />
        }
      >
        <Languages aria-hidden className="size-4" />
        {showName && (
          <>
            <span lang={locale}>{LOCALE_NAMES[locale]}</span>
            <ChevronDown aria-hidden />
          </>
        )}
      </DropdownMenuTrigger>
      <DropdownMenuContent align={showName ? 'start' : 'end'} className="w-auto min-w-36">
        <LanguageItems />
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
