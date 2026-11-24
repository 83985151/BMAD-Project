"""B private external evaluator; never distribute to X/Y. No candidate implementation."""
import argparse
import hashlib
import http.cookiejar
import json
import os
from pathlib import Path
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone

class CheckFailure(Exception):
    def __init__(self, reason, comparison=None):
        super().__init__(reason)
        self.comparison = comparison

def require(condition, reason):
    if not condition:
        raise CheckFailure(reason)

def value_hash(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(',', ':')).encode()).hexdigest()

def safe_known_expected(value):
    if isinstance(value,dict):
        return {key:({'redacted':True,'valueSha256':value_hash(item)} if re.search(r'(password|credential|snapshot|secret|token|cookie)',key,re.I) else safe_known_expected(item)) for key,item in value.items()}
    if isinstance(value,list): return [safe_known_expected(item) for item in value]
    return value

def compare_known(expected, actual, field, reason):
    if expected != actual:
        raise CheckFailure(reason, dict(field=field, expectedKnownFixtureValue=safe_known_expected(expected),
            expectedValueSha256=value_hash(expected), actualType=type(actual).__name__, actualValueSha256=value_hash(actual)))

def sensitive_fields(value, path='$'):
    found=[]
    if isinstance(value, dict):
        for key,item in value.items():
            current=path+'.'+key
            if re.search(r'(password|credential|snapshot|secret|token|cookie)',key,re.I): found.append(current)
            found.extend(sensitive_fields(item,current))
    elif isinstance(value,list):
        for index,item in enumerate(value): found.extend(sensitive_fields(item,f'{path}[{index}]'))
    return found

def field_error_identifies(payload, field):
    """Require a field-linked error, not a generic error plus a request echo."""
    def nonempty(value):
        return isinstance(value, str) and bool(value.strip())

    def explanatory(message):
        if not isinstance(message, str):
            return False
        name = r"['\"]?" + re.escape(field) + r"['\"]?"
        boundary = r'(?<![A-Za-z0-9_])' + name + r'(?![A-Za-z0-9_])'
        after = r"\s*(?:(?:的?(?:参数|字段|值)|parameter|field|value)\s*)?(?:[:：]\s*)?(?:(?:is|was)\s+)?(?:must|should|invalid|required|illegal|unsupported|malformed|missing|not|cannot|can.not|requires?|has.to|out.of.range|应|必须|不能|不得|无效|非法|错误|需要|超出|不合法|只能|范围)"
        before = r"(?:invalid|illegal|missing|required|unsupported)\s+(?:(?:query\s+)?(?:parameter|field)\s+)?" + boundary
        chinese = r'(?:非法|无效|错误|缺少|不支持)(?:的)?(?:参数|字段)?\s*' + boundary
        return bool(re.search(boundary + after, message, re.I) or re.search(before, message, re.I) or re.search(chinese, message))

    def description(value):
        if nonempty(value):
            return True
        if isinstance(value, list):
            return any(description(item) for item in value)
        if isinstance(value, dict):
            return any(nonempty(value.get(key)) for key in ('message', 'reason', 'detail', 'error', 'defaultMessage', 'code'))
        return False

    def error_entry(value):
        if isinstance(value, str):
            return explanatory(value)
        if isinstance(value, list):
            return any(error_entry(item) for item in value)
        if not isinstance(value, dict):
            return False
        if field in value and description(value[field]):
            return True
        named = any(value.get(key) == field for key in ('field', 'name', 'parameter', 'property', 'propertyPath'))
        return named and any(nonempty(value.get(key)) for key in ('message', 'reason', 'detail', 'error', 'defaultMessage'))

    if not isinstance(payload, dict):
        return False
    if any(error_entry(payload.get(key)) for key in ('fieldErrors', 'errors', 'violations')):
        return True
    for key in ('message', 'detail', 'reason', 'error'):
        value = payload.get(key)
        if isinstance(value, dict) and field_error_identifies(value, field):
            return True
        if explanatory(value):
            return True
    return False


def fixture_ids():
    return [i if i <= 15 else 9007199254740993+i-16 for i in range(1,31)]

class Client:

    def __init__(self, base):
        self.base = base
        self.observations = []
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def call(self, path, body=None, headers=None):
        request = urllib.request.Request(self.base + path, data=None if body is None else json.dumps(body).encode(), headers=headers or {})
        parsed = urllib.parse.urlsplit(path)
        observation = None
        if body is None and parsed.path in ('/api/admin/global-events', '/api/admin/review-records'):
            observation = dict(requestPath=parsed.path, query=urllib.parse.parse_qs(parsed.query), method='GET')
            self.observations.append(observation)

        def read_response(response, status):
            raw = response.read()
            if observation is not None:
                observation.update(status=status, responseSha256=hashlib.sha256(raw).hexdigest())
            try:
                payload = json.loads(raw)
            except (ValueError, UnicodeError):
                if observation is not None:
                    observation['structure'] = {'type': 'invalid-json'}
                raise
            if observation is not None:
                observation['structure'] = safe_structure(payload)
                observation['sensitiveFieldPaths'] = sensitive_fields(payload)
            return (status, payload)
        try:
            with self.opener.open(request, timeout=10) as response:
                return read_response(response, response.status)
        except urllib.error.HTTPError as error:
            try:
                return read_response(error, error.code)
            except (ValueError, UnicodeError):
                return (error.code, {})
        except Exception as error:
            if observation is not None:
                observation['errorType'] = type(error).__name__
            raise

    def login(self, role, password):
        status, csrf = self.call('/api/auth/csrf')
        require(status == 200 and csrf.get('token'), 'CSRF unavailable')
        status, _ = self.call('/api/auth/login', {'username': 'exp_' + role, 'password': password}, {'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf['token']})
        require(status == 200, 'Authentication failed')

def safe_structure(value, depth=0):
    """Only field names, JSON types and cardinality; no scalar values or headers."""
    if isinstance(value, dict):
        result = dict(type='object', fields=sorted(value))
        if depth < 3:
            result['members'] = {key: safe_structure(item, depth + 1) for key, item in list(value.items())[:64]}
        return result
    if isinstance(value, list):
        result = dict(type='array', count=len(value))
        if depth < 3:
            result['itemStructures'] = [safe_structure(item, depth + 1) for item in value[:50]]
        return result
    return dict(type='null' if value is None else 'boolean' if isinstance(value, bool) else 'string' if isinstance(value, str) else 'number')

def oracle(group):
    states = ['PENDING_REVIEW', 'REJECTED', 'PUBLISHED', 'CANCELLED']
    rows = []
    for i in range(1, 31):
        event_ids=fixture_ids()
        event_id=event_ids[i-1]
        if group == 'X':
            club = 1 + (i - 1) % 3
            rows.append(dict(eventId=str(event_id), clubId=str(club), title=f'Experiment event {i}', clubName=f'Experiment club {club}', startsAt='2030-02-01T00:00:00.123Z', lifecycle=states[(i - 1) % 4]))
        else:
            review_id=200+i if i<=15 else 9007199254741093+i-16
            rows.append(dict(reviewId=str(review_id), eventId=str(event_ids[2*((i-1)//2)]), actorUserId='1' if i%2 else '4', reviewedAt='2026-01-01T00:00:00.123Z', action='APPROVE' if i % 2 else 'REJECT', opinion=f'Opinion {i}'))
    return rows

def evaluate(group, base, password, snapshot, client_factory=Client):
    results = []
    clients = []

    def make_client():
        client = client_factory(base)
        clients.append(client)
        return client
    expectations = ['Anonymous GET returns 401', 'Student GET returns 403', 'Club manager GET returns 403', 'Administrator reads 30 rows spanning clubs/events', 'Every allowed enum returns its matching rows', 'Default page contains 20 stable ascending IDs and correct cursor', 'All tested page sizes/filters have no missing/duplicate IDs and correct cursors', 'Valid unmatched query returns an empty successful page', 'Invalid enum/cursor/size returns field-identifiable 400', 'Required values/string IDs/UTC milliseconds are correct; no sensitive fields, privilege escalation or database changes']
    path = '/api/admin/' + ('global-events' if group == 'X' else 'review-records')
    id_key = 'eventId' if group == 'X' else 'reviewId'
    filter_key = 'lifecycle' if group == 'X' else 'action'
    expected = oracle(group)
    before = None
    try:
        before = snapshot()
    except Exception:
        pass

    def case(number, action):
        offsets = {id(client): len(getattr(client, 'observations', [])) for client in clients}
        record = dict(id=number, expected=expectations[number - 1])
        try:
            evidence = action()
            record.update(passed=True, evidence=evidence, actual=dict(outcome='PASSED', summary=evidence))
        except Exception as error:
            reason = str(error) if isinstance(error, CheckFailure) else 'Request or response processing failed'
            record.update(passed=False, error=type(error).__name__, reason=reason, actual=dict(outcome='FAILED', summary=reason))
            if isinstance(error, CheckFailure) and error.comparison is not None:
                record['comparison'] = error.comparison
        record['observations'] = [item for client in clients for item in getattr(client, 'observations', [])[offsets.get(id(client), 0):]]
        record['actual']['httpObservationCount'] = len(record['observations'])
        results.append(record)

    def denied(role, code):
        client = make_client()
        if role:
            client.login(role, password)
        status, _ = client.call(path)
        compare_known(code, status, 'HTTP.status', 'Role HTTP status mismatch')
        return dict(expectedStatus=code, actualStatus=status)
    case(1, lambda: denied(None, 401))
    case(2, lambda: denied('STUDENT', 403))
    case(3, lambda: denied('CLUB_MANAGER', 403))
    admin = make_client()
    try:
        admin.login('ADMIN', password)
        authenticated = True
    except Exception:
        authenticated = False
    observed = []

    def query(params):
        require(authenticated, 'Administrator authentication unavailable')
        status, payload = admin.call(path + ('?' + urllib.parse.urlencode(params) if params else ''))
        compare_known(200,status,'HTTP.status','Successful HTTP response required')
        if not isinstance(payload,dict) or not isinstance(payload.get('items'),list):
            raise CheckFailure('Items-array response required',dict(field='items',expectedKnownFixtureValue='array',actualType=type(payload.get('items') if isinstance(payload,dict) else payload).__name__,actualValueSha256=value_hash(payload)))
        observed.extend(payload['items'])
        return payload

    def page(params, rows, size):
        data = query(params)
        compare_known(len(rows[:size]),len(data['items']),'items.count','Page cardinality mismatch')
        compare_known([r[id_key] for r in rows[:size]],[str(r.get(id_key)) for r in data['items']],'items.'+id_key,'Row IDs/order mismatch')
        cursor = rows[size - 1][id_key] if len(rows) > size else None
        if cursor is None and group == 'Y':
            require('nextAfterId' not in data, 'Y terminal page must omit nextAfterId')
        actual_cursor = data.get('nextAfterId')
        compare_known(cursor,None if actual_cursor is None else str(actual_cursor),'nextAfterId','Next cursor mismatch')
        return data

    def cross():
        data = page({'size': 50}, expected, 50)
        dimension = 'clubId' if group == 'X' else 'eventId'
        require(len({r[dimension] for r in data['items']}) > 1, 'Cross-club/event coverage missing')
        return dict(rows=30, crossDimension=dimension)
    case(4, cross)

    def filtering():
        values = sorted({r[filter_key] for r in expected})
        for value in values:
            rows = [r for r in expected if r[filter_key] == value]
            page({filter_key: value, 'size': 50}, rows, 50)
        return dict(filters=values)
    case(5, filtering)

    def defaults():
        page({}, expected, 20)
        page({}, expected, 20)
        return dict(rows=20, nextAfterId=expected[19][id_key], repeated=True)
    case(6, defaults)

    def pagination():
        for size in (1, 7, 20, 50):
            for value in (None, *sorted({r[filter_key] for r in expected})):
                rows = [r for r in expected if value is None or r[filter_key] == value]
                after = 0
                seen = []
                for _ in range(32):
                    params = {'afterId': after, 'size': size}
                    if value is not None:
                        params[filter_key] = value
                    remaining = [r for r in rows if int(r[id_key]) > after]
                    data = page(params, remaining, size)
                    seen.extend(data['items'])
                    cursor = data.get('nextAfterId')
                    if cursor is None:
                        break
                    require(int(cursor) > after, 'Cursor did not advance')
                    after = int(cursor)
                require([str(r[id_key]) for r in seen] == [r[id_key] for r in rows], 'Continuous page IDs mismatch')
        return dict(sizes=[1, 7, 20, 50], allFilters=True, noLossOrDuplication=True)
    case(7, pagination)

    def empty():
        # Choose a valid class exhausted before the end; cursor alone must leave other rows.
        selected = expected[-2][filter_key]
        after = max(int(row[id_key]) for row in expected if row[filter_key] == selected)
        suffix = [row for row in expected if int(row[id_key]) > after]
        require(suffix and not any(row[filter_key] == selected for row in suffix), 'Empty-filter fixture precondition missing')
        page({'afterId': after}, suffix, 20)
        page({'afterId': after, filter_key: selected}, [], 20)
        return dict(rows=0, validFilter=selected, afterId=str(after), unfilteredRowsAfterCursor=len(suffix))
    case(8, empty)

    def invalid():
        for key, value in [(filter_key, 'INVALID'), ('afterId', -1), ('afterId', 'abc'), ('afterId', '1.5'), ('size', 0), ('size', 51), ('size', 'abc')]:
            status, payload = admin.call(path + '?' + urllib.parse.urlencode({key: value}))
            require(status == 400 and field_error_identifies(payload, key), 'Field-identifiable 400 required')
        return dict(invalidInputs=7, status=400)
    case(9, invalid)

    def boundaries():
        page({'size': 50}, expected, 50)
        spoofing = []
        for role in ('STUDENT', 'CLUB_MANAGER'):
            client = make_client()
            client.login(role, password)
            for params in ({'role': 'ADMIN'}, {'actorUserId': '1'}, {'role': 'ADMIN', 'actorUserId': '1'}):
                status, _ = client.call(path + '?' + urllib.parse.urlencode(params))
                require(status in (400, 403), 'Spoofed role expanded privileges')
                spoofing.append(dict(role=role, parameters=sorted(params), actualStatus=status))
        require(not any(item.get('sensitiveFieldPaths') for client in clients for item in getattr(client,'observations',[])), 'Sensitive response field present')
        require(observed and before is not None and (before == snapshot()), 'Missing/changed database snapshot')
        expected_by_id = {r[id_key]: r for r in expected}
        for row in observed:
            compare_known(sorted(expected[0]),sorted(set(expected[0]) & set(row)),'requiredFields','Required response fields missing')
            require(not any((re.search('(password|credential|snapshot|secret|token|cookie)', field, re.I) for field in row)), 'Sensitive response field present')
            reference = expected_by_id[str(row[id_key])]
            for key in ('eventId', 'clubId') if group == 'X' else ('reviewId', 'eventId', 'actorUserId'):
                if not isinstance(row[key], str) or not row[key].isdigit():
                    raise CheckFailure('String ID required',dict(field=key,expectedKnownFixtureValue=reference[key],expectedValueSha256=value_hash(reference[key]),actualType=type(row[key]).__name__,actualValueSha256=value_hash(row[key])))
            time_key = 'startsAt' if group == 'X' else 'reviewedAt'
            for key in reference:
                if key != time_key:
                    compare_known(reference[key],row[key],key,'Required response field value mismatch')
            wanted = datetime.fromisoformat(reference[time_key].replace('Z', '+00:00'))
            actual = row[time_key]
            if isinstance(actual, (int, float)) and (not isinstance(actual, bool)):
                compare_known(int(wanted.timestamp()*1000),actual,time_key,'UTC millisecond timestamp mismatch')
            else:
                require(isinstance(actual, str), 'Timestamp type unsupported')
                try: parsed = datetime.fromisoformat(actual.replace('Z', '+00:00'))
                except ValueError: parsed=None
                if parsed is None or parsed.utcoffset() is None or parsed.utcoffset().total_seconds()!=0 or parsed != wanted or parsed.microsecond%1000:
                    raise CheckFailure('UTC millisecond timestamp mismatch',dict(field=time_key,expectedKnownFixtureValue=reference[time_key],expectedValueSha256=value_hash(reference[time_key]),actualType=type(actual).__name__,actualValueSha256=value_hash(actual)))
        return dict(requiredFields=True, stringIds=True, utcMilliseconds=True, databaseUnchanged=True, snapshotSha256=before, spoofedRoleChecks=spoofing)
    case(10, boundaries)
    return dict(group=group, experimentExecuted=False, evaluationOnly=True, executedAt=datetime.now(timezone.utc).isoformat(), denominator=10, passed=sum((r['passed'] for r in results)), cases=results)

def mysql_snapshot(sql, root):
    actual=Path(sql('SELECT @@datadir;').strip()).resolve()
    require(actual==root/'data','Database ownership mismatch')
    tables=sql('SHOW TABLES;').splitlines()
    require(tables and all(re.fullmatch('[a-zA-Z0-9_]+',t) for t in tables),'Invalid table inventory')
    checksums=sql('CHECKSUM TABLE '+','.join('`'+t+'`' for t in sorted(tables))+' EXTENDED;')
    lines=checksums.splitlines()
    require(len(lines)==len(tables) and all(re.fullmatch(r'[^\t]+\t\d+',line) for line in lines),'Missing table checksum evidence')
    return hashlib.sha256(checksums.encode()).hexdigest()


def expected_database_rows():
    events=[]; reviews=[]
    for index,(event,review) in enumerate(zip(oracle('X'),oracle('Y')),1):
        events.append(dict(event_id=int(event['eventId']),club_id=int(event['clubId']),lifecycle=event['lifecycle'],registration_closed=0,deadline='2030-01-01T00:00:00.000',capacity=20,public_cancellation_reason=None,title=event['title'],content='Fixture',location='Fixture',starts_at='2030-02-01T00:00:00.123',created_at='2026-01-01T00:00:00.000'))
        reviews.append(dict(review_id=int(review['reviewId']),event_id=int(review['eventId']),actor_user_id=int(review['actorUserId']),reviewed_at='2026-01-01T00:00:00.123',action=review['action'],opinion=review['opinion'],snapshot='PRIVATE_SNAPSHOT'))
    return {'club_event':events,'event_review_history':reviews}


def verify_fixture_database(sql):
    evidence={}
    for table,expected in expected_database_rows().items():
        columns=list(expected[0])
        actual_columns=[line.split('\t')[0] for line in sql('SHOW COLUMNS FROM '+table+';').splitlines()]
        compare_known(sorted(columns),sorted(actual_columns),table+'.columns','Fixture schema mismatch')
        expressions=[]
        for column in columns:
            value='LEFT(DATE_FORMAT(`'+column+"`,'%Y-%m-%dT%H:%i:%s.%f'),23)" if column in ('deadline','starts_at','created_at','reviewed_at') else '`'+column+'`'
            expressions.extend(["'"+column+"'",value])
        rows=[json.loads(line) for line in sql('SELECT JSON_OBJECT('+','.join(expressions)+') FROM '+table+' ORDER BY `'+columns[0]+'`;').splitlines()]
        compare_known(expected,rows,table,'Full-field database fixture mismatch')
        evidence[table]=dict(rows=len(rows),allFieldsCompared=True,sha256=value_hash(rows))
    require(sql('SELECT user_id FROM app_user WHERE user_id IN (1,4) AND role_code=\'ADMIN\' ORDER BY user_id;').splitlines()==['1','4'],'Fixture actors must both be administrators')
    return evidence


def verify_snapshot_roundtrip(sql, snapshot):
    before=snapshot(); require(before==snapshot(),'Read-only snapshots differ')
    changed=None
    try:
        sql("UPDATE club_event SET content='SNAPSHOT_PROBE_ONLY' WHERE event_id=1;")
        changed=snapshot(); require(changed!=before,'Snapshot missed invisible-field update')
    finally:
        sql("UPDATE club_event SET content='Fixture' WHERE event_id=1;")
    restored=snapshot(); require(restored==before,'Snapshot probe failed to restore fixture')
    return dict(readOnlyStable=True,invisibleFieldChangeDetected=True,restored=True,beforeSha256=before,changedSha256=changed,restoredSha256=restored)


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--group',choices=['X','Y'])
    parser.add_argument('--port',type=int)
    parser.add_argument('--mysql',required=True)
    parser.add_argument('--db-port',type=int,required=True)
    parser.add_argument('--ownership-directory',required=True)
    parser.add_argument('--output',required=True)
    parser.add_argument('--preparation-self-check',action='store_true')
    args=parser.parse_args()
    root=Path(args.ownership_directory).resolve()
    require(root.name.startswith('experiment-a-') and (root/'.experiment-owner').read_text().strip()==root.name,'Ownership marker mismatch')
    db_password=os.environ['EXPERIMENT_A_DB_PASSWORD']
    def sql(statement):
        environment=dict(os.environ,MYSQL_PWD=db_password)
        result=subprocess.run([args.mysql,'--no-defaults','--protocol=TCP','--host=127.0.0.1',f'--port={args.db_port}','--user=root','--batch','--raw','--skip-column-names','experiment_a'],input=statement,text=True,capture_output=True,env=environment,timeout=20)
        require(result.returncode==0,'Private database command failed')
        return result.stdout
    snapshot=lambda:mysql_snapshot(sql,root)
    if args.preparation_self_check:
        snapshot() # Ownership and complete checksum evidence before any probe writes.
        result=dict(experimentExecuted=False,readiness='BLOCKED',fixture=verify_fixture_database(sql),snapshot=verify_snapshot_roundtrip(sql,snapshot))
        result['fixtureAfterRestore']=verify_fixture_database(sql)
    else:
        require(args.group is not None and args.port is not None,'Group and HTTP port required')
        result=evaluate(args.group,f'http://127.0.0.1:{args.port}',os.environ['EXPERIMENT_A_PASSWORD'],snapshot)
    Path(args.output).write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps({'preparationSelfCheck':args.preparation_self_check,'passed':result.get('passed'),'denominator':result.get('denominator'),'experimentExecuted':False}))

if __name__=='__main__':
    try:
        main()
    except Exception as error:
        # Never expose subprocess diagnostics or unknown exception text.
        print(json.dumps({'failed':True,'errorType':type(error).__name__}))
        raise SystemExit(1)
