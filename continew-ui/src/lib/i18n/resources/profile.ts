export const profile = {
  'profile.overview': ['总览', 'Overview'],
  'profile.personal': ['个人信息', 'Personal information'],
  'profile.security': ['安全', 'Security'],
  'profile.password': ['修改密码', 'Change password'],
  'profile.passwordHelp': [
    '当前密码和新密码会在本地加密后提交，修改成功后所有设备都会退出登录。',
    'Both passwords are encrypted before sending. Changing your password signs you out on every device.'
  ],
  'profile.description': ['描述', 'About'],
  'profile.details': ['账号详情', 'Account details'],
  'profile.userId': ['用户 ID', 'User ID'],
  'profile.department': ['部门', 'Department'],
  'profile.created': ['创建时间', 'Created'],
  'profile.duration': ['账户活跃时间', 'Account age'],
  'profile.roles': ['角色信息', 'Roles'],
  'profile.noRoles': ['暂无角色', 'No roles assigned'],
  'profile.private': ['私密', 'Private'],
  'profile.nickname': ['昵称', 'Nickname'],
  'profile.email': ['个人邮箱', 'Email address'],
  'profile.gender': ['性别', 'Gender'],
  'profile.phone': ['手机号码', 'Phone number'],
  'profile.male': ['男', 'Male'],
  'profile.female': ['女', 'Female'],
  'profile.unknown': ['未知', 'Unknown'],
  'profile.underDay': ['不到 1 天', 'Less than a day'],
  'profile.yearsMonths': ['{years} {months}', '{years}, {months}'],
  'profile.social': ['第三方登录信息', 'Connected accounts'],
  'profile.socialError': ['第三方账号加载失败', 'Couldn’t load connected accounts'],
  'profile.socialEmpty': ['暂未绑定第三方账号', 'No accounts connected'],
  'profile.history': ['账户记录', 'Account activity'],
  'profile.active': ['账号状态正常', 'Account active'],
  'profile.lastLogin': ['最后登录时间：{time}', 'Last signed in: {time}'],
  'profile.avatarImage': ['请选择有效的图片文件', 'Choose a valid image file.'],
  'profile.avatarUpdated': ['头像已更新', 'Profile picture updated'],
  'profile.changeAvatar': ['更换头像', 'Change photo'],
  'profile.devices.title': ['登录设备', 'Sign-in devices'],
  'profile.devices.help': [
    '这些设备当前持有你的登录会话，下线后需要重新登录。',
    'These devices hold your sign-in sessions. Signing a device out requires signing in again.'
  ],
  'profile.devices.current': ['当前设备', 'This device'],
  'profile.devices.meta': [
    '{ip} · {address} · 登录于 {loginTime} · 最近活跃 {lastActive}',
    '{ip} · {address} · Signed in {loginTime} · Last active {lastActive}'
  ],
  'profile.devices.revoke': ['下线', 'Sign out'],
  'profile.devices.revoked': ['设备已下线', 'Device signed out'],
  'profile.devices.revokeConfirmTitle': ['下线该设备', 'Sign out this device'],
  'profile.devices.revokeConfirm': [
    '是否确定下线该设备？下线后该设备上的登录立即失效。',
    'Sign out this device? Its sign-in session ends immediately.'
  ],
  'profile.devices.revokeOthers': ['下线其他设备', 'Sign out other devices'],
  'profile.devices.revokeOthersConfirmTitle': ['下线其他设备', 'Sign out other devices'],
  'profile.devices.revokeOthersConfirm': [
    '是否确定下线除当前设备外的全部设备？这些设备上的登录会立即失效。',
    'Sign out every device except this one? Their sign-in sessions end immediately.'
  ],
  'profile.devices.othersRevoked': ['已下线 {count} 台设备', 'Signed out {count} device(s)'],
  'profile.devices.revoking': ['下线中', 'Signing out…'],
  'profile.devices.empty': ['暂无其他登录设备', 'No other sign-in devices'],
  'profile.devices.error': ['登录设备加载失败', 'Couldn’t load sign-in devices'],
  'profile.currentPassword': ['当前密码', 'Current password'],
  'profile.newPassword': ['新密码', 'New password'],
  'profile.confirmPassword': ['确认新密码', 'Confirm new password'],
  'profile.changing': ['修改中…', 'Changing password…'],
  'profile.encryptionFailed': [
    '密码加密失败，请刷新页面后重试',
    'Couldn’t encrypt the password. Refresh and try again.'
  ],
  'profile.passwordFailed': ['密码修改失败，请重试', 'Couldn’t change the password. Try again.'],
  'profile.passwordChanged': ['密码已修改，请使用新密码重新登录', 'Password changed. Sign in with your new password.'],
  'validation.currentPassword': ['请输入当前密码', 'Enter your current password'],
  'validation.passwordLength': ['新密码长度为 8-32 个字符', 'Use 8 to 32 characters for the new password'],
  'validation.passwordPattern': [
    '新密码至少包含一个小写英文字母和一个数字',
    'Include at least one lowercase letter (a–z) and one digit.'
  ],
  'validation.confirmPassword': ['请再次输入新密码', 'Enter your new password again'],
  'validation.passwordMismatch': ['两次输入的新密码不一致', 'The new passwords don’t match']
} as const
