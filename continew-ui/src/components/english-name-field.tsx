import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'

interface EnglishNameFieldProps {
  name: 'titleEn' | 'labelEn'
  value: string
  errors: Array<{ message?: string } | undefined>
  onChange: (value: string) => void
  onBlur: () => void
  disabled?: boolean
}

/** Edits the stored English name, including when the current interface is Chinese. */
export function EnglishNameField({ name, value, errors, onChange, onBlur, disabled }: EnglishNameFieldProps) {
  const { t } = useI18n()
  const id = `translation-${name}`
  const invalid = errors.length > 0
  return (
    <Field data-invalid={invalid}>
      <FieldLabel htmlFor={id}>{name === 'titleEn' ? t('menu.englishTitle') : t('dict.englishLabel')}</FieldLabel>
      <Input
        id={id}
        name={name}
        value={value}
        lang="en"
        autoComplete="off"
        disabled={disabled}
        aria-invalid={invalid}
        aria-describedby={invalid ? `${id}-hint ${id}-error` : `${id}-hint`}
        onChange={event => onChange(event.target.value)}
        onBlur={onBlur}
      />
      <FieldDescription id={`${id}-hint`}>{t('crud.englishNameHint')}</FieldDescription>
      <LocalFieldError id={`${id}-error`} errors={errors} />
    </Field>
  )
}
