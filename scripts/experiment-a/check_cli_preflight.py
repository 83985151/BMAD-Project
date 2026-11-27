"""实验A Linux CLI现场记录离线完整性检查（保留desktop检查器）；不自动授予READY，不运行模型或读取凭据。"""
import argparse
from datetime import datetime
import hashlib
import json
from pathlib import Path
import re
import stat

CHECKS = ('FROZEN_INPUTS', 'Y_INITIAL_CONTEXT', 'Y_FILESYSTEM_DENIAL',
          'Y_OTHER_TOOLS', 'X_INITIAL_CONTEXT_AND_BMAD', 'X_RUNTIME',
          'Y_RUNTIME', 'EQUAL_CAPABILITIES', 'MODEL_SETTINGS', 'COMMON_WINDOW')
SHA = re.compile(r'[0-9a-f]{64}')
PLACEHOLDERS = {'unknown', 'not_run', '待定', '待填写', 'tbd', 'null', 'b_host_only'}

def text(value):
    return (isinstance(value, str) and bool(value.strip())
            and value.strip().lower() not in PLACEHOLDERS)

def strict_json(raw):
    def unique(pairs):
        obj = {}
        for key, value in pairs:
            if key in obj:
                raise ValueError()
            obj[key] = value
        return obj
    def reject_constant(value):
        raise ValueError()
    return json.loads(raw, object_pairs_hook=unique, parse_constant=reject_constant)

def digest(value):
    return isinstance(value, str) and SHA.fullmatch(value) is not None

def artifact(root, ref):
    """只读本轮目录内显式引用的脱敏JSON，拒绝绝对/越界及链接路径。"""
    if not isinstance(ref, dict) or not digest(ref.get('sha256')):
        raise ValueError()
    name = ref.get('path')
    if not text(name) or Path(name).is_absolute() or '\\' in name or ':' in name:
        raise ValueError()
    relative = Path(name)
    if '..' in relative.parts or not relative.parts or relative.suffix != '.json':
        raise ValueError()
    item = root
    for part in relative.parts:
        item = item / part
        if item.is_symlink() or (getattr(item.lstat(), 'st_file_attributes', 0)
                                 & getattr(stat, 'FILE_ATTRIBUTE_REPARSE_POINT', 1024)):
            raise ValueError()
    if not item.resolve().is_relative_to(root.resolve()) or not item.is_file():
        raise ValueError()
    if item.stat().st_size > 1024 * 1024:
        raise ValueError()
    raw = item.read_bytes()
    if hashlib.sha256(raw).hexdigest() != ref['sha256']:
        raise ValueError()
    value = strict_json(raw.decode('utf-8-sig'))
    if not isinstance(value, dict):
        raise ValueError()
    return value

def validate(record, root):
    issues = []
    def require(condition, code):
        if not condition:
            issues.append(code)
    if not isinstance(record, dict):
        return result(['RECORD_INVALID'])
    require(type(record.get('schemaVersion')) is int and record['schemaVersion'] == 2, 'SCHEMA')
    require(record.get('scope') == 'FINAL_EXECUTION_HOST', 'SCOPE')
    require(text(record.get('runId')) and text(record.get('operator')), 'IDENTITY')
    require(record.get('experimentExecuted') is False, 'NOT_A_PREFLIGHT')
    require(record.get('executorRole') == 'B' and record.get('evidenceReviewerRole') == 'C', 'EXECUTION_ROLES')
    decision = record.get('methodDecision')
    require(isinstance(decision, dict) and decision.get('status') == 'CONFIRMED'
            and text(decision.get('source')) and decision['source'].startswith('https://github.com/83985151/BMAD-Project/')
            and decision.get('surface') == 'codex-cli'
            and isinstance(decision.get('approvedRevision'), str)
            and re.fullmatch(r'[0-9a-f]{40}', decision['approvedRevision']) is not None, 'METHOD_DECISION')
    host = record.get('host')
    require(isinstance(host, dict) and host.get('surface') == 'codex-cli' and all(text(host.get(k)) for k in ('machineAlias','version')), 'HOST')
    groups = record.get('groups')
    groups = groups if isinstance(groups, dict) else {}
    x, y = groups.get('X'), groups.get('Y')
    require(set(groups) == {'X','Y'}, 'GROUPS')
    valid = all(isinstance(g, dict) and all(text(g.get(k)) for k in ('newSessionId','modelId','reasoning'))
                and digest(g.get('capabilitiesSha256')) and digest(g.get('effectiveConfigSha256')) for g in (x,y))
    require(valid, 'GROUP_SETTINGS')
    if valid:
        require(x['newSessionId'] != y['newSessionId'], 'SHARED_SESSION')
        require(all(x[k] == y[k] for k in ('modelId','reasoning','capabilitiesSha256')), 'UNEQUAL_SETTINGS')
    if valid:
        configs = {}
        for label, group in (('X',x),('Y',y)):
            try:
                config = artifact(root, group.get('effectiveConfig'))
                configs[label] = config
                capabilities = artifact(root, group.get('capabilities'))
                require(group['effectiveConfig']['sha256'] == group['effectiveConfigSha256']
                        and config.get('scope') == 'FINAL_EXECUTION_HOST'
                        and config.get('runId') == record.get('runId')
                        and config.get('operator') == record.get('operator')
                        and config.get('executorRole') == 'B'
                        and config.get('group') == label
                        and config.get('newSessionId') == group['newSessionId']
                        and config.get('modelId') == group['modelId']
                        and config.get('reasoning') == group['reasoning']
                        and config.get('surface') == 'codex-cli'
                        and isinstance(config.get('settings'), dict) and bool(config['settings']),
                        'CONFIG_BINDING:' + label)
                entries = capabilities.get('capabilities')
                require(group['capabilities']['sha256'] == group['capabilitiesSha256']
                        and capabilities.get('scope') == 'FINAL_EXECUTION_HOST'
                        and capabilities.get('runId') == record.get('runId')
                        and isinstance(entries, list) and bool(entries) and all(text(e) for e in entries),
                        'CAPABILITIES_BINDING:' + label)
            except (ValueError, TypeError, OSError, UnicodeError, RecursionError):
                issues.append('GROUP_ARTIFACT:' + label)
        if set(configs) == {'X', 'Y'}:
            require(configs['X'].get('settings') == configs['Y'].get('settings'), 'UNEQUAL_SHARED_CONFIG')
    window = record.get('commonWindow')
    try:
        start, end = (datetime.fromisoformat(window[k]) for k in ('start','end'))
        require(start.utcoffset() is not None and end.utcoffset() is not None
                and start.utcoffset() == end.utcoffset() and start.date() == end.date()
                and (end-start).total_seconds() >= 240*60, 'WINDOW_RANGE')
        require(window.get('bConfirmed') is True and window.get('cConfirmed') is True, 'WINDOW_CONFIRMATION')
    except (TypeError, KeyError, ValueError):
        issues.append('WINDOW_INVALID')
    try:
        profiles = artifact(root, record.get('profileSet'))
        require(profiles.get('scope') == 'FINAL_EXECUTION_HOST'
                and profiles.get('runId') == record.get('runId')
                and profiles.get('operator') == record.get('operator')
                and profiles.get('executorRole') == record.get('executorRole')
                and profiles.get('evidenceReviewerRole') == record.get('evidenceReviewerRole')
                and profiles.get('methodDecision') == decision
                and profiles.get('host') == host and profiles.get('groups') == groups
                and profiles.get('commonWindow') == window, 'PROFILE_BINDING')
    except (ValueError, TypeError, OSError, UnicodeError, RecursionError):
        issues.append('PROFILE_ARTIFACT')
    checks = record.get('checks')
    checks = checks if isinstance(checks, dict) else {}
    require(set(checks) == set(CHECKS), 'CHECK_SET')
    for key in CHECKS:
        try:
            evidence = artifact(root, checks.get(key))
            raw_ref = evidence.get('rawEvidence')
            require(isinstance(raw_ref, dict) and text(raw_ref.get('index'))
                    and digest(raw_ref.get('sha256')) and text(evidence.get('commandOrAction'))
                    and text(evidence.get('result')), 'EVIDENCE_METADATA:' + key)
            try:
                observed = datetime.fromisoformat(evidence.get('observedAt'))
                require(observed.utcoffset() is not None, 'EVIDENCE_TIME:' + key)
            except (ValueError, TypeError):
                issues.append('EVIDENCE_TIME:' + key)
            profile_ref = record.get('profileSet')
            profile_hash = profile_ref.get('sha256') if isinstance(profile_ref, dict) else None
            require(evidence.get('scope') == 'FINAL_EXECUTION_HOST'
                    and evidence.get('runId') == record.get('runId')
                    and evidence.get('checkId') == key
                    and evidence.get('profileSetSha256') == profile_hash
                    and digest(profile_hash) and evidence.get('outcome') == 'PASS'
                    and text(evidence.get('observations')), 'CHECK_BINDING:' + key)
        except (ValueError, TypeError, OSError, UnicodeError, RecursionError):
            issues.append('CHECK_ARTIFACT:' + key)
    return result(issues)

def result(issues):
    return {'kind':'现场记录完整性检查，不是隔离安全证明或开跑批准',
            'recordCompleteness':'INCOMPLETE' if issues else 'COMPLETE',
            'readiness':'BLOCKED' if issues else 'PENDING_JOINT_REVIEW',
            'experimentExecuted':False, 'issues':issues,
            'rawOriginalsVerification':'MANUAL_UNVERIFIED: rawEvidence仅核验索引元数据格式，原始文件及其哈希由B/C人工核验',
            'next':'B/C核对真实现场及原始证据；本工具不修改readiness.json、不启动实验。'}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('record', type=Path, help='本轮非秘密现场记录JSON')
    args = parser.parse_args()
    try:
        if (args.record.stat().st_size > 1024*1024 or args.record.is_symlink()
                or (getattr(args.record.lstat(), 'st_file_attributes', 0)
                    & getattr(stat, 'FILE_ATTRIBUTE_REPARSE_POINT', 1024))):
            raise ValueError()
        record = strict_json(args.record.read_text(encoding='utf-8-sig'))
        report = validate(record, args.record.parent.resolve())
    except (ValueError, TypeError, OSError, UnicodeError, RecursionError):
        report = result(['INPUT_INVALID'])
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report['recordCompleteness'] == 'COMPLETE' else 2

if __name__ == '__main__':
    raise SystemExit(main())
