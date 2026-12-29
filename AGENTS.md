# AGENTS.md

本文件为在本代码库中工作的 AI 编程智能体（DeepSeek Harness、Claude Code、Codex、Cursor 等）提供指引。面向人类贡献者的说明请查阅 [CONTRIBUTING.md](./CONTRIBUTING.md)。

## AI 贡献准则

- **不得以 AI 身份在 Issue 或 PR 上发表评论**。讨论区只属于人类。
- **先讨论再实现**：非平凡改动（如新功能、重构）开工前，先在 Issue 评论中与维护者就实现方向达成一致。
- **第三方依赖版本不由本项目管理**：第三方依赖版本统一由父 POM（ContiNew Starter）的依赖管理供给，禁止在模块 POM 中硬编码版本号；升级基础能力通过更换 `continew-starter` parent 版本完成。
- **内部模块依赖统一写 `${project.groupId}`**：模块 POM 中的内部依赖 groupId 一律使用 `${project.groupId}`，版本由根 POM `dependencyManagement`（`${revision}`）统一供给；`<parent>` 与项目自身坐标保持字面量。
- **新增模块需在两处注册**：根 POM 的 `<modules>` 与根 POM `dependencyManagement`。
- **数据库结构变更必须走 Liquibase**：新增或修改变更集后需在 `continew-server/src/main/resources/db/changelog/db.changelog-master.yaml` 登记，且 `mysql/` 与 `postgresql/` 两套 SQL 必须同步提供。
- **新增公共表需登记租户白名单**：不参与租户隔离的表必须加入 `continew-starter.tenant.ignore-tables` 配置。
- **禁止硬编码敏感凭据**：密码、密钥、token 等不得硬编码进配置或源码。`application-prod.yml` 一律使用**无默认值**的环境变量占位符（如 `${DB_PWD}`，未配置即启动失败，强制注入）；`application-dev.yml` 可保留本地示例默认值以保证开箱即用。新增凭据遵循同一模式。
- **披露 AI 使用**：当提交中较大部分由 AI 生成时，请在 commit message 末尾追加 trailer，注明实际使用的智能体，例如：

  ```
  Assisted-by: DeepSeek Harness
  ```
- 贡献流程一律**遵循 [CONTRIBUTING.md](./CONTRIBUTING.md)**。
- **PR 模板与校验规则是机器契约**：修改 `.github/PULL_REQUEST_TEMPLATE.md`（增删段名、checkbox 项、Changelog 表格列）时，必须在**同一 PR** 同步 `.github/workflows/pr-validation.yml` 中 `validate-pr-body` 的规则集（EXPECTED_SECTIONS 段名清单、Changelog 表格列序、checkbox 相关规则），漏同步会使全部 PR 的正文校验失败；规则或模板改动须保持 `Lint workflows` 中 PR 正文校验回归通过。

## 项目概述

ContiNew Admin（Continue New Admin）是基于 ContiNew Starter 构建的多租户中后台管理系统框架，前后端分离：后端为 Spring Boot 4.1.1 / Java 17 的 Maven 多模块工程，前端为 `continew-ui/`（React 19 / Vite 8 / shadcn/ui / Tailwind 4），代码同仓托管，模块职责见下方「仓库地图」。**这是一个可运行的应用项目**（启动类 `top.continew.admin.ContiNewAdminApplication`，位于 continew-server 模块，默认 dev 环境端口 8000），而非类库。

**当前版本**：5.0.0-SNAPSHOT（`${revision}` 统一管理） | **主分支**：`dev` | **Java**：构建基线 JDK 25（产物字节码 17） | **构建**：Maven 3.9.16（`./mvnw`，Windows 为 `mvnw.cmd`）

## 仓库地图

| 目录 | 职责 |
|:--|:--|
| `continew-server` | 打包部署入口（启动类、通用 controller、Liquibase、配置文件） |
| `continew-system` | 核心业务（认证、系统管理各功能） |
| `continew-common` | 公共基类、工具、配置 |
| `continew-plugin` | open / tenant / schedule 可插拔插件 |
| `continew-ui/` | 前端（React 19 / Vite 8 / TanStack Router·Query·Table / shadcn/ui / Tailwind 4 / pnpm），目录职责与硬约束见 [continew-ui/AGENTS.md](continew-ui/AGENTS.md) |

前端与后端同版本、同 tag 发布。

## 核心架构

Maven 多模块工程，根 `pom.xml` 用 `flatten-maven-plugin` 统一 `${revision}` 版本。模块依赖自上而下（server 依赖 system，system 依赖 common）：

| 模块 | 职责 |
|:-----|:-----|
| `continew-server` | 打包部署入口（启动类 + 通用 controller + Liquibase + 配置文件） |
| `continew-system` | 核心业务：auth（系统认证）、system（部门/角色/用户/菜单/字典/文件/公告/系统配置等） |
| `continew-common` | 公共基类、工具、配置（CRUD/MyBatis/Websocket/Doc/Excel/Exception） |
| `continew-plugin` | 独立可插拔插件：open（能力开放 AK/SK）、tenant（多租户 SaaS）、schedule（任务调度） |

### 关键机制

- **内部 API 解耦**：业务模块将对其他模块暴露的公共业务定义为接口，放在 `continew-common` 的 `top.continew.admin.common.api` 包下，由对应 biz 模块的 `api/` 目录提供实现；其他模块依赖 common 的接口而非具体实现，避免循环依赖。新增跨模块调用时遵循此模式。
- **CRUD 套件**：封装于 ContiNew Starter 的 `continew-starter-crud`。`BaseController<S, L, D, Q, C>` + `@CrudRequestMapping(value, api = {...})` 声明即可自动生成 CRUD 接口，`BaseController.preHandle` 根据 API 类型自动生成并校验权限码（如 `POST /system/user` → `system:user:create`）。
- **数据填充**：`xxx/container/` 目录配置 Crane4j 容器，基于注解完成数据映射，减少单字段联表查询。
- **多租户**：`continew-starter.tenant` 行级隔离（LINE），租户 ID 经 `X-Tenant-Id`/`X-Tenant-Code` 头传递，默认租户 `0`。
- **认证与权限**：Sa-Token + JWT（Token 名 `Authorization`，jwt-simple 模式）；前端传入密码经 RSA 公钥加密，后端 `SecureUtils.decryptPasswordByRsaPrivateKey` 解密；数据权限由 `DataPermissionMapper` 提供。内置用户和角色不允许变更。
- **缓存**：ContiNew Starter 多级缓存（Caffeine L1 + Redis L2），注解走 Spring Cache（`@Cacheable` 等），命令式走 `CacheUtils`；`continew-starter.cache.multi.broadcast-enabled` 开启多 JVM 的 L1 失效广播（`evict`/`clear` 生效，`put` 不广播）。
- **ID 生成**：CosID 雪花算法（`COSID`），租户编码生成器前缀 `T`。
- **全局响应**：Starter 全局响应统一封装（`GlobalResponseBodyAdvice`），响应类 `top.continew.starter.web.model.R`。
- **任务调度**：`continew-plugin-schedule` 通过 OpenAPI 对接 Snail Job 服务端，`snail-job.enabled: false` 默认关闭。

### 分层目录约定

每个业务功能按以下子包组织（参考 continew-system 的 auth/system 子包）：

| 子包 | 职责 |
|:--|:--|
| `controller` | REST API |
| `service` / `service.impl` | 业务接口与实现 |
| `mapper` | MyBatis Plus Mapper（XML 统一放 `src/main/resources/mapper/`） |
| `model.entity` / `query` / `req` / `resp` | 实体 / 查询 / 请求 / 响应 |
| `enums` / `constant` / `util` / `config` | 枚举 / 常量 / 工具 / 配置 |
| `container` | Crane4j 数据填充容器配置 |
| `api` | 对外公共业务 API 实现（配合 common.api 接口） |
| `validation` | 自定义校验注解/工具 |

## 构建与运行命令

### 任务分流

按改动类型选择先读的规范与必跑的检查（细节见后文对应小节）：

| 改动类型 | 先读 | 必跑 |
|:--|:--|:--|
| 仅 `continew-ui/` | [continew-ui/AGENTS.md](continew-ui/AGENTS.md) | `pnpm check`（在 `continew-ui/` 下执行，含格式、lint、类型、测试、构建） |
| 仅后端 Java | 本文「提交前门禁」 | `./mvnw verify` |
| 跨端 | 两份 AGENTS.md | 两侧都跑 |
| 仅文档 / 模板 / CI | — | 不跑门禁 |

**跨端契约**：修改后端响应结构、权限码、菜单的 `component` / `path` 字段时，Maven 绿灯不能作为交付依据，必须核对 `continew-ui/` 的消费端（响应结构看 `src/lib/api`，菜单看 `src/navigation`，权限码判断看 `src/hooks/use-permission.ts`），并在同一 PR 中同步文档。

```bash
# 完整构建（validate 阶段 Enforcer -> Spotless -> Checkstyle，编译 + 单元测试与集成测试，verify 阶段 SpotBugs）
./mvnw verify

# 仅编译（含 validate 阶段三道门禁，不含 SpotBugs），仅用于快速迭代，不可作为提交前自检
./mvnw compile

# 编译单个模块（含依赖模块）
./mvnw -pl :continew-system -am compile

# 自动修复格式（被 Spotless 门禁拦截时使用：格式化 + 清理无用 import + 补 License Header）
./mvnw compile -Pformat

# 打包（默认瘦包，依赖、配置外置，生产部署用）
./mvnw package

# 胖包打包（依赖、配置打入 jar）
./mvnw clean package -P fat-jar

# 清理所有 target 目录及 flatten 生成的 .flattened-pom.xml
./mvnw clean
```

单元测试与 Testcontainers 集成测试均随 `./mvnw verify` 一并执行（上下文加载测试 `ContiNewAdminApplicationTests` 继承 `it` 包的 `BaseIntegrationTest`，依赖真实 MySQL/Redis 容器，无 Docker 环境经 `@Testcontainers(disabledWithoutDocker)` 自动跳过）。代码改动的验证方式是执行 `./mvnw verify` 确保门禁与单元测试全部通过。

运行时配置通过环境变量注入，配置文件位于 `continew-server/src/main/resources/config/`（application.yml 通用，application-dev.yml / application-prod.yml 分环境）。

- **非凭据项**（dev/prod 均有默认值）：`DB_HOST`、`DB_PORT`、`DB_USER`、`DB_NAME`；`REDIS_HOST`、`REDIS_PORT`、`REDIS_DB`。
- **凭据项**：dev 保留弱默认值便于本地启动；**prod 无默认值、必须注入，缺失即启动失败**。涉及 `DB_PWD`、`REDIS_PWD`、`FIELD_ENCRYPT_PASSWORD`、`FIELD_ENCRYPT_PUBLIC_KEY` / `FIELD_ENCRYPT_PRIVATE_KEY`，以及启用调度时需要的 `SCHEDULE_PASSWORD`、`SCHEDULE_TOKEN`（Snail Job 控制台密码与接入组 token）。

### 提交前门禁（必须通过）

提交 Java 代码前，AI 智能体**必须**让门禁通过：

1. 执行 `./mvnw verify`。门禁依次为：validate 阶段的 **Enforcer**（构建环境与依赖合规）、**Spotless check**（代码格式）、**Checkstyle**（代码规范），编译后 test 阶段的**单元测试与集成测试**，以及 verify 阶段的 **SpotBugs**（字节码缺陷），任一不通过都会直接构建失败。
2. 若被 Spotless 拦截，执行 `./mvnw compile -Pformat` 自动修复，然后再执行一次 `./mvnw verify` 确认通过。
3. 全部门禁与单元测试通过后才能提交。

> **无需跑门禁**：四道静态门禁与单元测试只作用于 Java 源码与 POM。仅改文档（`*.md`）、运行时配置（`application*.yml`、`*.properties`）、CI workflow 或脚本时，不触发任何门禁，可直接提交，无需执行 `./mvnw verify`。

构建过程**不会修改任何源码文件**；`-Pformat` 是唯一会修改源码的 profile。不要用 IDE 格式化或 `git diff --check` 替代 Spotless 门禁。IDE 格式化引擎是另一套实现，可能放行项目格式化器拒绝的代码。

覆盖率采集（JaCoCo prepare-agent/report）已置于根 POM 顶层 `build/plugins`，日常 `./mvnw verify` 即生成覆盖率报告，供 Sonar 与各模块 `jacoco:check` 门禁共用；`./mvnw verify -Psonar` 仅在此基础上追加 SonarCloud 上传。四层测试体系的边界、落位与 CI 守卫见 [`docs/development/backend/testing.mdx`](docs/development/backend/testing.mdx)。

## 代码风格

遵循**阿里巴巴《Java 开发手册(黄山版)》**（P3C）。全部风格配置集中于 `style/` 目录（OCN-CodeStyle，基于 Apache Nacos 社区代码风格调整，OpenContiNew 社区各项目通用）：

- Eclipse Formatter 配置（唯一事实源，Spotless 使用）：[`style/ocn-eclipse-formatter.xml`](style/ocn-eclipse-formatter.xml)
- IDEA 代码风格（近似映射）：[`style/ocn-idea-code-style.xml`](style/ocn-idea-code-style.xml)
- Checkstyle 规则：[`style/ocn-checkstyle.xml`](style/ocn-checkstyle.xml)
- 风格说明与 IDE 配置指引：[`style/STYLE.md`](style/STYLE.md)

### AI 智能体关键规则

| 规则 | 值 |
|------|-----|
| 缩进 | **4 空格**（禁用 Tab），续行缩进 4 空格 |
| 行宽 | 最多 **100 字符**（由 Spotless 的 Eclipse 格式化器 `lineSplit=100` 强制；Checkstyle `LineLength` 设为 150 仅作兜底） |
| 星号导入 | **禁止**（`AvoidStarImport`），包括静态星导入 |
| 无用 import | **禁止**（`-Pformat` 自动清理） |
| import 顺序 | 静态导入置顶，第三方组居中，JDK 平台组（java/javax/jakarta）收尾；组内按字典序（不含尾部分隔符比较，短前缀在前）、组间空行分隔（`CustomImportOrder` 强制，Spotless 不做排序） |
| 大括号 | `if/else/for/while/do-while` 必须加大括号（`NeedBraces`） |
| 空行 | 连续空行最多保留 1 行（`EmptyLineSeparator`） |
| 类注释 | 必须包含 `@author` 与 `@since` 标签 |
| 方法注释 | 生产代码所有可见性的方法、构造方法（含 `private` 与紧凑构造方法）及注解字段必须有 Javadoc；测试源码豁免存在性检查，详见「Javadoc 门禁」 |
| @since 取值 | 取当前形态首次发布的版本号（如 `5.0.0`），禁止日期；发布后新增的 public/protected 方法补方法级 `@since`，存量不补、private 不标；迁移或重加按"宁新勿旧"取最新版本 |
| @author 署名 | 类级必填，创建者在前、实质贡献者按顺序追加；方法级禁止（第三方来源署名除外）；AI 辅助的类署使用者本人，AI 信息只进 commit trailer |
| 重载方法 | 同一组重载必须相邻声明（`OverloadMethodsDeclarationOrder`） |
| 内联全限定名 | **禁止**（`InlineFullyQualifiedName`：与依赖库同名时应调整类名，而非内联全限定名绕过） |
| 格式化豁免 | `// @formatter:off` 与 `// @formatter:on` 之间的代码不参与格式化 |
| 命名 | `style/` 配置文件与 agent 技能统一使用 `ocn-` 前缀（OCN = OpenContiNew） |

### 注释风格

注释只写当前代码的非显然约束。归属映射：修改历史归 commit message，修复原因与旧实现缺陷归 commit 正文或 PR 正文，两者都不进代码注释。

以下违规注释均出自本仓库 PR diff 或注释整改台账（前 3 例可在 #251、#255 对应分支核实）：

| 违规注释 | 违规点 | 处置 |
|:--|:--|:--|
| `// 先记录仍持有超套餐菜单的受影响角色，删除后再查恒为空集，在线刷新会失效` | 时态拼贴，讲的是已修掉的旧缺陷，读者误以为当前仍有问题 | 改为 `// 受影响角色须在关联删除前查询，删除后无法反查需刷新的在线会话`，或直接删除（顺序已由 InOrder 单测锁定） |
| ` * 回归：菜单权限置空撤销时没有新关联可插入，……已撤销权限在在线用户身上继续生效。` | 「回归：」前缀是变更叙事，正文其余是有效契约说明 | 删前缀，保留契约说明 |
| `（用例设计稿的 3 秒会被入口校验挡掉，属测试侧设计修正，非产品缺陷）` | 设计稿修订叙事，读者看不到设计稿 | 整句删除；阈值与静置窗口的约束说明保留 |
| 通用型：`// 输出调试日志` 置于 `log.debug(...)` 上方 | 复述自明代码 | 删除 |

判定手法：写注释时不看 diff，只看当前文件；把注释单独抽出对着最新代码读，读起来像一段修复说明或旁白，即不合格。

- 块注释平实概括一段动作，单行注释解释非显然约束；用代码里已有的词，不另造需要反推的概括；与相邻块注释同层概括，不重复下级注释。
- 不为自解释代码逐行加注释，密度与周围代码一致。
- Javadoc 写方法、构造方法与类型的契约（生产代码所有可见性方法与构造方法均需具备，见「Javadoc 门禁」）；实现内部只解释非显然决策，不写修复或变更叙事。

### Javadoc 门禁

- 生产代码（`src/main`）中所有可见性的方法、构造方法（含 `private`、`CTOR_DEF` 与紧凑构造方法 `COMPACT_CTOR_DEF`）及注解字段必须有 Javadoc，统一使用多行中文 Javadoc（禁止单行），描述基于实际代码，补齐 `@param`（含泛型参数）、非 `void` 的 `@return` 与必要的 `@throws`。
- `MissingJavadocMethod` 豁免：标注 `@Override`、`@Test`、`@Before`、`@After`、`@BeforeClass`、`@AfterClass`、`@Parameterized`、`@Parameters`、`@Bean`、`@PostConstruct` 的方法，以及方法名匹配 `^set[A-Z].*|^get[A-Z].*|^main$` 的方法（仅首字母大写的驼峰 getter/setter 与精确的 `main`）。
- 测试源码（`src/test`）通过 `style/ocn-suppressions.xml` 豁免 `MissingJavadocMethod` 存在性检查，其他 Checkstyle 规则与既有 Javadoc 的标签、格式校验保持启用。

### License Header

每个新增 Java 源文件**必须**包含 Apache-2.0 License Header，模板见 [`style/license-header`](style/license-header)。Spotless 在 validate 阶段校验，`./mvnw compile -Pformat` 自动补全，无需手工复制。

### Lombok 约定

`lombok.config` 全局配置：继承场景自动应用 `@EqualsAndHashCode(callSuper = true)` 和 `@ToString(callSuper = true)`；**禁用** `@val`、`@Log4j`、`@Log4j2`（报 ERROR），日志统一用 `@Slf4j`。

## PR 约定

所有 PR 必须提交到 `dev` 分支（新功能与功能优化）；维护分支 `x.x.x` 仅接受 bug 修复。请基于目标分支创建特性分支（如 `feat/new-feature`），不要直接修改源分支。遵循 [PR 模板](.github/PULL_REQUEST_TEMPLATE.md)。

**提交格式**：[Conventional Commits（约定式提交）1.0.0](https://www.conventionalcommits.org/zh-hans/v1.0.0/)规范，`<类型>[可选作用域]: <描述>`，破坏性变更在类型或作用域后追加 `!`，如 `feat(system): 新增 xxx`、`feat!:`。

**PR 正文口吻**：以变更者第一人称视角直接陈述改了什么、为什么改，读者是几个月后另一台机器前的人。不写成对当前审查者的会话回复（「如您所问」「现已修复完成」「请查看」），不带汇报腔（「本 PR 完成了以下工作」）。修复原因与修复前后行为对比写在这里（「解决方案」段），不写进代码注释。

**提交前检查**：

```bash
./mvnw verify     # 四道静态门禁与单元测试必须全部通过（被 Spotless 拦截时使用 -Pformat）
```

## 安全漏洞

不得通过 GitHub Issue 报告安全漏洞。请使用 GitHub 私有漏洞报告，详见 [SECURITY.md](./SECURITY.md)。

## 文档（docs/）

本仓库 `docs/` 目录是 ContiNew Admin（含前端 continew-ui）官方文档的**唯一权威源**，经 [continew.top](https://github.com/continew-org/continew.top) 官网仓库构建时汇聚渲染为 `/docs/admin/*`。AI 智能体被指派编写或更新文档时在此目录工作，**开工前必须先读取 [`ocn-doc-writing/SKILL.md`](https://github.com/continew-org/continew.top/blob/main/.agents/skills/ocn-doc-writing/SKILL.md)**（continew.top 仓库，目录结构、frontmatter、链接策略、写作风格禁令的事实源全本），本文件只保留三条硬约束：

- 修改功能代码（尤其接口、配置、行为）必须在**同一 PR** 中同步更新对应文档；纯文档改动无需跑 `./mvnw verify`。
- 类名、配置键、默认值、URL 前缀、权限码、版本号必须以 **admin 源码的具体值**为准，禁止凭印象；示例场景去业务化。
- 同一能力的使用视角（`manual/`）与扩展视角（`development/`）分篇撰写，互不重复。

## Agent Skills

各 agent 工具（DeepSeek Harness / Claude Code / Codex）共用的技能统一存放在 `.agents/skills/` 作为唯一事实源，每个技能一个目录、含 `SKILL.md`。新增技能沿用 `ocn-` 命名前缀。
