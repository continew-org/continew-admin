# 表形态：单表、树表、主从表

本文件是三种表形态的差异清单。先在这里判定形态，再按阶段读 `table-design.md`、`backend.md`、
`frontend.md`、`sql-and-menu.md`、`verification.md`；那些文档只写各阶段的通用步骤，形态差异以本文件为准。

## 1. 形态判定

| 证据 | 形态 |
|:--|:--|
| 表里没有自关联列，也没有需要随主记录一起保存的明细表 | 单表 |
| 表里有指向自身的列（常见 `parent_id`），列表要按层级展示 | 树表 |
| 存在主表 + 一张通过外键挂回主表的明细表，明细随主表一起新增、修改、删除 | 主从表 |

一张表同时有 `parent_id` 和明细表时，拆成两次生成：先按树表生成主表，再按主从表在它下面挂明细。
不要在一个模块里同时套两种形态，除非用户明确要求。

## 2. 共同点

三种形态共用同一套基础设施，不要为形态另造一套：

- 实体 `extends BaseDO`，审计列与逻辑删除由基类提供；
- 业务表默认带 `tenant_id`，参与行级隔离；不参与的登记 `continew-starter.tenant.ignore-tables`；
- Controller 只写空类体，接口由 `@CrudRequestMapping` + `BaseController` 生成；
- Service 实现 `extends BaseServiceImpl<...>`，优先用 starter 的 `beforeCreate`/`afterCreate`/
  `beforeUpdate`/`afterUpdate`/`beforeDelete`/`afterDelete` 钩子，不重写 CRUD 方法；
- 前端只用 `src/components` 与 `src/components/ui` 现有组件，路由目录即 URL，query-keys 同批登记；
- SQL 只新增 changeset，mysql/ 与 postgresql/ 两份同步。

## 3. 单表

无额外约束，按 SKILL.md 与各阶段参考文档的平铺流程执行。样例：`examples/` 下的 `biz_demo`。

## 4. 树表

### 4.1 表

- 自关联列：`parent_id bigint NOT NULL DEFAULT 0 COMMENT '上级ID（0：根节点）'`；
- 排序列：`sort int NOT NULL DEFAULT 999`；
- 索引：`idx_parent_id`，以及通用的 `idx_tenant_id`、`idx_deleted`、审计列索引；
- 根节点统一用 `0`，与 `@TreeField` 默认 `rootId=0` 对齐，不要混用 `null`。

### 4.2 后端

- 只生成一套 `XResp`，列表与详情共用，类上标 `@TreeField(value = "id", nameKey = "<名称属性>")`；
- `parentId`、`sort` 字段正常声明；`children` 由 Hutool `Tree` 输出，不要自己在 Resp 里声明；
- Controller 用 `Api.TREE` 而不是 `Api.PAGE`：`Api.TREE` 在 `BaseController` 中映射为 `:list` 权限；
- Query 只放精确筛选列。关键词搜索放前端做，避免服务端按列过滤后父节点丢失、子节点变成根节点；
- Service 生成三个保护：
  - `beforeCreate`：父级为 0 或父级存在；同级名称重复时给出校验；
  - `beforeUpdate`：父级不能是自己或自己的后代。向上遍历 `parentId` 判断，不依赖数据库递归语法；
    遍历时记录已访问节点，存量脏数据形成环时直接拒绝。并发移动同一子树仍需业务层串行化，
    或改用 `ancestors` 路径列；
  - `beforeDelete`：存在下级时拒绝删除。

### 4.3 前端

- API 用 `getXTree` 请求 `/system/<name>/tree`，类型带 `children?: XResp[]`；
- 列表照 `dept-list.tsx`：`getSubRows`、`getRowId: row => String(row.id)`、`autoResetExpanded: false`、
  `paginateExpandedRows: false`、`manualPagination: true`，不显示分页 footer；
- 第一列照 `dept-columns.tsx`：Chevron 展开、按 `row.depth` 缩进、节点图标；
- 表单用 `ParentTreeSelect` + `toXNodeData`，`currentId` 会禁用自身子树；根节点用
  `allOptionLabel="根节点"`，提交时把 `null` 转成 `0`，回显时把 `0` 转回 `null`；
- 删除弹窗对存在 `children` 的行禁用删除或提示先处理下级。

### 4.4 SQL 与菜单

- 一份建表 changeset，双份方言；菜单只有一页 + 列表/详情/新增/修改/删除按钮；
- 父级选择复用 `TREE` 接口，不需要就不生成 `TREE_DICT`。

## 5. 主从表

### 5.1 表

- 主表按单表规范建；子表增加主表外键（如 `order_id`）、`sort`、审计五列、`tenant_id`、`deleted`；
- 子表外键建索引 `idx_<主表>_id`，并保留 `idx_tenant_id`、`idx_deleted`、审计列索引；
- 子表也参与租户隔离；不参与时按统一规则登记白名单并说明理由。

### 5.2 后端文件

主表：`XDO`、`XQuery`、`XReq`、`XResp`、`XDetailResp`、`XMapper`、`XService`、`XServiceImpl`、`XController`。
子表：`XItemDO`、`XItemReq`、`XItemResp`、`XItemMapper`。子表不生成 Service/Controller。

- `XReq` 增加 `@Valid @NotEmpty List<XItemReq> items`（明细可空时去掉 `@NotEmpty`）；
- `XItemReq` 带可空 `id`：新建为空，更新时定位已有行；
- `XDetailResp extends BaseDetailResp`，重复主表列表字段并增加 `List<XItemResp> items`；
- `XServiceImpl` 用 starter 钩子，保留 `@Transactional`：
  - `afterCreate`：插入子表，外键取 `entity.getId()`，`sort` 按数组顺序赋值；
  - `afterUpdate`：先校验请求里的子表 id 都属于当前主表，再删除被移除的行、更新已有行、插入新行；
  - `beforeDelete`：按主表 ID 批量逻辑删除子表；
  - `get`：`super.get(id)` 后加载子表，按 `sort, id` 排序填回详情；
- 子表 `sort` 由数组顺序生成，不让前端手填；子表 id 不允许跨主表。

### 5.3 前端

- API 类型：`XResp`、`XDetailResp`（含 `items`）、`XItemResp`、`XReq`（含 `items`）、`XItemReq`；
- 表单用 TanStack Form 数组（`form.Field name="items" mode="array"`），行内字段用
  `name={\`items[${index}].field\`}`；`pushValue` 增加行、`removeValue` 删除行；
- 数字字段在表单里存字符串，提交时转 `Number`，照 `demo-form-drawer.tsx` 的写法；
- 增加 `<name>-detail-drawer.tsx`：主表字段用 `DetailGrid`，子表用只读表格；列表行操作增加「详情」；
- 删除弹窗提示「删除后将同时删除明细」。

### 5.4 SQL 与菜单

- 主表与子表可以放在同一 changeset 文件的两个 changeset，或拆成两个文件；mysql/ 与 postgresql/ 同步；
- 菜单只有主表一页与主表按钮，子表复用主表权限，不生成子表菜单。

## 6. 图片/文件字段

- 只存 URL 字符串，列类型 `varchar(512)`，注释写「图片/文件 URL」；后端 Req 加 `@Length(max = 512)`；
- 上传走 `POST /system/common/file`，前端用 `src/lib/api/common.ts` 的 `uploadFile`；
- 图片显示预览，文件显示链接与文件名；支持清除、替换、上传中状态；
- 删除业务记录不会删除文件，文件生命周期由文件管理/回收站负责；需要强绑定附件时改用文件 ID 并等附件模块；
- 仓库已有可复用的媒体上传组件就复用；没有就按 `references/frontend.md` 生成模块内组件，不要引入第二套 UI 库。
