export const demo = {
  'demo.page': ['示例管理', 'Examples'],
  'demo.description': ['管理示例的名称、数量和上线时间', 'Manage example names, quantities and availability dates.'],
  'demo.create': ['新增示例', 'Create example'],
  'demo.edit': ['修改示例', 'Edit example'],
  'demo.delete': ['删除示例', 'Delete example'],
  'demo.deleteNamed': [
    '确定删除示例「{name}」？删除后不可恢复。',
    'Delete the example “{name}”? This cannot be undone.'
  ],
  'demo.search': ['搜索示例名称', 'Search example names'],
  'demo.quantity': ['数量', 'Quantity'],
  'demo.onlineTime': ['上线时间', 'Available from'],
  'demo.extConfig': ['扩展配置', 'Additional settings'],
  'demo.extConfigHint': ['用 JSON 对象保存自定义属性', 'Enter custom properties as a JSON object.'],
  'validation.demoName': ['请输入名称', 'Enter an example name.'],
  'validation.demoNameLength': ['名称长度不能超过 64 个字符', 'Use up to 64 characters for the name.'],
  'validation.demoQuantity': ['数量必须是大于等于 0 的整数', 'Enter a whole number of 0 or greater.'],
  'validation.demoObject': ['扩展配置必须是 JSON 对象', 'The additional settings must be a JSON object.'],
  'validation.demoJson': ['扩展配置必须是合法 JSON', 'Enter valid JSON for the additional settings.']
} as const
