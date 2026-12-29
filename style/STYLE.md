# 代码风格（OCN-CodeStyle）

OCN-CodeStyle（OCN 即 OpenContiNew 缩写）基于 Apache Nacos 社区代码风格调整而来，整体遵循《阿里巴巴 Java 开发手册》。全部风格配置集中于 `style/` 目录：

| 文件 | 用途 |
|:--|:--|
| `ocn-eclipse-formatter.xml` | Eclipse Formatter Profile，供 Spotless 与 Eclipse 使用 |
| `ocn-idea-code-style.xml` | IntelliJ IDEA Code Style Scheme（与 Eclipse Formatter 同源映射，仅覆盖 Java/XML） |
| `ocn-checkstyle.xml` | Checkstyle 规则（Maven `validate` 阶段门禁） |
| `ocn-suppressions.xml` | Checkstyle 抑制规则（仅对 `src/test` 豁免 `MissingJavadocMethod`），由 Maven Checkstyle 插件通过 `suppressionsLocation` 注入 |
| `ocn-spotbugs-exclude.xml` | SpotBugs 排除清单（豁免需留痕） |
| `license-header` | License Header 模板（Spotless 校验与补全） |

## 命名约定

以下约定用于方法参数、局部变量和 lambda 参数，不据此修改模型字段、JSON 字段、数据库字段、配置键、模板键或对外接口参数。

| 场景 | 约定 | 示例 |
|:--|:--|:--|
| `Collection`、`List`、`Set` | 使用内容或元素名称的复数，不加容器后缀 | `users`、`roleIds` |
| 单值索引 `Map` | 按键取单个值：`单个值名称 + By + 真实键名称` | `userByUsername`、`storageById` |
| 多值分组 `Map` | 按键分组：`复数值名称 + By + 真实键名称` | `filesByStorageId`、`usersByDeptId` |
| 参数、属性等键值集合 | 整体传递或全量遍历，不按单个键取值；按整体职责命名，不套用索引、分组写法 | `authParams`、`headers`、`attributes`、`templateConfigs` |
| 同作用域多组集合 | 用业务角色或状态区分 | `requestedRoleIds`、`existingRoleIds` |
| 原集合与去重结果共存 | 去重结果使用 `distinct` 前缀 | `roleIds`、`distinctRoleIds` |

`data`、`metadata` 等自然集合词按实际含义表达，不机械添加复数。重命名不改变集合类型、去重、排序或遍历顺序。上述集合写法是本项目的选择，不将手册中的推荐表述为行业强制要求。

对象变量按职责命名：方法参数和局部变量中的请求、查询、响应模型，同作用域只有一个时默认分别用 `req`、`query`、`resp`，不补类型名或业务名；同作用域出现两个及以上同类模型时，全部用业务角色区分，如 `createReq`、`storageReq`，不混用裸名与具名。从依赖服务取得并参与业务计算的领域对象（如 `client`、`userDetailResp`）以及复制转换中的 `source`、`target` 用业务名，不套默认名；框架 `HttpServletRequest request`、`HttpServletResponse response` 等保留原名。DO、DTO、VO 实例使用业务名，如 `user`、`tenant`，不复制类型后缀。日志框架字段保留 `log`，日志实体用 `logEntity`。

请求、响应类使用 `Req`、`Resp` 后缀，分别放在 `model.req`、`model.resp` 包。参数改名须同步 Javadoc、表达式及间接引用；隐式绑定的 HTTP 参数名、MyBatis 默认集合别名等按现有契约保留。

## IntelliJ IDEA

### 导入代码风格

```
Settings/Preferences → Editor → Code Style → 齿轮图标 → Import Scheme → IntelliJ IDEA code style XML
```

选择 `style/ocn-idea-code-style.xml`，导入后确认当前 Scheme 为 `OCN-CodeStyle`。

### 插件（可选，用于开发期实时发现问题）

#### Checkstyle

[Checkstyle-IDEA](https://plugins.jetbrains.com/plugin/1065-checkstyle-idea)

1. `Settings → Tools → Checkstyle`
2. 插件内的 Checkstyle 版本设置为 **11.0.0**（与项目 `checkstyle.version` 一致，Java 17 支持所需）
3. 扫描范围勾选 `Include test sources`
4. 添加规则文件 `style/ocn-checkstyle.xml` 并设为 Active

#### SpotBugs

[SpotBugs-IDEA](https://plugins.jetbrains.com/plugin/14014-spotbugs)

1. `Settings → Plugins` 搜索 "SpotBugs" 并安装
2. 提交前对修改的代码运行分析，提前发现潜在缺陷

## Eclipse

`Window → Preferences → Java → Code Style → Formatter → Import`，选择 `style/ocn-eclipse-formatter.xml`，并在 `Active profile` 中选用新导入的 profile。

## Spotless 自动格式化（最终事实）

Spotless 使用 Eclipse JDT 格式化引擎执行 `ocn-eclipse-formatter.xml`，绑定在 Maven `validate` 阶段作为门禁：

```bash
./mvnw verify             # 门禁检查：格式不符合将直接构建失败（四道静态门禁 + 单元测试）
./mvnw compile -Pformat   # 自动修复：格式化 + 清理 import + 补 License Header
```

### 关键规则

| 规则 | 值 |
|:--|:--|
| 缩进 | 4 空格（禁用 Tab） |
| 续行缩进 | 4 空格 |
| 行宽 | 100 字符 |
| 空行保留 | 1 行 |
| 行尾空白 | 禁止（`trimTrailingWhitespace` 强制，空行必须完全空白） |
| Import | 自动清理无用 import |
| License Header | `validate` 阶段校验，缺失或不符合自动补全 |
| 区间跳过 | `// @formatter:off` 与 `// @formatter:on` 之间的代码不参与格式化 |

### Javadoc 规则

| 规则 | 值 |
|:--|:--|
| 适用范围 | 生产代码（`src/main`）所有可见性的方法、构造方法（含 `private`、`CTOR_DEF` 与紧凑构造方法 `COMPACT_CTOR_DEF`）及注解字段必须有 Javadoc |
| 写法 | 多行中文 Javadoc，禁止单行；描述基于实际代码，补齐 `@param`（含泛型参数）、非 `void` 的 `@return` 与必要的 `@throws` |
| 存在性检查豁免 | 标注 `@Override`、`@Test`、`@Before`、`@After`、`@BeforeClass`、`@AfterClass`、`@Parameterized`、`@Parameters`、`@Bean`、`@PostConstruct` 的方法，以及方法名匹配 `^set[A-Z].*|^get[A-Z].*|^main$` 的方法（仅首字母大写的驼峰 getter/setter 与精确的 `main`） |
| 测试源码 | `src/test` 通过 `ocn-suppressions.xml` 豁免 `MissingJavadocMethod` 存在性检查，其他 Checkstyle 规则与既有 Javadoc 的标签、格式校验保持启用 |
| 抑制文件注入 | `ocn-checkstyle.xml` 中的 `SuppressionFilter` 读取属性 `checkstyle.suppressions.file`，Maven Checkstyle 插件通过 `suppressionsLocation` 注入 `style/ocn-suppressions.xml`；独立使用 `ocn-checkstyle.xml` 时须自行提供 `checkstyle.suppressions.file` 属性 |
| `@since` | `private` 方法不标，存量方法与构造方法不补；仅发布后新增的 public/protected 方法补方法级 `@since` |

### 与 IDE 格式化的关系

`ocn-idea-code-style.xml` 是 `ocn-eclipse-formatter.xml` 的同源映射，逐项对齐其语义（空行必须完全空白、字段间空行有则保留无则不插、注释不参与重排、保留手工换行等）。两套格式化引擎仍是不同实现，个别换行场景无法字节级一致。**Spotless 检查是唯一事实标准**：以 `./mvnw verify` 通过为准，IDE 内格式化仅用于编辑期舒适度。

建议同时开启 `Settings → Editor → General → On Save → Remove trailing spaces: All`：打字期产生的行尾空白（含空行缩进）在保存时自动清除。
