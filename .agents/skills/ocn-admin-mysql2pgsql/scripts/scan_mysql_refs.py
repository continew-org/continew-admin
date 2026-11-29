#!/usr/bin/env python3
"""Locate and switch the checkout's application configuration without loading Spring or Maven."""

from __future__ import annotations

import argparse
from contextlib import ExitStack
from dataclasses import dataclass
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


RES = 'continew-server/src/main/resources'
CONFIG = RES + '/config'
BASE, DEV, PROD = (CONFIG + '/application' + suffix + '.yml' for suffix in ('', '-dev', '-prod'))
LOGS = 'db/changelog/'
MASTER = LOGS + 'db.changelog-master.yaml'
DEV_LOG = LOGS + 'db.changelog-dev-pgsql.yaml'
POM = 'continew-common/pom.xml'
WRITABLE = {BASE, DEV, PROD, POM, RES + '/' + MASTER, RES + '/' + DEV_LOG}
MYSQL, PG = 'mysql', 'postgresql'
DRIVERS = {MYSQL: ('com.mysql', 'mysql-connector-j'), PG: ('org.postgresql', 'postgresql')}
DATABASE_ID = 'mybatis-plus.configuration.database-id'
DB_TYPE = 'mybatis-plus.extension.pagination.db-type'
DS = 'spring.datasource.'
LB = 'spring.liquibase.'
FIELDS = ('url', 'username', 'password', 'driver-class-name')
SPY = 'com.p6spy.engine.spy.P6SpyDriver'
# Only the shipped MySQL connection policy has a known translation to the PG example.
MYSQL_ENDPOINT = '${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME:continew_admin}'
MYSQL_OPTIONS = ('connectionTimeZone=Asia/Shanghai&useSSL=true&useUnicode=true&characterEncoding=utf8'
                 '&rewriteBatchedStatements=true&autoReconnect=true&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true')
ENV_BINDING = re.compile(r'\$\{([A-Z_][A-Z_0-9]*)(?::[^{}\s]*)?\}')
DATA_KEYS = {DS + k for k in (*FIELDS, 'type', 'hikari', 'hikari.maximum-pool-size', 'hikari.connection-timeout',
                               'hikari.idle-timeout', 'hikari.keepalive-time', 'hikari.max-lifetime')}
MAPPINGS = {'spring', 'mybatis-plus', 'mybatis-plus.configuration', 'mybatis-plus.extension',
            'mybatis-plus.extension.pagination', 'spring.profiles', 'spring.datasource', 'spring.datasource.hikari',
            'spring.liquibase'}
DEV_DIALECT = ('\n--- ### MyBatis Plus 配置\nmybatis-plus:\n  configuration:\n    database-id: pgsql\n'
               '  extension:\n    pagination:\n      db-type: POSTGRE_SQL\n')


class Blocked(ValueError):
    """A diagnostic safe to display without configuration values."""


def require(ok: bool, message: str) -> None:
    if not ok:
        raise Blocked(message)


def windows_access(path: Path) -> bytes:
    """Read the owner, group and DACL; Python's copystat does not copy NTFS access rules."""
    import ctypes

    size = ctypes.c_uint32()
    query = ctypes.WinDLL('advapi32', use_last_error=True).GetFileSecurityW
    query.argtypes = (ctypes.c_wchar_p, ctypes.c_uint32, ctypes.c_void_p, ctypes.c_uint32, ctypes.POINTER(ctypes.c_uint32))
    query(str(path), 7, None, 0, ctypes.byref(size))
    if not size.value:
        raise ctypes.WinError(ctypes.get_last_error())
    descriptor = ctypes.create_string_buffer(size.value)
    if not query(str(path), 7, descriptor, size.value, ctypes.byref(size)):
        raise ctypes.WinError(ctypes.get_last_error())
    return descriptor.raw[:size.value]


@dataclass(frozen=True)
class Image:
    data: bytes
    inode: tuple[int, int]
    mode: int
    modified: int

    @classmethod
    def of(cls, data: bytes, info: os.stat_result) -> Image:
        return cls(data, (info.st_dev, info.st_ino), stat.S_IMODE(info.st_mode), info.st_mtime_ns)


class Repo:
    """Access ordinary checkout files only. Git plumbing reads blobs without filters or hooks."""

    def __init__(self, root: Path) -> None:
        self.root = root.resolve(strict=True)
        require(self.root.is_dir(), '请选择仓库根目录')

    def path(self, name: str) -> Path:
        current = self.root
        for part in name.split('/') if name else ():
            require(part not in ('', '.', '..') and not re.search(r'[:\\\x00-\x1f]', part), '不支持的相对路径')
            current /= part
            try:
                info = current.lstat()
            except FileNotFoundError:
                continue
            require(not stat.S_ISLNK(info.st_mode) and not getattr(info, 'st_file_attributes', 0)
                    & stat.FILE_ATTRIBUTE_REPARSE_POINT, f'{name}：不跟随链接或重解析点')
        return current

    def children(self, name: str) -> list[str]:
        path = self.path(name)
        return sorted(p.name for p in path.iterdir()) if path.is_dir() else []

    def exists(self, name: str) -> bool:
        file = self.path(name)
        require(not file.exists() or file.is_file(), f'{name}：需要普通文件')
        return file.is_file()

    def text(self, name: str) -> str:
        require(self.exists(name), f'{name}：缺少文件')
        raw = self.path(name).read_bytes()
        require(b'\r' not in raw.replace(b'\r\n', b'') and b'\x00' not in raw, f'{name}：不支持的文本格式')
        return raw.replace(b'\r\n', b'\n').decode('utf-8')

    def image(self, name: str) -> Image | None:
        if not self.exists(name):
            return None
        path = self.path(name)
        return Image.of(path.read_bytes(), path.stat())

    def stage(self, name: str, data: bytes, template: str) -> tuple[str, Image]:
        """Return a complete, closed sibling; a failed write/flush never touches the destination."""
        target, source = self.path(name), self.path(template)
        fd, filename = tempfile.mkstemp(prefix='.ocn-pg-', dir=target.parent)
        tmp = Path(filename)
        try:
            with os.fdopen(fd, 'wb') as stream:
                if os.name == 'nt':
                    require(windows_access(source) == windows_access(tmp), f'{name}：临时文件不能继承相同的 Windows 权限')
                require(stream.write(data) == len(data), f'{name}：临时文件未写完整')
                stream.flush()
                if hasattr(os, 'fchown'):
                    owner, created = source.stat(), os.fstat(stream.fileno())
                    if (owner.st_uid, owner.st_gid) != (created.st_uid, created.st_gid):
                        os.fchown(stream.fileno(), owner.st_uid, owner.st_gid)
                shutil.copystat(source, tmp)
                # Incremental resource copies must see a fresh mtime for the changed bytes.
                os.utime(tmp, None)
                os.fsync(stream.fileno())
            return tmp.relative_to(self.root).as_posix(), Image.of(data, tmp.stat())
        except BaseException:
            tmp.unlink()
            raise

    def publish(self, source: str, destination: str, *, exclusive: bool) -> None:
        src, dest = self.path(source), self.path(destination)
        if exclusive:
            os.link(src, dest)
        else:
            os.replace(src, dest)

    def git(self, *args: str) -> bytes:
        proc = subprocess.run(['git', '--no-optional-locks', '--no-replace-objects', '-c', 'core.fsmonitor=false',
                               '-C', str(self.root), *args], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                              env={**os.environ, 'GIT_NO_LAZY_FETCH': '1', 'GIT_TERMINAL_PROMPT': '0'}, check=False)
        require(proc.returncode == 0, 'Git 无法读取当前工作树与 HEAD；不能判断本地改动')
        return proc.stdout

    def clean_target(self, name: str, before: str | None) -> None:
        head = self.git('ls-tree', '-z', 'HEAD', '--', name).split(b'\t')[0].split()
        index = self.git('ls-files', '--stage', '-z', '--', name).split(b'\t')[0].split()
        clean = not head and not index and before is None
        if len(head) == len(index) == 3 and head[0] in (b'100644', b'100755') and before is not None:
            clean = (index == [head[0], head[2], b'0'] and
                     self.git('cat-file', 'blob', head[2].decode('ascii')).replace(b'\r\n', b'\n') == before.encode())
        require(clean, f'{name}：有本地改动或未跟踪内容，不覆盖；请先自行处理')


@dataclass(frozen=True)
class Change:
    before: str | None
    after: str
    reason: str


def preflight(repo: Repo, changes: dict[str, Change]) -> dict[str, Image | None]:
    require(set(changes) <= WRITABLE, '变更清单超出应用配置范围')
    require(Path(os.fsdecode(repo.git('rev-parse', '--show-toplevel').strip())).resolve() == repo.root,
            '请指定 Git 工作树根目录')
    originals = {}
    for name, change in changes.items():
        file, old = repo.path(name), repo.image(name)
        originals[name] = old
        if old is not None:
            require(b'\r\n' not in old.data or b'\n' not in old.data.replace(b'\r\n', b''), f'{name}：混合行尾，不改写')
            require(file.stat().st_nlink == 1, f'{name}：不改写硬链接')
        require((old.data.replace(b'\r\n', b'\n').decode() if old else None) == change.before, f'{name}：预检期间内容已变化')
        repo.clean_target(name, change.before)
        require(os.access(file.parent, os.W_OK) and (old is None or os.access(file, os.W_OK)), f'{name}：不可写')
    return originals


def apply(repo: Repo, changes: dict[str, Change]) -> None:
    """Stage every output, pin each original inode, then publish. Not a cross-file crash transaction."""
    originals = preflight(repo, changes)
    staged: dict[str, tuple[str, Image]] = {}
    backups: dict[str, str] = {}
    installed: list[str] = []
    keep: set[str] = set()

    def discard(name: str, inode: tuple[int, int]) -> None:
        if name not in keep and repo.exists(name):
            path = repo.path(name)
            info = path.stat()
            if (info.st_dev, info.st_ino) == inode:
                path.unlink()

    with ExitStack() as cleanup:
        for name in sorted(changes, key=lambda n: originals[n] is None):
            old = originals[name]
            data = changes[name].after.encode()
            if old and b'\r\n' in old.data:
                data = data.replace(b'\n', b'\r\n')
            temp, image = repo.stage(name, data, name if old else RES + '/' + MASTER)
            staged[name] = temp, image
            cleanup.callback(discard, temp, image.inode)
        for name, old in originals.items():
            require(repo.image(name) == old, f'{name}：暂存期间内容已变化')
            if old is not None:
                backup = staged[name][0] + '.bak'
                repo.publish(name, backup, exclusive=True)
                cleanup.callback(discard, backup, old.inode)
                backups[name] = backup
        try:
            for name, old in originals.items():
                temp, image = staged[name]
                require(repo.image(name) == old and (old is None or repo.path(name).stat().st_nlink == 2),
                        f'{name}：替换前文件已变化')
                require(repo.image(temp) == image, f'{name}：临时文件已变化')
                installed.append(name)
                repo.publish(temp, name, exclusive=old is None)
        except BaseException:
            unresolved = []
            for name in reversed(installed):
                backup = backups.get(name)
                try:
                    current = repo.image(name)
                    if current == originals[name]:
                        continue
                    require(current == staged[name][1], f'{name}：不覆盖并发改动')
                    if backup is None:
                        repo.path(name).unlink()
                    else:
                        require(repo.image(backup) == originals[name], f'{name}：原件备份已变化')
                        repo.publish(backup, name, exclusive=False)
                except (OSError, Blocked):
                    if backup is not None:
                        keep.add(backup)
                    unresolved.append(f'{name}（备份 {backup}）' if backup else name)
            if unresolved:
                raise Blocked('回滚未覆盖以下路径，请人工核对：' + ', '.join(unresolved)) from None
            raise


def xml(text: str, name: str) -> ET.Element:
    require('<!DOCTYPE' not in text, f'{name}：不支持带 DTD 的 POM')
    try:
        project = ET.fromstring(text)
    except ET.ParseError:
        raise Blocked(f'{name}：无法解析 POM') from None
    require(project.tag == '{http://maven.apache.org/POM/4.0.0}project', f'{name}：无法识别 Maven project')
    return project


def driver_declarations(text: str, name: str) -> set[str]:
    project = xml(text, name)
    direct = project.findall('./{*}dependencies/{*}dependency')
    result = set()
    for dep in project.iterfind('.//{*}dependency'):
        coord = tuple((dep.findtext('{*}' + tag) or '').strip() for tag in ('groupId', 'artifactId'))
        require('${' not in coord[1] and not (coord[1] in ('mysql-connector-j', 'mysql-connector-java', 'postgresql')
                                              and coord not in DRIVERS.values()), f'{name}：间接或非标准驱动坐标需人工核对')
        for db, expected in DRIVERS.items():
            if coord != expected:
                continue
            if name != POM and dep.findtext('{*}scope') == 'test':
                continue
            require(name == POM and dep in direct and db not in result and len(dep) == 2,
                    f'{name}：驱动不在标准直接依赖段或含自定义属性，需核对 runtime 依赖树')
            result.add(db)
    return result


def runtime_files(repo: Repo) -> tuple[list[str], list[str]]:
    """Inspect reactor resources and Spring's default external locations, not test/CI resources."""
    modules, pending = [], ['']
    explicit_resources: list[str] = []
    locations = {'', 'config', 'continew-server', 'continew-server/config'}
    for parent in ('config', 'continew-server/config'):
        locations.update(parent + '/' + n for n in repo.children(parent))
    while pending:
        base = pending.pop()
        require(base not in modules, 'Maven 模块重复')
        modules.append(base)
        prefix = base + '/' if base else ''
        name = prefix + 'pom.xml'
        text = repo.text(name)
        project = xml(text, name)
        driver_declarations(text, name)
        require(project.find('.//{*}profile/{*}modules') is None, f'{name}：需人工核对条件模块')
        if (project.find('./{*}build/{*}resources') is not None or
                project.find('./{*}profiles/{*}profile/{*}build/{*}resources') is not None):
            explicit_resources.append(name)
        for child in project.findall('./{*}modules/{*}module'):
            segment = (child.text or '').strip()
            require(bool(re.fullmatch(r'[\w-]+', segment)), f'{name}：非标准模块路径')
            if prefix + segment != 'continew-tests':
                pending.append(prefix + segment)
        locations.update((prefix + 'src/main/resources', prefix + 'src/main/resources/config'))
    require(not explicit_resources, '显式 Maven build/resources 映射需人工核对：' + ', '.join(sorted(explicit_resources)))
    names = []
    for directory in sorted(locations):
        for name in repo.children(directory):
            if re.fullmatch(r'application(?:-[^/]+)?\.(?:ya?ml|properties)', name):
                names.append((directory + '/' if directory else '') + name)
    require({BASE, DEV, PROD} <= set(names) and 'continew-common' in modules, '未找到标准 dev、prod、共享配置或 common 模块')
    # Empty .properties files (including whitespace and standalone Java comments) bind no keys.
    extra = [n for n in names if n not in (BASE, DEV, PROD) and
             any(s.strip() and not s.lstrip().startswith(('#', '!' if n.endswith('.properties') else '#'))
                 for s in repo.text(n).splitlines())]
    return names, extra


class Config:
    """Index plain block mappings by full Spring property name; edit scalar values in place."""

    def __init__(self, name: str, text: str) -> None:
        self.name, self.original, self.lines = name, text, text.splitlines(keepends=True)
        self.nodes: dict[str, tuple[int, str]] = {}
        document: dict[str, tuple[int, str]] = {}
        mappings: set[str] = set()
        merged_mappings: set[str] = set()
        parents: list[str] = []

        def finish_document() -> None:
            # Only parents with actual mapping children may be reopened in another document.
            for key, (index, _) in document.items():
                require(key not in self.nodes or (key in mappings and key in merged_mappings),
                        f'{name}:{index + 1}：跨文档重复配置项')
            self.nodes.update(document)
            merged_mappings.update(mappings)
            document.clear()
            mappings.clear()
            parents.clear()

        for i, raw in enumerate(self.lines):
            line = re.split(r' +#', raw.rstrip('\n'), maxsplit=1)[0].rstrip(' ')
            if not line or line.lstrip().startswith('#'):
                continue
            error = f'{name}:{i + 1}：不支持的 YAML 结构，需人工核对'
            if line == '---':
                finish_document()
                continue
            indent = len(line) - len(line.lstrip(' '))
            level = indent // 2
            require(indent % 2 == 0 and level <= len(parents), error)
            parents = parents[:level]
            if line.lstrip(' ').startswith('- '):
                require(bool(parents) and not parents[-1].startswith(('spring.datasource', 'spring.liquibase',
                                                                      'spring.profiles', 'mybatis-plus')), error)
                continue
            m = re.fullmatch(r' *([A-Za-z0-9_][\w.-]*):(?: +(.*))?', line, re.ASCII)
            require(m is not None, error)
            key, value = m[1], m[2] or ''
            key = re.sub('([a-z0-9])([A-Z])', r'\1-\2', key).replace('_', '-').lower()
            if parents:
                mappings.add(parents[-1])
                key = parents[-1] + '.' + key
            require(value == '[]' or not re.match(r'[{}\[\]&*!>|]', value), error)
            require(key not in document, f'{name}:{i + 1}：重复配置项')
            document[key] = i, value
            if not value:
                parents.append(key)
            require(key not in MAPPINGS or not value, error)
            if key == 'spring.config' or key.startswith(('spring.config.', 'spring.profiles.')):
                require(key == 'spring.profiles.active' and name == BASE and value in ('dev', '${PROFILES_ACTIVE:dev}'), error)
            if key in ('mybatis-plus.config-location', 'mybatis-plus.database-id'):
                raise Blocked(error)
            # Other spellings may bind to the same Spring property but are not safe edit anchors.
            for prefix in ('spring.datasource', 'spring.liquibase', 'spring.profiles', 'spring.config', 'mybatis-plus',
                           DATABASE_ID, DB_TYPE, 'mybatis-plus.config-location'):
                if (key.replace('-', '') + '.').startswith(prefix.replace('-', '') + '.'):
                    require((key + '.').startswith(prefix + '.'), error)
            if key.startswith((DS, LB)):
                require(name != BASE and key in DATA_KEYS | {LB + 'enabled', LB + 'change-log'},
                        f'{name}:{i + 1}：自定义数据源、Hikari 或 Liquibase 配置需人工核对')
        finish_document()

    def get(self, key: str) -> str:
        require(key in self.nodes, f'{self.name}：缺少 {key}')
        return self.nodes[key][1]

    def set(self, key: str, value: str) -> None:
        index, old = self.nodes[key]
        prefix, sep, rest = self.lines[index].partition(': ')
        self.lines[index] = prefix + sep + rest.replace(old, value, 1)

    def set_pg_dialects(self, override: bool) -> None:
        missing = []
        for key, value in ((DATABASE_ID, 'pgsql'), (DB_TYPE, 'POSTGRE_SQL')):
            if key in self.nodes:
                if self.get(key) != value:
                    self.set(key, value)
            elif override:
                missing.append(f'{key}: {value}\n')
        if missing:
            has_section = any(k == 'mybatis-plus' or k.startswith('mybatis-plus.') for k in self.nodes)
            # A dotted leaf adds a Spring property without redeclaring an existing YAML parent.
            self.lines.append('\n' + ''.join(missing) if has_section else DEV_DIALECT)

    def source(self, values: list[str]) -> str:
        dev = self.name == DEV
        url, user, pwd, driver = values
        for db in (MYSQL, PG):
            prefix = 'jdbc:' + ('p6spy:' if dev else '') + db + '://'
            if url.startswith(prefix):
                expected = SPY if dev else ('org.postgresql.Driver' if db == PG else 'com.mysql.cj.jdbc.Driver')
                require(driver == expected and bool(re.fullmatch(r'[^\s/#?]+/[^\s#?]+(?:\?[^\s#]*)?', url[len(prefix):]))
                        and bool(user and pwd), f'{self.name}：JDBC、驱动或凭据绑定未确认')
                query = url.partition('?')[2]
                if db == PG and query:
                    keys = (p.partition('=')[0] for p in re.split('[&;]', query))
                    require(all(re.fullmatch(r'[A-Za-z][A-Za-z0-9_.-]*', k) and k.lower() not in ('user', 'password')
                                for k in keys), f'{self.name}：{DS}url 不能指定认证参数或使用不确定的参数名')
                return db
        raise Blocked(f'{self.name}：无法确认 JDBC 类型或 P6Spy 包装')

    def connection(self) -> str:
        require(self.get(DS + 'type') == 'com.zaxxer.hikari.HikariDataSource' and self.get(LB + 'enabled') == 'true',
                f'{self.name}：需核对连接池类型或 Liquibase 是否启用')
        values = [self.get(DS + field) for field in FIELDS]
        require(self.name != PROD or values[2] == '${DB_PWD}', f'{self.name}：生产密码必须从无默认值的 DB_PWD 注入')
        return self.source(values)

    def select_pg_sample(self) -> None:
        start = self.nodes[DS + 'url'][0]
        end = self.nodes[DS + 'hikari'][0] if DS + 'hikari' in self.nodes else start
        indent = self.lines[start][:len(self.lines[start]) - len(self.lines[start].lstrip(' '))]
        prefix = indent + r'# +'
        matches = [i for i in range(start + 1, end) if re.fullmatch(prefix + r'url: jdbc:(?:p6spy:)?postgresql://[^\n]+\n?', self.lines[i])]
        require(len(matches) == 1, f'{self.name}：需一个仓内 PostgreSQL 连接示例')
        pos = matches[0]
        sample = []
        for offset, field in enumerate(FIELDS):
            m = re.fullmatch(prefix + field + r': (\S+)\n?', self.lines[pos + offset]) if pos + offset < end else None
            require(m is not None, f'{self.name}：PostgreSQL 示例不完整')
            sample.append(m[1])
        require(self.source(sample) == PG, f'{self.name}：{DS}url 未确认')
        endpoint, _, options = self.get(DS + 'url').partition('://')[2].partition('?')
        pg_endpoint = sample[0].partition('://')[2].partition('?')[0]
        require(options == MYSQL_OPTIONS and endpoint in (MYSQL_ENDPOINT, pg_endpoint),
                f'{self.name}：{DS}url 的定制端点或连接策略需人工核对')
        require(ENV_BINDING.fullmatch(sample[1]) is not None and self.get(DS + 'username') in ('${DB_USER:root}', sample[1]),
                f'{self.name}：{DS}username 的绑定需人工核对')
        password = self.get(DS + 'password')
        current, candidate = ENV_BINDING.fullmatch(password), ENV_BINDING.fullmatch(sample[2])
        require(current is not None and candidate is not None and candidate[1] in ('DB_PWD', current[1]),
                f'{self.name}：{DS}password 的绑定需人工核对')
        sample[2] = password
        for field, value in zip(FIELDS, sample):
            self.set(DS + field, value)
        first = pos - 1 if self.lines[pos - 1].strip() == '#  # PostgreSQL 配置' else pos
        self.lines[first:pos + len(FIELDS)] = [''] * (pos + len(FIELDS) - first)


def manifest(repo: Repo, name: str, text: str) -> tuple[str, list[str], str]:
    """Map only top-level, unconditional SQL includes, retaining order and comments in master."""
    lines = text.splitlines(keepends=True)
    active = [(i, s.rstrip('\n ')) for i, s in enumerate(lines) if s.strip() and not s.lstrip().startswith('#')]
    error = f'{name}：只支持 databaseChangeLog 下直接、无条件的 SQL include'
    require(len(active) >= 3 and len(active) % 2 == 1 and active[0][1] == 'databaseChangeLog:', error)
    paths: list[str] = []
    dialect = ''
    for item, (i, file) in zip(active[1::2], active[2::2]):
        m = re.fullmatch(r'      file: db/changelog/(mysql|postgresql)/((?:[\w-][\w.-]*/)*[\w-][\w.-]*\.sql)', file, re.ASCII)
        require(item[1] == '  - include:' and m is not None, error)
        require(dialect in ('', m[1]) and m[2] not in paths, f'{name}：混合方言或重复 include')
        dialect, suffix = m[1], m[2]
        for db in {dialect, PG}:
            sql = RES + '/' + LOGS + db + '/' + suffix
            require(repo.exists(sql), f'{sql}：缺少已登记脚本的对应文件')
        paths.append(suffix)
        lines[i] = lines[i].replace(LOGS + dialect + '/', LOGS + PG + '/', 1)
    return dialect, paths, ''.join(lines)


def switch_pom(text: str, mode: str) -> str:
    current = driver_declarations(text, POM)
    desired = {MYSQL, PG} if mode == 'dev-only' else {PG}
    require(current and (mode != 'dev-only' or MYSQL in current), f'{POM}：不能确认原 MySQL 运行配置')
    for db in desired ^ current:
        group, artifact = DRIVERS[db]
        body = (f'<dependency>\n            <groupId>{group}</groupId>\n'
                f'            <artifactId>{artifact}</artifactId>\n        </dependency>')
        if db == PG:
            old, new = '<!--' + body + '-->', body
        else:
            old, new = '        <!-- MySQL Java 驱动 -->\n        ' + body + '\n\n', ''
        require(text.count(old) == 1, f'{POM}：无法定位标准驱动声明，不改写自定义依赖')
        text = text.replace(old, new, 1)
    require(driver_declarations(text, POM) == desired, f'{POM}：改动后的直接依赖不符合所选范围')
    return text


def inspect(repo: Repo, mode: str | None) -> dict[str, Change]:
    names, extra = runtime_files(repo)
    print('应用配置：' + ', '.join(names))
    configs = {name: Config(name, repo.text(name)) for name in (BASE, DEV, PROD)}
    shared = configs[BASE]
    shared.get('spring.profiles.active')
    dialects = (shared.get(DATABASE_ID), shared.get(DB_TYPE))
    require(dialects in (('mysql', 'MYSQL'), ('pgsql', 'POSTGRE_SQL')), f'{BASE}：共享方言未确认')
    print('共享 mapper / 分页：' + ' / '.join(dialects))
    name = RES + '/' + MASTER
    original = repo.text(name)
    master_db, paths, pg_master = manifest(repo, name, original)
    print(f'{name}：{master_db}，{len(paths)} 个已登记 include，按原顺序映射')
    pom = repo.text(POM)
    print(f'{POM} 直接声明：' + ', '.join(sorted(driver_declarations(pom, POM))))
    sources, effective = {}, {}
    for file in (DEV, PROD):
        conf = configs[file]
        sources[file] = conf.connection()
        entry = conf.get(LB + 'change-log')
        allowed = (MASTER, DEV_LOG) if file == DEV else (MASTER,)
        require(entry in ['classpath:/' + log for log in allowed], f'{file}：自定义 Liquibase 入口需人工核对')
        pair = tuple(conf.get(k) if k in conf.nodes else shared.get(k) for k in (DATABASE_ID, DB_TYPE))
        require(pair[0] in ('mysql', 'pgsql') and pair[1] in ('MYSQL', 'POSTGRE_SQL'), f'{file}：自定义方言需人工核对')
        effective[file] = pair
        print(f'{file}：{sources[file]}，mapper / 分页 {pair[0]} / {pair[1]}，入口 {entry}')
    entry = RES + '/' + DEV_LOG
    referenced = configs[DEV].get(LB + 'change-log') == 'classpath:/' + DEV_LOG
    if referenced or (mode == 'dev-only' and repo.exists(entry)):
        require(repo.exists(entry), f'{entry}：当前 dev 引用的入口不存在')
        existing_db, registered, _ = manifest(repo, entry, repo.text(entry))
        require((existing_db, registered) == (PG, paths), f'{entry}：独立入口的方言或清单顺序与 master 不符')
    if extra:
        print('额外运行配置：' + ', '.join(extra))
    if mode is None:
        print('只读定位；未选择切换范围，未修改文件。')
        return {}
    for file in extra:
        separate_yaml = re.fullmatch(r'application-(?!dev\.|prod\.)[\w-]+\.ya?ml', Path(file).name)
        require(mode == 'dev-only' and bool(separate_yaml), f'{file}：额外运行配置可能覆盖目标，需人工核对后再切换')
        # The same restricted reader refuses config imports, profile composition and opaque YAML.
        other = Config(file, repo.text(file))
        if LB + 'change-log' in other.nodes:
            require(other.get(LB + 'change-log') == 'classpath:/' + MASTER, f'{file}：无法确认迁移入口与 dev 隔离')
    changes: dict[str, Change] = {}

    def change(path: str, before: str | None, after: str, reason: str) -> None:
        if before != after:
            changes[path] = Change(before, after, reason)

    if mode == 'dev-only':
        require(master_db == MYSQL and dialects == ('mysql', 'MYSQL'), '共享 master 或方言不是 MySQL，不回退其他环境')
        if not repo.exists(entry):
            entry_text = 'databaseChangeLog:\n' + ''.join(f'  - include:\n      file: {LOGS}{PG}/{p}\n' for p in paths)
            change(entry, None, entry_text, '新建 dev 独立 PG 入口')
    if mode == 'runtime':
        shared.set(DATABASE_ID, 'pgsql')
        shared.set(DB_TYPE, 'POSTGRE_SQL')
        change(BASE, shared.original, ''.join(shared.lines), '共享 mapper 与分页方言切到 PG')
        change(name, original, pg_master, '共享 master 按已登记顺序使用 PG 脚本')
    for file in (DEV, PROD):
        conf = configs[file]
        if file == PROD and mode == 'dev-only':
            require(sources[file] == MYSQL and effective[file] == ('mysql', 'MYSQL'), 'prod 并非 MySQL，不改动现有部署')
            continue
        if sources[file] == MYSQL:
            conf.select_pg_sample()
        conf.set(LB + 'change-log', 'classpath:/' + (DEV_LOG if mode == 'dev-only' else MASTER))
        conf.set_pg_dialects(override=mode == 'dev-only')
        reason = ('dev 使用 P6Spy PG、独立方言与迁移入口' if mode == 'dev-only' else
                  'dev 使用 P6Spy PG 与共享 master' if file == DEV else 'prod 使用裸 JDBC PG、共享 master 与无默认值 DB_PWD')
        change(file, conf.original, ''.join(conf.lines), reason)
    change(POM, pom, switch_pom(pom, mode), '保留两种 JDBC 驱动' if mode == 'dev-only' else '仅保留 PostgreSQL JDBC 驱动')
    return changes


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description='扫描、预览或切换 ContiNew Admin 应用数据源，不连接数据库')
    parser.add_argument('--root', type=Path, default=Path.cwd(), help='目标 checkout 根目录（默认当前目录）')
    commands = parser.add_subparsers(dest='command', required=True)
    commands.add_parser('scan', help='只读定位运行配置')
    for cmd in ('preview', 'apply'):
        commands.add_parser(cmd).add_argument('--mode', required=True, choices=('dev-only', 'runtime'))
    args = parser.parse_args(argv)
    try:
        repo = Repo(args.root)
        changes = inspect(repo, getattr(args, 'mode', None))
        if args.command != 'scan':
            if args.command == 'preview':
                preflight(repo, changes)
            for name, delta in changes.items():
                print(f'  {name}：{delta.reason}')
            if args.command == 'apply':
                apply(repo, changes)
            label = '预览（未写入）' if args.command == 'preview' else '应用'
            print(f'{label} {args.mode}：{len(changes)} 个文件；未验证运行时。')
        return 0
    except Blocked as exc:
        print(f'停止：{exc}', file=sys.stderr)
    except (OSError, UnicodeError) as exc:
        print(f'停止：文件或 Git 操作失败（{type(exc).__name__}），请检查工作树。', file=sys.stderr)
    return 1


if __name__ == '__main__':
    sys.exit(main())
