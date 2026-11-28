export const sms = {
  'sms.configName': ['配置名称', 'Configuration name'],
  'sms.supplier': ['服务厂商', 'Service provider'],
  'sms.signature': ['短信签名', 'SMS signature'],
  'sms.templateId': ['模板 ID', 'Template ID'],
  'sms.weight': ['权重', 'Weight'],
  'sms.provider.aliyun': ['阿里云', 'Alibaba Cloud'],
  'sms.provider.tencent': ['腾讯云', 'Tencent Cloud'],
  'sms.provider.huawei': ['华为云', 'Huawei Cloud'],
  'sms.provider.yuntongxun': ['容联云', 'Yuntongxun'],
  'sms.provider.netease': ['网易云信', 'NetEase Yunxin'],
  'sms.provider.emay': ['亿美软通', 'Emay'],
  'sms.provider.zhutong': ['助通科技', 'Zhutong'],
  'sms.provider.dingyou': ['鼎佑科技', 'Dingyou'],
  'sms.provider.lianlu': ['联麓信息', 'Lianlu'],
  'sms.provider.luosimao': ['螺丝帽', 'Luosimao'],
  'sms.searchName': ['搜索配置名称', 'Search by configuration name'],
  'sms.provider': ['厂商', 'Provider'],
  'sms.settings': ['短信配置', 'SMS settings'],
  'sms.description': [
    '维护短信服务厂商的接入凭据与默认发送通道',
    'Manage provider credentials and the default SMS channel'
  ],
  'sms.delete': ['删除短信配置', 'Delete SMS configuration'],
  'sms.deleteNamed': [
    '确定要删除短信配置「{name}」吗？操作不可撤销。',
    'Delete SMS configuration “{name}”? This cannot be undone.'
  ],
  'sms.added': ['新增短信配置成功', 'SMS configuration added'],
  'sms.updated': ['修改短信配置成功', 'SMS configuration updated'],
  'sms.edit': ['修改短信配置', 'Edit SMS configuration'],
  'sms.add': ['新增短信配置', 'Add SMS configuration'],
  'sms.enterSignature': ['请输入短信签名', 'Enter the SMS signature'],
  'sms.balancingWeight': ['负载均衡权重', 'Load balancing weight'],
  'sms.retryInterval': ['重试间隔', 'Retry interval'],
  'sms.retryCount': ['重试次数', 'Retry count'],
  'sms.sendLimit': ['发送上限', 'Send limit'],
  'sms.providerExtras': ['厂商独立扩展配置', 'Provider-specific settings'],
  'sms.extrasHint': [
    '针对特定供应商（如腾讯云 sdkAppId）的专有扩展参数',
    'Additional provider parameters, such as Tencent Cloud’s sdkAppId'
  ],
  'sms.enterExtras': ['请输入厂商的（JSON 格式）扩展配置', 'Enter additional provider settings in JSON'],
  'sms.disabledHint': ['禁用后该通道将不再参与短信发送', 'A disabled channel will not send SMS messages'],
  'sms.sendStatus': ['发送状态', 'Delivery status'],
  'sms.parameters': ['参数配置', 'Parameters'],
  'sms.result': ['返回数据', 'Response data'],
  'sms.deleteLog': ['删除短信日志', 'Delete SMS log'],
  'sms.deleteLogNamed': [
    '是否确定删除手机号为「{phone}」的短信日志？删除后不可恢复',
    'Delete the SMS log for “{phone}”? This cannot be undone.'
  ],
  'sms.deleteLogConfirm': ['是否确定删除该条短信日志？删除后不可恢复', 'Delete this SMS log? This cannot be undone.'],
  'sms.searchId': ['搜索配置 ID', 'Search by configuration ID'],
  'sms.searchPhone': ['搜索手机号', 'Search by phone number'],
  'sms.log': ['短信日志', 'SMS logs'],
  'sms.logDescription': ['查看和管理短信发送记录', 'View and manage SMS delivery records']
} as const
