export const common = {
  'locale.change': ['切换语言，当前：{name}', 'Change language, current: {name}'],
  'locale.label': ['界面语言', 'Display language'],
  'locale.saving': ['正在保存语言…', 'Saving language…'],
  'locale.unsaved': ['语言未保存，请重试', 'Language wasn’t saved. Try again.'],
  'locale.unconfirmed': [
    '未能确认语言是否保存，正在重新读取个人信息',
    'Couldn’t confirm the save. Checking your profile again.'
  ],
  'locale.readFailed': [
    '未能读取已保存的语言，当前显示未变。恢复连接后请刷新页面。',
    'Could not read your saved language. The display is unchanged. Refresh after reconnecting.'
  ],
  'locale.visitOnly': ['仅本次有效', 'For this visit only'],
  'http.expired': ['登录状态已失效，请重新登录', 'Your session has expired. Sign in again.'],
  'http.refreshUnavailable': [
    '此浏览器环境无法自动续期，请重新登录',
    'This browser cannot renew the session automatically. Sign in again.'
  ],
  'http.changed': ['登录状态已变更，请重试', 'Your session changed. Try again.'],
  'http.network': ['网络连接失败，请检查您的网络', 'Connection failed. Check your network.'],
  'http.operation': ['操作失败，请重试', 'The operation failed. Try again.'],
  'http.badRequest': ['请求错误（400）', 'Bad request (400)'],
  'http.forbidden': ['拒绝访问（403）', 'Access denied (403)'],
  'http.notFound': ['请求出错（404）', 'Not found (404)'],
  'http.timeout': ['请求超时（408）', 'Request timed out (408)'],
  'http.server': ['服务器错误（500）', 'Server error (500)'],
  'http.gateway': ['网络错误（502）', 'Bad gateway (502)'],
  'http.unavailable': ['服务不可用（503）', 'Service unavailable (503)'],
  'http.gatewayTimeout': ['网络超时（504）', 'Gateway timed out (504)'],
  'http.request': ['请求失败（{status}）', 'Request failed ({status})'],
  'http.invalidResponse': ['响应格式异常（{status}）', 'Invalid response ({status})'],
  'http.download': ['下载失败（{status}）', 'Download failed ({status})'],
  'http.export': ['导出失败', 'Export failed'],
  'nav.dashboard': ['仪表盘', 'Dashboard'],
  'nav.workplace': ['工作台', 'Workbench'],
  'nav.analysis': ['分析页', 'Analytics'],
  'nav.profile': ['个人中心', 'Profile'],
  'nav.messages': ['消息中心', 'Message center'],
  'nav.newTab': ['新标签页', 'New tab'],
  'nav.home': ['首页', 'Home'],
  'auth.profileLoadError': ['用户信息加载失败', 'Couldn’t load your profile'],
  'auth.passwordExpired': ['密码已过期，请先修改密码。', 'Your password has expired. Change it to continue.']
} as const
