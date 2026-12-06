---
name: ocn-admin-codegen
description: >
  continew-admin 业务模块脚手架技能：从业务描述引导设计数据表（含建表确认门），或直接按既有表，
  在前后端双端生成一套配套的增删改查模块。支持单表、树表（自关联 parent_id）与主从表（主表 + 一张明细表），
  字段映射支持图片/文件 URL。后端按 BaseDO / BaseController / CrudRequestMapping 体系产出，
  前端按 TanStack Router / TanStack Form 产出，另含 Liquibase mysql/postgresql 双份 SQL、
  sys_menu 菜单 SQL，以及 query-keys / master.yaml / 租户白名单等集成点登记。
  全程选择题问答确认位置、范围、表形态、API 集与字段映射，生成后自带双端构建自验证。
  用户说"加个 CRUD"、"新增业务模块"、"按这张表生成一套"、"建个管理页面"、"做个树形分类"、
  "订单和明细一起管理"，或只给一段业务描述就想落库建表并配套页面时使用。
  专用于 continew-admin 仓库：技能绑的是本仓分层约定（BaseDO / BaseController / CrudRequestMapping），
  换仓库不成立。
---

# continew-admin 业务模块脚手架

双入口（业务引导建表 / 既有表）、问答式决策、P0-P6 全链路产出、自验证不过不交付。

## 1. 设计原则

- **事实源是当前代码，不是模板**：动手前实读第 2 节清单，import 与注解照抄现状。模板化工具最大的坑是
  模板与框架演进脱节（4.x→5.x 分层写法与前端整套都换过血），本技能靠「读现状」根治，不靠背规范。
- **决策权在用户，节奏靠默认值**：范围、位置、表形态、API 集、字段映射一律问答确认；每轮给推荐默认，
  用户点选即可。
- **全链路一次到位**：代码文件只是产物的一半，`query-keys.ts`、`master.yaml`、菜单 SQL、租户白名单这些
  集成点同批补齐。漏一步集成点就是白屏、403 或启动失败。
- **形态要通用，不为样例过拟合**：单表、树表、主从表共用同一套分层，差异集中在 `references/table-shapes.md`；
  生成时按用户的实际表与列推导，不把样例里的业务名、列名、菜单 ID 写死。
- **过不了自验证不交付**：能自己跑构建就跑，红了自己修；修两轮仍红就停下如实报告，不把失败说成环境问题。

取舍依据（旧版脚手架生成器的弊端逐项对照）见 `references/design-notes.md`，演进本技能前先读它。

## 2. 前置：先读再写（硬性）

**包名与模块名换算（改过包名的仓也能用）**：本技能与样例里的 `top.continew.admin` 及
`continew-common`/`continew-system` 等模块目录名，都是本仓当前值的示例，脚手架用户很可能全局改过。
一切以实际仓为准：BaseDO.java 的实际父包就是 base-package（可与
`continew-server/src/main/resources/config/application.yml` 的 `application.base-package` 交叉核对），
BaseDO 所在模块目录就是公共模块；下方路径与产物的 package 声明、import 按实际值换算书写，不照抄字面量。

开工前必须实际读取以下文件，把真实 import 与注解抄进产物，不要凭记忆生成：

- `continew-common/src/main/java/top/continew/admin/common/base/model/entity/BaseDO.java`
  （已含 id/createUser/createTime/updateUser/updateTime/deleted）
- `continew-common/src/main/java/top/continew/admin/common/base/controller/BaseController.java`
- `continew-system/src/main/java/top/continew/admin/system/controller/NoticeController.java`（精简 CRUD 范例）
- `continew-system/src/main/java/top/continew/admin/system/controller/UserController.java`（带自定义接口与数据权限的范例）
- `continew-system/src/main/java/top/continew/admin/system/service/impl/NoticeServiceImpl.java`
- `continew-system/src/main/java/top/continew/admin/system/model/entity/NoticeDO.java`
- 树表另读：
  `continew-system/src/main/java/top/continew/admin/system/controller/DeptController.java`、
  `.../model/resp/DeptResp.java`、`.../model/query/DeptQuery.java`、`.../service/impl/DeptServiceImpl.java`
- 主从表另读：`continew-ui/src/routes/(main)/(app)/system/notice/-components/notice-detail-drawer.tsx`
  （详情抽屉形态）与 `continew-system/src/main/java/top/continew/admin/system/model/req/NoticeReq.java`
  （集合字段校验写法）
- 前端：
  `continew-ui/src/routes/(main)/(app)/system/notice/route.tsx` 与其 `-components/` 目录、
  `continew-ui/src/lib/api/notice.ts`；
  树表另读 `continew-ui/src/routes/(main)/(app)/system/dept/` 下的 `dept-list.tsx`、
  `dept-columns.tsx`、`dept-form-drawer.tsx`、`continew-ui/src/lib/dept-tree.ts`
- 图片/文件：`continew-system/src/main/java/top/continew/admin/system/controller/CommonController.java`
  的上传接口，以及 `continew-ui/src/lib/api/common.ts` 的 `uploadFile`
- `continew-server/src/main/resources/db/changelog/mysql/main_table.sql` 与
  `postgresql/main_table.sql`（模式 A 照抄标准列写法用）

换算后仍读不到就停，报告缺哪个文件，不要凭猜测继续。

## 3. 交互协议（问答式，先问后动笔）

用 AskUserQuestion（或所在智能体等效的多选问答机制），中文提问。两条铁律：**只问有决策增量的问题**，
先扫一遍用户请求里已明确的项，已明确的不再问；**每问给 ★ 推荐默认**，用户点选即可，一句「都按推荐来」
则后续全走推荐，只保留确认门。每轮最多 4 问（AskUserQuestion 的上限，等效机制按各自上限）；
普通问答全程 ≤3 轮，确认门及其调整重试不计入。

**入口判定（多数时候不用问）**：请求里带了表名 / DDL → 直接模式 B；只有业务描述 → 直接模式 A；
两者皆无（如只说「做个管理页面」）→ 第一轮补问业务对象与入口。

**第一轮（范围三问 + 条件入口问）：**

| 问题 | 选项（★ = 推荐默认） |
|:--|:--|
| 放置位置（决定权限域与子包） | ★continew-system（权限前缀默认 `system:<name>`）；新建插件模块（continew-plugin 下，需两处 POM 注册，前缀默认 `<插件域>:<name>`）；自定义域（说明前缀） |
| 表形态 | ★单表；树表（表内有自关联 `parent_id`，列表按树展示）；主从表（主表 + 一张明细表，明细随主表保存） |
| 生成范围 | ★双端全套（后端 + 前端 + 建表 SQL + 菜单）；仅后端；仅前端；双端不含菜单 |
| （仅无实体信息时问）入口与业务对象 | ★描述业务，由我引导建表（模式 A）；已有表（贴 DDL / 表名，模式 B） |

API 集不再单独占一问：表形态决定基础集。单表与主从表用 PAGE/GET/CREATE/UPDATE/BATCH_DELETE，
树表用 TREE/GET/CREATE/UPDATE/BATCH_DELETE；EXPORT、DICT、TREE_DICT 等追加项在字段映射轮用
「增删」方式确认，能少问就少问。`Api` 取值以既有 Controller 用法为准，见 `references/backend.md`。

**模式 A 第二轮（建表确认门）**：按 `references/table-design.md` 把业务描述整理成表设计草案
（实体拆分、列与类型、标准列、索引、租户、字典联动），产出 MySQL/PostgreSQL 双份 DDL，
问答确认：「按此建表」/「调整（说明改哪，改后重出草案再过门）」/「重来」。**未确认不写任何文件。**
主从表在同一轮把主表、子表、关联列和子表排序方式一起确认，不要先建主表再回头补子表。

**模式 B 第二轮（读表）**：有数据库连接工具（如 dbx MCP）时直接 describe；否则让用户贴
`SHOW CREATE TABLE` 或 DDL。树表或主从表只贴了主表时，明确追问子表/自关联列来源，不要猜。
对照 `references/table-design.md` 的类型映射产出字段映射推荐表。

**字段映射轮（两种模式都要，生成前最后一问）**：先展示推荐映射表（列 → Java 类型 / Query / Resp /
表单组件 / 校验注解，筛选列已按列类型与业务语义预选），再问：

| 问题 | 选项 |
|:--|:--|
| 筛选字段 | ★按预选（映射表打勾列）；清空筛选（仅保留分页）；增删列在 Other 里写「去掉 X / 加 Y」（列多时以此增删，不逐列问） |
| 表单弹层 | ★抽屉（与 system/notice 一致）；对话框 |
| 菜单挂载点 | ★挂「系统管理」既有目录；新建目录（目录菜单本身也是一条 sys_menu，P4 一并产出）；不入菜单（跳过菜单 SQL） |
| 权限前缀与业务名回显 | ★按推荐（`system:<name>` + 从描述提炼的业务名，Tag/菜单标题用）；在 Other 里改 |

字段映射轮的选项是终值：与第一轮冲突时以本轮为准。列名/注释像图片、头像、附件（如 `cover_url`、
`avatar`、`file_url`、`attachment`）时，映射表默认给「图片上传」或「文件上传」；用户可在 Other 里改回
普通输入框。没有媒体列就不提这一项，不额外占问。

## 4. 命名推导表（逐项算，不要意译）

| 输入 | 产物 | 规则 |
|:--|:--|:--|
| 表名 `sys_goods` | 实体类名 | 去掉表前缀（`sys_`/`biz_` 等）后大驼峰 + `DO` → `GoodsDO` |
| 同上 | 类名前缀 | `Goods`（DO 以外的 Query/Req/Resp 共用） |
| 权限前缀 `system:goods` | API 路径 | `/system/goods` |
| 同上 | 接口权限码 | `system:goods:list` / `:create` / `:update` / `:delete` / `:export`；树表的 TREE 也映射为 `:list` |
| 业务名「商品」 | Tag 与注释 | `@Tag(name = "商品管理 API")` |
| 前端路径 | route 目录 | `continew-ui/src/routes/(main)/(app)/system/goods/` |
| 前端 API 文件 | `src/lib/api/goods.ts` | 与 route 目录末段同名（小驼峰） |
| 树表自关联列 | 字段与响应 | `parent_id` → `parentId`；根节点用 `0`；`sort` → `sort` |
| 主表 `biz_order` + 子表 `biz_order_item` | 子表类名前缀 | `OrderItem`；子表外键 `order_id` → `orderId` |
| 子表请求字段 | 主表 Req 集合 | `items`（`List<OrderItemReq>`）；子表 id 可空，新建为空 |

权限码推导规则以 AGENTS.md「关键机制 → CRUD 套件」段为准：`BaseController.preHandle` 根据 API 类型
自动生成并校验权限码（如 `POST /system/user` → `system:user:create`）。不要在代码里手写鉴权注解。

## 5. 工作流（按阶段读参考文档，顺序固定）

| 阶段 | 动作 | 必读 |
|:--|:--|:--|
| P0 问需求 | 第 3 节交互协议，问完再动笔 | — |
| P1 定表 | 模式 A 设计并过确认门 / 模式 B 解析既有表；确定单表、树表或主从表 | `references/table-design.md`、`references/table-shapes.md` |
| P2 后端 | 按形态落位 Java 文件 | `references/backend.md`、`references/table-shapes.md` |
| P3 前端 | route + `-components/` + api + query-keys 登记 | `references/frontend.md`、`references/table-shapes.md` |
| P4 数据与菜单 | 双份 Liquibase 变更集 + master.yaml + 菜单 SQL + 租户白名单 | `references/sql-and-menu.md` |
| P5 自验证 | 双端构建 + 实跑 + 交付 grep | `references/verification.md`、`references/table-shapes.md` |
| P6 交付 | 交付说明（格式见 verification.md），明示 CRUD 之外需人工设计的部分 | — |

P1-P4 中发现前面的决策要改（如 DDL 改列、表形态改主从），回头同步所有受影响产物，不要只改一处。

## 6. 全局硬约束

- 新 Java 文件必带 Apache-2.0 License Header（Spotless 会拦）；`@author` 署使用者本人，`@since` 5.0.0；方法级不署名
- 注释只写当前代码的非显然约束；变更历史进 commit message，修复原因进 PR 正文，不混进代码注释
- **不改任何已有 Liquibase changeset**（checksum 失配即启动失败），只新增
- 第三方依赖版本不硬编码（starter 统一管理）；内部模块依赖 groupId 用 `${project.groupId}`
- 产物先留在工作区，不经用户确认不 commit、不推送
- 产物与文档不提及已退役的旧脚手架工具（本技能前身）；字面量级验收口径属仓库维护约束，见 references/design-notes.md
- **树表**：列表类必须标 `@TreeField(value = "id", nameKey = "<名称属性>")`，父级属性名默认 `parentId`、
  排序属性名默认 `sort`；根节点 `parentId` 用 `0`；Controller 用 `Api.TREE`，不要用 `Api.PAGE`
- **主从表**：子表随主表保存，不单独开 Controller；子表 id 只能属于当前主表；主表与子表的写操作必须在
  同一事务内（复用 starter 的 `@Transactional` 钩子，不要自己重写 create/update）
- **图片/文件**：只存 URL 字符串，使用现有 `POST /system/common/file`；不要新建上传接口，
  不要引入第二套 UI 库
- 生成范围含前端且仓库没有可复用的媒体上传组件时，按 `references/frontend.md` 生成模块内组件

## 7. 常见失败清单（生成时就对照避坑）

| 症状 | 原因 |
|:--|:--|
| 启动时报 Liquibase checksum 不匹配 | 改了已有 changeset 而不是新增 |
| 列表页白屏 404 | 菜单 path 与 routes 目录的 URL 不一致 |
| 页面上去了但接口 403 | 按钮菜单的 permission 与 preHandle 推导出的不一致 |
| 树接口 500，提示缺少 `@TreeField` | 注解没加在 Controller 的列表响应类上 |
| 树页面只有第一层 | Controller 用了 `Api.PAGE`，或前端没传 `getSubRows` |
| 树表菜单 403 | 按钮 permission 写成 `:tree`，实际 TREE 映射为 `:list` |
| 树节点移动后出现环 | 更新时没校验父级不能是自己或后代 |
| 主从表更新后明细重复 | 更新时先插后删，或没按子表 id 做增删改同步 |
| 主从表能改到别人的明细 | 没校验请求里的子表 id 属于当前主表 |
| 主从表删除后明细还在 | 删除钩子没级联删除子表 |
| 图片上传 403 | 用了需要文件管理权限的接口，而不是 `/system/common/file` |
| 图片保存后重新打开丢失 | 只存了本地预览，没有存上传返回的 URL |
| JSON 字段读出恒 null | `@TableName` 漏 autoResultMap |
| PostgreSQL 环境建表失败 | 只写了 mysql/ 那一份 SQL |
| 前端 build 报 routeTree 冲突 | 手改了 routeTree.gen.ts |
| Spotless 拦 License Header | 新 Java 文件没加头，或没跑 -Pformat |
| 联表查询报字段找不到 | 只在 Mapper 接口写了方法，XML 没同步 |
| typecheck 报路由 path 不在 FileRoutesByPath | routeTree.gen.ts 还没收录新路由，先跑一次 build 再 check |

## 配套样例

`examples/` 下有三套按本技能 P0-P6 产出的完整样例，照抄可跑通：

- `examples/backend|frontend|db`：平铺单表 `biz_demo`，入口 = 已有表；
- `examples/tree`：树表 `biz_category`，含 `parent_id`、`sort` 与图片字段 `cover_url`；
- `examples/master-detail`：主从表 `biz_order` + `biz_order_item`，含明细行编辑与详情展示。

平铺单表 demo 完整演示中英资源、双语校验消息和菜单 `title_en`；树表/主从表样例聚焦结构与事务，
接入 i18n 时按同一规则补充前端资源、后端校验消息和菜单 `title_en`。

三套样例的后端、前端、SQL 文件映射与复现步骤见 `examples/README.md`。模式 A 产出的 DDL 应与样例同构
（审计五列 + tenant_id，deleted 与 tenant_id 均带索引；业务表默认参与租户隔离，不参与的登记 ignore-tables）。
