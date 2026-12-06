# ocn-admin-codegen 配套样例

三套样例都按技能 P0-P6 产出，照抄可跑通。样例包名与映射表路径按本仓当前值书写（base-package
`top.continew.admin`、业务模块 `continew-system`）；全局改过包名/模块名的仓，先按 SKILL.md §2 的换算规则
以实际值替换 `top/continew/admin` 与模块前缀，再放置文件。

平铺单表 demo 完整演示中英资源、双语校验消息和菜单 `title_en`；树表/主从表样例聚焦结构与事务，
接入 i18n 时按同一规则补充前端资源、后端校验消息和菜单 `title_en`。

| 样例 | 形态 | 入口 | 覆盖点 |
|:--|:--|:--|:--|
| `backend/`、`frontend/`、`db/` | 单表 | 已有表 `biz_demo` | 标准 CRUD、JSON 列、日期时间、菜单 |
| `tree/` | 树表 | 已有表 `biz_category` | `@TreeField`、`Api.TREE`、父级选择、层级删除保护、图片字段 |
| `master-detail/` | 主从表 | 已有表 `biz_order` + `biz_order_item` | 明细行编辑、子表增删改同步、详情展示、级联删除 |

## 1. 单表样例（biz_demo）

输入三要素：

- 建表 DDL：表 `biz_demo`，业务列 `name varchar(64) NOT NULL`、`quantity int NOT NULL DEFAULT 0`、
  `online_time datetime NULL`、`ext_config json NULL`；另含五审计列与 `tenant_id`
- 业务中文名：示例管理（Tag 用「示例管理 API」）
- 权限前缀：`system:demo`（API 路径 `/system/demo`）

| examples 内路径 | 真实放置路径 |
|:--|:--|
| `backend/top/continew/admin/system/demo/controller/DemoController.java` | `continew-system/src/main/java/top/continew/admin/system/controller/DemoController.java` |
| `backend/top/continew/admin/system/demo/service/DemoService.java` | `continew-system/src/main/java/top/continew/admin/system/service/DemoService.java` |
| `backend/top/continew/admin/system/demo/service/impl/DemoServiceImpl.java` | `continew-system/src/main/java/top/continew/admin/system/service/impl/DemoServiceImpl.java` |
| `backend/top/continew/admin/system/demo/mapper/DemoMapper.java` | `continew-system/src/main/java/top/continew/admin/system/mapper/DemoMapper.java` |
| `backend/top/continew/admin/system/demo/model/entity/DemoDO.java` | `continew-system/src/main/java/top/continew/admin/system/model/entity/DemoDO.java` |
| `backend/top/continew/admin/system/demo/model/query/DemoQuery.java` | `continew-system/src/main/java/top/continew/admin/system/model/query/DemoQuery.java` |
| `backend/top/continew/admin/system/demo/model/req/DemoReq.java` | `continew-system/src/main/java/top/continew/admin/system/model/req/DemoReq.java` |
| `backend/top/continew/admin/system/demo/model/resp/DemoResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/DemoResp.java` |
| `backend/top/continew/admin/system/demo/model/resp/DemoDetailResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/DemoDetailResp.java` |
| `frontend/routes/(main)/(app)/system/demo/route.tsx` | `continew-ui/src/routes/(main)/(app)/system/demo/route.tsx` |
| `frontend/routes/(main)/(app)/system/demo/-components/demo-columns.tsx` | `continew-ui/src/routes/(main)/(app)/system/demo/-components/demo-columns.tsx` |
| `frontend/routes/(main)/(app)/system/demo/-components/demo-list.tsx` | `continew-ui/src/routes/(main)/(app)/system/demo/-components/demo-list.tsx` |
| `frontend/routes/(main)/(app)/system/demo/-components/demo-form-drawer.tsx` | `continew-ui/src/routes/(main)/(app)/system/demo/-components/demo-form-drawer.tsx` |
| `frontend/routes/(main)/(app)/system/demo/-components/demo-delete-dialog.tsx` | `continew-ui/src/routes/(main)/(app)/system/demo/-components/demo-delete-dialog.tsx` |
| `frontend/api/demo.ts` | `continew-ui/src/lib/api/demo.ts` |
| `frontend/i18n/resources/demo.ts` | `continew-ui/src/lib/i18n/resources/demo.ts`，含页面文案与本地字段校验 |
| `backend/resources/ValidationMessages.properties` 和 `ValidationMessages_en_US.properties` | 将示例中的条目分别**追加**到 `continew-common/src/main/resources/` 下对应的同名包，保留原有内容 |
| `db/mysql/demo/biz_demo.sql` | `continew-server/src/main/resources/db/changelog/mysql/demo/biz_demo.sql` |
| `db/postgresql/demo/biz_demo.sql` | `continew-server/src/main/resources/db/changelog/postgresql/demo/biz_demo.sql` |
| `db/menu/biz_demo_menu.sql` | `continew-server/src/main/resources/db/changelog/mysql/demo/biz_demo_menu.sql` |
| `db/menu/postgresql/biz_demo_menu.sql` | `continew-server/src/main/resources/db/changelog/postgresql/demo/biz_demo_menu.sql` |

菜单 SQL 在本方言的 `i18n.sql` 之后执行。

## 登记双语资源

在 `continew-ui/src/lib/i18n/messages.ts` 加 `import { demo } from './resources/demo'`，再在导出的 `messages` 对象中展开 `...demo`。`demo.deleteNamed` 的 `{name}` 是业务数据，两种语言都直接插入所选记录的名称。字段校验示例中 `DemoReq.name` 复用仓内两条 `validation.name.*`，`quantity` 用映射表中追加的示例键；前端 Zod 则用 `LocalFieldError` 渲染 `validation.demo*`。

## 2. 树表样例（biz_category）

输入三要素：

- 建表 DDL：表 `biz_category`，业务列 `parent_id bigint NOT NULL DEFAULT 0`、`name varchar(64) NOT NULL`、
  `sort int NOT NULL DEFAULT 999`、`status tinyint NOT NULL DEFAULT 1`、`description varchar(200)`、
  `cover_url varchar(512)`；另含五审计列与 `tenant_id`
- 业务中文名：分类管理（Tag 用「分类管理 API」）
- 权限前缀：`system:category`（API 路径 `/system/category`）

| examples 内路径 | 真实放置路径 |
|:--|:--|
| `tree/backend/top/continew/admin/system/model/entity/CategoryDO.java` | `continew-system/src/main/java/top/continew/admin/system/model/entity/CategoryDO.java` |
| `tree/backend/top/continew/admin/system/model/query/CategoryQuery.java` | `continew-system/src/main/java/top/continew/admin/system/model/query/CategoryQuery.java` |
| `tree/backend/top/continew/admin/system/model/req/CategoryReq.java` | `continew-system/src/main/java/top/continew/admin/system/model/req/CategoryReq.java` |
| `tree/backend/top/continew/admin/system/model/resp/CategoryResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/CategoryResp.java` |
| `tree/backend/top/continew/admin/system/mapper/CategoryMapper.java` | `continew-system/src/main/java/top/continew/admin/system/mapper/CategoryMapper.java` |
| `tree/backend/top/continew/admin/system/service/CategoryService.java` | `continew-system/src/main/java/top/continew/admin/system/service/CategoryService.java` |
| `tree/backend/top/continew/admin/system/service/impl/CategoryServiceImpl.java` | `continew-system/src/main/java/top/continew/admin/system/service/impl/CategoryServiceImpl.java` |
| `tree/backend/top/continew/admin/system/controller/CategoryController.java` | `continew-system/src/main/java/top/continew/admin/system/controller/CategoryController.java` |
| `tree/frontend/routes/(main)/(app)/system/category/route.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/route.tsx` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/category-columns.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/-components/category-columns.tsx` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/category-list.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/-components/category-list.tsx` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/category-form-drawer.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/-components/category-form-drawer.tsx` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/category-tree.ts` | `continew-ui/src/routes/(main)/(app)/system/category/-components/category-tree.ts` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/category-delete-dialog.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/-components/category-delete-dialog.tsx` |
| `tree/frontend/routes/(main)/(app)/system/category/-components/media-upload-field.tsx` | `continew-ui/src/routes/(main)/(app)/system/category/-components/media-upload-field.tsx` |
| `tree/frontend/api/category.ts` | `continew-ui/src/lib/api/category.ts` |
| `tree/db/mysql/category/biz_category.sql` | `continew-server/src/main/resources/db/changelog/mysql/category/biz_category.sql` |
| `tree/db/postgresql/category/biz_category.sql` | `continew-server/src/main/resources/db/changelog/postgresql/category/biz_category.sql` |
| `tree/db/menu/biz_category_menu.sql` | `continew-server/src/main/resources/db/changelog/mysql/category/biz_category_menu.sql` |
| `tree/db/menu/postgresql/biz_category_menu.sql` | `continew-server/src/main/resources/db/changelog/postgresql/category/biz_category_menu.sql` |

## 3. 主从表样例（biz_order + biz_order_item）

输入三要素：

- 建表 DDL：主表 `biz_order`（`order_no`、`customer_name`、`order_time`、`amount`、`status`），
  子表 `biz_order_item`（`order_id`、`product_name`、`quantity`、`price`、`sort`）；两表都含五审计列、
  `tenant_id`、`deleted`
- 业务中文名：订单管理（Tag 用「订单管理 API」）
- 权限前缀：`system:order`（API 路径 `/system/order`）

| examples 内路径 | 真实放置路径 |
|:--|:--|
| `master-detail/backend/top/continew/admin/system/model/entity/OrderDO.java` | `continew-system/src/main/java/top/continew/admin/system/model/entity/OrderDO.java` |
| `master-detail/backend/top/continew/admin/system/model/entity/OrderItemDO.java` | `continew-system/src/main/java/top/continew/admin/system/model/entity/OrderItemDO.java` |
| `master-detail/backend/top/continew/admin/system/model/query/OrderQuery.java` | `continew-system/src/main/java/top/continew/admin/system/model/query/OrderQuery.java` |
| `master-detail/backend/top/continew/admin/system/model/req/OrderReq.java` | `continew-system/src/main/java/top/continew/admin/system/model/req/OrderReq.java` |
| `master-detail/backend/top/continew/admin/system/model/req/OrderItemReq.java` | `continew-system/src/main/java/top/continew/admin/system/model/req/OrderItemReq.java` |
| `master-detail/backend/top/continew/admin/system/model/resp/OrderResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/OrderResp.java` |
| `master-detail/backend/top/continew/admin/system/model/resp/OrderDetailResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/OrderDetailResp.java` |
| `master-detail/backend/top/continew/admin/system/model/resp/OrderItemResp.java` | `continew-system/src/main/java/top/continew/admin/system/model/resp/OrderItemResp.java` |
| `master-detail/backend/top/continew/admin/system/mapper/OrderMapper.java` | `continew-system/src/main/java/top/continew/admin/system/mapper/OrderMapper.java` |
| `master-detail/backend/top/continew/admin/system/mapper/OrderItemMapper.java` | `continew-system/src/main/java/top/continew/admin/system/mapper/OrderItemMapper.java` |
| `master-detail/backend/top/continew/admin/system/service/OrderService.java` | `continew-system/src/main/java/top/continew/admin/system/service/OrderService.java` |
| `master-detail/backend/top/continew/admin/system/service/impl/OrderServiceImpl.java` | `continew-system/src/main/java/top/continew/admin/system/service/impl/OrderServiceImpl.java` |
| `master-detail/backend/top/continew/admin/system/controller/OrderController.java` | `continew-system/src/main/java/top/continew/admin/system/controller/OrderController.java` |
| `master-detail/frontend/routes/(main)/(app)/system/order/route.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/route.tsx` |
| `master-detail/frontend/routes/(main)/(app)/system/order/-components/order-columns.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/-components/order-columns.tsx` |
| `master-detail/frontend/routes/(main)/(app)/system/order/-components/order-list.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/-components/order-list.tsx` |
| `master-detail/frontend/routes/(main)/(app)/system/order/-components/order-form-drawer.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/-components/order-form-drawer.tsx` |
| `master-detail/frontend/routes/(main)/(app)/system/order/-components/order-detail-drawer.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/-components/order-detail-drawer.tsx` |
| `master-detail/frontend/routes/(main)/(app)/system/order/-components/order-delete-dialog.tsx` | `continew-ui/src/routes/(main)/(app)/system/order/-components/order-delete-dialog.tsx` |
| `master-detail/frontend/api/order.ts` | `continew-ui/src/lib/api/order.ts` |
| `master-detail/db/mysql/order/biz_order.sql` | `continew-server/src/main/resources/db/changelog/mysql/order/biz_order.sql` |
| `master-detail/db/postgresql/order/biz_order.sql` | `continew-server/src/main/resources/db/changelog/postgresql/order/biz_order.sql` |
| `master-detail/db/menu/biz_order_menu.sql` | `continew-server/src/main/resources/db/changelog/mysql/order/biz_order_menu.sql` |
| `master-detail/db/menu/postgresql/biz_order_menu.sql` | `continew-server/src/main/resources/db/changelog/postgresql/order/biz_order_menu.sql` |

## 4. query-keys 追加

三套样例各自在 `api/<name>.ts` 末尾 re-export keys，需要追加到 `continew-ui/src/lib/query-keys.ts`
（import 与既有类型导入合并，导出块放在 `noticeKeys` 附近）：

```typescript
import type { DemoPageQuery } from './api/demo'

export const demoKeys = {
  all: ['system', 'demo'] as const,
  lists: () => [...demoKeys.all, 'list'] as const,
  list: (query?: DemoPageQuery) => [...demoKeys.lists(), query] as const,
  details: () => [...demoKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...demoKeys.details(), id] as const
}

export const categoryKeys = {
  all: ['system', 'category'] as const,
  trees: () => [...categoryKeys.all, 'tree'] as const,
  details: () => [...categoryKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...categoryKeys.details(), id] as const
}

export const orderKeys = {
  all: ['system', 'order'] as const,
  lists: () => [...orderKeys.all, 'list'] as const,
  list: (query?: OrderPageQuery) => [...orderKeys.lists(), query] as const,
  details: () => [...orderKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...orderKeys.details(), id] as const
}
```

`OrderPageQuery` 从 `@/lib/api/order` 导入；如果只放一套样例，追加对应的一组即可。

## 5. master.yaml 登记

在 `continew-server/src/main/resources/db/changelog/db.changelog-master.yaml` 对应方言的 `i18n.sql` 之后追加示例表与菜单。MySQL 行生效；PostgreSQL 段当前整段处于注释状态，按注释风格插入，不擅自启用。

```yaml
  - include:
      file: db/changelog/mysql/demo/biz_demo.sql
  - include:
      file: db/changelog/mysql/demo/biz_demo_menu.sql
  - include:
      file: db/changelog/mysql/category/biz_category.sql
  - include:
      file: db/changelog/mysql/category/biz_category_menu.sql
  - include:
      file: db/changelog/mysql/order/biz_order.sql
  - include:
      file: db/changelog/mysql/order/biz_order_menu.sql
#  - include:
#      file: db/changelog/postgresql/demo/biz_demo.sql
#  - include:
#      file: db/changelog/postgresql/demo/biz_demo_menu.sql
#  - include:
#      file: db/changelog/postgresql/category/biz_category.sql
#  - include:
#      file: db/changelog/postgresql/category/biz_category_menu.sql
#  - include:
#      file: db/changelog/postgresql/order/biz_order.sql
#  - include:
#      file: db/changelog/postgresql/order/biz_order_menu.sql
```

**只新增变更集，不改任何已有变更集**（checksum 会失配）。

## 6. 菜单 ID 段位说明

- 单表 demo：4000-4005
- 树表 category：4100-4105
- 主从表 order：4200-4205

存量已占用：1000-2053（系统与监控）、3000-3025（多租户）、7000-7018（能力开放）、8000-8023（任务调度）；
9000-9014 为历史清退段位，已释放可复用。照抄时若与库内数据冲突，整段换号即可。

## 7. 复现步骤

1. 按映射表把文件放回真实路径，登记前端文案域与后端校验资源，并在 `continew-ui/src/lib/query-keys.ts` 追加对应的 keys；
2. 按「master.yaml 登记」一节追加 include；
3. 后端：`./mvnw verify`——四道静态门禁 + 单测；被 Spotless 拦时先 `./mvnw compile -Pformat` 自动修复再重跑；
4. 前端：`cd continew-ui && pnpm fmt && pnpm build && pnpm check`——新路由先由 build 写入 `src/routeTree.gen.ts` 再跑 check（typecheck 依赖该文件）；check 含 fmt:check/lint/typecheck/test/build；不要手改 `routeTree.gen.ts`；
5. 起后端 + 前端，确认菜单已入树（菜单 SQL 已由 Liquibase 执行，或手工执行后授权 admin），
   按表形态执行 `references/verification.md` 第 4 步的实跑项；再用中英两种语言各打开一次页面，
   核对菜单、表单错误和 `?locale=zh-CN` / `?locale=en-US` 下的 `msg`。

## 8. 样例要点

- `ext_config`：`DemoDO` 上 `@TableName(value = "biz_demo", autoResultMap = true)` 与字段
  `@TableField(typeHandler = JacksonTypeHandler.class)` 成对出现，缺后者读取恒为 null；
- `DemoQuery` implements `Serializable`：分页参数 `PageQuery` 由 CRUD 套件作为独立方法参数注入，
  不放进 Query，也不要让 Query 继承 PageQuery；
- `DemoController` 只写空类体：权限码由 `preHandle` 按 Api 集推导；菜单按钮 permission 与 Api 集逐字一致；
- 树表：`CategoryResp` 必须标 `@TreeField(value = "id", nameKey = "name")`，Controller 用 `Api.TREE`；
  TREE 的权限码映射为 `system:category:list`，菜单按钮不要写 `:tree`；
- 树表关键词搜索放在前端，Query 只保留精确筛选列，避免服务端过滤后父节点丢失；
- 主从表：`OrderServiceImpl` 用 starter 的 `afterCreate`/`afterUpdate`/`beforeDelete` 钩子，
  保留基类的 `@Transactional`；子表 id 必须校验属于当前主表；
- 主从表：明细 `sort` 由数组顺序生成，前端不手填；子表不生成独立 Controller 和菜单；
- 唯一索引：多租户表的唯一索引必须带 `tenant_id` 与 `deleted`，否则不同租户不能使用相同编码，
  逻辑删除后编码也无法复用；分类的同级名称唯一索引为 `(name, parent_id, deleted, tenant_id)`；
- 菜单 SQL：MySQL 与 PostgreSQL 各一份，PG 用双引号与 `false`，不要只给 MySQL 一份；
- 图片字段：只存上传接口返回的 URL，不存 base64；删除业务记录不会删除文件；
- 页面菜单 `component` 字段不参与新前端路由解析（路由只认 `path`），为兼容旧约定仍按
  `system/<name>/index` 填写；
- 日期时间：前端表单用 `datetime-local`，提交时补秒并把 `T` 换为空格，与后端 `LocalDateTime` 的
  `yyyy-MM-dd HH:mm:ss` 序列化格式对齐。
