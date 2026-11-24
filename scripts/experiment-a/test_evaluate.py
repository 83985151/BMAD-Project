"""Private scoring harness tests. Synthetic HTTP responses are NOT experiment results."""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
import unittest
import subprocess
import sys
from pathlib import Path
from urllib.parse import urlparse, parse_qs
from evaluate import evaluate, oracle, mysql_snapshot, CheckFailure, expected_database_rows, verify_fixture_database, verify_snapshot_roundtrip, value_hash, field_error_identifies


class EvaluatorTests(unittest.TestCase):
    def run_server(self, group, mutation=None, changed=False):
        rows=oracle(group)
        key='eventId' if group=='X' else 'reviewId'
        filter_key='lifecycle' if group=='X' else 'action'
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*args): pass
            def respond(self, status, data):
                self.send_response(status); self.send_header('Content-Type','application/json'); self.end_headers(); self.wfile.write(json.dumps(data).encode())
            def do_POST(self):
                body=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
                self.send_response(200); self.send_header('Set-Cookie','role='+body['username'][4:]+'; Path=/'); self.send_header('Content-Type','application/json'); self.end_headers(); self.wfile.write(b'{}')
            def do_GET(self):
                parsed=urlparse(self.path); query=parse_qs(parsed.query)
                if parsed.path=='/api/auth/csrf': return self.respond(200,{'token':'synthetic-token'})
                cookie=self.headers.get('Cookie','')
                if not cookie: return self.respond(401,{'details':{'snapshot':'private'}} if mutation=='error-envelope' else {})
                manager_spoof = mutation in ('manager-spoof','role-only-spoof') and cookie=='role=CLUB_MANAGER' and query.get('role')==['ADMIN'] and (mutation!='role-only-spoof' or 'actorUserId' not in query)
                if cookie!='role=ADMIN' and not manager_spoof: return self.respond(403,{})
                for field in (filter_key,'afterId','size'):
                    if field not in query: continue
                    value=query[field][0]
                    if field==filter_key: valid=value in {r[field] for r in rows}
                    else: valid=value.isdigit() and (int(value)>=0 if field=='afterId' else 1<=int(value)<=50)
                    if not valid:
                        if mutation=='error-echo': return self.respond(400,{'request':query,'message':'Invalid request'})
                        if mutation=='error-text-echo': return self.respond(400,{'message':'Invalid request; request query: '+field+'='+value})
                        if mutation=='error-wrong-field': return self.respond(400,{'fieldErrors':{'unrelated':'invalid'},'query':query})
                        if mutation=='error-message': return self.respond(400,{'message':field+' must have a valid value'})
                        if mutation=='error-array': return self.respond(400,{'errors':[{'field':field,'message':'invalid'}]})
                        return self.respond(400,{'fieldErrors':{field:'invalid'}})
                if mutation=='ignore-empty-filter' and query.get('afterId')==[rows[-2][key]]: query.pop(filter_key,None)
                remaining=[dict(r) for r in rows if int(r[key])>int(query.get('afterId',['0'])[0]) and (filter_key not in query or r[filter_key]==query[filter_key][0])]
                size=int(query.get('size',['20'])[0]); selected=remaining[:size]
                if mutation=='leak' and selected: selected[0]['snapshot']='private'
                if mutation=='nested' and selected: selected[0]['details']={'snapshot':'private'}
                if mutation=='numeric' and selected: selected[0][key]=int(selected[0][key])
                payload={'items':selected}
                if mutation=='envelope': payload['snapshot']='private'
                if mutation=='mapped' and selected: selected[0]['eventId']=selected[0]['reviewId']
                if mutation=='actor' and selected: selected[0]['actorUserId']='1'
                if len(remaining)>size: payload['nextAfterId']=selected[-1][key]
                if mutation=='cursor': payload['nextAfterId']='999'
                if mutation=='terminal-null' and len(remaining)<=size: payload['nextAfterId']=None
                self.respond(200,payload)
        server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
        thread=threading.Thread(target=server.serve_forever,daemon=True); thread.start()
        calls=[0]
        def snapshot():
            calls[0]+=1
            return str(calls[0]) if changed else 'synthetic-unchanged'
        try: return evaluate(group,f'http://127.0.0.1:{server.server_port}','synthetic-password',snapshot)
        finally: server.shutdown(); server.server_close(); thread.join()
    def test_both_groups_have_exactly_ten_cases(self):
        for group in ('X','Y'):
            result=self.run_server(group)
            self.assertEqual(10,result['passed'],result)
            self.assertEqual(list(range(1,11)),[r['id'] for r in result['cases']])
            self.assertFalse(result['experimentExecuted'])
            for case in result['cases']:
                self.assertTrue(case['expected'])
                self.assertEqual('PASSED',case['actual']['outcome'])
                self.assertTrue(case['observations'])
                for observation in case['observations']:
                    self.assertTrue(observation['requestPath'].startswith('/api/admin/'))
                    self.assertRegex(observation['responseSha256'],r'^[0-9a-f]{64}$')
    def test_mutants_never_pass(self):
        for mutation in ('leak','numeric','cursor','envelope','nested','error-envelope','mapped','actor'):
            result=self.run_server('Y',mutation)
            self.assertLess(result['passed'],10)
            if mutation in ('leak','envelope','nested','error-envelope'):
                failure=result['cases'][9]
                self.assertEqual('Sensitive response field present',failure['reason'])
                self.assertTrue(failure['observations'])
                serialized=json.dumps(result)
                self.assertIn('snapshot',serialized)
                for secret in ('private','synthetic-password','synthetic-token','/api/auth/'):
                    self.assertNotIn(secret,serialized)
    def test_terminal_cursor_uses_each_frozen_contract(self):
        self.assertEqual(10, self.run_server('X', 'terminal-null')['passed'])
        result=self.run_server('Y', 'terminal-null')
        self.assertFalse(result['cases'][6]['passed'])
        self.assertEqual('Y terminal page must omit nextAfterId', result['cases'][6]['reason'])
        self.assertEqual(10, self.run_server('Y')['passed'])

    def test_case_eight_requires_filter_not_cursor_alone(self):
        for group in ('X','Y'):
            with self.subTest(group=group):
                result=self.run_server(group)
                evidence=result['cases'][7]['evidence']
                self.assertGreater(evidence['unfilteredRowsAfterCursor'],0)
                self.assertTrue(result['cases'][7]['passed'])
                self.assertFalse(self.run_server(group,'ignore-empty-filter')['cases'][7]['passed'])

    def test_case_nine_rejects_echo_and_accepts_error_formats(self):
        for group in ('X','Y'):
            for mutation in ('error-echo','error-text-echo','error-wrong-field'):
                with self.subTest(group=group,mutation=mutation):
                    self.assertFalse(self.run_server(group,mutation)['cases'][8]['passed'])
            for mutation in ('error-message','error-array'):
                with self.subTest(group=group,mutation=mutation):
                    self.assertTrue(self.run_server(group,mutation)['cases'][8]['passed'])

    def test_field_errors_must_identify_the_actual_invalid_parameter(self):
        self.assertFalse(field_error_identifies({'query':{'size':'0'},'message':'Invalid input'},'size'))
        self.assertFalse(field_error_identifies({'fieldErrors':{'afterId':'invalid'},'size':0},'size'))
        self.assertFalse(field_error_identifies({'fieldErrors':{'size':''}},'size'))
        self.assertFalse(field_error_identifies({'message':'Invalid request; request query: size=0'},'size'))
        self.assertTrue(field_error_identifies({'message':'size should be between 1 and 50'},'size'))
        self.assertTrue(field_error_identifies({'message':'Parameter size is out of range'},'size'))
        self.assertTrue(field_error_identifies({'message':'size参数必须为1到50之间的整数'},'size'))
        self.assertTrue(field_error_identifies({'errors':['size must be between 1 and 50']},'size'))
        self.assertTrue(field_error_identifies({'fieldErrors':{'size':'must be 1 to 50'}},'size'))
        self.assertTrue(field_error_identifies({'fieldErrors':{'size':['invalid']}},'size'))
        self.assertTrue(field_error_identifies({'fieldErrors':{'size':{'message':'invalid'}}},'size'))
        self.assertTrue(field_error_identifies({'detail':'size必须在1–50范围'},'size'))
        self.assertTrue(field_error_identifies({'errors':[{'field':'size','defaultMessage':'invalid'}]},'size'))

    def test_both_roles_spoofing_checked_for_both_groups(self):
        for group in ('X','Y'):
            result=self.run_server(group)
            self.assertEqual({'STUDENT','CLUB_MANAGER'},{r['role'] for r in result['cases'][9]['evidence']['spoofedRoleChecks']})
            self.assertEqual(6,len(result['cases'][9]['evidence']['spoofedRoleChecks']))
            for mutation in ('manager-spoof','role-only-spoof'):
                bad=self.run_server(group,mutation)
                self.assertTrue(bad['cases'][2]['passed'])
                self.assertFalse(bad['cases'][9]['passed'])
                self.assertEqual('Spoofed role expanded privileges',bad['cases'][9]['reason'])

    def test_database_change_fails_case_ten(self):
        self.assertFalse(self.run_server('X',changed=True)['cases'][9]['passed'])
    def test_unreachable_is_zero_not_unexecuted_pass(self):
        result=evaluate('Y','http://127.0.0.1:1','unused',lambda:'same')
        self.assertEqual(0,result['passed'])
        self.assertEqual(10,len(result['cases']))
        self.assertIn('errorType',result['cases'][0]['observations'][0])
        self.assertEqual('/api/admin/review-records',result['cases'][0]['observations'][0]['requestPath'])
        self.assertNotIn('WinError',json.dumps(result))

    def test_optimized_python_still_rejects_bad_implementation(self):
        code="""
from evaluate import evaluate,oracle
class BadClient:
 def __init__(self,base): self.role=None
 def login(self,role,password): self.role=role
 def call(self,path):
  if self.role is None: return 401,{}
  if self.role!='ADMIN': return 403,{}
  return 200,{'items':oracle('Y'),'snapshot':'never-record-this'}
result=evaluate('Y','http://unused','unused',lambda:None,BadClient)
if result['passed']==10: raise SystemExit('Optimized checks disappeared')
"""
        result=subprocess.run([sys.executable,'-O','-c',code],cwd=Path(__file__).parent,text=True,capture_output=True)
        self.assertEqual(0,result.returncode,result.stderr)

    def test_snapshot_rejects_wrong_ownership_and_null_checksums(self):
        root=Path('experiment-a-test').resolve()
        def sql(statement):
            if statement.startswith('SELECT'): return str(root/'data')+'\n'
            if statement.startswith('SHOW'): return 'club_event\n'
            return 'experiment_a.club_event\tNULL\n'
        with self.assertRaises(CheckFailure): mysql_snapshot(sql,root)
        with self.assertRaises(CheckFailure): mysql_snapshot(lambda statement:str(root/'wrong'),root)
        def valid(statement):
            return 'experiment_a.club_event\t123\n' if statement.startswith('CHECKSUM') else sql(statement)
        self.assertEqual(mysql_snapshot(valid,root),mysql_snapshot(valid,root))
        state=['original']
        def update(statement): state[0]='changed' if 'SNAPSHOT_PROBE_ONLY' in statement else 'original'
        self.assertTrue(verify_snapshot_roundtrip(update,lambda:state[0])['restored'])
        self.assertEqual('original',state[0])

    def test_powershell_fixture_ids_match_oracle(self):
        import re
        command=". './Fixtures.ps1'; New-ExperimentFixtureSql ('$2a$10$'+('a'*53))"
        generated=subprocess.run(['pwsh','-NoProfile','-Command',command],cwd=Path(__file__).parent,capture_output=True,text=True,check=True).stdout
        event_ids=re.findall(r'INSERT INTO club_event\([^\n]+?VALUES \((\d+),',generated)
        review_refs=re.findall(r'INSERT INTO event_review_history\([^\n]+?VALUES \((\d+),(\d+),(\d+),',generated)
        self.assertEqual([r['eventId'] for r in oracle('X')],event_ids)
        self.assertEqual([(r['reviewId'],r['eventId'],r['actorUserId']) for r in oracle('Y')],review_refs)
        self.assertEqual(30,len(event_ids));self.assertEqual(30,len(review_refs))
        self.assertTrue(any(int(value)>2**53 for value in event_ids))
        self.assertTrue(any(int(row[0])>2**53 for row in review_refs))
        self.assertEqual({'1','4'},{row[2] for row in review_refs})

    def test_full_field_fixture_comparison_and_safe_difference_hash(self):
        expected=expected_database_rows()
        def sql(statement):
            if statement.startswith('SELECT user_id'): return '1\n4\n'
            table='event_review_history' if 'event_review_history' in statement else 'club_event'
            if statement.startswith('SHOW'): return '\n'.join(key+'\tmetadata' for key in expected[table][0])
            return '\n'.join(json.dumps(row) for row in expected[table])
        self.assertTrue(verify_fixture_database(sql)['club_event']['allFieldsCompared'])
        def wrong(statement):
            if statement.startswith('SELECT JSON_OBJECT') and 'event_review_history' in statement:
                rows=[dict(row) for row in expected['event_review_history']];rows[0]['opinion']='UNKNOWN_PRIVATE_ACTUAL'
                return '\n'.join(json.dumps(row) for row in rows)
            return sql(statement)
        with self.assertRaises(CheckFailure) as failure: verify_fixture_database(wrong)
        comparison=failure.exception.comparison
        self.assertNotIn('UNKNOWN_PRIVATE_ACTUAL',json.dumps(comparison))
        self.assertNotIn('PRIVATE_SNAPSHOT',json.dumps(comparison))
        self.assertNotEqual(comparison['expectedValueSha256'],comparison['actualValueSha256'])

if __name__=='__main__': unittest.main()
