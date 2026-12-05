import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { siGitee, siGithub, siWechat } from 'simple-icons'

import { SimpleIcon } from '@/components/simple-icon'
import { Button } from '@/components/ui/button'
import { socialAuthorize } from '@/lib/api/auth'
import { reportError } from '@/lib/http'

/** The source keys the backend accepts; `wechat_open` is the web (open-platform) variant. */
const PROVIDERS = [
  { id: 'wechat_open', label: 'WeChat', icon: siWechat },
  { id: 'github', label: 'GitHub', icon: siGithub },
  { id: 'gitee', label: 'Gitee', icon: siGitee }
] as const

export function OAuthButtons() {
  const { t } = useI18n()
  const [isPending, setIsPending] = React.useState(false)

  const start = async (source: string) => {
    setIsPending(true)

    try {
      const { authorizeUrl } = await socialAuthorize(source)

      if (!/^https?:\/\//i.test(authorizeUrl)) {
        throw new Error(t('login.invalidProvider'))
      }

      window.location.assign(authorizeUrl)
    } catch (error) {
      reportError(error, t('login.providerUnavailable'))
      setIsPending(false)
    }
  }

  return (
    <div className="grid grid-cols-3 gap-2">
      {PROVIDERS.map(provider => (
        <Button
          key={provider.id}
          type="button"
          variant="outline"
          disabled={isPending}
          onClick={() => void start(provider.id)}
        >
          <SimpleIcon icon={provider.icon} className="size-4" />
          {provider.id === 'wechat_open' ? t('login.wechat') : provider.label}
        </Button>
      ))}
    </div>
  )
}
