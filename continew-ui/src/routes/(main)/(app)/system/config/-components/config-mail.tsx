import * as React from 'react'

import { Eye, EyeOff } from 'lucide-react'
import { z } from 'zod'

import { RequiredMark } from '@/components/required-mark'
import { Field, FieldContent, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { InputGroupButton } from '@/components/ui/input-group'
import { useI18n } from '@/lib/i18n'
import { usePermission } from '@/hooks/use-permission'

import { ConfigPanelHeader } from './config-panel-header'
import { ConfigPanelError, ConfigPanelSkeleton } from './config-panel-states'
import { ConfigResetDialog } from './config-reset-dialog'
import { SwitchField } from './switch-field'
import { TextField } from './text-field'
import { type OptionMap, useOptionForm } from './use-option-form'

const nonBlank = (message: string) => z.string().trim().min(1, message)

const port = (emptyMessage: string, invalidMessage: string) =>
  z.string().superRefine((value, ctx) => {
    const text = value.trim()
    if (!text) {
      ctx.addIssue({ code: 'custom', message: emptyMessage })
      return
    }
    if (!/^\d+$/.test(text)) {
      ctx.addIssue({ code: 'custom', message: invalidMessage })
    }
  })

const schema = z.object({
  MAIL_PROTOCOL: z.string(),
  MAIL_HOST: nonBlank('validation.mailHost'),
  MAIL_PORT: port('validation.mailPort', 'validation.mailPortDigits'),
  MAIL_USERNAME: nonBlank('validation.mailFrom'),
  MAIL_PASSWORD: nonBlank('validation.mailPassword'),
  MAIL_SSL_ENABLED: z.number().int().min(0).max(1),
  MAIL_SSL_PORT: port('validation.mailSslPort', 'validation.mailSslPortDigits')
})

type MailFormState = z.infer<typeof schema>

function toForm(optionMap: OptionMap): MailFormState {
  return {
    MAIL_PROTOCOL: optionMap.MAIL_PROTOCOL?.value || 'smtp',
    MAIL_HOST: optionMap.MAIL_HOST?.value || '',
    MAIL_PORT: optionMap.MAIL_PORT?.value || '465',
    MAIL_USERNAME: optionMap.MAIL_USERNAME?.value || '',
    MAIL_PASSWORD: optionMap.MAIL_PASSWORD?.value || '',
    MAIL_SSL_ENABLED: Number.parseInt(optionMap.MAIL_SSL_ENABLED?.value || '1', 10),
    MAIL_SSL_PORT: optionMap.MAIL_SSL_PORT?.value || '465'
  }
}

const isRequired = (field: keyof MailFormState) => !schema.shape[field].safeParse('').success

export function ConfigMail() {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canUpdate = hasPermission('system:mailConfig:update')

  const [showPassword, setShowPassword] = React.useState(false)

  const {
    form,
    formProps,
    optionMap,
    isLoading,
    isError,
    refetch,
    isSubmitting,
    isEdit,
    setIsEdit,
    cancelEdit,
    resetForm,
    resetToDefault,
    isResetting,
    resetDialogOpen,
    setResetDialogOpen
  } = useOptionForm({ category: 'MAIL', toForm, schema })

  if (isLoading) {
    return <ConfigPanelSkeleton fields={4} />
  }

  if (isError) {
    return <ConfigPanelError onRetry={() => void refetch()} />
  }

  return (
    <form {...formProps} className="flex flex-col gap-6">
      <ConfigPanelHeader
        title={t('config.mailService')}
        description={t('config.mailDescription')}
        canUpdate={canUpdate}
        isEdit={isEdit}
        isSubmitting={isSubmitting}
        onEdit={() => setIsEdit(true)}
        onResetDefault={() => setResetDialogOpen(true)}
        onResetForm={resetForm}
        onCancel={cancelEdit}
      />

      <div className="flex flex-col gap-6">
        <div className="grid grid-cols-1 items-start gap-6 sm:grid-cols-2">
          <form.Field name="MAIL_PROTOCOL" validators={{ onSubmit: schema.shape.MAIL_PROTOCOL }}>
            {field => (
              <Field>
                <FieldContent>
                  <FieldLabel>
                    {optionMap.MAIL_PROTOCOL?.name}
                    {isRequired('MAIL_PROTOCOL') && <RequiredMark />}
                  </FieldLabel>
                  <FieldDescription>{optionMap.MAIL_PROTOCOL?.description}</FieldDescription>
                </FieldContent>
                <Input value={field.state.value.toUpperCase()} disabled />
              </Field>
            )}
          </form.Field>

          <form.Field name="MAIL_HOST" validators={{ onSubmit: schema.shape.MAIL_HOST }}>
            {field => (
              <TextField
                field={field}
                label={optionMap.MAIL_HOST?.name}
                description={optionMap.MAIL_HOST?.description}
                placeholder={t('validation.mailHost')}
                required={isRequired('MAIL_HOST')}
                disabled={!isEdit}
              />
            )}
          </form.Field>

          <form.Field name="MAIL_PORT" validators={{ onSubmit: schema.shape.MAIL_PORT }}>
            {field => (
              <TextField
                field={field}
                label={optionMap.MAIL_PORT?.name}
                description={optionMap.MAIL_PORT?.description}
                placeholder={t('validation.mailPort')}
                type="number"
                min={0}
                required={isRequired('MAIL_PORT')}
                disabled={!isEdit}
              />
            )}
          </form.Field>

          <form.Field name="MAIL_USERNAME" validators={{ onSubmit: schema.shape.MAIL_USERNAME }}>
            {field => (
              <TextField
                field={field}
                label={optionMap.MAIL_USERNAME?.name}
                description={optionMap.MAIL_USERNAME?.description}
                placeholder={t('validation.mailFrom')}
                required={isRequired('MAIL_USERNAME')}
                disabled={!isEdit}
              />
            )}
          </form.Field>

          <form.Field name="MAIL_PASSWORD" validators={{ onSubmit: schema.shape.MAIL_PASSWORD }}>
            {field => (
              <TextField
                field={field}
                label={optionMap.MAIL_PASSWORD?.name}
                description={optionMap.MAIL_PASSWORD?.description}
                placeholder={t('config.mailAuthCode')}
                type={showPassword ? 'text' : 'password'}
                required={isRequired('MAIL_PASSWORD')}
                disabled={!isEdit}
                addonEnd={
                  <InputGroupButton size="icon-xs" onClick={() => setShowPassword(prev => !prev)} tabIndex={-1}>
                    {showPassword ? <EyeOff /> : <Eye />}
                  </InputGroupButton>
                }
              />
            )}
          </form.Field>

          <form.Subscribe selector={state => state.values.MAIL_SSL_ENABLED === 1}>
            {sslEnabled =>
              sslEnabled && (
                <form.Field name="MAIL_SSL_PORT" validators={{ onSubmit: schema.shape.MAIL_SSL_PORT }}>
                  {field => (
                    <TextField
                      field={field}
                      label={optionMap.MAIL_SSL_PORT?.name}
                      description={optionMap.MAIL_SSL_PORT?.description}
                      placeholder={t('config.mailSslServerPort')}
                      type="number"
                      min={0}
                      required={isRequired('MAIL_SSL_PORT')}
                      disabled={!isEdit}
                    />
                  )}
                </form.Field>
              )
            }
          </form.Subscribe>
        </div>

        <form.Field name="MAIL_SSL_ENABLED" validators={{ onSubmit: schema.shape.MAIL_SSL_ENABLED }}>
          {field => (
            <SwitchField
              field={field}
              label={optionMap.MAIL_SSL_ENABLED?.name}
              description={optionMap.MAIL_SSL_ENABLED?.description}
              disabled={!isEdit}
            />
          )}
        </form.Field>
      </div>

      <ConfigResetDialog
        open={resetDialogOpen}
        onOpenChange={setResetDialogOpen}
        onConfirm={resetToDefault}
        isResetting={isResetting}
        description={t('config.resetMail')}
      />
    </form>
  )
}
