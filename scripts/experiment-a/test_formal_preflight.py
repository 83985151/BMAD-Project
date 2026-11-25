"""合成记录验证工具；不代表C现场或实验结果。"""
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from check_formal_preflight import CHECKS, validate, strict_json

class PreflightTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        group = {'modelId':'synthetic-model','reasoning':'synthetic-level',
                 'capabilitiesSha256':'a'*64,'effectiveConfigSha256':'b'*64}
        self.record = {'schemaVersion':1,'scope':'C_FINAL_EXECUTION_HOST',
                       'runId':'synthetic-only','operator':'synthetic-C',
                       'host':{'machineAlias':'synthetic','surface':'codex-desktop','version':'synthetic'},
                       'experimentExecuted':False,
                       'groups':{'X':dict(group,newSessionId='synthetic-X'),
                                 'Y':dict(group,newSessionId='synthetic-Y')},
                       'commonWindow':{'start':'2026-11-27T14:00:00+08:00',
                                       'end':'2026-11-27T19:00:00+08:00',
                                       'bConfirmed':True,'cConfirmed':True},'checks':{}}
        caps = self.save('capabilities.json', {'scope':'C_FINAL_EXECUTION_HOST',
                         'runId':'synthetic-only','capabilities':['synthetic-terminal']})
        for label, group in self.record['groups'].items():
            cfg = self.save('config-'+label+'.json', {'scope':'C_FINAL_EXECUTION_HOST',
                       'runId':'synthetic-only','group':label,'modelId':group['modelId'],
                       'reasoning':group['reasoning'],'newSessionId':group['newSessionId'],
                       'settings':{'synthetic':True}})
            group['effectiveConfig'] = cfg
            group['effectiveConfigSha256'] = cfg['sha256']
            group['capabilities'] = caps
            group['capabilitiesSha256'] = caps['sha256']
        profile = {k:self.record[k] for k in ('scope','runId','host','groups','commonWindow')}
        self.record['profileSet'] = self.save('profiles.json', profile)
        for key in CHECKS:
            evidence = {'scope':'C_FINAL_EXECUTION_HOST','runId':'synthetic-only',
                        'checkId':key,'profileSetSha256':self.record['profileSet']['sha256'],
                        'outcome':'PASS','observations':'合成测试，不是现场证明',
                        'observedAt':'2026-11-25T14:00:00+08:00','commandOrAction':'synthetic',
                        'result':'synthetic-pass','rawEvidence':{'index':'synthetic-private','sha256':'d'*64}}
            self.record['checks'][key] = self.save(key+'.json', evidence)

    def save(self, name, value):
        raw=json.dumps(value,ensure_ascii=False).encode('utf-8')
        (self.root/name).write_bytes(raw)
        return {'path':name,'sha256':hashlib.sha256(raw).hexdigest()}

    def check(self):
        return validate(self.record,self.root)

    def test_complete_only_requests_joint_review(self):
        r=self.check()
        self.assertEqual(r['readiness'],'PENDING_JOINT_REVIEW')
        self.assertFalse(r['experimentExecuted'])

    def test_config_session_mismatch_is_incomplete(self):
        # Recreate a session within the same run, keeping config hashes valid.
        for label in ('X', 'Y'):
            with self.subTest(group=label):
                group = self.record['groups'][label]
                original = group['newSessionId']
                group['newSessionId'] = original + '-recreated'
                profile = {k:self.record[k] for k in ('scope','runId','host','groups','commonWindow')}
                self.record['profileSet'] = self.save('profiles.json', profile)
                for key in CHECKS:
                    evidence = json.loads((self.root/(key+'.json')).read_text(encoding='utf-8'))
                    evidence['profileSetSha256'] = self.record['profileSet']['sha256']
                    self.record['checks'][key] = self.save(key+'.json', evidence)
                result = self.check()
                self.assertEqual(result['recordCompleteness'], 'INCOMPLETE')
                self.assertEqual(result['readiness'], 'BLOCKED')
                self.assertEqual(result['issues'], ['CONFIG_BINDING:' + label])
                self.assertFalse(result['experimentExecuted'])
                group['newSessionId'] = original

    def test_empty_template_is_blocked(self):
        p=Path(__file__).resolve().parents[2]/'docs/testing/experiment-a/formal-preflight.template.json'
        r=validate(json.loads(p.read_text(encoding='utf-8')),self.root)
        self.assertEqual(r['readiness'],'BLOCKED')

    def test_b_host_scope_rejected(self):
        self.record['scope']='B_HOST_ONLY'
        self.assertIn('SCOPE',self.check()['issues'])

    def test_tampered_artifact_rejected(self):
        (self.root/'X_RUNTIME.json').write_text('{}',encoding='utf-8')
        self.assertIn('CHECK_ARTIFACT:X_RUNTIME',self.check()['issues'])

    def test_other_profile_cannot_be_combined(self):
        key='Y_RUNTIME';v=json.loads((self.root/(key+'.json')).read_text(encoding='utf-8'))
        v['profileSetSha256']='c'*64
        self.record['checks'][key]=self.save(key+'.json',v)
        self.assertIn('CHECK_BINDING:Y_RUNTIME',self.check()['issues'])

    def test_scope_and_runid_are_bound(self):
        for field,value in [('scope','B_HOST_ONLY'),('runId','other-run')]:
            with self.subTest(field=field):
                key='Y_FILESYSTEM_DENIAL';v=json.loads((self.root/(key+'.json')).read_text(encoding='utf-8'))
                v[field]=value
                self.record['checks'][key]=self.save(key+'.json',v)
                self.assertIn('CHECK_BINDING:'+key,self.check()['issues'])

    def test_unequal_model_or_same_session_rejected(self):
        self.record['groups']['Y']['modelId']='different'
        self.record['groups']['Y']['newSessionId']=self.record['groups']['X']['newSessionId']
        self.assertIn('UNEQUAL_SETTINGS',self.check()['issues'])
        self.assertIn('SHARED_SESSION',self.check()['issues'])

    def test_missing_confirmation_and_cross_day_rejected(self):
        self.record['commonWindow']['bConfirmed']=False
        self.record['commonWindow']['end']='2026-11-28T19:00:00+08:00'
        self.assertIn('WINDOW_RANGE',self.check()['issues'])
        self.assertIn('WINDOW_CONFIRMATION',self.check()['issues'])

    def test_unknown_or_not_run_is_not_pass(self):
        for outcome in ('NOT_RUN','UNKNOWN','FAIL',True):
            with self.subTest(outcome=outcome):
                key='Y_INITIAL_CONTEXT';v=json.loads((self.root/(key+'.json')).read_text(encoding='utf-8'))
                v['outcome']=outcome
                self.record['checks'][key]=self.save(key+'.json',v)
                self.assertIn('CHECK_BINDING:'+key,self.check()['issues'])

    def test_path_escape_and_absolute_paths_rejected(self):
        for name in ('../other.json',str(self.root/'profiles.json'),'C:/secret.json'):
            with self.subTest(name=name):
                self.record['profileSet']['path']=name
                self.assertIn('PROFILE_ARTIFACT',self.check()['issues'])

    def test_malformed_objects_and_missing_checks_block(self):
        for value in (None,[],{},'invalid'):
            with self.subTest(value=value):
                self.assertEqual(validate(value,self.root)['readiness'],'BLOCKED')
        self.record['checks'].pop('MODEL_SETTINGS')
        self.assertIn('CHECK_SET',self.check()['issues'])

    def test_changed_window_requires_new_evidence(self):
        self.record['commonWindow']['start']='2030-01-01T00:00:00+00:00'
        self.record['commonWindow']['end']='2030-01-01T05:00:00+00:00'
        self.assertIn('PROFILE_BINDING',self.check()['issues'])

    def test_cli_cannot_replace_desktop(self):
        self.record['host']['surface']='Codex CLI'
        self.assertIn('HOST',self.check()['issues'])

    def test_missing_config_file_and_observation_metadata_block(self):
        (self.root/'config-X.json').unlink()
        key='MODEL_SETTINGS';v=json.loads((self.root/(key+'.json')).read_text(encoding='utf-8'))
        v.pop('rawEvidence');v['observedAt']='unknown'
        self.record['checks'][key]=self.save(key+'.json',v)
        report=self.check()
        self.assertIn('GROUP_ARTIFACT:X',report['issues'])
        self.assertIn('EVIDENCE_METADATA:'+key,report['issues'])
        self.assertIn('EVIDENCE_TIME:'+key,report['issues'])

    def test_duplicate_keys_constants_and_deep_json_block_cli(self):
        import subprocess,sys
        for raw in ('{"scope":"B_HOST_ONLY","scope":"C_FINAL_EXECUTION_HOST"}',
                    '{"value":NaN}', '['*2000+'0'+']'*2000):
            with self.subTest(raw=raw[:30]):
                path=self.root/'bad.json';path.write_text(raw,encoding='utf-8')
                cmd=subprocess.run([sys.executable,str(Path(__file__).with_name('check_formal_preflight.py')),str(path)],
                                   capture_output=True,encoding='utf-8',env=dict(__import__('os').environ,PYTHONIOENCODING='utf-8'))
                self.assertEqual(cmd.returncode,2)
                self.assertEqual(json.loads(cmd.stdout)['issues'],['INPUT_INVALID'])
                self.assertEqual(cmd.stderr,'')
                # 引用证据的解析路径也必须拒绝。
                self.record['profileSet']={'path':'bad.json','sha256':hashlib.sha256(raw.encode()).hexdigest()}
                self.assertIn('PROFILE_ARTIFACT',self.check()['issues'])

if __name__=='__main__':unittest.main()
