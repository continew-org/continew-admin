export const storage = {
  'storage.addType': ['新增{type}', 'Add {type}'],
  'storage.editType': ['修改{type}', 'Edit {type}'],
  'storage.path': ['存储路径', 'Storage path'],
  'storage.accessPath': ['访问路径', 'Access path'],
  'storage.customDomain': ['自定义域名', 'Custom domain'],
  'storage.local': ['本地存储', 'Local storage'],
  'storage.object': ['对象存储', 'Object storage'],
  'storage.defaultSaved': ['设置默认存储成功', 'Default storage updated'],
  'storage.search': ['搜索名称、编码、描述', 'Search name, code or description'],
  'storage.settings': ['存储配置', 'Storage settings'],
  'storage.description': [
    '维护本地与对象存储，文件上传与下载都经由默认存储',
    'Manage local and object storage. File uploads and downloads use the default storage.'
  ],
  'storage.delete': ['删除存储', 'Delete storage'],
  'storage.confirmDelete': [
    '是否确定删除该存储配置？删除后不可恢复。',
    'Delete this storage configuration? This cannot be undone.'
  ],
  'storage.deleteNamed': [
    '是否确定删除存储配置「{name}({code})」？删除后不可恢复，已上传至该存储的文件将无法访问。',
    'Delete storage “{name} ({code})”? This cannot be undone, and files already uploaded to this storage will become inaccessible.'
  ],
  'storage.unknown': ['未知存储', 'Unknown storage'],
  'storage.localDescription': ['文件保存在服务器本地目录', 'Files are stored in a local directory on the server'],
  'storage.objectDescription': [
    '文件保存在对象存储，走 S3 兼容协议',
    'Files are stored using an S3-compatible object storage service'
  ],
  'storage.recycleEnabled': ['已启用', 'Enabled'],
  'storage.recycleDisabled': ['未启用', 'Not enabled'],
  'storage.minPartSize': ['分片大小不能小于 {min} MB', 'The part size must be at least {min} MB.'],
  'storage.encryptionFailed': [
    'Secret Key 加密失败，请刷新页面后重试',
    'Couldn’t encrypt the secret key. Refresh the page and try again.'
  ],
  'storage.exampleName': ['例如：本地文件存储', 'e.g. Local file storage'],
  'storage.enterCode': ['请输入存储编码', 'Enter the storage code'],
  'storage.keepSecret': ['保持 Secret Key 为空将不更改', 'Leave the secret key blank to keep it unchanged'],
  'storage.secretHint': [
    '提交前使用 RSA 公钥加密，服务端解密后保存',
    'The key is encrypted with the RSA public key before submission and decrypted on the server for storage.'
  ],
  'storage.enterDomain': ['请输入域名', 'Enter the domain'],
  'storage.domainHint': [
    '为空时由 Endpoint 与 Bucket 推导访问前缀',
    'If blank, the access URL is derived from the endpoint and bucket.'
  ],
  'storage.enableRecycle': ['启用回收站', 'Enable recycle bin'],
  'storage.recycleImmutable': ['回收站配置创建后不可修改', 'Recycle bin settings cannot be changed after creation'],
  'storage.recycleHint': [
    '删除文件时移动至回收站目录，而不是直接移除',
    'Move deleted files to the recycle bin instead of removing them immediately'
  ],
  'storage.recyclePath': ['回收站路径', 'Recycle bin path'],
  'storage.defaultCannotDisable': ['默认存储不允许禁用', 'The default storage cannot be disabled'],
  'storage.enabledHint': ['启用后该存储可以接收上传的文件', 'This storage can receive file uploads when enabled'],
  'storage.disabledHint': [
    '禁用后该存储不再接收上传的文件',
    'This storage will not receive file uploads when disabled'
  ],
  'storage.threshold': ['分片阈值', 'Multipart threshold'],
  'storage.useDefault': ['为空则使用默认配置', 'Leave blank to use the default'],
  'storage.thresholdHint': ['上传文件超过该大小后走分片上传', 'Files larger than this threshold use multipart upload'],
  'storage.partSize': ['分片大小', 'Part size'],
  'storage.tempPath': ['分片临时目录', 'Temporary parts directory'],
  'storage.tempPathHint': [
    '仅本地存储使用，合并分片时的临时目录',
    'Local storage only: temporary directory used when combining parts'
  ],
  'storage.empty': ['暂无{type}配置', 'No configurations for {type}'],
  'storage.add': ['新增存储', 'Add storage'],
  'storage.partSizeHint': [
    '对象存储不能小于 {oss} MB，本地存储不能小于 {local} MB',
    'Minimum part size: {oss} MB for object storage, {local} MB for local storage'
  ]
} as const
