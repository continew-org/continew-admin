---
name: ocn-admin-mysql2pgsql
description: 用户想把 ContiNew Admin 默认数据源切到 PostgreSQL（pgsql），或把应用运行时的 MySQL 整体换成 PostgreSQL 时使用。先只读定位，再按用户选择切换 JDBC、MyBatis 方言、Liquibase 入口和运行时驱动。
---

# 切换应用数据源到 PostgreSQL

1. **先扫描，不写文件。** 在仓库根目录运行（Python 3.9+、Git，无需安装 Python 包）：

   ```bash
   python -I -B .agents/skills/ocn-admin-mysql2pgsql/scripts/scan_mysql_refs.py --root . scan
   ```

   告诉用户哪些 profile 连 MySQL，当前共享方言、主迁移入口和直接驱动是什么。新 clone 扫到 MySQL 是预期起点。

2. **确定范围。** 只说“切到 PG”时先问：“仅改默认 dev，还是所有运行环境改 PG 并移除 MySQL 驱动？”等用户选择再继续；已明确说“只切 dev”或“运行时彻底替换 MySQL”就直接选对应模式。不要创建 `dev-pg`，也不要索取密码。

   | 模式 | 切换结果 |
   |:--|:--|
   | `dev-only` | dev 保留 P6Spy，独立覆盖两项方言并使用独立 PG 迁移入口；保留两个驱动。prod、共享配置和原 master 不动。 |
   | `runtime` | dev 保留 P6Spy，prod 使用裸 PG JDBC 与无默认值的 `${DB_PWD}`。共享方言和 master 都切 PG，应用去掉 MySQL JDBC 依赖。额外运行配置无法确定时，先停下来核对。 |

3. **预览再应用。** 下例仅切 dev；若选择全部替换，两条命令的 `--mode` 都用 `runtime`。先执行 `preview`，向用户展示将改哪些文件、哪些环境不动，再执行 `apply`。预检拒绝时指出文件和原因，不覆盖本地工作，不绕过脚本盲改。仅要求评估时止于预览。

   ```bash
   python -I -B .agents/skills/ocn-admin-mysql2pgsql/scripts/scan_mysql_refs.py --root . preview --mode dev-only
   python -I -B .agents/skills/ocn-admin-mysql2pgsql/scripts/scan_mysql_refs.py --root . apply --mode dev-only
   ```

4. **交付。** 再跑同模式 `preview`，预期 0 个待改文件。只报告模式、文件和还需验证的运行条件，不贴配置值。用户在部署环境注入 PG 和 Redis 的连接信息，按[运行验证与配置边界](references/dialect-mapping.md)构建、启动。静态配置就绪不等于服务已启动。

“移除 MySQL”只涉及应用运行时，不删库、不迁数据，不改 SQL、归档脚本、测试、CI 或 Docker 基建。切换流程不连接任何服务；`scripts/probe_pg.py` 仅供开发者另行获授权后手动排查，不参与扫描、切换或验收。
