-- liquibase formatted sql

-- changeset charles7c:1
-- comment 分类管理菜单与按钮权限（PostgreSQL）
-- 页面菜单（4100）挂在「系统管理」目录（1000）下；TREE 接口的权限码映射为 system:category:list
INSERT INTO "sys_menu"
("id", "title", "parent_id", "type", "path", "name", "component", "redirect", "icon", "is_external", "is_cache", "is_hidden", "permission", "sort", "status", "create_user", "create_time")
VALUES
(4100, '分类管理', 1000, 2, '/system/category', 'SystemCategory', 'system/category/index', NULL, 'folder-tree', false, false, false, NULL, 999, 1, 1, NOW()),
(4101, '列表', 4100, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:category:list', 1, 1, 1, NOW()),
(4102, '详情', 4100, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:category:get', 2, 1, 1, NOW()),
(4103, '新增', 4100, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:category:create', 3, 1, 1, NOW()),
(4104, '修改', 4100, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:category:update', 4, 1, 1, NOW()),
(4105, '删除', 4100, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:category:delete', 5, 1, 1, NOW());
