# P4 数据库与菜单（两步都不可省，范围不含则跳过对应小节）

方言与写法对照 `examples/db/`（唯一一套端到端验证过的 SQL 产物）。

## 1. Liquibase 建表变更集

- **先判定要不要写**：表为本次新建（模式 A，或模式 B 但确认库里还没有）才写建表变更集；
  模式 B 且表已存在于库或已有变更集登记时，跳过建表变更集，只登记菜单变更集
- `mysql/` 与 `postgresql/` **两份 SQL 同步提供**，目录
  `continew-server/src/main/resources/db/changelog/{mysql,postgresql}/<domain>/<name>.sql`
- 新建表写成**新的 changeset 文件**，**不要改已有 changeset**（checksum 会失配，启动即失败）
- 表结构含审计五列与 `tenant_id`（业务表默认参与租户隔离），`deleted` 与 `tenant_id` 带索引；
  审计列写法与 `main_table.sql`（`mysql/` 与 `postgresql/` 下同名文件）一致，
  `tenant_id` 写法照 `plugin_tenant.sql` 的 ALTER 段（main_table.sql 无此列）；
  方言差异（反引号 vs 双引号、类型对齐）参照 `examples/db/` 两份 biz_demo.sql
- 树表追加 `parent_id bigint NOT NULL DEFAULT 0`、`sort int NOT NULL DEFAULT 999` 与
  `idx_parent_id`；根节点统一 0
- 主从表的主表按单表规范建；子表增加主表外键（如 `order_id`）、`sort`、审计五列、`tenant_id`、
  `deleted`，外键建 `idx_<主表>_id`。主表与子表可放在同一文件的两个 changeset，或拆成两个文件，
  mysql/ 与 postgresql/ 两份必须同步
- 媒体字段用 `varchar(512)`，注释写「图片/文件 URL」
- 唯一索引带 `tenant_id` 与 `deleted`；租户隔离只约束查询，不会放宽数据库唯一约束
- 在 `continew-server/src/main/resources/db/changelog/db.changelog-master.yaml` 登记 include：
  MySQL 行插在 MySQL 段最后一个 include 之后真实生效；PostgreSQL 段当前整段处于注释状态，
  PG 行按注释风格插入（保持现状，不擅自启用）
- changeset id 用 `1`、author 用使用者（如 `charles7c`），注释只写当前约束

## 2. 菜单数据

- `sys_menu` 的目录、页面、按钮分别写 `title` 与 `title_en`。示例页面保存 `'示例管理', 'Examples'`，不另设英文路由；预置数据库字典项同理配对 `label`、`label_en`，保留 `value`。用户填写的业务名称不加翻译列。
- 示例菜单 INSERT 使用两库都支持的 `FALSE` 和小写列名，分别放到 `db/changelog/{mysql,postgresql}/<domain>/<name>_menu.sql`，在各方言的 `i18n.sql` 之后登记。已执行过的模块只新增变更集，不回改旧 INSERT。
- 页面菜单的 path 填前端路由 URL（如 `/system/goods`），挂载点按字段映射轮选项
  （挂「系统管理」目录 / 新建目录）；**component 字段不参与新前端路由解析，
  填与不填都不影响页面渲染，但为兼容旧约定仍按 `<module>/<name>/index` 填**
- 按钮菜单的 permission 必须与 SKILL.md §4 推导的权限码逐字一致；
  Api 集里没有的（如未选 EXPORT）不造对应按钮
- 树表的 `TREE` 接口映射为 `:list`，按钮写 `:list`，不要写 `:tree`
- 主从表只有主表一页与主表按钮；子表复用主表权限，不生成子表菜单
- 菜单 ID 段位：整段自拟（样例用 4000-4005），存量已占用：1000-2053（系统与监控）、
  3000-3025（多租户）、7000-7018（能力开放）、8000-8023（任务调度）；
  9000-9014 为历史清退段位，已释放可复用；与库内数据冲突时整段换号
- 挂载既有目录时先查该目录的真实 ID（`sys_menu` 存量数据或 main_data.sql），不要猜 1000 之外的值
- 菜单 SQL 不含角色授权：实跑阶段在「菜单管理 → 角色授权」给目标角色勾选，
  或按需补 `sys_role_menu` 的 INSERT（样例验证走的是实跑时手工授权 admin）

## 3. 租户白名单

- 业务表默认必须有 `tenant_id` 并参与租户隔离，无需登记
- **不参与隔离的表必须登记 `continew-starter.tenant.ignore-tables`**
  （`continew-server/src/main/resources/config/application.yml`），并在交付说明里写明理由
- 行级隔离按**表名**白名单拼 `tenant_id` 条件、不检查列是否存在（`DefaultTenantLineHandler.ignoreTable`
  只看上下文忽略、隔离级别、白名单三处）：漏建列又未登记白名单的表运行期 SQL 直接报错，不是静默跳过
