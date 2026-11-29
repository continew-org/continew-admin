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
  'config.passwords': ['个密码', 'passwords'],
  'config.option.siteTitle.name': ['系统名称', 'Site name'],
  'config.option.siteTitle.description': [
    '显示在浏览器标题栏和登录界面的系统名称',
    'Name shown in the browser title bar and on the sign-in page.'
  ],
  'config.option.siteDescription.name': ['系统描述', 'Site description'],
  'config.option.siteDescription.description': ['用于 SEO 的网站元描述', 'Site meta description for search engines.'],
  'config.option.siteCopyright.name': ['版权声明', 'Copyright notice'],
  'config.option.siteCopyright.description': [
    '显示在页面底部的版权声明文本',
    'Copyright notice shown in the page footer.'
  ],
  'config.option.siteBeian.name': ['备案号', 'ICP registration number'],
  'config.option.siteBeian.description': [
    '工信部 ICP 备案编号（如：京ICP备12345678号）',
    'ICP registration number issued by China’s Ministry of Industry and Information Technology.'
  ],
  'config.option.siteFavicon.name': ['系统图标', 'Site icon'],
  'config.option.siteFavicon.description': [
    '浏览器标签页显示的网站图标（建议 .ico 格式）',
    'Icon shown in browser tabs (.ico recommended).'
  ],
  'config.option.siteLogo.name': ['系统LOGO', 'Site logo'],
  'config.option.siteLogo.description': [
    '显示在登录页面和系统导航栏的网站图标（建议 .svg 格式）',
    'Logo shown on the sign-in page and in navigation (.svg recommended).'
  ],
  'config.option.passwordErrorLockCount.name': ['密码错误锁定阈值', 'Failed attempts before lockout'],
  'config.option.passwordErrorLockCount.description': [
    '连续登录失败次数达到该值将锁定账号（0-10次，0表示禁用锁定）',
    'Lock an account after this many consecutive failed sign-ins (0–10; 0 disables lockout).'
  ],
  'config.option.passwordErrorLockMinutes.name': ['账号锁定时长（分钟）', 'Account lockout duration (minutes)'],
  'config.option.passwordErrorLockMinutes.description': [
    '账号锁定后自动解锁的时间（1-1440分钟，即24小时）',
    'Time before an account unlocks automatically (1–1,440 minutes, up to 24 hours).'
  ],
  'config.option.passwordExpirationDays.name': ['密码有效期（天）', 'Password lifetime (days)'],
  'config.option.passwordExpirationDays.description': [
    '密码强制修改周期（0-999天，0表示永不过期）',
    'Time before a password change is required (0–999 days; 0 means never).'
  ],
  'config.option.passwordExpirationWarningDays.name': ['密码到期提醒（天）', 'Password expiration warning (days)'],
  'config.option.passwordExpirationWarningDays.description': [
    '密码过期前的提前提醒天数（0表示不提醒）',
    'Days before expiration to show a reminder (0 disables reminders).'
  ],
  'config.option.passwordRepetitionTimes.name': ['历史密码重复校验次数', 'Password history length'],
  'config.option.passwordRepetitionTimes.description': [
    '禁止使用最近 N 次的历史密码（3-32次）',
    'Number of recent passwords that cannot be reused (3–32).'
  ],
  'config.option.passwordMinLength.name': ['密码最小长度', 'Minimum password length'],
  'config.option.passwordMinLength.description': [
    '密码最小字符长度要求（8-32个字符）',
    'Minimum number of characters required (8–32).'
  ],
  'config.option.passwordAllowContainUsername.name': [
    '是否允许密码包含用户名',
    'Allow passwords to contain the username'
  ],
  'config.option.passwordAllowContainUsername.description': [
    '是否允许密码包含正序或倒序的用户名字符',
    'Allow the username to appear in a password, forwards or backwards.'
  ],
  'config.option.passwordRequireSymbols.name': ['密码是否必须包含特殊字符', 'Require a special character'],
  'config.option.passwordRequireSymbols.description': [
    '是否要求密码必须包含特殊字符（如：!@#$%）',
    'Require a special character in passwords (for example, !@#$%).'
  ],
  'config.option.mailProtocol.name': ['邮件协议', 'Email protocol'],
  'config.option.mailProtocol.description': ['邮件发送协议类型', 'Protocol for sending email.'],
  'config.option.mailHost.name': ['服务器地址', 'Server address'],
  'config.option.mailHost.description': ['邮件服务器地址', 'Address of the email server.'],
  'config.option.mailPort.name': ['服务器端口', 'Server port'],
  'config.option.mailPort.description': ['邮件服务器连接端口', 'Port used to connect to the email server.'],
  'config.option.mailUsername.name': ['邮箱账号', 'Email account'],
  'config.option.mailUsername.description': ['发件人邮箱地址', 'Address used to send email.'],
  'config.option.mailPassword.name': ['邮箱密码', 'Email password'],
  'config.option.mailPassword.description': [
    '服务授权密码/客户端专用密码',
    'Service authorization or app-specific password.'
  ],
  'config.option.mailSslEnabled.name': ['启用SSL加密', 'Enable SSL encryption'],
  'config.option.mailSslEnabled.description': ['是否启用SSL/TLS加密连接', 'Use an SSL/TLS-encrypted connection.'],
  'config.option.mailSslPort.name': ['SSL端口号', 'SSL port'],
  'config.option.mailSslPort.description': [
    'SSL加密连接的备用端口（通常与主端口一致）',
    'Alternate port for SSL connections (usually the same as the main port).'
  ],
  'config.option.loginCaptchaEnabled.name': ['是否启用验证码', 'Require a verification code'],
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
