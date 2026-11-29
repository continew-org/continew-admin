"""Regression tests for scan/preview/apply. All checkout writes and Git objects stay in memory."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import hashlib
import importlib.util
import io
from pathlib import Path
import stat
import sys
import unittest
from unittest.mock import Mock, patch
import xml.etree.ElementTree as ET


SCRIPT = Path(__file__).resolve().parents[1] / 'scripts' / 'scan_mysql_refs.py'
spec = importlib.util.spec_from_file_location('pg_switch', SCRIPT)
pg = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = pg
spec.loader.exec_module(pg)

MASTER = pg.RES + '/' + pg.MASTER
DEV_LOG = pg.RES + '/' + pg.DEV_LOG
MARK = 'fixture-private-value'
MYSQL_URL = ('${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME:continew_admin}?connectionTimeZone=Asia/Shanghai'
             '&useSSL=true&useUnicode=true&characterEncoding=utf8&rewriteBatchedStatements=true&autoReconnect=true'
             '&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true')
OPTIONS = '?options=-c%20TimeZone=Asia/Shanghai&channelBinding=prefer&stringtype=unspecified'
POM_START = '<project xmlns="http://maven.apache.org/POM/4.0.0">'
DRIVER_POM = POM_START + '''
    <dependencies>
        <!-- MySQL Java 驱动 -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
        </dependency>

        <!-- PostgreSQL Java 驱动 -->
        <!--<dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
        </dependency>-->
    </dependencies>
</project>
'''
BASE_YAML = '''spring:
  profiles:
    active: ${PROFILES_ACTIVE:dev}
mybatis-plus:
  configuration:
    database-id: mysql
  extension:
    pagination:
      db-type: MYSQL
'''


def profile(dev: bool) -> str:
    spy = 'p6spy:' if dev else ''
    pwd = '${DB_PWD:' + MARK + '}' if dev else '${DB_PWD}'
    return f'''spring.datasource:
  type: com.zaxxer.hikari.HikariDataSource
  url: jdbc:{spy}mysql://{MYSQL_URL}
  username: ${{DB_USER:root}}
  password: {pwd}
  driver-class-name: {pg.SPY if dev else 'com.mysql.cj.jdbc.Driver'}
  #  # PostgreSQL 配置
  #  url: jdbc:{spy}postgresql://pg-host:5544/pg-db{OPTIONS}
  #  username: ${{DB_USER:pg-role}}
  #  password: ${{DB_PWD:pg-dev-sample}}
  #  driver-class-name: {pg.SPY if dev else 'org.postgresql.Driver'}
  hikari:
    maximum-pool-size: 20
spring.liquibase:
  enabled: true
  change-log: classpath:/db/changelog/db.changelog-master.yaml
'''


def sql(db: str, suffix: str) -> str:
    return pg.RES + '/db/changelog/' + db + '/' + suffix


class MemoryRepo(pg.Repo):
    """The CLI uses the real planner, Git cleanliness checks and write loop on these streams."""

    def __init__(self) -> None:
        self.root = SCRIPT.parent
        self.opened: list[str] = []
        self.io = Mock()
        self.modes: dict[str, int] = {}
        self.inodes: dict[str, int] = {}
        self.serial = 0
        self.files = {'pom.xml': POM_START + '<modules><module>continew-server</module><module>continew-common</module>'
                      '<module>continew-tests</module></modules></project>',
                      'continew-server/pom.xml': POM_START + '</project>', pg.POM: DRIVER_POM,
                      pg.BASE: BASE_YAML, pg.DEV: profile(True), pg.PROD: profile(False), MASTER: 'databaseChangeLog:\n',
                      'continew-tests/src/test/resources/application-it.yml': 'test data remains unchanged\n'}
        self.includes = [f'plugin/v{n}.sql' for n in (4, 1, 6, 2, 5, 3, 7)]
        for suffix in self.includes:
            self.files[MASTER] += f'  - include:\n      file: db/changelog/mysql/{suffix}\n'
            for db in ('mysql', 'postgresql'):
                self.files[sql(db, suffix)] = '-- existing SQL\n'
        self.files[sql('postgresql', 'unregistered.sql')] = '-- not in master\n'
        self.head = self.files.copy()
        self.index = self.head.copy()

    def children(self, name: str) -> list[str]:
        prefix = name + '/' if name else ''
        return sorted({key[len(prefix):].split('/')[0] for key in self.files if key.startswith(prefix)})

    def text(self, name: str) -> str:
        if name not in self.files:
            raise pg.Blocked('missing ' + name)
        return self.files[name].replace('\r\n', '\n')

    def exists(self, name: str) -> bool:
        return name in self.files

    def git(self, cmd: str, *args: str) -> bytes:
        def oid(value: str) -> str:
            return hashlib.sha256(value.encode()).hexdigest()

        name = args[-1]
        if cmd == 'rev-parse':
            return str(self.root).encode()
        if cmd == 'cat-file':
            return next(value.encode() for value in self.head.values() if oid(value) == name)
        if cmd == 'ls-tree':
            return f'100644 blob {oid(self.head[name])}\t{name}\0'.encode() if name in self.head else b''
        if cmd == 'ls-files':
            return f'100644 {oid(self.index[name])} 0\t{name}\0'.encode() if name in self.index else b''
        raise AssertionError(cmd)

    def info(self, name: str) -> Mock:
        if name not in self.inodes:
            self.serial += 1
            self.inodes[name] = self.serial
        inode = self.inodes[name]
        return Mock(st_dev=1, st_ino=inode, st_mode=stat.S_IFREG | self.modes.get(name, 0o644), st_mtime_ns=0,
                    st_nlink=sum(i == inode and k in self.files for k, i in self.inodes.items()))

    def stage(self, name: str, data: bytes, template: str) -> tuple[str, pg.Image]:
        self.io('write', name)
        self.serial += 1
        temp = name + '.stage' + str(self.serial)
        self.files[temp] = data.decode()
        self.modes[temp] = stat.S_IMODE(self.info(template).st_mode)
        return temp, pg.Image.of(data, self.info(temp))

    def publish(self, source: str, destination: str, *, exclusive: bool) -> None:
        if destination in pg.WRITABLE:
            self.io('undo' if source.endswith('.bak') else 'publish', destination)
        if exclusive and destination in self.files:
            raise FileExistsError(destination)
        self.files[destination] = self.files[source]
        self.inodes[destination] = self.info(source).st_ino
        self.modes[destination] = self.modes.get(source, 0o644)
        if not exclusive:
            self.files.pop(source)
        if destination in pg.WRITABLE:
            self.opened.append(destination)
            if not source.endswith('.bak'):
                self.io('published', destination)

    def path(self, name: str) -> Mock:
        def unlink() -> None:
            if name in pg.WRITABLE:
                self.io('undo', name)
            self.files.pop(name)

        result = Mock(spec=Path)
        result.exists.side_effect = lambda: self.exists(name)
        result.read_bytes.side_effect = lambda: self.files[name].encode()
        result.stat.side_effect = lambda: self.info(name)
        result.unlink.side_effect = unlink
        return result


class SwitchTests(unittest.TestCase):
    def setUp(self) -> None:
        self.repo = MemoryRepo()

    def cli(self, command: str, mode: str | None = None) -> tuple[int, str]:
        args = ['--root', str(self.repo.root), command] + (['--mode', mode] if mode else [])
        with patch.object(pg, 'Repo', return_value=self.repo), patch.object(pg.os, 'access', return_value=True):
            with redirect_stdout(io.StringIO()) as out, redirect_stderr(io.StringIO()) as err:
                try:
                    code = pg.main(args)
                except SystemExit as exc:
                    code = exc.code
        output = out.getvalue() + err.getvalue()
        for private in (MARK, 'pg-dev-sample', 'old-role', 'pg-role', 'old-host', 'pg-host'):
            self.assertNotIn(private, output)
        return code, output

    def run_ok(self, command: str, mode: str | None = None) -> str:
        code, output = self.cli(command, mode)
        self.assertEqual(0, code, output)
        return output

    def assert_blocked(self, expected: str, mode: str = 'runtime') -> None:
        before = self.repo.files.copy()
        for command in ('preview', 'apply'):
            code, output = self.cli(command, mode)
            self.assertEqual(1, code, output)
            self.assertIn(expected, output)
        self.assertEqual(before, self.repo.files)
        self.assertEqual([], self.repo.opened)

    def set_tracked(self, name: str, text: str) -> None:
        for store in (self.repo.files, self.repo.head, self.repo.index):
            store[name] = text

    def drivers(self) -> list[str]:
        project = ET.fromstring(self.repo.files[pg.POM])
        return [d.text for d in project.findall('./{*}dependencies/{*}dependency/{*}artifactId')]

    def assert_registered(self, name: str) -> None:
        paths = [line.strip().removeprefix('file: ') for line in self.repo.files[name].splitlines() if 'file:' in line]
        self.assertEqual(['db/changelog/postgresql/' + suffix for suffix in self.repo.includes], paths)

    def assert_repeat(self, mode: str) -> None:
        before, opened = self.repo.files.copy(), self.repo.opened.copy()
        for cmd in ('preview', 'apply'):
            self.assertIn('0 个文件', self.run_ok(cmd, mode))
        self.assertEqual(before, self.repo.files)
        self.assertEqual(opened, self.repo.opened)

    def test_scan_and_ambiguous_request_never_write(self) -> None:
        before = self.repo.files.copy()
        scan = self.run_ok('scan')
        self.assertIn('mysql / MYSQL', scan)
        self.assertIn('7 个已登记', scan)
        for cmd in ('preview', 'apply'):
            self.assertEqual(2, self.cli(cmd)[0])
        self.assertIn('3 个文件', self.run_ok('preview', 'dev-only'))
        self.assertIn('5 个文件', self.run_ok('preview', 'runtime'))
        self.assertEqual(before, self.repo.files)
        self.assertEqual([], self.repo.opened)

    def test_dev_only_keeps_prod_shared_master_and_two_drivers(self) -> None:
        self.repo.files[pg.CONFIG + '/application-qa.yml'] = profile(False)
        self.repo.files[pg.CONFIG + '/application-dev.properties'] = '\n\n# a comment\n! another\n'
        before = self.repo.files.copy()
        self.run_ok('apply', 'dev-only')
        self.assertEqual({pg.POM, pg.DEV, DEV_LOG}, set(self.repo.opened))
        self.assertEqual({k: v for k, v in before.items() if k not in self.repo.opened},
                         {k: v for k, v in self.repo.files.items() if k not in self.repo.opened})
        dev = self.repo.files[pg.DEV]
        self.assertIn('  url: jdbc:p6spy:postgresql://pg-host:5544/pg-db' + OPTIONS, dev)
        self.assertIn('  username: ${DB_USER:pg-role}', dev)
        self.assertIn('  password: ${DB_PWD:' + MARK + '}\n', dev)
        self.assertIn('    database-id: pgsql\n  extension:\n    pagination:\n      db-type: POSTGRE_SQL', dev)
        self.assertIn('change-log: classpath:/db/changelog/db.changelog-dev-pgsql.yaml', dev)
        self.assertNotIn('socketTimeout', dev)
        self.assert_registered(DEV_LOG)
        self.assertEqual(['mysql-connector-j', 'postgresql'], self.drivers())
        self.assert_repeat('dev-only')

    def test_runtime_replaces_all_application_bindings_only(self) -> None:
        self.repo.files[pg.CONFIG + '/application.properties'] = '\n\n'
        before = self.repo.files.copy()
        self.run_ok('apply', 'runtime')
        self.assertEqual({pg.BASE, pg.DEV, pg.PROD, MASTER, pg.POM}, set(self.repo.opened))
        self.assertEqual({k: v for k, v in before.items() if k not in self.repo.opened},
                         {k: v for k, v in self.repo.files.items() if k not in self.repo.opened})
        for name, prefix, driver in ((pg.DEV, 'p6spy:', pg.SPY), (pg.PROD, '', 'org.postgresql.Driver')):
            content = self.repo.files[name]
            self.assertIn('  url: jdbc:' + prefix + 'postgresql://pg-host:5544/pg-db' + OPTIONS, content)
            self.assertIn('  driver-class-name: ' + driver, content)
            self.assertIn('change-log: classpath:/db/changelog/db.changelog-master.yaml', content)
        self.assertIn('  password: ${DB_PWD}\n', self.repo.files[pg.PROD])
        self.assertNotIn('pg-dev-sample', self.repo.files[pg.PROD])
        self.assertEqual(BASE_YAML.replace('mysql', 'pgsql').replace('MYSQL', 'POSTGRE_SQL'), self.repo.files[pg.BASE])
        self.assert_registered(MASTER)
        self.assertEqual(['postgresql'], self.drivers())
        self.assert_repeat('runtime')

    def test_runtime_can_follow_a_clean_dev_only_switch(self) -> None:
        self.run_ok('apply', 'dev-only')
        self.repo.head = self.repo.files.copy()
        self.repo.index = self.repo.head.copy()
        independent = self.repo.files[DEV_LOG]
        self.run_ok('apply', 'runtime')
        self.assertEqual(independent, self.repo.files[DEV_LOG])
        self.assertIn('change-log: classpath:/db/changelog/db.changelog-master.yaml', self.repo.files[pg.DEV])
        self.assertEqual(['postgresql'], self.drivers())
        self.assert_repeat('runtime')

    def test_missing_seventh_counterpart_blocks_before_writes(self) -> None:
        missing = sql('postgresql', self.repo.includes[-1])
        self.repo.files.pop(missing)
        for mode in ('dev-only', 'runtime'):
            self.assert_blocked(missing, mode)

    def test_additional_runtime_profile_or_override_is_not_missed(self) -> None:
        for extra in (pg.RES + '/application-staging.yml', 'config/client/application.properties',
                      'continew-common/src/main/resources/config/application-prod.properties'):
            with self.subTest(extra=extra):
                self.repo = MemoryRepo()
                self.repo.files[extra] = 'spring.datasource.url=jdbc:mysql://old-host/old-db'
                self.assertIn(extra, self.run_ok('scan'))
                self.assert_blocked(extra)

    def test_hikari_and_liquibase_overrides_are_not_certified(self) -> None:
        for key in ('spring.datasource.hikari.jdbc-url', 'spring.datasource.hikari.data-source-properties.url',
                    'spring.liquibase.url', 'spring.liquibase.default-schema', 'spring.config.import'):
            with self.subTest(key=key):
                self.repo = MemoryRepo()
                self.repo.files[pg.DEV] += key + ': ' + MARK + '\n'
                self.assert_blocked(pg.DEV, 'dev-only')

    def test_conditional_or_indirect_migration_is_not_rewritten(self) -> None:
        for row in ('      labels: custom', '  - includeAll:', '  - changeSet:'):
            with self.subTest(row=row):
                self.repo = MemoryRepo()
                self.repo.files[MASTER] += row + '\n'
                self.assert_blocked(MASTER)

    def test_dirty_or_staged_pom_blocks_the_entire_write_set(self) -> None:
        for staged in (False, True):
            with self.subTest(staged=staged):
                self.repo = MemoryRepo()
                store = self.repo.index if staged else self.repo.files
                store[pg.POM] += '\n'
                self.assert_blocked(pg.POM, 'dev-only')

    def test_existing_dev_entry_is_not_overwritten(self) -> None:
        self.repo.files[DEV_LOG] = self.repo.files[MASTER].replace('/mysql/', '/postgresql/')
        self.repo.files[DEV_LOG] += '  - include:\n      file: db/changelog/postgresql/unregistered.sql\n'
        self.assert_blocked(DEV_LOG, 'dev-only')

    def test_nonstandard_drivers_and_prod_password_fail_closed(self) -> None:
        self.repo.files[pg.POM] = DRIVER_POM.replace('<groupId>com.mysql</groupId>', '<scope>test</scope><groupId>com.mysql</groupId>')
        self.assert_blocked(pg.POM)
        self.repo = MemoryRepo()
        self.repo.files[pg.PROD] = profile(False).replace('password: ${DB_PWD}\n', 'password: ${DB_PWD:' + MARK + '}\n')
        self.assert_blocked(pg.PROD)

    def test_committed_dev_password_binding_stays_mandatory(self) -> None:
        for mode, binding in (('dev-only', '${DB_PWD}'), ('runtime', '${SITE_DB_PWD}')):
            with self.subTest(mode=mode):
                self.repo = MemoryRepo()
                self.set_tracked(pg.DEV, profile(True).replace('${DB_PWD:' + MARK + '}', binding))
                self.run_ok('apply', mode)
                active = [line.strip() for line in self.repo.files[pg.DEV].splitlines() if line.strip().startswith('password:')]
                self.assertEqual(['password: ' + binding], active)
                self.assert_repeat(mode)

    def test_custom_mysql_connection_policy_is_not_discarded(self) -> None:
        for old, new, field in (('${DB_HOST:127.0.0.1}', '${SITE_HOST:' + MARK + '}', 'url'),
                                ('${DB_PORT:3306}', '${DB_PORT:43306}', 'url'),
                                ('${DB_NAME:continew_admin}', MARK, 'url'),
                                ('useSSL=true', 'sslMode=VERIFY_IDENTITY', 'url'),
                                ('useSSL=true', 'useSSL=true&connectTimeout=7000', 'url'),
                                ('${DB_USER:root}', '${SITE_USER:' + MARK + '}', 'username'),
                                ('${DB_PWD:' + MARK + '}', MARK, 'password')):
            with self.subTest(field=field, original=old.split(':')[0]):
                self.repo = MemoryRepo()
                self.set_tracked(pg.DEV, profile(True).replace(old, new, 1))
                self.assert_blocked('spring.datasource.' + field, 'dev-only')

    def test_pg_auth_query_keys_rejected_in_candidate_and_active_url(self) -> None:
        for file, active, key in ((pg.PROD, False, 'user'), (pg.DEV, False, 'password'),
                                  (pg.PROD, True, 'password'), (pg.DEV, True, 'User'),
                                  (pg.PROD, False, '%75ser'), (pg.PROD, False, '${QUERY_KEY}')):
            with self.subTest(file=file, active=active, key=key):
                self.repo = MemoryRepo()
                if active:
                    self.run_ok('apply', 'runtime')
                    self.repo.opened.clear()
                self.set_tracked(file, self.repo.files[file].replace(OPTIONS, OPTIONS + '&' + key + '=' + MARK))
                self.assert_blocked('spring.datasource.url')

    def test_dev_only_stops_on_indirect_extra_profile(self) -> None:
        for ext, content in (('yml', 'spring:\n  config:\n    import: classpath:/config/application-dev.yml\n'),
                             ('yaml', 'spring.profiles.include: dev\n'),
                             ('properties', 'spring.config.import=optional:classpath:/config/application-dev.yml\n'),
                             ('yml', 'spring.liquibase.change-log: classpath:/db/changelog/db.changelog-dev-pgsql.yaml\n')):
            with self.subTest(ext=ext, setting=content.split(':')[0]):
                self.repo = MemoryRepo()
                extra = pg.CONFIG + '/application-qa.' + ext
                self.set_tracked(extra, content)
                self.assertIn(extra, self.run_ok('scan'))
                self.assert_blocked(extra, 'dev-only')

    def test_scan_validates_only_the_referenced_dev_entry(self) -> None:
        self.repo.files[DEV_LOG] = 'unused custom entry\n'
        self.run_ok('scan')
        for problem in ('missing', 'reordered', 'missing-sql'):
            with self.subTest(problem=problem):
                self.repo = MemoryRepo()
                self.run_ok('apply', 'dev-only')
                self.repo.opened.clear()
                expected = DEV_LOG
                if problem == 'missing':
                    self.repo.files.pop(DEV_LOG)
                elif problem == 'reordered':
                    text = self.repo.files[DEV_LOG]
                    self.repo.files[DEV_LOG] = text.replace('v4.sql', 'tmp.sql').replace('v1.sql', 'v4.sql').replace('tmp.sql', 'v1.sql')
                else:
                    self.repo.files[DEV_LOG] += '  - include:\n      file: db/changelog/postgresql/absent.sql\n'
                    expected = 'absent.sql'
                before = self.repo.files.copy()
                for command, mode in (('scan', None), ('preview', 'dev-only'), ('apply', 'dev-only')):
                    code, output = self.cli(command, mode)
                    self.assertEqual(1, code, output)
                    self.assertIn(expected, output)
                self.assertEqual(before, self.repo.files)
                self.assertEqual([], self.repo.opened)

    def test_dialects_inherit_per_key_without_disturbing_my_other_settings(self) -> None:
        logger = '    log-impl: example.LocalLog\n'
        for mode in ('dev-only', 'runtime'):
            for extra in ('', '    database-id: mysql\n', '  extension:\n    pagination:\n      db-type: MYSQL\n'):
                with self.subTest(mode=mode, extra=extra.strip()):
                    self.repo = MemoryRepo()
                    self.set_tracked(pg.DEV, profile(True) + '\nmybatis-plus:\n  configuration:\n' + logger + extra)
                    self.assertIn('mysql / MYSQL', self.run_ok('scan'))
                    self.run_ok('apply', mode)
                    text = self.repo.files[pg.DEV]
                    self.assertEqual(1, text.splitlines().count('mybatis-plus:'))
                    self.assertEqual(1, text.count(logger))
                    nodes = pg.Config(pg.DEV, text).nodes
                    for key, marker, value in ((pg.DATABASE_ID, 'database-id', 'pgsql'), (pg.DB_TYPE, 'db-type', 'POSTGRE_SQL')):
                        if mode == 'dev-only' or marker in extra:
                            self.assertEqual(value, nodes[key][1])
                        else:
                            self.assertNotIn(key, nodes)
                    self.assertIn('pgsql / POSTGRE_SQL', self.run_ok('scan'))
                    self.assert_repeat(mode)

    def test_mixed_line_endings_fail_before_any_write_for_both_commands(self) -> None:
        self.set_tracked(pg.POM, DRIVER_POM.replace('\n', '\r\n', 1))
        self.assert_blocked('混合行尾', 'dev-only')
        self.assertEqual([], self.repo.io.call_args_list)

    def test_uniform_crlf_and_permissions_survive_replacement(self) -> None:
        self.set_tracked(pg.DEV, profile(True).replace('\n', '\r\n'))
        self.repo.modes[pg.DEV] = 0o640
        self.run_ok('apply', 'dev-only')
        data = self.repo.files[pg.DEV]
        self.assertIn('\r\n', data)
        self.assertNotIn('\n', data.replace('\r\n', ''))
        self.assertEqual(0o640, self.repo.modes[pg.DEV])
        self.assert_repeat('dev-only')

    def test_late_new_file_write_failure_leaves_all_original_bytes(self) -> None:
        def fail_write(operation: str, name: str) -> None:
            if (operation, name) == ('write', DEV_LOG):
                raise OSError('simulated short write')

        self.repo.io.side_effect = fail_write
        before = self.repo.files.copy()
        self.assertEqual(1, self.cli('apply', 'dev-only')[0])
        self.repo.io.assert_any_call('write', DEV_LOG)
        self.assertEqual(before, self.repo.files)
        self.assertEqual([], self.repo.opened)

    def test_late_replace_failure_rolls_back_in_reverse_and_preserves_concurrent_entry(self) -> None:
        for point, concurrent in (('publish', False), ('publish', True), ('published', False)):
            with self.subTest(point=point, concurrent=concurrent):
                self.repo = MemoryRepo()
                before = self.repo.files.copy()
                self.repo.modes[pg.DEV] = 0o640

                def fail_last(operation: str, name: str) -> None:
                    if (operation, name) == (point, pg.POM):
                        if concurrent:
                            # A different owner has replaced the new path, even though it has identical bytes.
                            before[DEV_LOG] = self.repo.files[DEV_LOG]
                            self.repo.inodes[DEV_LOG] = -1
                        raise PermissionError('simulated rename failure')

                self.repo.io.side_effect = fail_last
                self.assertEqual(1, self.cli('apply', 'dev-only')[0])
                self.repo.io.assert_any_call(point, pg.POM)
                self.assertEqual(before, self.repo.files)
                self.assertEqual(0o640, self.repo.modes[pg.DEV])
                undone = [call.args[1] for call in self.repo.io.call_args_list if call.args[0] == 'undo']
                expected = [pg.POM] if point == 'published' else []
                self.assertEqual(expected + ([pg.DEV] if concurrent else [pg.DEV, DEV_LOG]), undone)

    def test_link_or_path_traversal_never_reaches_destination(self) -> None:
        repo = pg.Repo(SCRIPT.parent)
        with patch.object(Path, 'lstat', return_value=Mock(st_mode=stat.S_IFLNK, st_file_attributes=0)):
            with self.assertRaisesRegex(pg.Blocked, '不跟随'):
                repo.path('config/application-dev.yml')
        self.repo.files[MASTER] = self.repo.files[MASTER].replace('mysql/plugin/v4.sql', 'mysql/../../outside.sql')
        self.assert_blocked(MASTER)


if __name__ == '__main__':
    unittest.main()
