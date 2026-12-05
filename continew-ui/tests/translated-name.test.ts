import { FieldApi, FormApi } from '@tanstack/react-form'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, expect, it, vi } from 'vitest'

import { EnglishNameField } from '@/components/english-name-field'
import { chooseAnonymousLocale, resetAccountLocale } from '@/lib/i18n/locale'
import { dictNameFields, dictNamePatch, englishNameSchema, menuNameFields, menuNamePatch } from '@/lib/translated-name'

const records = {
  title: '  菜单原名　',
  titleEn: ' Original menu  ',
  label: ' 字典原名  ',
  labelEn: 'Original label',
  value: ' 007'
}

afterEach(() => {
  resetAccountLocale()
  chooseAnonymousLocale('zh-CN')
})

it.each(['titleEn', 'labelEn'] as const)(
  'omits untouched %s; submits trimmed changes and explicit clears',
  async name => {
    chooseAnonymousLocale('en-US')
    const submit = vi.fn()
    let original: typeof records | undefined = records
    const defaults = { ...menuNameFields(), ...dictNameFields(), value: '' }
    const form = new FormApi({
      defaultValues: defaults,
      onSubmit: ({ value, formApi }) => {
        const dirty = formApi.getFieldMeta(name)?.isDirty
        submit(name === 'titleEn' ? menuNamePatch(value, dirty, original) : dictNamePatch(value, dirty, original))
      }
    })
    const field = new FieldApi({ form, name })
    const unmountForm = form.mount()
    const unmountField = field.mount()
    try {
      form.reset(
        { ...menuNameFields(records), ...dictNameFields(records), value: records.value },
        { keepDefaultValues: true }
      )
      const main = name === 'titleEn' ? { title: records.title } : { label: records.label, value: records.value }
      expect(field.state.value).toBe(records[name])
      field.handleBlur()
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith(main)
      field.handleChange('  New name  ')
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith({ ...main, [name]: 'New name' })
      field.handleChange('   ')
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith({ ...main, [name]: '' })
      const primary = name === 'titleEn' ? 'title' : 'label'
      form.setFieldValue(primary, '  已编辑  ')
      form.setFieldValue('value', ' 008 ')
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith({
        [primary]: '已编辑',
        [name]: '',
        ...(name === 'labelEn' && { value: '008' })
      })
      form.setFieldValue(primary, records[primary])
      form.setFieldValue('value', records.value)
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith({ ...main, [name]: '' })
      field.handleChange(records[name])
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith(main)
      original = undefined
      form.reset(defaults, { keepDefaultValues: true })
      expect(field.state.value).toBe('')
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith(name === 'titleEn' ? { title: '' } : { label: '', value: '' })
      form.setFieldValue(primary, ' 新项 ')
      form.setFieldValue('value', ' 009 ')
      field.handleChange(' New ')
      await form.handleSubmit()
      expect(submit).toHaveBeenLastCalledWith({
        [primary]: '新项',
        [name]: 'New',
        ...(name === 'labelEn' && { value: '009' })
      })
      expect(submit).toHaveBeenCalledTimes(8)
    } finally {
      unmountField()
      unmountForm()
    }
  }
)

it('never fills a missing translation with the main value', () => {
  expect(menuNameFields({ title: '系统管理', titleEn: null })).toEqual({ title: '系统管理', titleEn: '' })
  expect(dictNameFields({ label: '产品新闻' })).toEqual({ label: '产品新闻', labelEn: '' })
})

it('validates the trimmed translation and associates the localized error with the input', () => {
  expect(englishNameSchema.safeParse(' ' + 'a'.repeat(100) + ' ').success).toBe(true)
  const result = englishNameSchema.safeParse('a'.repeat(101))
  expect(result.success).toBe(false)
  const errors = result.error!.issues
  const field = createElement(EnglishNameField, {
    name: 'labelEn',
    value: 'a'.repeat(101),
    errors,
    onChange: vi.fn(),
    onBlur: vi.fn()
  })
  chooseAnonymousLocale('zh-CN')
  expect(renderToStaticMarkup(field)).toContain('英文译名不能超过 100 个字符')
  chooseAnonymousLocale('en-US')
  const markup = renderToStaticMarkup(field)
  expect(markup).toContain('English label')
  expect(markup).toContain('Use up to 100 characters for the English name.')
  expect(markup).toContain('aria-describedby="translation-labelEn-hint translation-labelEn-error"')
})
