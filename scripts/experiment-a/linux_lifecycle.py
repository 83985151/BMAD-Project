"""Operator-only Linux lifecycle. Foreground supervisor keeps all credentials in memory.
Never distribute this private evaluator/control directory to either candidate.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import signal
import socket
import struct
import subprocess
import time
import urllib.request
import zipfile
import threading
import evaluate

BASE = Path('/opt/bmad-preflight')
RUNS = Path('/var/lib/experiment-a-runs')
USERS = {'X': 'bmadprobe', 'Y': 'bmadprobe-y'}
ACTIONS = {'start', 'status', 'rebuild', 'test', 'score', 'stop', 'auth-check'}


def require(condition, message='Ownership or request rejected'):
    if not condition:
        raise ValueError(message)


def owned_root(root):
    require(root.parent == RUNS and re.fullmatch(r'experiment-a-[A-Za-z0-9_-]{1,64}', root.name))
    require(not root.is_symlink() and root.is_dir() and root.stat().st_uid == os.getuid())
    marker = root / '.experiment-owner'
    require(not marker.is_symlink() and marker.read_text().strip() == root.name)
    data = root / 'data'
    require(not data.is_symlink() and data.resolve() == root / 'data')


def open_port(port):
    try:
        with socket.create_connection(('127.0.0.1', port), .2):
            return True
    except OSError:
        return False


def port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]


def proc_identity(pid):
    # starttime and uid protect against PID reuse; cmdline must also remain identical.
    proc = Path('/proc') / str(pid)
    return (proc.stat().st_uid, (proc / 'stat').read_text().rsplit(')', 1)[1].split()[19],
            hashlib.sha256((proc / 'cmdline').read_bytes()).hexdigest())


class BoundedCapture(threading.Thread):
    LIMIT = 1024 * 1024

    def __init__(self, stream):
        super().__init__(daemon=True)
        self.stream, self.parts, self.size, self.truncated = stream, [], 0, False

    def run(self):
        while True:
            chunk = self.stream.read(4096)
            if not chunk: break
            if isinstance(chunk, bytes): chunk = chunk.decode('utf-8', errors='replace')
            remaining = self.LIMIT - self.size
            if remaining: self.parts.append(chunk[:remaining])
            self.size += min(remaining, len(chunk))
            self.truncated |= len(chunk) > remaining

    def value(self):
        value = ''.join(self.parts)
        return value[:-256] + '\n[TRUNCATED]\n' if self.truncated else value


CGROUP = Path('/sys/fs/cgroup')


def check_cgroup():
    require(getattr(os, 'getuid', lambda: -1)() == 0 and (CGROUP/'cgroup.controllers').is_file()
            and (CGROUP/'cgroup.kill').is_file() and os.access(CGROUP, os.W_OK),
            'Requires writable Linux cgroup v2 with cgroup.kill; no fallback')


class Unit:
    def __init__(self):
        check_cgroup()
        self.path = CGROUP / ('experiment-a-unit-' + secrets.token_hex(16))
        self.path.mkdir(mode=0o700)
        self.fd = os.open(self.path, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
        self.identity = os.fstat(self.fd)
        self.closed = False

    def contains(self, pid):
        return str(pid) in (self.path/'cgroup.procs').read_text().split()

    def finish(self):
        if self.closed: return
        current = self.path.lstat()
        require((current.st_dev,current.st_ino,current.st_uid) ==
                (self.identity.st_dev,self.identity.st_ino,0), 'Cgroup ownership changed')
        fd = os.open('cgroup.kill', os.O_WRONLY | os.O_NOFOLLOW, dir_fd=self.fd)
        try: os.write(fd, b'1')
        finally: os.close(fd)
        for _ in range(500):
            events = os.open('cgroup.events', os.O_RDONLY | os.O_NOFOLLOW, dir_fd=self.fd)
            try: empty = b'populated 0' in os.read(events,4096)
            finally: os.close(events)
            if empty: break
            time.sleep(.01)
        require(empty, 'Owned cgroup remains populated')
        self.path.rmdir()
        os.close(self.fd)
        self.closed = True


def finish_unit(unit):
    unit.finish()


# root启动器先加入专属cgroup，再降权exec。普通子进程不继承管理fd。
UNIT_EXEC = """import os,sys
fd,uid,gid=map(int,sys.argv[1:4])
p=os.open('cgroup.procs',os.O_WRONLY,dir_fd=fd)
os.write(p,str(os.getpid()).encode()); os.close(p); os.close(fd)
os.setgroups([]); os.setgid(gid); os.setuid(uid)
os.execvpe(sys.argv[4],sys.argv[4:],os.environ)
"""


class Lifecycle:
    def __init__(self, root, group):
        import pwd
        self.root, self.group = root, group
        self.account = pwd.getpwnam(USERS[group])
        require(self.account.pw_uid != 0)
        self.workspace = BASE / group / 'workspace'
        self.dbport, self.httpport = port(), port()
        while self.httpport == self.dbport:
            self.httpport = port()
        self.password = secrets.token_hex(24)
        self.db_root_password = secrets.token_hex(24)
        self.db_app_password = secrets.token_hex(24)
        self.processes = {}
        self.units = {}
        self.counter = 0
        self.evidence_lock = threading.RLock()
        self.log_counter = 0
        self.logs = {}
        self.stopped = False
        self.mysql = BASE / 'mysql-runtime'
        self.env = {'PATH': '/usr/bin:/bin', 'HOME': self.account.pw_dir,
                    'LD_LIBRARY_PATH': str(self.mysql / 'compat'),
                    'LANG': 'C.UTF-8'}

    def evidence(self, action, value):
        with self.evidence_lock:
            self.counter += 1
            number = self.counter
        # append-only evidence: never overwrite failed attempts on retry.
        path = self.root / f'{number:04d}-{action}.json'
        with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'w', encoding='utf-8') as stream:
            json.dump(value, stream, ensure_ascii=False, indent=2)
        return value

    def native(self, args, input=None, env=None, ordinary=False, cwd=None, timeout=120):
        child, unit = self.spawn(args, ordinary=ordinary, cwd=cwd, env=env,
                                 text=True, stdin=subprocess.PIPE,
                                 stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        captures = [BoundedCapture(child.stdout), BoundedCapture(child.stderr)]
        for capture in captures: capture.start()
        def feed():
            try:
                child.stdin.write(input or '')
                child.stdin.close()
            except (BrokenPipeError, OSError): pass
        threading.Thread(target=feed, daemon=True).start()
        try:
            child.wait(timeout=timeout)
        except BaseException as error:
            finish_unit(unit)
            child.wait(timeout=10)
            for capture in captures: capture.join(timeout=10)
            self.record_log('timeout' if isinstance(error, subprocess.TimeoutExpired) else 'interrupted',
                            ''.join(c.value() for c in captures), child.returncode)
            raise
        finally:
            finish_unit(unit)
        for capture in captures: capture.join(timeout=10)
        stdout, stderr = [capture.value() for capture in captures]
        self.record_log('child', stderr + stdout, child.returncode)
        require(child.returncode == 0, 'Controlled child failed')
        require(not captures[0].truncated, 'Child output truncated')
        return stdout.strip()

    def record_log(self, name, output, exit_code):
        # 先在内存脱敏，再写仅操作员可读的日志；不记录命令、stdin或环境。
        with self.evidence_lock:
            self.log_counter += 1
            number = self.log_counter
        for secret in (self.password, getattr(self, 'db_root_password', ''), getattr(self, 'db_app_password', '')):
            if secret: output = output.replace(secret, '[REDACTED]')
        output = re.sub(r'\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}', '[REDACTED_HASH]', output)
        output = '\n'.join('[REDACTED_SENSITIVE_LINE]' if re.search(
            r'password|csrf|cookie|token|authorization', line, re.I) else line for line in output.splitlines())
        path = self.root / f'log-{name}-{number:04d}.txt'
        raw = output.encode('utf-8', errors='replace')
        with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'wb') as stream:
            stream.write(raw)
        self.evidence('child-log', dict(path=path.name, sha256=hashlib.sha256(raw).hexdigest(), exitCode=exit_code))

    def identity(self):
        return dict(user=self.account.pw_uid, group=self.account.pw_gid, extra_groups=[])

    def spawn(self, args, ordinary=False, cwd=None, env=None, **streams):
        unit = Unit()
        uid = self.account.pw_uid if ordinary else 0
        gid = self.account.pw_gid if ordinary else 0
        try:
            p = subprocess.Popen(['/usr/bin/python3','-I','-S','-c',UNIT_EXEC,str(unit.fd),str(uid),str(gid),
                                  *map(str,args)], pass_fds=(unit.fd,),
                                 env=dict(self.env, **(env or {})), cwd=cwd,
                                 start_new_session=True, **streams)
            return p, unit
        except BaseException:
            finish_unit(unit)
            raise

    def launch(self, name, args, env=None):
        p, unit = self.spawn(args, ordinary=True, cwd=self.workspace, env=env,
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self.units[name] = unit
        self.processes[name] = (p, proc_identity(p.pid))
        def collect():
            capture = BoundedCapture(p.stdout)
            capture.run()
            self.record_log(name, capture.value(), p.poll())
        worker = threading.Thread(target=collect)
        self.logs[name] = worker
        worker.start()
        return p

    def sql(self, statement, password=None):
        return self.native([self.mysql / 'bin/mysql', '--no-defaults', '--protocol=TCP',
            '--host=127.0.0.1', f'--port={self.dbport}', '--user=root', '--batch',
            '--raw', '--skip-column-names'], statement,
            {'MYSQL_PWD': self.db_root_password if password is None else password})

    def snapshot(self):
        return evaluate.mysql_snapshot(lambda q: self.sql('USE experiment_a;\n' + q), self.root)

    def wait(self, name, check):
        for _ in range(240):
            require(self.processes[name][0].poll() is None, 'Owned process exited')
            try:
                if check():
                    return
            except (OSError, ValueError):
                pass
            time.sleep(.25)
        raise TimeoutError()

    def start(self):
        require(not self.processes and not self.stopped, 'Run already started or stopped')
        owned_root(self.root)
        data = self.root / 'data'
        data.mkdir(mode=0o700)
        os.chown(data, self.account.pw_uid, self.account.pw_gid)
        tmp = self.root / 'tmp'
        tmp.mkdir(mode=0o700)
        os.chown(tmp, self.account.pw_uid, self.account.pw_gid)
        self.native([self.mysql / 'bin/mysqld', '--no-defaults', '--initialize-insecure',
                     f'--basedir={self.mysql}', f'--datadir={data}', f'--tmpdir={tmp}'], ordinary=True)
        self.launch('mysql', [self.mysql / 'bin/mysqld', '--no-defaults', f'--basedir={self.mysql}',
            f'--datadir={data}', f'--tmpdir={tmp}', f'--socket={tmp}/mysql.sock',
            f'--pid-file={tmp}/mysql.pid', '--bind-address=127.0.0.1',
            f'--port={self.dbport}', '--mysqlx=OFF', '--skip-log-bin'])
        self.wait('mysql', lambda: open_port(self.dbport))
        require(Path(self.sql('SELECT @@datadir;', '')).resolve() == data)
        self.sql("ALTER USER 'root'@'localhost' IDENTIFIED BY '" + self.db_root_password + "'; "
                 "CREATE DATABASE experiment_a CHARACTER SET utf8mb4; "
                 "CREATE USER 'experiment_app'@'127.0.0.1' IDENTIFIED BY '" + self.db_app_password + "'; "
                 "GRANT ALL ON experiment_a.* TO 'experiment_app'@'127.0.0.1';", '')
        self.boot()
        versions = self.sql('SELECT GROUP_CONCAT(version ORDER BY installed_rank) FROM experiment_a.flyway_schema_history WHERE success=1 AND version IS NOT NULL;')
        require(versions == '1,2,3,4,5,6,7,8,9', 'Migration mismatch')
        self.fixture()
        check = evaluate.verify_fixture_database(lambda q: self.sql('USE experiment_a;\n' + q))
        return dict(self.status(), migrations=versions, fixture=check)

    def boot(self):
        self.launch('boot', ['/usr/bin/java', f'-Djava.io.tmpdir={self.root}/tmp', '-jar',
            self.workspace / 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar',
            '--server.address=127.0.0.1', f'--server.port={self.httpport}'],
            {'DB_URL': f'jdbc:mysql://127.0.0.1:{self.dbport}/experiment_a?serverTimezone=UTC',
             'DB_USERNAME': 'experiment_app', 'DB_PASSWORD': self.db_app_password})
        self.wait('boot', lambda: self.health())

    def health(self):
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        with opener.open(f'http://127.0.0.1:{self.httpport}/api/system/health', timeout=2) as r:
            return r.status == 200 and json.load(r).get('status') == 'UP'

    def fixture(self):
        # Trusted helper executed as the ordinary group user, including dependency loading.
        tmp = self.root / 'fixture-stage'
        tmp.mkdir(mode=0o755)
        require(not tmp.is_symlink() and tmp.stat().st_uid == os.getuid())
        libs = tmp / 'libs'
        libs.mkdir(mode=0o755)
        with zipfile.ZipFile(self.workspace / 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar') as jar:
            for name in jar.namelist():
                if name.startswith('BOOT-INF/lib/') and name.endswith('.jar'):
                    (libs / Path(name).name).write_bytes(jar.read(name))
        helper = tmp / 'Fixture.java'
        helper.write_bytes(Path(__file__).with_name('Fixture.java').read_bytes())
        hashed = self.native(['/usr/bin/java', '--class-path', str(libs / '*'), helper],
                             self.password, ordinary=True)
        require(re.fullmatch(r'\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}', hashed))
        def quote(v):
            if v is None:
                return 'NULL'
            if isinstance(v, int):
                return str(v)
            v = v.replace('T', ' ') if re.fullmatch(r'\d{4}-\d\d-\d\dT[0-9:.]+', v) else v
            return "'" + v.replace("'", "''") + "'"
        rows = evaluate.expected_database_rows()
        rows['app_user'] = [dict(user_id=i, username='exp_'+role, password_hash=hashed,
                                role_code=role.removesuffix('4')) for i, role in
                                [(1, 'ADMIN'), (2, 'STUDENT'), (3, 'CLUB_MANAGER'), (4, 'ADMIN4')]]
        rows['club'] = [dict(club_id=i, name=f'Experiment club {i}') for i in range(1,4)]
        rows['club_organizer'] = [dict(user_id=3, club_id=1)]
        commands = ['USE experiment_a;', 'START TRANSACTION;']
        for table in ('app_user', 'club', 'club_organizer', 'club_event', 'event_review_history'):
            for row in rows[table]:
                commands.append('INSERT INTO '+table+' ('+','.join(row)+') VALUES ('+','.join(quote(v) for v in row.values())+');')
        self.sql('\n'.join(commands + ['COMMIT;']))

    def halt(self, name):
        if name not in self.processes:
            return
        p, identity = self.processes[name]
        finish_unit(self.units[name])
        del self.units[name]
        p.wait(timeout=10)
        del self.processes[name]
        if name in getattr(self, 'logs', {}):
            self.logs.pop(name).join(timeout=10)

    def auth_check(self):
        roles = []
        for role in ('ADMIN', 'STUDENT', 'CLUB_MANAGER'):
            client = evaluate.Client(f'http://127.0.0.1:{self.httpport}')
            client.login(role, self.password)
            status, me = client.call('/api/auth/me')
            require(status == 200 and me.get('role') == role, 'Authentication mismatch')
            roles.append(role)
        return dict(authenticatedRoles=roles, experimentExecuted=False)

    def status(self):
        owned_root(self.root)
        try:
            healthy = self.health() if 'boot' in self.processes else False
        except Exception:
            healthy = False
        return dict(group=self.group, runId=self.root.name, experimentExecuted=False,
                    readiness='BLOCKED', stopped=self.stopped,
                    ports={'mysql': self.dbport, 'http': self.httpport},
                    processes={n: p.poll() is None and self.units[n].contains(p.pid)
                               for n, (p, identity) in self.processes.items()},
                    health=healthy)

    def build(self, tests=False):
        owned_root(self.root)
        home = Path(self.account.pw_dir)
        args = ['/usr/bin/java', f'-Djava.io.tmpdir={home}/tmp', f'-Djansi.tmpdir={home}/tmp/jansi',
                f'-Dmaven.home={BASE}/maven', f'-Dclassworlds.conf={BASE}/maven/bin/m2.conf',
                f'-Dmaven.multiModuleProjectDirectory={self.workspace}/backend', '-classpath',
                BASE / 'maven/boot/plexus-classworlds-2.7.0.jar',
                'org.codehaus.plexus.classworlds.launcher.Launcher',
                '-gs', home / 'tmp/maven-settings.xml', '-s', home / 'tmp/maven-settings.xml',
                f'-Dmaven.repo.local={home}/tmp/m2', '-B', '-ntp']
        self.native(args + (['test'] if tests else ['-DskipTests', 'clean', 'package']),
                    ordinary=True, cwd=self.workspace / 'backend', timeout=600)
        if not tests:
            self.halt('boot')
            self.boot()
        return {'buildPassed': True, 'testsRequested': tests, 'experimentExecuted': False}

    def stop(self):
        owned_root(self.root)
        for name in ('boot', 'mysql'):
            self.halt(name)
        require(not open_port(self.httpport) and not open_port(self.dbport), 'Ports not released')
        data = self.root / 'data'
        if data.exists():
            # rmtree on Linux uses fd-relative deletion and refuses symlink substitution.
            require(shutil.rmtree.avoids_symlink_attacks and data.stat().st_uid == self.account.pw_uid)
            shutil.rmtree(data)
        self.stopped = True
        return dict(ownedProcessesStopped=True, portsReleased=True, ownedDatabaseRemoved=not data.exists(),
                    experimentExecuted=False)


def dispatch(lifecycle, request):
    require(isinstance(request, dict) and set(request) == {'action'} and request['action'] in ACTIONS)
    action = request['action']
    try:
        if action == 'start':
            value = lifecycle.start()
        elif action == 'status':
            value = lifecycle.status()
        elif action == 'stop':
            value = lifecycle.stop()
        elif action in ('test', 'rebuild'):
            value = lifecycle.build(action == 'test')
        elif action == 'auth-check':
            value = lifecycle.auth_check()
        else:
            owned_root(lifecycle.root)
            value = evaluate.evaluate(lifecycle.group, f'http://127.0.0.1:{lifecycle.httpport}',
                                      lifecycle.password, lifecycle.snapshot)
        return lifecycle.evidence(action, value)
    except Exception as error:
        lifecycle.evidence(action, {'failed': True, 'errorType': type(error).__name__, 'experimentExecuted': False})
        if action not in ('stop', 'status'):
            lifecycle.evidence('failure-cleanup', lifecycle.stop())
        raise


def reply(lifecycle, connection, result):
    try:
        connection.sendall(json.dumps(result).encode())
    except OSError as error:
        lifecycle.evidence('client-disconnect', {'errorType': type(error).__name__})


def serve(run_id, group):
    require(os.getuid() == 0, 'Operator must be root in the dedicated distro')
    require(re.fullmatch(r'[A-Za-z0-9_-]{1,64}', run_id))
    check_cgroup()
    root = RUNS / ('experiment-a-' + run_id)
    RUNS.mkdir(parents=True, exist_ok=True, mode=0o711)
    require(not RUNS.is_symlink() and RUNS.stat().st_uid == 0 and RUNS.stat().st_mode & 0o066 == 0)
    root.mkdir(mode=0o711)  # exclusive creation: never adopt an existing run
    (root / '.experiment-owner').write_text(root.name)
    lifecycle = Lifecycle(root, group)
    # Socket lives in root-only parent; candidates cannot reach this management channel.
    with socket.socket(socket.AF_UNIX) as server:
        server.bind(str(root / 'control.sock'))
        os.chmod(root / 'control.sock', 0o600)
        server.listen(4)
        def terminate(*_):
            raise KeyboardInterrupt()
        signal.signal(signal.SIGTERM, terminate)
        try:
            while True:
                connection, _ = server.accept()
                with connection:
                    connection.settimeout(5)
                    try:
                        _, uid, _ = struct.unpack('3i', connection.getsockopt(socket.SOL_SOCKET, socket.SO_PEERCRED, 12))
                        require(uid == os.getuid(), 'Operator identity required')
                        raw = connection.recv(4097)
                        require(len(raw) <= 4096)
                        result = dispatch(lifecycle, json.loads(raw))
                    except Exception as error:
                        result = {'failed': True, 'errorType': type(error).__name__}
                    reply(lifecycle, connection, result)
        except KeyboardInterrupt:
            pass
        finally:
            lifecycle.evidence('supervisor-cleanup', lifecycle.stop())
            (root / 'control.sock').unlink()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['serve', *sorted(ACTIONS)])
    parser.add_argument('--run-id', required=True)
    parser.add_argument('--group', choices=['X', 'Y'])
    args = parser.parse_args()
    require(re.fullmatch(r'[A-Za-z0-9_-]{1,64}', args.run_id))
    if args.action == 'serve':
        require(args.group in USERS)
        serve(args.run_id, args.group)
    else:
        require(os.getuid() == 0)
        with socket.socket(socket.AF_UNIX) as client:
            client.settimeout(700)
            client.connect(str(RUNS / ('experiment-a-' + args.run_id) / 'control.sock'))
            client.sendall(json.dumps({'action': args.action}).encode())
            chunks = []
            while chunk := client.recv(65536):
                chunks.append(chunk)
            result = json.loads(b''.join(chunks))
            print(json.dumps(result, ensure_ascii=False))
            return 1 if result.get('failed') else 0
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as error:
        print(json.dumps({'failed': True, 'errorType': type(error).__name__}))
        raise SystemExit(1)
