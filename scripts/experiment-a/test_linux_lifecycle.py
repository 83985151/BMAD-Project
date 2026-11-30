"""Portable boundary tests; real MySQL/HTTP checks are separately recorded on WSL."""
import json
import tempfile
from pathlib import Path
import unittest
import threading
import hashlib
import io
import os
import sys
import signal
import subprocess
from types import SimpleNamespace
from unittest.mock import Mock, patch
import linux_lifecycle as tool


class Boundaries(unittest.TestCase):
    def test_disconnected_reply_allows_next_status(self):
        lifecycle=Mock(); first=Mock(); first.sendall.side_effect=BrokenPipeError()
        tool.reply(lifecycle,first,{'completed':True})
        lifecycle.evidence.assert_called_once()
        lifecycle.status.return_value={'health':True}
        lifecycle.evidence.side_effect=lambda a,v:v
        second=Mock()
        tool.reply(lifecycle,second,tool.dispatch(lifecycle,{'action':'status'}))
        self.assertEqual(json.loads(second.sendall.call_args.args[0]),{'health':True})

    def test_bounded_capture_drains_and_marks_truncation(self):
        capture = tool.BoundedCapture(io.BytesIO(b'x'*(tool.BoundedCapture.LIMIT*3)))
        capture.run()
        self.assertLessEqual(len(capture.value()), tool.BoundedCapture.LIMIT)
        self.assertIn('[TRUNCATED]', capture.value())

    def test_secrets_are_distinct_and_only_app_enters_boot(self):
        with patch.dict(sys.modules, {'pwd': SimpleNamespace(getpwnam=lambda _:SimpleNamespace(pw_uid=1000,pw_gid=1000,pw_dir='/home/test'))}):
            lifecycle = tool.Lifecycle(Path('/unused'), 'Y')
        self.assertEqual(len({lifecycle.password,lifecycle.db_root_password,lifecycle.db_app_password}),3)
        with patch.object(lifecycle,'launch') as launch, patch.object(lifecycle,'wait'):
            lifecycle.boot()
        env = launch.call_args.args[2]
        self.assertEqual(env['DB_PASSWORD'],lifecycle.db_app_password)
        self.assertNotIn(lifecycle.password, env.values())
        self.assertNotIn(lifecycle.db_root_password, env.values())

    def test_status_health_failure_has_no_cleanup(self):
        lifecycle = object.__new__(tool.Lifecycle)
        lifecycle.root=Path('/unused'); lifecycle.group='Y'; lifecycle.stopped=False
        lifecycle.httpport=1; lifecycle.dbport=2
        p=Mock(); p.poll.return_value=1
        lifecycle.processes={'boot':(p, ('unused',))}
        lifecycle.evidence=Mock(side_effect=lambda a,v:v)
        with patch.object(tool,'owned_root'), patch.object(lifecycle,'health',side_effect=OSError()), patch.object(lifecycle,'stop') as stop:
            self.assertFalse(tool.dispatch(lifecycle,{'action':'status'})['health'])
            stop.assert_not_called()

    @unittest.skipUnless(os.name=='posix', 'Linux进程及链接边界')
    def test_stage_symlink_refused_without_touching_target(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory); target=root/'target'; target.mkdir()
            (target/'keep').write_text('keep')
            (root/'fixture-stage').symlink_to(target, target_is_directory=True)
            lifecycle=object.__new__(tool.Lifecycle); lifecycle.root=root
            with self.assertRaises(FileExistsError): lifecycle.fixture()
            self.assertEqual(list(target.iterdir()), [target/'keep'])

    @unittest.skipUnless(os.name=='posix', 'Linux cgroup')
    def test_detached_descendant_and_fork_during_cleanup(self):
        lifecycle=object.__new__(tool.Lifecycle)
        lifecycle.env=dict(os.environ)
        unrelated=subprocess.Popen(['sleep','30'])
        own_cgroup=Path('/proc/self/cgroup').read_text()
        try:
            forker = "import subprocess,time\nfor _ in range(40):\n subprocess.Popen(['sleep','30']); time.sleep(.01)\ntime.sleep(30)"
            leader = f"import subprocess,sys; p=subprocess.Popen([sys.executable,'-c',{forker!r}],start_new_session=True,stdout=subprocess.DEVNULL); print(p.pid,flush=True)"
            p,unit=lifecycle.spawn([sys.executable,'-c',leader],stdout=subprocess.PIPE,text=True)
            pid=int(p.stdout.readline()); p.wait()
            import time
            for _ in range(100):
                if len((unit.path/'cgroup.procs').read_text().split()) >= 3: break
                time.sleep(.01)
            self.assertGreaterEqual(len((unit.path/'cgroup.procs').read_text().split()),3)
            tool.finish_unit(unit)
            self.assertFalse(unit.path.exists())
            self.assertIsNone(unrelated.poll())
            self.assertEqual(own_cgroup,Path('/proc/self/cgroup').read_text())
        finally:
            if 'unit' in locals(): tool.finish_unit(unit)
            unrelated.terminate(); unrelated.wait()

    @unittest.skipUnless(os.name=='posix', 'Linux中断清理')
    def test_interrupted_native_cleans_group(self):
        lifecycle=object.__new__(tool.Lifecycle); lifecycle.env=dict(os.environ)
        lifecycle.record_log=Mock()
        original=signal.signal(signal.SIGALRM, lambda *_: (_ for _ in ()).throw(KeyboardInterrupt()))
        signal.setitimer(signal.ITIMER_REAL,.2)
        try:
            with self.assertRaises(KeyboardInterrupt): lifecycle.native([sys.executable,'-c',
                "import subprocess,time,sys; p=subprocess.Popen([sys.executable,'-c','import time; time.sleep(30)']); print(p.pid,flush=True); time.sleep(30)"])
        finally:
            signal.setitimer(signal.ITIMER_REAL,0); signal.signal(signal.SIGALRM,original)
        self.assertEqual(lifecycle.record_log.call_args.args[0], 'interrupted')
        pid=int(lifecycle.record_log.call_args.args[1].strip())
        import time; time.sleep(.1)
        proc=Path('/proc')/str(pid)
        self.assertTrue(not proc.exists() or (proc/'stat').read_text().split()[2]=='Z')
    def test_failed_child_logs_exit_hash_and_redacts_secrets(self):
        with tempfile.TemporaryDirectory() as directory:
            lifecycle = object.__new__(tool.Lifecycle)
            lifecycle.root = Path(directory)
            lifecycle.password = 'private-value'
            lifecycle.counter = lifecycle.log_counter = 0
            lifecycle.evidence_lock = threading.RLock()
            lifecycle.record_log('failure', 'original error private-value\nCSRF: secret\n', 17)
            log = next(Path(directory).glob('*.txt'))
            self.assertIn('original error [REDACTED]', log.read_text())
            self.assertNotIn('private-value', log.read_text())
            self.assertNotIn('CSRF: secret', log.read_text())
            meta = json.loads(next(Path(directory).glob('*.json')).read_text())
            self.assertEqual(meta['exitCode'], 17)
            self.assertEqual(meta['sha256'], hashlib.sha256(log.read_bytes()).hexdigest())

    def test_arbitrary_management_command_rejected_without_action(self):
        lifecycle = Mock()
        for request in ({'action': 'shell'}, {'action': 'start', 'path': '/etc'}, [], None):
            with self.assertRaises(ValueError):
                tool.dispatch(lifecycle, request)
        self.assertEqual(lifecycle.mock_calls, [])

    def test_failed_start_preserves_failure_and_cleans(self):
        lifecycle = Mock()
        lifecycle.start.side_effect = TimeoutError('SECRET must not be recorded')
        with self.assertRaises(TimeoutError):
            tool.dispatch(lifecycle, {'action': 'start'})
        lifecycle.stop.assert_called_once()
        evidence = lifecycle.evidence.call_args_list[0].args[1]
        self.assertEqual(evidence['errorType'], 'TimeoutError')
        self.assertNotIn('SECRET', json.dumps(evidence))

    def test_failed_stop_is_not_automatically_retried(self):
        lifecycle = Mock()
        lifecycle.stop.side_effect = ValueError('bad owner')
        with self.assertRaises(ValueError):
            tool.dispatch(lifecycle, {'action': 'stop'})
        lifecycle.stop.assert_called_once()

    def test_root_marker_and_data_path(self):
        with tempfile.TemporaryDirectory() as directory:
            runs = Path(directory).resolve()
            root = runs / 'experiment-a-unit'
            root.mkdir()
            (root / '.experiment-owner').write_text(root.name)
            with patch.object(tool, 'RUNS', runs), patch.object(tool.os, 'getuid', return_value=root.stat().st_uid, create=True):
                tool.owned_root(root)
                (root / '.experiment-owner').write_text('another-run')
                with self.assertRaises(ValueError):
                    tool.owned_root(root)

    def test_idempotent_stop_and_busy_port_refusal(self):
        lifecycle = object.__new__(tool.Lifecycle)
        lifecycle.root = Path('/uncreated')
        lifecycle.processes = {}
        lifecycle.httpport, lifecycle.dbport = 1, 2
        with patch.object(tool, 'owned_root'), patch.object(tool, 'open_port', return_value=False):
            self.assertTrue(lifecycle.stop()['ownedDatabaseRemoved'])
            self.assertTrue(lifecycle.stop()['portsReleased'])
        with patch.object(tool, 'owned_root'), patch.object(tool, 'open_port', return_value=True):
            with self.assertRaises(ValueError):
                lifecycle.stop()

    def test_cgroup_unavailable_fails_closed(self):
        with patch.object(tool, 'CGROUP', Path('/missing-cgroup')):
            with self.assertRaises(ValueError): tool.Unit()


if __name__ == '__main__':
    unittest.main()
