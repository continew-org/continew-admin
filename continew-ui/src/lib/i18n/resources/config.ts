export const config = {
  'config.login': ['登录配置', 'Sign-in settings'],
  'config.loginDescription': ['配置图形验证码与登录行为策略', 'Configure image verification and sign-in policies'],
  'config.captchaHint': [
    '开启后，用户在后台登录时需要输入图形验证码以防止暴力破解',
    'Require an image code at sign-in to help prevent brute-force attempts.'
  ],
  'config.resetLogin': [
    '确认恢复登录配置为系统默认值吗？该操作不可撤销。',
    'Restore default sign-in settings? This cannot be undone.'
  ],
  'config.mailService': ['邮件服务配置', 'Email service settings'],
  'config.mailDescription': [
    '配置系统用于发送通知、验证码及报警邮件的 SMTP 邮箱服务',
    'Configure SMTP for notifications, verification codes and alerts'
  ],
  'config.mailAuthCode': ['请输入邮箱授权码', 'Enter the email authorization code'],
  'config.mailSslServerPort': ['请输入 SSL 服务器端口', 'Enter the SSL server port'],
  'config.resetMail': [
    '确认恢复邮件配置为系统默认值吗？该操作不可撤销。',
    'Restore default email settings? This cannot be undone.'
  ],
  'config.confirmDefaults': ['确认恢复默认', 'Restore default settings?'],
  'config.restore': ['确认恢复', 'Restore'],
  'config.enterField': ['请输入{label}', 'Enter {label}'],
  'config.fieldDigits': ['{label}只能包含数字', 'Use only digits for {label}.'],
  'config.fieldRange': ['{label}应在 {min}-{max} {unit}之间', '{label} must be between {min} and {max} {unit}.'],
  'config.lockAttempts': ['密码错误锁定阈值', 'Failed attempts before lockout'],
  'config.attempts': ['次', 'attempts'],
  'config.lockDuration': ['账号锁定时长', 'Account lockout duration'],
  'config.minutes': ['分钟', 'minutes'],
  'config.passwordLifetime': ['密码有效期', 'Password lifetime'],
  'config.days': ['天', 'days'],
  'config.expiryWarning': ['密码到期提醒', 'Password expiration warning'],
  'config.historyLength': ['历史密码重复校验次数', 'Password history length'],
  'config.passwordLength': ['密码最小长度', 'Minimum password length'],
  'config.characters': ['个字符', 'characters'],
  'config.securityPolicy': ['安全策略配置', 'Security policies'],
  'config.securityDescription': [
    '配置密码复杂度、重试锁定与密码过期提醒策略',
    'Configure password strength, lockouts and expiration warnings'
  ],
  'config.resetSecurity': [
    '确认恢复安全配置为系统默认值吗？该操作不可撤销。',
    'Restore default security settings? This cannot be undone.'
  ],
  'config.siteBasics': ['网站基础配置', 'Site settings'],
  'config.siteDescription': [
    '设置系统的名称、Logo、图标与版权等基础信息',
    'Set the site name, logo, icon and copyright information'
  ],
  'config.invalidIcon': ['请选择有效的图标文件', 'Choose a valid icon file'],
  'config.registrationNumber': ['请输入备案号', 'Enter the registration number'],
  'config.resetSite': [
    '确认恢复基础配置为系统默认值吗？该操作不可撤销。',
    'Restore default site settings? This cannot be undone.'
  ],
  'config.workplaceView': ['工作台视图', 'Workplace view'],
  'config.signInView': ['登录页视图', 'Sign-in view'],
  'config.preview': ['效果预览', 'Preview'],
  'config.siteName': ['系统名称', 'Site name'],
  'config.add': ['新增配置', 'Add configuration'],
  'config.deleted': ['删除配置成功', 'Configuration deleted'],
  'config.restored': ['恢复成功', 'Defaults restored'],
  'config.restoreFailed': ['恢复失败', 'Couldn’t restore defaults'],
  'config.siteTab': ['网站配置', 'Site settings'],
  'config.securityTab': ['安全配置', 'Security settings'],
  'config.mailTab': ['邮件配置', 'Email settings'],
  'config.noAccess': ['暂无系统配置访问权限', 'You don’t have access to system settings'],
  'config.title': ['系统配置', 'System settings'],
  'config.description': ['管理系统基础信息和默认配置', 'Manage basic system information and default settings']
} as const
