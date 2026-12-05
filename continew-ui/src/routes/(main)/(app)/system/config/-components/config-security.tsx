import { z } from 'zod'

import { InputGroupText } from '@/components/ui/input-group'
import { useI18n } from '@/lib/i18n'
import { usePermission } from '@/hooks/use-permission'

import { ConfigPanelHeader } from './config-panel-header'
import { ConfigPanelError, ConfigPanelSkeleton } from './config-panel-states'
import { ConfigResetDialog } from './config-reset-dialog'
import { SwitchField } from './switch-field'
import { TextField } from './text-field'
import { type OptionMap, useOptionForm } from './use-option-form'

const ranged = ({ min, max }: { min: number; max: number }) =>
  z.string().superRefine((value, ctx) => {
    const text = value.trim()
    if (!text) {
      ctx.addIssue({ code: 'custom', message: 'config.enterField' })
      return
    }
    if (!/^\d+$/.test(text)) {
      ctx.addIssue({ code: 'custom', message: 'config.fieldDigits' })
      return
    }
    const parsed = Number(text)
    if (parsed < min || parsed > max) {
      ctx.addIssue({ code: 'custom', message: 'config.fieldRange' })
    }
  })

const policyFields = {
  PASSWORD_ERROR_LOCK_COUNT: { labelKey: 'config.lockAttempts', unitKey: 'config.attempts', min: 0, max: 10 },
  PASSWORD_ERROR_LOCK_MINUTES: { labelKey: 'config.lockDuration', unitKey: 'config.minutes', min: 1, max: 1440 },
  PASSWORD_EXPIRATION_DAYS: { labelKey: 'config.passwordLifetime', unitKey: 'config.days', min: 0, max: 999 },
  PASSWORD_EXPIRATION_WARNING_DAYS: { labelKey: 'config.expiryWarning', unitKey: 'config.days', min: 0, max: 998 },
  PASSWORD_REPETITION_TIMES: { labelKey: 'config.historyLength', unitKey: 'config.passwords', min: 3, max: 32 },
  PASSWORD_MIN_LENGTH: { labelKey: 'config.passwordLength', unitKey: 'config.characters', min: 8, max: 32 }
} as const

const fields = z.object({
  PASSWORD_ERROR_LOCK_COUNT: ranged(policyFields.PASSWORD_ERROR_LOCK_COUNT),
  PASSWORD_ERROR_LOCK_MINUTES: ranged(policyFields.PASSWORD_ERROR_LOCK_MINUTES),
  PASSWORD_EXPIRATION_DAYS: ranged(policyFields.PASSWORD_EXPIRATION_DAYS),
  PASSWORD_EXPIRATION_WARNING_DAYS: ranged(policyFields.PASSWORD_EXPIRATION_WARNING_DAYS),
  PASSWORD_REPETITION_TIMES: ranged(policyFields.PASSWORD_REPETITION_TIMES),
  PASSWORD_MIN_LENGTH: ranged(policyFields.PASSWORD_MIN_LENGTH),
  PASSWORD_ALLOW_CONTAIN_USERNAME: z.number().int().min(0).max(1),
  PASSWORD_REQUIRE_SYMBOLS: z.number().int().min(0).max(1)
})

const schema = fields.refine(
  value => {
    const days = Number(value.PASSWORD_EXPIRATION_DAYS)
    const warning = Number(value.PASSWORD_EXPIRATION_WARNING_DAYS)
    return !days || warning < days
  },
  { message: 'validation.passwordWarning', path: ['PASSWORD_EXPIRATION_WARNING_DAYS'] }
)

type SecurityFormState = z.infer<typeof fields>

type NumberFieldName = keyof typeof policyFields

function toForm(optionMap: OptionMap): SecurityFormState {
  return {
    PASSWORD_ERROR_LOCK_COUNT: optionMap.PASSWORD_ERROR_LOCK_COUNT?.value || '5',
    PASSWORD_ERROR_LOCK_MINUTES: optionMap.PASSWORD_ERROR_LOCK_MINUTES?.value || '5',
    PASSWORD_EXPIRATION_DAYS: optionMap.PASSWORD_EXPIRATION_DAYS?.value || '0',
    PASSWORD_EXPIRATION_WARNING_DAYS: optionMap.PASSWORD_EXPIRATION_WARNING_DAYS?.value || '0',
    PASSWORD_REPETITION_TIMES: optionMap.PASSWORD_REPETITION_TIMES?.value || '3',
    PASSWORD_MIN_LENGTH: optionMap.PASSWORD_MIN_LENGTH?.value || '8',
    PASSWORD_ALLOW_CONTAIN_USERNAME: Number.parseInt(optionMap.PASSWORD_ALLOW_CONTAIN_USERNAME?.value || '1', 10),
    PASSWORD_REQUIRE_SYMBOLS: Number.parseInt(optionMap.PASSWORD_REQUIRE_SYMBOLS?.value || '0', 10)
  }
}

const isRequired = (field: keyof SecurityFormState) => !fields.shape[field].safeParse('').success

export function ConfigSecurity() {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canUpdate = hasPermission('system:securityConfig:update')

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
  } = useOptionForm({ category: 'PASSWORD', toForm, schema })

  const numberField = (name: NumberFieldName) => {
    const { labelKey, unitKey, min, max } = policyFields[name]
    const label = optionMap[name]?.name ?? t(labelKey)
    const unit = t(unitKey)
    const formatError = (code: string) => {
      if (code === 'config.enterField') return t('config.enterField', { label })
      if (code === 'config.fieldDigits') return t('config.fieldDigits', { label })
      if (code === 'config.fieldRange') return t('config.fieldRange', { label, min, max, unit })
      return undefined
    }
    return (
      <form.Field name={name} validators={{ onSubmit: fields.shape[name] }}>
        {field => (
          <TextField
            field={field}
            label={label}
            description={optionMap[name]?.description}
            type="number"
            min={min}
            max={max}
            required={isRequired(name)}
            disabled={!isEdit}
            formatError={formatError}
            addonEnd={
              name !== 'PASSWORD_MIN_LENGTH' && <InputGroupText className="text-xs font-normal">{unit}</InputGroupText>
            }
          />
        )}
      </form.Field>
    )
  }

  if (isLoading) {
    return <ConfigPanelSkeleton fields={6} />
  }

  if (isError) {
    return <ConfigPanelError onRetry={() => void refetch()} />
  }

  return (
    <form {...formProps} className="flex flex-col gap-6">
      <ConfigPanelHeader
        title={t('config.securityPolicy')}
        description={t('config.securityDescription')}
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
          {numberField('PASSWORD_ERROR_LOCK_COUNT')}
          {numberField('PASSWORD_ERROR_LOCK_MINUTES')}
          {numberField('PASSWORD_EXPIRATION_DAYS')}
          {numberField('PASSWORD_EXPIRATION_WARNING_DAYS')}
          {numberField('PASSWORD_REPETITION_TIMES')}
          {numberField('PASSWORD_MIN_LENGTH')}
        </div>

        <div className="grid grid-cols-1 gap-6 pt-2 sm:grid-cols-2">
          <form.Field
            name="PASSWORD_ALLOW_CONTAIN_USERNAME"
            validators={{ onSubmit: fields.shape.PASSWORD_ALLOW_CONTAIN_USERNAME }}
          >
            {field => (
              <SwitchField
                field={field}
                label={optionMap.PASSWORD_ALLOW_CONTAIN_USERNAME?.name}
                description={optionMap.PASSWORD_ALLOW_CONTAIN_USERNAME?.description}
                disabled={!isEdit}
              />
            )}
          </form.Field>

          <form.Field name="PASSWORD_REQUIRE_SYMBOLS" validators={{ onSubmit: fields.shape.PASSWORD_REQUIRE_SYMBOLS }}>
            {field => (
              <SwitchField
                field={field}
                label={optionMap.PASSWORD_REQUIRE_SYMBOLS?.name}
                description={optionMap.PASSWORD_REQUIRE_SYMBOLS?.description}
                disabled={!isEdit}
              />
            )}
          </form.Field>
        </div>
      </div>

      <ConfigResetDialog
        open={resetDialogOpen}
        onOpenChange={setResetDialogOpen}
        onConfirm={resetToDefault}
        isResetting={isResetting}
        description={t('config.resetSecurity')}
      />
    </form>
  )
}
