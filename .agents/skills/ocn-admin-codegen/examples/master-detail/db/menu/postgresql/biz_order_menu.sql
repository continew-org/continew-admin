-- liquibase formatted sql

-- changeset charles7c:1
-- comment 订单管理菜单与按钮权限（PostgreSQL）
-- 页面菜单（4200）挂在「系统管理」目录（1000）下；子表复用主表权限，不生成子表菜单
INSERT INTO "sys_menu"
("id", "title", "parent_id", "type", "path", "name", "component", "redirect", "icon", "is_external", "is_cache", "is_hidden", "permission", "sort", "status", "create_user", "create_time")
VALUES
(4200, '订单管理', 1000, 2, '/system/order', 'SystemOrder', 'system/order/index', NULL, 'shopping-cart', false, false, false, NULL, 999, 1, 1, NOW()),
(4201, '列表', 4200, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:order:list', 1, 1, 1, NOW()),
(4202, '详情', 4200, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:order:get', 2, 1, 1, NOW()),
(4203, '新增', 4200, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:order:create', 3, 1, 1, NOW()),
(4204, '修改', 4200, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:order:update', 4, 1, 1, NOW()),
(4205, '删除', 4200, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'system:order:delete', 5, 1, 1, NOW());
