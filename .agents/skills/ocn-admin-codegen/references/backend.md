# P2 后端产出（9 个 Java 文件）

落笔前对照 `examples/backend/` 下的同名形态文件——它是本技能唯一一套端到端验证过的产物。

## 放置模块（第一轮问答的「放置位置」落地）

- 包名换算见 SKILL.md §2：package 声明与 import 按「BaseDO 实际父包」推导，
  样例与本文件里的 `top.continew.admin` 只是本仓当前值
- **默认**：`continew-system` 的对应业务子包，路径
  `continew-system/src/main/java/top/continew/admin/system/<domain>/`（domain 如 `goods`、`demo`）
- **新建插件模块**（continew-plugin 下）：按 AGENTS.md 要求——根 POM `<modules>` 与根 POM
  `dependencyManagement` 两处注册（新模块坐标用 `${revision}`）；模块 POM 引公共模块时 groupId 写
  `${project.groupId}`；`continew-server/pom.xml` 加依赖；模块如有独立配置文件，
  记得在 `application.yml` 的 `profiles.include` 装载。模块命名 `continew-plugin-<name>`
- **跨模块暴露公共业务**：接口放 `continew-common` 的 `top.continew.admin.common.api` 包，
  由消费方模块 `api/` 目录提供实现（见 AGENTS.md「内部 API 解耦」），不要模块间直接互依赖实现类

## 逐文件清单（放 `<module>/src/main/java/top/continew/admin/<domain>/`）

1. `model/entity/<X>DO.java` —— extends `BaseDO`，`@TableName("<table>")`，`@Data`；
   **JSON 列字段必须同时加 `@TableField(typeHandler = JacksonTypeHandler.class)` 与
   `@TableName(..., autoResultMap = true)`**（漏后者会导致读出来恒为 null，消息删除接口踩过这个坑）
2. `model/query/<X>Query.java` —— 只放可筛选字段（字段映射轮用户选定的列），implements `Serializable`；
   分页不放进 Query：PAGE 接口的分页参数 `PageQuery` 由 CRUD 套件作为独立方法参数注入
   （参照 NoticeQuery 与 OnlineUserController.page 的真实签名，不要让 Query 继承 PageQuery）
3. `model/req/<X>Req.java` —— 校验注解齐全（@NotBlank/@NotNull/@Size），与 DDL 长度一致；
   复杂场景加 SpEL 校验 `@SpelValid`（`cn.sticki.spel.validator.jakarta.SpelValid`，用法照
   `ClientReq`/`NoticeReq`）
4. `model/resp/<X>Resp.java` 与 `<X>DetailResp.java` —— Resp 放列表字段，DetailResp 继承
   `BaseDetailResp` 并加详情字段（形态照 UserDetailResp/NoticeDetailResp）
5. `mapper/<X>Mapper.java` —— extends `BaseMapper<<X>DO>`；有联表/自定义查询时再加
   `continew-system/src/main/resources/mapper/<X>Mapper.xml`（接口方法与 XML 语句成对出现）
6. `service/<X>Service.java` + `service/impl/<X>ServiceImpl.java` —— extends BaseService 体系：
   接口 extends `BaseService<<X>Resp, <X>DetailResp, <X>Query, <X>Req>`；实现类要用 MyBatis-Plus
   通用方法（list/getById 等）时接口再加 `IService<<X>DO>`（NoticeService/DeptService 加了，
   样例 DemoService 未加），实现类 extends `BaseServiceImpl<<X>Mapper, <X>DO, <X>Resp, <X>DetailResp, <X>Query, <X>Req>>`
   并 implements 接口；类上加 `@Service`、`@RequiredArgsConstructor`，日志用 `@Slf4j`
7. `controller/<X>Controller.java` ——
   `@CrudRequestMapping(value = "/system/goods", api = {...用户选定的 Api 集...})`
   extends `BaseController<<X>Service, <X>Resp, <X>DetailResp, <X>Query, <X>Req>`
   **只写空类体**：CRUD 接口由基类生成，不要在子类里重复声明

## 字段校验与业务提示

`DemoReq` 的名称复用已有 `@NotBlank(message = "{validation.name.required}")` 和 `@Length(max = 64, message = "{validation.name.maxLength}")`。数量新增 `validation.demo.quantity.required`：把 `examples/backend/resources/` 的两份增量分别追加到 `continew-common/src/main/resources/ValidationMessages.properties`、`ValidationMessages_en_US.properties`。保留 `{max}` 等校验属性，不覆盖整份文件。

有业务拒绝条件才在 Service 补提示。参照 `MenuServiceImpl` 的 `AdminMessages.check(exists, "system.menu.titleDuplicate", title)`：模块自有键成对放入 `i18n/business.properties` 和 `i18n/business_en_US.properties`，两边保留相同的 `{0}` 参数。参数错误用 `AdminMessages.reject`；普通 CRUD 成功响应沿用 `i18n/messages` 的 `0`，不另包一层响应。

## 树表追加（在逐文件清单基础上）

- **8 个文件**：不生成独立 `XDetailResp`，用一套 `XResp` 同时做列表与详情，Controller 泛型写
  `BaseController<XService, XResp, XResp, XQuery, XReq>`。
- `XResp` 类上必须标：
  ```java
  @TreeField(value = "id", nameKey = "name")
  ```
  `nameKey` 填真实名称属性（常见 `name`/`title`）；`parentIdKey`、`weightKey`、`childrenKey`
  用默认值就不要再写，默认分别对应 `parentId`/`sort`/`children`。不要在 Resp 里声明 `children`。
- Controller 的 Api 集用 `TREE`，不要用 `PAGE`：
  ```java
  @CrudRequestMapping(value = "/system/goods",
      api = {Api.TREE, Api.GET, Api.CREATE, Api.UPDATE, Api.BATCH_DELETE})
  ```
  `Api.TREE` 的权限码由 `BaseController.getApiName` 映射为 `:list`。
- `XQuery` 只放精确筛选列。关键词搜索放前端做，服务端对平铺列表按列过滤会让父节点丢失，
  子节点变成根节点。
- `XServiceImpl` 生成三个保护：
  - `beforeCreate`：父级为 0 或父级存在；同级名称重复时给出校验；
  - `beforeUpdate`：父级不能是自己或自己的后代，向上遍历 `parentId` 判断；遍历时记录已访问节点，
    存量脏数据形成环时直接拒绝，并发移动同一子树需业务层串行化；
  - `beforeDelete`：存在下级时拒绝删除。
- 树形组装由 starter 的 `CrudServiceImpl.tree` 完成，不手写递归；参考 `DeptResp` 与
  `DeptServiceImpl` 的真实写法。

## 主从表追加（在逐文件清单基础上）

主表仍按上面的 9 个文件产出，另加子表 4 个文件，共 13 个：

| 文件 | 要点 |
|:--|:--|
| `model/entity/<X>ItemDO.java` | extends `BaseDO`；含外键 `xId`、`sort`；`@TableName("<子表>")` |
| `model/req/<X>ItemReq.java` | 可空 `id`（新建为空）、业务字段校验；`sort` 不放进请求，由数组顺序生成 |
| `model/resp/<X>ItemResp.java` | 主键、业务字段、`sort`；extends `BaseResp` 或 implements `Serializable` |
| `mapper/<X>ItemMapper.java` | extends `BaseMapper<<X>ItemDO>`；子表不单独生成 Service/Controller |

- 主表 `XReq` 增加 `@Valid @NotEmpty List<XItemReq> items`（明细可空时去掉 `@NotEmpty`）；
- `XDetailResp extends BaseDetailResp`，重复主表列表字段并增加 `List<XItemResp> items`；
- `XServiceImpl` 注入子表 Mapper，用 starter 钩子，保留 `@Transactional`：
  - `afterCreate`：插入子表，外键取 `entity.getId()`，`sort` 按数组顺序；
  - `afterUpdate`：先校验请求里的子表 id 都属于当前主表，再删除被移除的行、更新已有行、插入新行；
  - `beforeDelete`：按主表 ID 批量逻辑删除子表；
  - `get`：`super.get(id)` 后加载子表，按 `sort, id` 排序填回详情；
- 子表 id 不允许跨主表。校验用 `CheckUtils.throwIf`，不要相信前端传来的外键；
- 子表 `sort` 由数组下标生成，前端不手填；子表也参与租户隔离与逻辑删除。

## 图片/文件字段

- 只存 URL：列 `varchar(512)`，Java String，Req 加 `@Length(max = 512)`；
- 上传走 `POST /system/common/file`（`CommonController.upload`），不要新建上传接口；
- 后端不生成额外文件；前端按 `references/frontend.md` 生成上传组件。

## 署名、注释与 License

全局硬规则见 SKILL.md §6（`@author`/`@since`/注释纪律/License Header，Spotless 会拦缺头的文件）。

## 交付前自查

- Api 集与第一轮问答一致；Api 取值照既有 Controller 用法（NoticeController 标准五件套、
  DeptController 含 TREE/TREE_DICT/EXPORT），不要凭记忆列全；没选 export 就不造导出相关产物
- Query 字段与字段映射轮确认的筛选列逐字一致
- JSON 列的 typeHandler 与 autoResultMap 成对
- 选了 TREE 而表无 `parent_id`：回 P1 补列再生成，不要硬生成；树形组装参照既有树形模块
- 主从表的子表 id 校验、级联删除、排序生成三处都在 Service 里，不要只写前端
- 媒体字段只存 URL，不要存 base64 或本地路径
