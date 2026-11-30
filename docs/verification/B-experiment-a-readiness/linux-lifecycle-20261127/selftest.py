"""仅专用发行版基础包工具自测，禁止作为正式实验记录。"""
import sys
sys.path.insert(0, '/opt/bmad-preflight/operator/lifecycle')
import linux_lifecycle as t
import json
import os
import pathlib
import subprocess
import time
from unittest.mock import patch

report = {'experimentExecuted': False, 'runs': [], 'checks': {}}
for group in ('Y', 'X'):
    run = 'final-tool-selftest-' + group.lower() + '-' + str(time.time_ns())
    root = t.RUNS / ('experiment-a-' + run)
    p = subprocess.Popen(['python3', t.__file__, 'serve', '--run-id', run, '--group', group])
    item = {'runId': root.name, 'group': group, 'actions': []}
    report['runs'].append(item)
    try:
        for _ in range(100):
            if (root / 'control.sock').exists(): break
            time.sleep(.1)
        denied = subprocess.run(['python3', t.__file__, 'status', '--run-id', run],
                                user=65534, group=65534, extra_groups=[], capture_output=True)
        assert denied.returncode != 0
        item['ordinaryManagementDenied'] = True
        for action in ('start', 'status', 'auth-check', 'test', 'rebuild', 'auth-check', 'stop', 'stop'):
            child = subprocess.run(['python3', t.__file__, action, '--run-id', run], capture_output=True, text=True, timeout=680)
            result = {'action': action, 'exitCode': child.returncode, 'result': json.loads(child.stdout)}
            item['actions'].append(result)
            print(json.dumps(result), flush=True)
            assert child.returncode == 0
    finally:
        p.terminate()
        p.wait(timeout=40)
        item['supervisorExitCode'] = p.returncode

# 真实MySQL已运行后故障，验证dispatch自动停止并保留原始失败。
root = t.RUNS / ('experiment-a-injected-' + str(time.time_ns()))
root.mkdir(mode=0o711)
(root / '.experiment-owner').write_text(root.name)
lifecycle = t.Lifecycle(root, 'Y')
try:
    def fail_boot():
        lifecycle.native(['/usr/bin/python3', '-c', "import sys; print('injected original failure',file=sys.stderr); sys.exit(17)"], ordinary=True)
    with patch.object(lifecycle, 'boot', fail_boot):
        try: t.dispatch(lifecycle, {'action': 'start'})
        except ValueError: pass
        else: raise AssertionError('injection did not fail')
    assert lifecycle.stopped and not lifecycle.processes and not (root/'data').exists()
    assert not t.open_port(lifecycle.dbport)
    logs = [p.read_text() for p in root.glob('log-*.txt')]
    assert any('injected original failure' in log for log in logs)
    report['checks']['failedStartCleanup'] = root.name
    # 同一普通用户的受控子进程组超时：含孙进程。
    try:
        lifecycle.native(['/usr/bin/python3', '-c',
            "import subprocess,time; p=subprocess.Popen(['/usr/bin/sleep','30']); print(p.pid,flush=True); time.sleep(30)"], ordinary=True, timeout=.5)
    except subprocess.TimeoutExpired: pass
    else: raise AssertionError('timeout missing')
    timeout_meta = [json.loads(p.read_text()) for p in root.glob('*child-log.json')]
    timeout_meta = [m for m in timeout_meta if 'timeout' in m['path']][0]
    pid = int((root/timeout_meta['path']).read_text().strip())
    proc = pathlib.Path('/proc')/str(pid)
    assert not proc.exists() or (proc/'stat').read_text().split()[2] == 'Z'
    report['checks']['timeoutDescendantStopped'] = True
    # 标记/数据路径错误时拒绝删除；恢复标记后才能幂等停止。
    sentinel = root/'sentinel'; sentinel.mkdir(); (sentinel/'keep').write_text('keep')
    (root/'data').symlink_to(sentinel, target_is_directory=True)
    try: lifecycle.stop()
    except ValueError: pass
    else: raise AssertionError('symlink accepted')
    assert (sentinel/'keep').read_text() == 'keep'
    (root/'data').unlink()
    (root/'.experiment-owner').write_text('wrong')
    try: lifecycle.stop()
    except ValueError: pass
    else: raise AssertionError('marker accepted')
    (root/'.experiment-owner').write_text(root.name)
    report['checks']['wrongPathAndMarkerRefused'] = True
finally:
    lifecycle.stop()
report['readiness'] = 'BLOCKED'
pathlib.Path('/opt/bmad-preflight/operator/lifecycle/selftest-result.json').write_text(json.dumps(report, indent=2))
print(json.dumps(report), flush=True)
