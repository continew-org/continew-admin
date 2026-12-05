import * as React from 'react'

import { KeyRound } from 'lucide-react'

import { PasswordInput } from '@/components/password-input'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import { updateTenantAdminPassword, type TenantResp } from '@/lib/api/tenant'
import { encryptByRsa } from '@/lib/crypto'
import { PASSWORD_HINT_KEY, PASSWORD_PATTERN } from '@/lib/password'

interface TenantAdminPasswordDialogProps {
  readonly tenant: TenantResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function TenantAdminPasswordDialog({ tenant, open, onClose }: TenantAdminPasswordDialogProps) {
  const { t } = useI18n()
  const [password, setPassword] = React.useState('')
  const [invalidPassword, setInvalidPassword] = React.useState(false)
  const [isSubmitting, setIsSubmitting] = React.useState(false)
  const shownTenant = useLastRecord(tenant)

  React.useEffect(() => {
    if (open) {
      setPassword('')
      setInvalidPassword(false)
    }
  }, [open])

  const submit = async () => {
    if (!tenant) {
      return
    }

    if (!PASSWORD_PATTERN.test(password)) {
      setInvalidPassword(true)
      return
    }

    let encrypted: string
    try {
      encrypted = encryptByRsa(password)
    } catch {
      toast.add({ title: translateNow('profile.encryptionFailed'), type: 'error' })
      return
    }

    setIsSubmitting(true)

    try {
      await updateTenantAdminPassword(tenant.id, { password: encrypted })
      toast.add({ title: translateNow('crud.updated'), type: 'success' })
      onClose()
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={nextOpen => {
        if (!nextOpen && !isSubmitting) {
          onClose()
        }
      }}
    >
      <DialogContent className="max-w-md">
        <DialogHeader>
          <div className="flex items-center gap-2">
            <KeyRound className="size-4" />
            <DialogTitle>{t('tenant.adminPassword')}</DialogTitle>
          </div>
          <DialogDescription>
            {shownTenant
              ? t('tenant.changePasswordFor', { tenant: shownTenant.name, admin: shownTenant.adminUsername })
              : t('tenant.changePassword')}
          </DialogDescription>
        </DialogHeader>

        <form
          noValidate
          className="flex flex-col gap-4"
          onSubmit={event => {
            event.preventDefault()
            void submit()
          }}
        >
          <Field className="gap-1.5" data-invalid={invalidPassword}>
            <FieldLabel>{t('profile.newPassword')}</FieldLabel>
            <PasswordInput
              value={password}
              onChange={event => {
                setPassword(event.target.value)
                setInvalidPassword(false)
              }}
              maxLength={32}
              placeholder={t('user.enterNewPassword')}
              autoComplete="new-password"
              disabled={isSubmitting}
              aria-invalid={invalidPassword}
            />
            {invalidPassword ? (
              <FieldError>{t(PASSWORD_HINT_KEY)}</FieldError>
            ) : (
              <FieldDescription>{t(PASSWORD_HINT_KEY)}</FieldDescription>
            )}
          </Field>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              {t('crud.cancel')}
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  {t('crud.saving')}
                </>
              ) : (
                t('crud.save')
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
