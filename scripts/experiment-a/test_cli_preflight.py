import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import check_cli_preflight as checker


class CliChecks(unittest.TestCase):
    def test_correct_hash_outside_and_link_paths_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            root = base/'root'; root.mkdir()
            raw = b'{"valid":true}'
            (base/'outside.json').write_bytes(raw)
            (root/'inside.json').write_bytes(raw)
            digest = hashlib.sha256(raw).hexdigest()
            self.assertEqual(checker.artifact(root, {'path':'inside.json','sha256':digest}), {'valid':True})
            for name in (str((base/'outside.json').resolve()), '../outside.json'):
                with self.assertRaises(ValueError): checker.artifact(root, {'path':name,'sha256':digest})
            try: (root/'link.json').symlink_to(base/'outside.json')
            except OSError: return  # Windows无链接权限；Linux定向回归实际覆盖。
            with self.assertRaises(ValueError): checker.artifact(root, {'path':'link.json','sha256':digest})
    def test_missing_evidence_blocked(self):
        result = checker.validate({}, Path('.'))
        self.assertEqual(result['readiness'], 'BLOCKED')
        self.assertEqual(result['recordCompleteness'], 'INCOMPLETE')

    def test_duplicate_keys_rejected(self):
        with self.assertRaises(ValueError):
            checker.strict_json('{"surface":"codex-cli","surface":"codex-desktop"}')

    def test_complete_never_ready_and_hash_session_surface_binding(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            def artifact(name, data):
                raw = json.dumps(data).encode()
                (root/name).write_bytes(raw)
                return {'path': name, 'sha256': hashlib.sha256(raw).hexdigest()}
            groups = {}
            for label in ('X', 'Y'):
                config = dict(scope='FINAL_EXECUTION_HOST',runId='unit', group=label,operator='synthetic',executorRole='B',
                              newSessionId=label,modelId='exact-model', reasoning='high',
                              surface='codex-cli', settings={'version':'test'})
                caps = artifact(label+'-caps.json', dict(scope='FINAL_EXECUTION_HOST',runId='unit',capabilities=['terminal']))
                conf = artifact(label+'-config.json', config)
                groups[label] = dict(newSessionId=label,modelId='exact-model',reasoning='high',
                                     effectiveConfig=conf,effectiveConfigSha256=conf['sha256'],
                                     capabilities=caps,capabilitiesSha256=caps['sha256'])
            record = dict(schemaVersion=2,scope='FINAL_EXECUTION_HOST',runId='unit',operator='synthetic',
                          executorRole='B',evidenceReviewerRole='C',methodDecision=dict(status='CONFIRMED',approvedRevision='a'*40,surface='codex-cli',source='https://github.com/83985151/BMAD-Project/pull/99#synthetic-test-only'),
                          experimentExecuted=False,host=dict(surface='codex-cli',machineAlias='synthetic',version='test'),
                          groups=groups, commonWindow=dict(start='2026-11-26T09:00:00+08:00',
                          end='2026-11-26T13:00:00+08:00', bConfirmed=True,cConfirmed=True))
            record['profileSet'] = artifact('profile.json', copy.deepcopy(record))
            record['checks'] = {}
            for key in checker.CHECKS:
                record['checks'][key] = artifact(key+'.json', dict(scope=record['scope'],runId='unit',checkId=key,
                    profileSetSha256=record['profileSet']['sha256'], outcome='PASS',observations='synthetic only',
                    observedAt='2026-11-26T08:00:00+08:00',commandOrAction='synthetic',result='synthetic',
                    rawEvidence={'index':'synthetic','sha256':'a'*64}))
            self.assertEqual(checker.validate(record,root)['readiness'], 'PENDING_JOINT_REVIEW')
            for scope in ('C_FINAL_EXECUTION_HOST', 'B_HOST_ONLY', 'TECHNICAL_HANDOFF_NOT_FORMAL_READY'):
                old = copy.deepcopy(record); old['scope'] = scope
                self.assertEqual(checker.validate(old,root)['recordCompleteness'], 'INCOMPLETE')
                self.assertEqual(checker.validate(old,root)['readiness'], 'BLOCKED')
            for change in ({'schemaVersion':1}, {'executorRole':'C'}, {'operator':'different'}, {'methodDecision':{'status':'PENDING_TEAM_CONFIRMATION'}}):
                invalid = copy.deepcopy(record); invalid.update(change)
                self.assertEqual(checker.validate(invalid,root)['readiness'], 'BLOCKED')
            self.assertEqual(checker.validate(record,root)['recordCompleteness'], 'COMPLETE')
            config = checker.artifact(root, record['groups']['X']['effectiveConfig'])
            config['settings']['network'] = 'different'
            conf = artifact('X-mismatch.json', config)
            mismatch = copy.deepcopy(record)
            mismatch['groups']['X']['effectiveConfig'] = conf
            mismatch['groups']['X']['effectiveConfigSha256'] = conf['sha256']
            checked = checker.validate(mismatch, root)
            self.assertEqual(checked['readiness'], 'BLOCKED')
            self.assertIn('UNEQUAL_SHARED_CONFIG', checked['issues'])
            def rebind_profile(item):
                profile = {k:v for k,v in item.items() if k not in ('profileSet','checks')}
                item['profileSet'] = artifact('isolated-profile.json', profile)
                for key in checker.CHECKS:
                    evidence = checker.artifact(root, item['checks'][key])
                    evidence['profileSetSha256'] = item['profileSet']['sha256']
                    item['checks'][key] = artifact('isolated-'+key+'.json', evidence)
            for change, issue in (({'executorRole':'C'},'EXECUTION_ROLES'),
                                  ({'methodDecision':{'status':'PENDING_TEAM_CONFIRMATION'}},'METHOD_DECISION')):
                invalid = copy.deepcopy(record); invalid.update(change); rebind_profile(invalid)
                issues = checker.validate(invalid,root)['issues']
                self.assertIn(issue, issues); self.assertNotIn('PROFILE_BINDING', issues)
            invalid = copy.deepcopy(record); invalid['methodDecision'].pop('approvedRevision'); rebind_profile(invalid)
            self.assertIn('METHOD_DECISION', checker.validate(invalid,root)['issues'])
            invalid = copy.deepcopy(record); invalid['operator']='another-B'
            for label in ('X','Y'):
                config = checker.artifact(root,invalid['groups'][label]['effectiveConfig'])
                config['operator']='another-B'
                ref = artifact(label+'-new-operator.json',config)
                invalid['groups'][label]['effectiveConfig']=ref; invalid['groups'][label]['effectiveConfigSha256']=ref['sha256']
            rebind_profile(invalid)
            self.assertEqual(checker.validate(invalid,root)['readiness'],'PENDING_JOINT_REVIEW')
            for label, kind, issue in (('X','effectiveConfig','CONFIG_BINDING:X'),('Y','capabilities','CAPABILITIES_BINDING:Y')):
                invalid = copy.deepcopy(record)
                old = checker.artifact(root,invalid['groups'][label][kind]); old['scope']='C_FINAL_EXECUTION_HOST'
                ref = artifact(label+'-old-'+kind+'.json',old)
                invalid['groups'][label][kind]=ref;invalid['groups'][label][kind+'Sha256']=ref['sha256'];rebind_profile(invalid)
                issues=checker.validate(invalid,root)['issues'];self.assertIn(issue,issues);self.assertNotIn('PROFILE_BINDING',issues)
            invalid=copy.deepcopy(record);key=checker.CHECKS[0]
            old=checker.artifact(root,invalid['checks'][key]);old['scope']='B_HOST_ONLY'
            invalid['checks'][key]=artifact('old-check.json',old)
            self.assertIn('CHECK_BINDING:'+key,checker.validate(invalid,root)['issues'])
            invalid=copy.deepcopy(record)
            old=checker.artifact(root,invalid['profileSet']);old['scope']='C_FINAL_EXECUTION_HOST'
            invalid['profileSet']=artifact('old-profile.json',old)
            self.assertIn('PROFILE_BINDING',checker.validate(invalid,root)['issues'])
            original = copy.deepcopy(record)
            record['groups']['X']['newSessionId'] = 'X-recreated'
            # 重建profile及所有检查哈希，旧config字节与哈希依然有效。
            profile = copy.deepcopy(record)
            profile.pop('checks')
            profile.pop('profileSet')
            record['profileSet'] = artifact('profile-recreated.json', profile)
            for key in checker.CHECKS:
                evidence = checker.artifact(root, record['checks'][key])
                evidence['profileSetSha256'] = record['profileSet']['sha256']
                record['checks'][key] = artifact(key+'-recreated.json', evidence)
            stale = checker.validate(record, root)
            self.assertEqual(stale['readiness'], 'BLOCKED')
            self.assertEqual(stale['recordCompleteness'], 'INCOMPLETE')
            self.assertIn('CONFIG_BINDING:X', stale['issues'])
            self.assertFalse(any(i.startswith('CHECK_BINDING:') for i in stale['issues']))
            record = original
            record['host']['surface']='codex-desktop'
            self.assertIn('HOST', checker.validate(record,root)['issues'])
            record['host']['surface']='codex-cli'
            (root/'X-config.json').write_text('{}')
            self.assertIn('GROUP_ARTIFACT:X',checker.validate(record,root)['issues'])
            record['groups']['Y']['newSessionId']='X'
            self.assertIn('SHARED_SESSION',checker.validate(record,root)['issues'])


if __name__ == '__main__':
    unittest.main()
