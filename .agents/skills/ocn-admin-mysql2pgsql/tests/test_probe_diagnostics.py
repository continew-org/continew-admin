"""Offline diagnostics only: compile the pure classifier locally; never load the JDBC probe class."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import importlib.util
import io
import json
from pathlib import Path
import shutil
import subprocess
import unittest
from unittest.mock import patch


SCRIPT = Path(__file__).resolve().parents[1] / 'scripts' / 'probe_pg.py'
spec = importlib.util.spec_from_file_location('offline_pg_diagnostics', SCRIPT)
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


class ProbeDiagnosticsTests(unittest.TestCase):
    def test_sqlstate_and_transport_causes_have_distinct_results(self) -> None:
        cases = (
            ('database', '3D000', 'new Exception("database certificate does not exist")', '库不存在\nRESULT 0'),
            ('permission', '42501', 'new Exception("root.crt")', '权限不足\nRESULT 0'),
            ('auth', '28P01', 'new Exception("certificate")', '凭据错误\nRESULT 0'),
            ('dns', '08001', 'new Exception("certificate", new UnknownHostException())', '主机名解析失败，账号尚未验证\nRESULT 2'),
            ('hostname', '08006', 'new Exception("The hostname example could not be verified by hostnameverifier verifier")',
             '服务端证书主机名校验失败，账号尚未验证\nRESULT 2'),
            ('hostname_zh', '08006', 'new Exception("主机名example无法通过HostnameVerifier verifier认证。")',
             '服务端证书主机名校验失败，账号尚未验证\nRESULT 2'),
            ('server_marker', '3D000', 'new Exception("HostnameVerifier")', '库不存在\nRESULT 0'),
            ('unknown_connection', '08006', 'new Exception("未分类的连接异常")', '无法建立连接，账号尚未验证\nRESULT 2'),
            ('chain', '08001', 'new SSLException(new CertificateException())', '服务端证书校验失败，账号尚未验证\nRESULT 2'),
            ('refusal', '08001', 'new Exception("connection refused")', '连接被拒绝\nRESULT 0'),
        )
        shell = shutil.which('jshell')
        self.assertIsNotNone(shell, '离线 Java 归因用例需要 JDK 的 jshell')
        imports = ('import java.io.*;\nimport java.net.UnknownHostException;\nimport java.security.cert.CertificateException;\n'
                   'import java.util.Locale;\nimport javax.net.ssl.SSLException;\n')
        commands = [imports, probe.FAILURE_DIAGNOSTICS]
        for label, state, error, expected in cases:
            commands.append('System.out.println("CHECK ' + label + ' " + ' + json.dumps(expected) +
                            '.equals(Diagnostics.classify(' + json.dumps(state) + ', ' + error + ')));')
        commands.append('/exit\n')
        # Local execution needs neither a debug socket nor a spawned probe JVM. Only booleans are emitted.
        run = subprocess.run([shell, '--execution', 'local', '--no-startup', '-'], input='\n'.join(commands)
                             .encode('ascii', 'backslashreplace'), capture_output=True, timeout=30, check=False)
        self.assertEqual(0, run.returncode)
        checks = [s for s in run.stdout.decode('ascii', errors='replace').splitlines() if s.startswith('CHECK ')]
        self.assertEqual([f'CHECK {case[0]} true' for case in cases], checks)

    def test_unverified_result_uses_appropriate_hint_and_never_echoes_unknown_text(self) -> None:
        for detail, expected, unwanted in (
                ('主机名解析失败，账号尚未验证', 'DNS', '证书'),
                ('服务端证书主机名校验失败，账号尚未验证', '证书', 'DNS'),
                ('无法建立连接，账号尚未验证', '无法建立连接', '证书'),
                ('synthetic-private-detail', '账号尚未验证', 'synthetic-private-detail')):
            with self.subTest(expected=expected), redirect_stderr(io.StringIO()) as err, redirect_stdout(io.StringIO()) as out:
                self.assertEqual(2, probe.credential_result(detail + '\nRESULT 2\n'))
                self.assertIn(expected, err.getvalue())
                self.assertNotIn(unwanted, err.getvalue())
                self.assertNotIn('登录失败', err.getvalue() + out.getvalue())

    def test_java_home_without_jdk_compiler_falls_back_to_full_jdk(self) -> None:
        minimal = SCRIPT.parent / 'minimal-jre'
        binary = 'java.exe' if probe.os.name == 'nt' else 'java'
        full = str(SCRIPT.parent / 'full-jdk' / 'bin' / binary)

        def jdk_output(cmd: list[str], **kwargs: object) -> subprocess.CompletedProcess:
            if cmd[1:] == ['-version']:
                return subprocess.CompletedProcess(cmd, 0, b'', b'openjdk version "17.0.1"')
            self.assertEqual(['--list-modules'], cmd[1:])
            modules = b'java.base@17.0.1\njava.compiler@17.0.1\n'
            if cmd[0] == full:
                modules += b'jdk.compiler@17.0.1\n'
            return subprocess.CompletedProcess(cmd, 0, modules, b'')

        with patch.object(probe, 'JAVA_CANDIDATES', [str(minimal)]), patch.object(probe.shutil, 'which', return_value=full):
            with patch.object(probe.os.path, 'isfile', return_value=True), patch.object(probe.os, 'access', return_value=True):
                with patch.object(probe.subprocess, 'run', side_effect=jdk_output):
                    self.assertEqual(full, probe.find_java())


if __name__ == '__main__':
    unittest.main()
