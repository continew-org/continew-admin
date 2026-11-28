import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useNavigate } from '@tanstack/react-router'
import { z } from 'zod'

import { t as currentMessage } from '@/lib/i18n/messages'
import { LocalFieldError } from '@/components/local-field-error'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Field, FieldContent, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useCaptcha } from '@/hooks/use-captcha'
import { useAuthStore } from '@/stores/auth/auth-provider'

import { CaptchaImage } from './captcha-image'
import { safeLocalHref } from '@/lib/route-access'
import { HOME_PATH } from '@/navigation/route-titles'

const DEFAULT_REDIRECT = HOME_PATH

const formSchema = z.object({
  tenantCode: z.string().optional(),
  username: z.string().min(1, { message: 'validation.username' }),
  password: z.string().min(1, { message: 'validation.password' }),
  captcha: z.string().optional(),
  remember: z.boolean().optional()
})

type LoginFormValues = z.infer<typeof formSchema>

const requiredCaptchaRule = z.string().min(1, 'validation.captcha')

export function LoginForm({ redirectTo }: { readonly redirectTo?: string }) {
  const { t } = useI18n()
  const navigate = useNavigate()
  const login = useAuthStore(state => state.login)
  const {
    captcha,
    isEnabled: isCaptchaEnabled,
    isExpired: isCaptchaExpired,
    isLoading: isCaptchaLoading,
    refresh: refreshCaptcha
  } = useCaptcha()
  const formRef = React.useRef<HTMLFormElement>(null)

  const defaults = React.useMemo<LoginFormValues>(
    () => ({
      tenantCode: '',
      username: 'admin',
      password: import.meta.env.VITE_PUBLIC_DEMO_PASSWORD ?? '',
      captcha: '',
      remember: true
    }),
    []
  )
  const form = useForm({
    defaultValues: defaults,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      try {
        await login({
          username: value.username,
          password: value.password,
          captcha: value.captcha || undefined,
          uuid: captcha?.uuid,
          persist: value.remember,
          tenantCode: value.tenantCode?.trim() || undefined
        })
      } catch (error) {
        // `login` is a silent request, so this form is the only place that reports the failure.
        // A captcha is single-use, so clear the typed one and fetch a fresh image as well.
        toast.add({
          title: error instanceof Error ? error.message : t('login.failure'),
          type: 'error'
        })
        form.setFieldValue('captcha', '')
        void refreshCaptcha()
        return
      }

      toast.add({ title: currentMessage('login.success'), type: 'success' })

      // `href` keeps any query string that was part of the requested URL.
      await navigate({ href: safeLocalHref(redirectTo, DEFAULT_REDIRECT), replace: true })
    }
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    // TanStack Form does not move focus to the first invalid control, so the form does it here.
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
      <FieldGroup className="gap-4">
        <form.Field name="tenantCode">
          {field => (
            <Field>
              <Input
                name="tenantCode"
                aria-label={t('login.tenantLabel')}
                type="text"
                value={field.state.value ?? ''}
                onChange={event => field.handleChange(event.target.value)}
                onBlur={field.handleBlur}
                placeholder={t('login.tenant')}
                autoComplete="off"
                disabled={isSubmitting}
              />
            </Field>
          )}
        </form.Field>

        <form.Field name="username" validators={{ onDynamic: formSchema.shape.username }}>
          {field => {
            const invalid = field.state.meta.errors.length > 0

            return (
              <Field data-invalid={invalid}>
                <Input
                  name="username"
                  aria-label={t('login.username')}
                  type="text"
                  value={field.state.value}
                  onChange={event => field.handleChange(event.target.value)}
                  onBlur={field.handleBlur}
                  placeholder={t('validation.username')}
                  autoComplete="username"
                  disabled={isSubmitting}
                  aria-invalid={invalid}
                  aria-describedby={invalid ? `${field.name}-error` : undefined}
                />
                <LocalFieldError id={`${field.name}-error`} errors={field.state.meta.errors} />
              </Field>
            )
          }}
        </form.Field>

        <form.Field name="password" validators={{ onDynamic: formSchema.shape.password }}>
          {field => {
            const invalid = field.state.meta.errors.length > 0

            return (
              <Field data-invalid={invalid}>
                <Input
                  name="password"
                  aria-label={t('login.password')}
                  type="password"
                  value={field.state.value}
                  onChange={event => field.handleChange(event.target.value)}
                  onBlur={field.handleBlur}
                  placeholder={t('validation.password')}
                  autoComplete="current-password"
                  disabled={isSubmitting}
                  aria-invalid={invalid}
                  aria-describedby={invalid ? `${field.name}-error` : undefined}
                />
                <LocalFieldError id={`${field.name}-error`} errors={field.state.meta.errors} />
              </Field>
            )
          }}
        </form.Field>

        {isCaptchaEnabled && (
          <form.Field name="captcha" validators={{ onDynamic: requiredCaptchaRule }}>
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field data-invalid={invalid}>
                  <div className="flex gap-2">
                    <Input
                      name="captcha"
                      aria-label={t('login.captcha')}
                      type="text"
                      value={field.state.value}
                      onChange={event => field.handleChange(event.target.value)}
                      onBlur={field.handleBlur}
                      placeholder={t('validation.captcha')}
                      autoComplete="off"
                      className="min-w-0 flex-1"
                      disabled={isSubmitting}
                      aria-invalid={invalid}
                      aria-describedby={invalid ? `${field.name}-error` : undefined}
                    />
                    <CaptchaImage
                      img={captcha?.img}
                      isExpired={isCaptchaExpired}
                      isLoading={isCaptchaLoading}
                      onRefresh={refreshCaptcha}
                    />
                  </div>
                  <LocalFieldError id={`${field.name}-error`} errors={field.state.meta.errors} />
                </Field>
              )
            }}
          </form.Field>
        )}

        <form.Field name="remember">
          {field => (
            <Field orientation="horizontal">
              <Checkbox
                id="login-remember"
                name="remember"
                checked={field.state.value}
                onCheckedChange={checked => field.handleChange(Boolean(checked))}
                disabled={isSubmitting}
              />
              <FieldContent>
                <FieldLabel htmlFor="login-remember" className="font-normal">
                  {t('login.remember')}
                </FieldLabel>
              </FieldContent>
            </Field>
          )}
        </form.Field>
      </FieldGroup>

      <Button className="w-full" type="submit" disabled={isSubmitting}>
        {isSubmitting ? (
          <>
            <Spinner />
            {t('login.submitting')}
          </>
        ) : (
          t('login.submit')
        )}
      </Button>
    </form>
  )
}
