# 核对切换结果

## 配置改在哪里

`continew-server/src/main/resources/config/` 是应用配置目录。`application.yml` 的 `spring.profiles.active` 默认取 `dev`；切换不改激活方式。

| 接入点 | 预期值与范围 |
|:--|:--|
| `spring.datasource.url` / `driver-class-name` | dev：`jdbc:p6spy:postgresql://` / `com.p6spy.engine.spy.P6SpyDriver`；prod 切换时：`jdbc:postgresql://` / `org.postgresql.Driver`。 |
| `mybatis-plus.configuration.database-id` | `pgsql`，选择已有 mapper 分支。`dev-only` 在 dev 覆盖，`runtime` 改共享配置。 |
| `mybatis-plus.extension.pagination.db-type` | `POSTGRE_SQL`，分页插件的枚举值，落点与上项相同。 |
| `spring.liquibase.change-log` | `dev-only` 用 `classpath:/db/changelog/db.changelog-dev-pgsql.yaml`；`runtime` 的 dev 和 prod 都用 `classpath:/db/changelog/db.changelog-master.yaml`。 |
| `continew-common/pom.xml` | `dev-only` 直接声明 `org.postgresql:postgresql` 与 `com.mysql:mysql-connector-j`；`runtime` 仅声明前者，版本由父 POM 管理。 |

JDBC 与默认账号取目标文件自己的 PG 示例，密码沿用活动环境变量绑定，不从注释引入默认值。定制端点、账号或连接策略无法保留时停止。为避免覆盖数据源的账号或密码，本技能不接受在 PG URL 中设置 `user` 或 `password`。`options=-c%20TimeZone=Asia/Shanghai` 设置会话时区，`stringtype=unspecified` 让服务端推断字符串参数类型。保留示例的 `sslmode` 和 `channelBinding`，不要照搬 MySQL 参数。`sslmode=prefer` 允许回退；生产 TLS 和证书策略由部署方确定。`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PWD` 指向实际 PG 实例即可，可以与原 MySQL 不同。

迁移清单以共享 master 中**实际启用**的顶层 `include` 为准，保留顺序，逐个对应到 `db/changelog/postgresql/` 下同名 SQL。不从磁盘搜齐所有 SQL，不执行 SQL，不改 changeset 身份。若返回缺少文件，先核对该次迁移的 PG 版本，不跳过它继续切换。

## 预检停在哪里

工具面向标准 clone 的直接驱动声明、块状 YAML 和无条件 include。在应用模块的默认配置位置发现额外的有效 profile 时，`runtime` 列出文件并停下；`dev-only` 只放行能确认独立的额外 YAML，包含配置导入、profile 组合或不明迁移入口时停止。空白或仅含注释的 `.properties` 不覆盖任何键，其余额外 `.properties` 需人工核对。自定义配置导入、Hikari 连接覆盖、独立 Liquibase 数据源或 schema 不能据外层 JDBC 推断；遇到这些情况先核对实际部署。工作树中要改写的文件必须与 Git 索引、HEAD 一致，已经符合目标的文件不再写。不要替用户清理、暂存或提交改动。

`apply` 在同目录写完并刷盘后才逐项替换，用硬链接保全原件；中途失败会逆序回滚，不覆盖并发改动，也不保证断电时跨文件原子性。

扫描不会加载外部配置、展开环境变量或读取本地 Maven 仓库。外部配置文件、环境变量、命令行参数和 Maven 的传递依赖仍可能改变实际结果。使用非默认 schema 时，核对 PG 角色的 `search_path`、JDBC 的 `currentSchema` 和 Liquibase 的 `default-schema`；未指定 `currentSchema` 不代表一定使用 `public`。

## 用实际产物验证

在仓库根目录用同一 reactor 打出新包，以免 server 用到旧的 common 制品。下面是胖包示例；Windows PowerShell 用 `./mvnw.cmd` 替换 `./mvnw`。构建和启动不由切换脚本执行。

```bash
./mvnw -pl :continew-server -am -Pfat-jar package
jar tf continew-server/target/continew-admin.jar
```

在 `BOOT-INF/lib/` 核对 `postgresql-*.jar`；`dev-only` 还应有 `mysql-connector-j-*.jar`，`runtime` 不应有。仅看 POM 或本机缓存里的 jar 不能确认打包结果。

首次启动前准备空的 PG 库及可建表的角色、Redis 和目标 profile 原有的必需环境变量。prod 的令牌密钥、字段加密密钥等仍需注入；启用任务调度时还需相应的 Snail Job 服务与凭据。只在部署方准备好的环境执行，例如验证默认 dev：

```bash
java -jar continew-server/target/continew-admin.jar --spring.profiles.active=dev
```

验证 prod 时把参数改为 `--spring.profiles.active=prod`。核对 Liquibase 的执行记录、应用启动日志和一次实际业务请求。构建成功不能替代启动验证，切换配置也不会搬迁 MySQL 的历史数据。

复跑工具自身的回归（不连接服务、不改 checkout）：

```bash
python -I -B .agents/skills/ocn-admin-mysql2pgsql/tests/test_switch.py -v
```

可选探针的离线诊断测试：`python -I -B .agents/skills/ocn-admin-mysql2pgsql/tests/test_probe_diagnostics.py -v`（需 JDK 的 `jshell`，仅使用合成异常和模拟 JDK 输出；切换数据源不依赖探针）。
