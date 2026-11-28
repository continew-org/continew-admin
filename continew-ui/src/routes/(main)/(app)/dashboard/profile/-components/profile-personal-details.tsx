import { useI18n } from '@/lib/i18n'
import { LockKeyhole } from 'lucide-react'

import { LanguageSwitcher } from '@/components/language-switcher'
import { Badge } from '@/components/ui/badge'

import type { ProfileRecord } from './profile-data'

export function PersonalDetails({ profile }: { profile: ProfileRecord }) {
  const { t } = useI18n()
  return (
    <>
      <div className="flex flex-col gap-2">
        <div className="flex items-center gap-2">
          <h2 className="font-heading text-base font-medium">{t('profile.personal')}</h2>
          <Badge className="rounded-sm" variant="outline">
            <LockKeyhole data-icon="inline-start" />
            {t('profile.private')}
          </Badge>
        </div>
        <dl className="grid gap-8 sm:grid-cols-2 xl:grid-cols-3 xl:gap-12">
          <div className="flex flex-col gap-1">
            <dt className="text-xs text-muted-foreground">{t('login.username')}</dt>
            <dd className="text-sm">{profile.preferredName}</dd>
          </div>
          <div className="flex flex-col gap-1">
            <dt className="text-xs text-muted-foreground">{t('profile.nickname')}</dt>
            <dd className="text-sm">{profile.legalName}</dd>
          </div>
          <div className="flex flex-col gap-1">
            <dt className="text-xs text-muted-foreground">{t('profile.email')}</dt>
            <dd className="text-sm">{profile.personalEmail}</dd>
          </div>
          <div className="flex flex-col gap-1">
            <dt className="text-xs text-muted-foreground">{t('profile.gender')}</dt>
            <dd className="text-sm">{profile.pronouns}</dd>
          </div>
          <div className="flex flex-col gap-1">
            <dt className="text-xs text-muted-foreground">{t('profile.phone')}</dt>
            <dd className="text-sm">{profile.workPhone}</dd>
          </div>
          <div className="flex flex-col items-start gap-1">
            <dt className="text-xs text-muted-foreground">{t('locale.label')}</dt>
            <dd>
              <LanguageSwitcher showName />
            </dd>
          </div>
        </dl>
      </div>
    </>
  )
}
