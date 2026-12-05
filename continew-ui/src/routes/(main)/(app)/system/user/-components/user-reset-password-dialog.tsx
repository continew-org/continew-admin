import { LocalFieldError } from '@/components/local-field-error'
import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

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
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useLastRecord } from '@/hooks/use-last-record'
import { resetUserPassword, userKeys, type UserResp } from '@/lib/api/user'
import { encryptByRsa } from '@/lib/crypto'
import { PASSWORD_PATTERN } from '@/lib/password'

import { userLabel } from './user-display'

const formSchema = z
  .object({
    newPassword: z.string().regex(PASSWORD_PATTERN, 'validation.userPasswordPolicy'),
    confirmPassword: z.string().min(1, 'validation.confirmPassword')
  })
  .refine(values => values.newPassword === values.confirmPassword, {
    message: 'validation.passwordConfirmation',
    path: ['confirmPassword']
  })

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = { newPassword: '', confirmPassword: '' }

interface UserResetPasswordDialogProps {
  /** The user whose password is being reset, or `null` before the first one is picked. */
  readonly user: UserResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function UserResetPasswordDialog({ user, open, onClose }: UserResetPasswordDialogProps) {
  const { t } = useI18n()
  const [isSubmitting, setIsSubmitting] = React.useState(false)

  // Keep the last user during the close animation, matching the delete dialog.
  const shownUser = useLastRecord(user)
  const shownLabel = userLabel(shownUser)

  // The form lives inside the dialog body and dies with it; clear the flag on open so a value left
  // over from the previous run cannot block the next close.
  React.useEffect(() => {
    if (open) {
      setIsSubmitting(false)
    }
  }, [open])

  return (
    <Dialog
      open={open}
      onOpenChange={nextOpen => {
        // Closing mid-save would leave the request in flight with no way to report it.
        if (!nextOpen && !isSubmitting) {
          onClose()
        }
      }}
    >
      <DialogContent>
        <DialogHeader>
          <div className="flex items-center gap-2">
            <KeyRound className="size-4" />
            <DialogTitle>{t('user.resetPassword')}</DialogTitle>
          </div>
          <DialogDescription>
            {shownUser ? t('user.resetNamed', { name: shownLabel }) : t('user.resetHint')}
          </DialogDescription>
        </DialogHeader>

        <ResetPasswordForm user={user} onClose={onClose} onSubmittingChange={setIsSubmitting} />
      </DialogContent>
    </Dialog>
  )
}

interface ResetPasswordFormProps {
  readonly user: UserResp | null
  readonly onClose: () => void
  readonly onSubmittingChange: (isSubmitting: boolean) => void
}

/** Mounted with the dialog body, so every opening starts from `EMPTY_FORM`. */
function ResetPasswordForm({ user, onClose, onSubmittingChange }: ResetPasswordFormProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      if (user === null) {
        return
      }

      let newPassword: string
      try {
        newPassword = encryptByRsa(value.newPassword)
      } catch {
        // Encryption happens locally, so the HTTP layer is not there to report it.
        toast.add({ title: translateNow('profile.encryptionFailed'), type: 'error' })
        return
      }

      try {
        await resetUserPassword(user.id, { newPassword })
      } catch {
        // The HTTP layer already reported the failure.
        return
      }

      onClose()
      // A reset moves `pwdResetTime`, which only the detail response carries, so that one
      // record is invalidated and the list is left alone.
      void queryClient.invalidateQueries({ queryKey: userKeys.detail(user.id) })
      toast.add({ title: translateNow('user.passwordReset'), type: 'success' })
    }
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  // The dialog shell owns the close guard, so it needs this flag while the body is mounted.
  React.useEffect(() => {
    onSubmittingChange(isSubmitting)
  }, [isSubmitting, onSubmittingChange])

  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the dialog does it here.
    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  return (
    <form
      ref={formRef}
      noValidate
      className="flex flex-col gap-4"
      onSubmit={event => {
        event.preventDefault()
        void submit()
      }}
    >
      <FieldGroup>
        <form.Field name="newPassword">
          {field => {
            const invalid = field.state.meta.errors.length > 0

            return (
              <Field data-invalid={invalid}>
                <FieldLabel htmlFor="user-password-new">{t('profile.newPassword')}</FieldLabel>
                <PasswordInput
                  id="user-password-new"
                  name="newPassword"
                  value={field.state.value}
                  onChange={event => field.handleChange(event.target.value)}
                  onBlur={field.handleBlur}
                  maxLength={32}
                  autoComplete="new-password"
                  placeholder={t('user.enterNewPassword')}
                  disabled={isSubmitting}
                  aria-invalid={invalid}
                />
                <FieldDescription>{t('validation.userPasswordPolicy')}</FieldDescription>
                <LocalFieldError errors={field.state.meta.errors} />
              </Field>
            )
          }}
        </form.Field>

        <form.Field name="confirmPassword">
          {field => {
            const invalid = field.state.meta.errors.length > 0

            return (
              <Field data-invalid={invalid}>
                <FieldLabel htmlFor="user-password-confirm">{t('user.confirmPassword')}</FieldLabel>
                <PasswordInput
                  id="user-password-confirm"
                  name="confirmPassword"
                  value={field.state.value}
                  onChange={event => field.handleChange(event.target.value)}
                  onBlur={field.handleBlur}
                  maxLength={32}
                  autoComplete="new-password"
                  placeholder={t('validation.confirmPassword')}
                  disabled={isSubmitting}
                  aria-invalid={invalid}
                />
                <LocalFieldError errors={field.state.meta.errors} />
              </Field>
            )
          }}
        </form.Field>
      </FieldGroup>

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
  )
}
