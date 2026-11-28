# ocn-admin-codegen 配套样例：示例管理（biz_demo）

照抄此例可跑通：把下表文件放回真实路径、登记 Liquibase 变更集与菜单 SQL，再跑通 `./mvnw verify` 与 `pnpm check`，登录后即可在「系统管理 → 示例管理」完成增删改查。样例包名与映射表路径按本仓当前值书写（base-package `top.continew.admin`、业务模块 `continew-system`）——全局改过包名/模块名的仓，先按 SKILL.md §2 的换算规则以实际值替换 `top/continew/admin` 与模块前缀，再放置文件。本样例对应技能 P0 问答的「已有表」入口——输入即下方三要素；「业务引导建表」入口产出的 DDL 也应与本样例 biz_demo 同构（审计五列 + tenant_id，deleted 与 tenant_id 均带索引）。

## 输入三要素

- 建表 DDL：表 `biz_demo`，业务列四类各一——`name varchar(64) NOT NULL`（名称）、`quantity int NOT NULL DEFAULT 0`（数量）、`online_time datetime NULL`（上线时间）、`ext_config json NULL`（扩展配置，演示 JSON 列的 autoResultMap 要点）；另含五审计列（create_user/create_time/update_user/update_time/deleted）与 deleted 索引条件
- 业务中文名：示例管理（Tag 用「示例管理 API」）
- 权限前缀：`system:demo`（API 路径 `/system/demo`）

## 文件 → 真实路径映射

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
| `db/menu/biz_demo_menu.sql` | 同一份 INSERT 分别放入 `continew-server/src/main/resources/db/changelog/{mysql,postgresql}/demo/biz_demo_menu.sql`，在本方言的 `i18n.sql` 之后执行 |

## 登记双语资源

在 `continew-ui/src/lib/i18n/messages.ts` 加 `import { demo } from './resources/demo'`，再在导出的 `messages` 对象中展开 `...demo`。`demo.deleteNamed` 的 `{name}` 是业务数据，两种语言都直接插入所选记录的名称。字段校验示例中 `DemoReq.name` 复用仓内两条 `validation.name.*`，`quantity` 用映射表中追加的示例键；前端 Zod 则用 `LocalFieldError` 渲染 `validation.demo*`。

## query-keys 追加

`api/demo.ts` 末尾 re-export `demoKeys`，需在 `continew-ui/src/lib/query-keys.ts` 追加（import 与既有类型导入合并，导出块放在 `noticeKeys` 附近）：

```typescript
import type { DemoPageQuery } from './api/demo'

export const demoKeys = {
  all: ['system', 'demo'] as const,
  lists: () => [...demoKeys.all, 'list'] as const,
  list: (query?: DemoPageQuery) => [...demoKeys.lists(), query] as const,
  details: () => [...demoKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...demoKeys.details(), id] as const
}
```

## master.yaml 登记

在 `continew-server/src/main/resources/db/changelog/db.changelog-master.yaml` 对应方言的 `i18n.sql` 之后追加示例表与菜单。MySQL 行生效，PostgreSQL 段保持项目的注释风格。

```yaml
  - include:
      file: db/changelog/mysql/demo/biz_demo.sql
  - include:
      file: db/changelog/mysql/demo/biz_demo_menu.sql
#  - include:
#      file: db/changelog/postgresql/demo/biz_demo.sql
#  - include:
#      file: db/changelog/postgresql/demo/biz_demo_menu.sql
```

只新增变更集，不修改已经执行的文件。

## 菜单 ID 段位说明

样例自拟段位 4000-4005，页面菜单 4000 挂「系统管理」目录（存量 ID 1000）下。存量已占用：1000-2053（系统与监控）、3000-3025（多租户）、7000-7018（能力开放）、8000-8023（任务调度）；9000-9014 为历史清退段位，已释放可复用。照抄时若与库内数据冲突，整段换号即可。

## 复现步骤

1. 按映射表放置模块文件，登记 `demoKeys`、前端 `demo` 文案域和后端字段校验资源；
2. 按「master.yaml 登记」一节追加 include；
3. 后端：`./mvnw verify`——四道静态门禁 + 单测；被 Spotless 拦时先 `./mvnw compile -Pformat` 自动修复再重跑；
4. 前端：`cd continew-ui && pnpm fmt && pnpm build && pnpm check`——新路由先由 build 写入 `src/routeTree.gen.ts` 再跑 check（typecheck 依赖该文件）；check 含 fmt:check/lint/typecheck/test/build；不要手改 `routeTree.gen.ts`；
5. 在测试环境给自有账号授予示例菜单及按钮权限，两种语言各打开一次页面。用同一个名称新增、修改、查看、删除，确认名称和 JSON 属性原样；验证译名 `Examples`、英文表单错误及 `?locale=en-US` 下缺少数量时的 `Quantity is required.`。

## 样例要点（与常见失败清单对照）

- `ext_config`：`DemoDO` 上 `@TableName(value = "biz_demo", autoResultMap = true)` 与字段 `@TableField(typeHandler = JacksonTypeHandler.class)` 成对出现，缺后者读取恒为 null；
- `DemoQuery` implements `Serializable`：分页参数 `PageQuery` 由 CRUD 套件作为独立方法参数注入，不放进 Query，也不要让 Query 继承 PageQuery；
- `DemoController` 只写空类体：权限码由 `preHandle` 按 Api 集推导——PAGE→`system:demo:list`、GET→`:get`、CREATE→`:create`、UPDATE→`:update`、BATCH_DELETE→`:delete`，菜单按钮 permission 与其逐字一致，Api 集里没有 export 就不造导出按钮；
- `DemoDetailResp` extends `BaseDetailResp` 并重复列表字段（与 `UserDetailResp`/`NoticeDetailResp` 同形态），`extConfig` 只放详情响应；
- 页面菜单 `component` 字段不参与新前端路由解析（路由只认 `path`），为兼容旧约定仍按 `system/demo/index` 填写；
- 日期时间：前端表单用 `datetime-local`，提交时补秒并把 `T` 换为空格，与后端 `LocalDateTime` 的 `yyyy-MM-dd HH:mm:ss` 序列化格式对齐。
