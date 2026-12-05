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

export function LanguageItems({ anonymous = false }: { anonymous?: boolean }) {
  const { locale, saving, t } = useI18n()
  return (
    <DropdownMenuRadioGroup
      aria-label={t('locale.label')}
      value={locale}
      onValueChange={value => {
        const next = normalizeLocale(value)
        if (next && !saving) void chooseLanguage(next, anonymous)
      }}
    >
      {LOCALES.map(tag => (
        <DropdownMenuRadioItem key={tag} lang={tag} value={tag} closeOnClick disabled={saving}>
          {LOCALE_NAMES[tag]}
        </DropdownMenuRadioItem>
      ))}
    </DropdownMenuRadioGroup>
  )
}

/** Both triggers stay focusable while waiting; radio selection changes only after confirmation. */
export function LanguageSwitcher({
  showName = false,
  anonymous = false,
  className
}: {
  showName?: boolean
  anonymous?: boolean
  className?: string
}) {
  const { locale, saving, t } = useI18n()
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
            aria-busy={saving}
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
        <LanguageItems anonymous={anonymous} />
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
