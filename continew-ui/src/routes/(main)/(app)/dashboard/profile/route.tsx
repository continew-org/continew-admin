import { useI18n } from '@/lib/i18n'
import { createFileRoute } from '@tanstack/react-router'

import { Separator } from '@/components/ui/separator'
import { Tabs, TabsContent, TabsIndicator, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useAuthStore } from '@/stores/auth/auth-provider'

import { PasswordForm } from './-components/password-form'
import { ProfileHeader } from './-components/profile-header'
import { ProfileOverview } from './-components/profile-overview'
import { PersonalDetails } from './-components/profile-personal-details'
import { toProfileRecord } from './-components/profile-record'
import { ProfileStatusSidebar } from './-components/profile-status-sidebar'
import { SessionDevices } from './-components/session-devices'

export const Route = createFileRoute('/(main)/(app)/dashboard/profile')({
  component: Page
})

function Page() {
  const { t, locale } = useI18n()
  const user = useAuthStore(state => state.user)
  const profile = toProfileRecord(user, locale)

  return (
    <div className="flex flex-col gap-4 pb-4" data-content-padding="false">
      <ProfileHeader profile={profile} />

      <Tabs className="min-h-0 flex-1 gap-0" defaultValue="overview">
        <div className="touch-pan-x scrollbar-none overflow-x-auto overscroll-x-contain border-y">
          <TabsList
            className="w-max min-w-full justify-start gap-4 px-4 *:data-[slot=tabs-trigger]:flex-none"
            variant="line"
          >
            <TabsTrigger value="overview" className="gap-2 after:hidden">
              {t('profile.overview')}
            </TabsTrigger>
            <TabsTrigger value="personal" className="gap-2 after:hidden">
              {t('profile.personal')}
            </TabsTrigger>
            <TabsTrigger value="security" className="gap-2 after:hidden">
              {t('profile.security')}
            </TabsTrigger>
            <TabsIndicator />
          </TabsList>
        </div>

        <div className="px-4 md:px-6">
          <TabsContent value="overview">
            <div className="grid lg:grid-cols-[minmax(0,1fr)_auto_18rem]">
              <div className="py-4 lg:pr-6">
                <ProfileOverview profile={profile} />
              </div>
              <Separator className="hidden lg:block" orientation="vertical" />
              <div className="py-4 lg:pl-6">
                <ProfileStatusSidebar />
              </div>
            </div>
          </TabsContent>

          <TabsContent className="py-4" value="personal">
            <PersonalDetails profile={profile} />
          </TabsContent>

          <TabsContent className="py-4" value="security">
            <div className="grid gap-8 xl:grid-cols-[minmax(0,24rem)_minmax(0,1fr)]">
              <div>
                <h2 className="font-heading text-base font-medium">{t('profile.password')}</h2>
                <p className="mt-1 mb-4 text-sm text-muted-foreground">{t('profile.passwordHelp')}</p>
                <PasswordForm />
              </div>
              <SessionDevices />
            </div>
          </TabsContent>
        </div>
      </Tabs>
    </div>
  )
}
