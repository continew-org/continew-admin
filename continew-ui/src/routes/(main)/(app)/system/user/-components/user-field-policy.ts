import { z } from 'zod'

import type {
  UserCreateReq,
  UserFieldAccess,
  UserFieldPermissionResp,
  UserGender,
  UserReq,
  UserStatus
} from '@/lib/api/user'
import { PASSWORD_PATTERN } from '@/lib/password'

/** Mirrors the backend username rule: 4-64 chars, letter first, letters/digits/underscore. */
const USERNAME_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{3,63}$/

/** Mirrors the backend name rule: 2-30 CJK/letters/digits/`_`/`-`. */
const NAME_PATTERN = /^[\u4e00-\u9fa5a-zA-Z0-9_-]{2,30}$/

/** Mirrors Hutool's `RegexPool.MOBILE`, which the backend's `@Mobile` also uses. */
const PHONE_PATTERN = /^(?:0|86|\+86)?1[3-9]\d{9}$/

/** The backend's `@Email` accepts single-label domains, so only reject malformed input. */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/

const CREATE_REQUIRED_FIELDS = ['username', 'nickname', 'gender', 'deptId', 'roleIds'] as const
const FORM_REQUIRED_FIELDS = new Set(['username', 'nickname', 'deptId', 'roleIds'])

export interface UserFormValues {
  nickname: string
  username: string
  password: string
  phone: string
  email: string
  gender: number
  deptId: string
  roleIds: string[]
  description: string
  status: number
}

export type UserFieldPermissions = ReadonlyMap<string, UserFieldPermissionResp>

/** 将后端有效字段权限转为按键索引的映射，并对不可写字段的读写值做防御性归一化。 */
export function toUserFieldPermissionMap(
  permissions: readonly UserFieldPermissionResp[]
): Map<string, UserFieldPermissionResp> {
  return new Map(
    permissions.map(field => {
      const access: UserFieldAccess = !field.writable && field.access === 1 ? 2 : field.access
      return [field.fieldKey, { ...field, access }]
    })
  )
}

export function getUserFieldAccess(fieldKey: string, permissions: UserFieldPermissions): UserFieldAccess {
  return permissions.get(fieldKey)?.access ?? 1
}

export function isUserFieldWritable(fieldKey: string, permissions: UserFieldPermissions): boolean {
  return getUserFieldAccess(fieldKey, permissions) === 1
}

export function isUserFieldRequired(fieldKey: string, isCreate: boolean, permissions: UserFieldPermissions): boolean {
  if (fieldKey === 'password') return isCreate
  return FORM_REQUIRED_FIELDS.has(fieldKey) && isUserFieldWritable(fieldKey, permissions)
}

/** 创建时必填但当前不可写的字段；非空时前端直接阻止创建，避免绕过字段权限。 */
export function getBlockedCreateFields(permissions: UserFieldPermissions): UserFieldPermissionResp[] {
  return CREATE_REQUIRED_FIELDS.map(fieldKey => permissions.get(fieldKey)).filter(
    (field): field is UserFieldPermissionResp => field !== undefined && field.access !== 1
  )
}

export function createUserFormSchema(isCreate: boolean, permissions: UserFieldPermissions) {
  const writable = (fieldKey: string) => isUserFieldWritable(fieldKey, permissions)

  return z.object({
    nickname: writable('nickname') ? z.string().regex(NAME_PATTERN, 'validation.nicknamePattern') : z.string(),
    username: writable('username') ? z.string().regex(USERNAME_PATTERN, 'validation.usernamePattern') : z.string(),
    password: isCreate
      ? z.string().min(1, 'validation.passwordRequired').regex(PASSWORD_PATTERN, 'validation.userPasswordPolicy')
      : z.string(),
    phone: writable('phone')
      ? z.string().refine(value => value === '' || PHONE_PATTERN.test(value), 'validation.phone')
      : z.string(),
    email: writable('email')
      ? z
          .string()
          .max(255, 'validation.emailLength')
          .refine(value => value === '' || EMAIL_PATTERN.test(value), 'validation.email')
      : z.string(),
    gender: writable('gender') ? z.number().int().min(0).max(2) : z.number(),
    deptId: writable('deptId') ? z.string().min(1, 'validation.userDept') : z.string(),
    roleIds: writable('roleIds') ? z.array(z.string()).min(1, 'validation.selectRole') : z.array(z.string()),
    description: writable('description') ? z.string().max(200, 'validation.descriptionLength') : z.string(),
    status: writable('status') ? z.number().int().min(1).max(2) : z.number()
  })
}

/**
 * 仅提交当前可写字段：不可写字段省略以保留原值；修改态清空可空字段时显式发送 null。
 */
export function buildUserReq(
  values: UserFormValues,
  isCreate: true,
  permissions: UserFieldPermissions
): Omit<UserCreateReq, 'password'>
export function buildUserReq(values: UserFormValues, isCreate: false, permissions: UserFieldPermissions): UserReq
export function buildUserReq(values: UserFormValues, isCreate: boolean, permissions: UserFieldPermissions): UserReq {
  const req: UserReq = {}

  if (isUserFieldWritable('username', permissions)) req.username = values.username.trim()
  if (isUserFieldWritable('nickname', permissions)) req.nickname = values.nickname.trim()
  if (isUserFieldWritable('gender', permissions)) req.gender = values.gender as UserGender
  if (isUserFieldWritable('deptId', permissions)) req.deptId = values.deptId
  if (isUserFieldWritable('roleIds', permissions)) req.roleIds = values.roleIds
  if (isUserFieldWritable('status', permissions)) req.status = values.status as UserStatus

  const assignOptional = (fieldKey: 'email' | 'phone' | 'description', value: string) => {
    if (!isUserFieldWritable(fieldKey, permissions)) return
    const trimmed = value.trim()
    if (trimmed) {
      req[fieldKey] = trimmed
    } else if (!isCreate) {
      req[fieldKey] = null
    }
  }
  assignOptional('email', values.email)
  assignOptional('phone', values.phone)
  assignOptional('description', values.description)

  return req as Omit<UserCreateReq, 'password'>
}
