export const dept = {
  'dept.builtInProtected': [
    '部门「{name}」是系统内置部门，无法删除。',
    '“{name}” is a built-in department and cannot be deleted.'
  ],
  'dept.hasChildren': [
    '部门「{name}」下包含 {count} 个下级部门，无法直接删除。',
    '“{name}” has child departments ({count}) and cannot be deleted.'
  ],
  'dept.edit': ['修改部门', 'Edit department'],
  'dept.builtIn': ['内置部门', 'Built-in department'],
  'dept.name': ['部门名称', 'Department name'],
  'dept.builtInHint': [
    '内置组织机构用于保障系统基础业务逻辑运转。',
    'Built-in departments support core system operations.'
  ],
  'dept.moveChildren': [
    '请先删除或转移其所有下级部门节点后，再执行删除操作。',
    'Delete or move all child departments first.'
  ],
  'dept.confirmDelete': [
    '确定要删除部门「{name}」吗？删除后该部门将从组织架构中移除，此操作不可撤回。',
    'Delete “{name}” from the organization? This cannot be undone.'
  ],
  'dept.delete': ['删除部门', 'Delete department'],
  'dept.deleted': ['部门「{name}」已删除', 'Deleted department “{name}”.'],
  'dept.updated': ['修改部门成功', 'Department updated'],
  'dept.created': ['新增部门成功', 'Department created'],
  'dept.create': ['新增部门', 'Create department'],
  'dept.parent': ['上级部门', 'Parent department'],
  'dept.originalParentOutsideScope': ['原上级部门（不在可管理范围）', 'Saved parent department (outside your scope)'],
  'dept.selectParent': ['选择上级部门', 'Choose a parent department'],
  'dept.searchParent': ['搜索上级部门', 'Search parent departments'],
  'dept.root': ['顶级部门（根机构）', 'Top-level department (root)'],
  'dept.rootHint': ['根机构部门不支持变更上级部门', 'A root department cannot be moved under another department.'],
  'dept.enterName': ['请输入部门名称，例如：研发中心', 'Enter a department name, e.g. Engineering'],
  'dept.enterSort': ['请输入排序值（越小越靠前）', 'Enter a sort order; lower numbers appear first'],
  'dept.status': ['部门状态', 'Department status'],
  'dept.enabledHint': ['启用状态，允许部门下属人员正常访问', 'Members of this department can access the system.'],
  'dept.disabledHint': [
    '禁用状态，禁用后该部门直属用户会话将失效',
    'Disabling this department invalidates its direct members’ sessions.'
  ],
  'dept.about': ['部门描述', 'Department description'],
  'dept.enterDescription': [
    '请输入部门描述信息（选填，最大 200 字）',
    'Enter a description (optional, up to 200 characters)'
  ],
  'dept.exported': ['部门数据导出成功', 'Department data exported'],
  'dept.search': ['搜索部门名称或描述', 'Search department names or descriptions'],
  'dept.page': ['部门管理', 'Departments'],
  'dept.description': ['管理系统组织架构及部门层级', 'Manage the organization and its department hierarchy']
} as const
