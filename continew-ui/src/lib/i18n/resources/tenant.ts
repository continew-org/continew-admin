export const tenant = {
  'tenant.packageLinkBefore': ['请先在「', 'First create and enable a package in '],
  'tenant.packageLinkAfter': ['」中创建并启用套餐', '.'],
  'tenant.adminPassword': ['修改管理员密码', 'Change administrator password'],
  'tenant.changePasswordFor': [
    '为租户「{tenant}」的管理员「{admin}」设置一个新密码',
    'Set a new password for tenant “{tenant}” administrator “{admin}”'
  ],
  'tenant.changePassword': ['为该租户的管理员设置一个新密码', 'Set a new password for this tenant’s administrator'],
  'tenant.details': ['租户详情', 'Tenant details'],
  'tenant.edit': ['修改租户', 'Edit tenant'],
  'tenant.package': ['套餐', 'Package'],
  'tenant.expires': ['过期时间', 'Expires at'],
  'tenant.admin': ['管理员用户', 'Administrator'],
  'tenant.delete': ['删除租户', 'Delete tenant'],
  'tenant.deleteNamed': [
    '是否确定删除租户「{name}（{code}）」？该租户的数据会一并清除，删除后不可恢复',
    'Delete tenant “{name} ({code})”? Its data will also be deleted. This cannot be undone.'
  ],
  'tenant.confirmDelete': ['是否确定删除该租户？删除后不可恢复', 'Delete this tenant? This cannot be undone.'],
  'tenant.add': ['新增租户', 'Add tenant'],
  'tenant.domainPlaceholder': ['请输入需要绑定的域名', 'Enter the domain to bind'],
  'tenant.expiryHint': [
    '留空表示永不过期；若设置则必须是未来时间',
    'Leave blank for no expiry, or choose a future time'
  ],
  'tenant.enterAdmin': ['请输入管理员用户', 'Enter the administrator username'],
  'tenant.password': ['管理员密码', 'Administrator password'],
  'tenant.enterPassword': ['请输入管理员密码', 'Enter the administrator password'],
  'tenant.packageError': ['套餐加载失败', 'Couldn’t load packages'],
  'tenant.noPackages': ['暂无可用套餐', 'No packages available'],
  'tenant.reopen': ['请关闭抽屉后重新打开重试', 'Close and reopen the drawer to try again'],
  'tenant.packages': ['套餐管理', 'Tenant packages'],
  'tenant.accessEnabled': ['启用后该租户可以正常访问', 'Enabled tenants can access the system'],
  'tenant.accessDisabled': ['禁用后该租户无法访问', 'Disabled tenants cannot access the system'],
  'tenant.title': ['租户管理', 'Tenant management'],
  'tenant.description': [
    '管理租户、套餐关联与租户管理员账号',
    'Manage tenants, their packages and administrator accounts'
  ],
  'tenant.packageDetails': ['套餐详情', 'Package details'],
  'tenant.editPackage': ['修改套餐', 'Edit package'],
  'tenant.deletePackage': ['删除套餐', 'Delete package'],
  'tenant.deletePackageNamed': [
    '是否确定删除套餐「{name}」？删除后不可恢复',
    'Delete package “{name}”? This cannot be undone.'
  ],
  'tenant.confirmDeletePackage': ['是否确定删除该套餐？删除后不可恢复', 'Delete this package? This cannot be undone.'],
  'tenant.basicInfo': ['基础信息', 'Basic information'],
  'tenant.menus': ['关联菜单', 'Assigned menus'],
  'tenant.noAssignedMenus': ['该套餐尚未关联菜单', 'No menus assigned to this package'],
  'tenant.selectMenus': ['请选择关联菜单', 'Choose menus to assign'],
  'tenant.addPackage': ['新增套餐', 'Add package'],
  'tenant.packageEnabled': ['启用后租户可以选择该套餐', 'Enabled packages can be selected by tenants'],
  'tenant.packageDisabled': ['禁用后租户不能再选择该套餐', 'Disabled packages cannot be selected by tenants'],
  'tenant.emptyMenus': ['暂无菜单', 'No menus available'],
  'tenant.menuGrantHint': [
    '勾选的菜单会授权给该套餐下的所有租户',
    'The selected menus will be granted to every tenant using this package'
  ],
  'tenant.packagesDescription': ['管理租户可用的套餐与菜单授权', 'Manage tenant packages and menu access']
} as const
