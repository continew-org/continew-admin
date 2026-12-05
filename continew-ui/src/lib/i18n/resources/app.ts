export const app = {
  'app.details': ['应用详情', 'Application details'],
  'app.edit': ['修改应用', 'Edit application'],
  'app.viewKey': ['查看密钥', 'View keys'],
  'app.resetKey': ['重置密钥', 'Reset key'],
  'app.name': ['应用名称', 'Application name'],
  'app.expires': ['失效时间', 'Expires at'],
  'app.delete': ['删除应用', 'Delete application'],
  'app.deleteNamed': [
    '是否确定删除应用「{name}」？删除后不可恢复',
    'Delete application “{name}”? This cannot be undone.'
  ],
  'app.confirmDelete': ['是否确定删除该应用？删除后不可恢复', 'Delete this application? This cannot be undone.'],
  'app.id': ['应用 ID', 'Application ID'],
  'app.copyAccessKey': ['复制 Access Key', 'Copy access key'],
  'app.accessCopied': ['Access Key 已复制到剪贴板', 'Access key copied to clipboard'],
  'app.description': ['应用描述', 'Application description'],
  'app.noExpiry': ['永久有效', 'No expiry'],
  'app.expired': ['已过期', 'Expired'],
  'app.added': ['新增应用成功', 'Application added'],
  'app.updated': ['修改应用成功', 'Application updated'],
  'app.add': ['新增应用', 'Add application'],
  'app.nameExample': ['请输入应用名称，例如：商城接口服务', 'Enter an application name, e.g. Store API service'],
  'app.chooseExpiry': ['永久有效（点击设置失效时间）', 'No expiry (select an expiration time)'],
  'app.expiryHint': ['留空表示永久有效；若设置则必须是未来时间', 'Leave blank for no expiry, or choose a future time'],
  'app.enterDescription': [
    '请输入应用描述信息（选填，最大 200 字）',
    'Enter an optional description (up to 200 characters)'
  ],
  'app.enabledHint': ['启用后允许调用开放 API 接口', 'Enable to allow calls to the Open API'],
  'app.disabledHint': ['禁用后阻止所有调用请求', 'Disable to block all calls'],
  'app.search': ['搜索应用名称、描述', 'Search application names or descriptions'],
  'app.title': ['应用管理', 'Applications'],
  'app.pageDescription': [
    '维护第三方接入应用及其访问凭证',
    'Manage third-party applications and their access credentials'
  ],
  'app.keyReset': ['重置密钥成功', 'Key reset'],
  'app.resetApplicationKey': ['重置应用密钥', 'Reset application key'],
  'app.resetNamed': [
    '确定重置应用「{name}」的密钥吗？重置后原 Secret Key 将立即作废，使用旧密钥的外部服务将无法正常调用接口。',
    'Reset the key for “{name}”? The old secret key will expire immediately. External services using it will no longer be able to call the API.'
  ],
  'app.resetConfirm': [
    '重置密钥后，原 Secret Key 将立即作废，使用旧密钥的外部服务将无法正常调用接口。是否确定重置？',
    'Reset the key? The old secret key will expire immediately. External services using it will no longer be able to call the API.'
  ],
  'app.resetting': ['重置中', 'Resetting…'],
  'app.confirmReset': ['确认重置', 'Confirm reset'],
  'app.copyField': ['复制 {label}', 'Copy {label}'],
  'app.copiedField': ['{label} 已复制到剪贴板', '{label} copied to clipboard'],
  'app.keys': ['应用密钥', 'Application keys'],
  'app.credentialsFor': ['应用「{name}」的接口调用认证凭证', 'API credentials for “{name}”'],
  'app.viewCredentials': ['查看应用密钥', 'View application credentials'],
  'app.accessKey': ['Access Key (访问密钥)', 'Access Key (access identifier)'],
  'app.secretKey': ['Secret Key (私有密钥)', 'Secret Key (private signing key)'],
  'app.security': ['安全提示', 'Security notice'],
  'app.securityHint': [
    'Secret Key 是调用 Open API 的签名密钥，切勿在前端、公开代码库或不安全网络环境中泄露。',
    'The secret key signs Open API requests. Never expose it in a frontend, public repository or insecure network environment.'
  ]
} as const
