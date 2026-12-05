import type { Translator } from '@/lib/i18n/messages'
import type { UserResp } from '@/lib/api/user'

const GENDER_LABELS: Record<number, 'profile.unknown' | 'profile.male' | 'profile.female'> = {
  0: 'profile.unknown',
  1: 'profile.male',
  2: 'profile.female'
}

export function genderLabel(gender: UserResp['gender'], t: Translator) {
  return t(GENDER_LABELS[gender] ?? 'profile.unknown')
}

export function userLabel(user: Pick<UserResp, 'nickname' | 'username'> | null | undefined) {
  if (!user) {
    return ''
  }

  return user.nickname ? `${user.nickname}(${user.username})` : user.username
}
