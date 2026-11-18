// @vitest-environment jsdom
import {test,expect,vi} from 'vitest'
import {readWorkbookResponse,XLSX_TYPE} from './workbook-download.js'
import {isAuthContextRead} from './auth-context.js'
const headers=(type=XLSX_TYPE,name="attachment; filename=roster-1-20300101T000000000Z.xlsx")=>new Headers({'Content-Type':type,'Content-Disposition':name})
test('reads UTF8 attachment without changing Blob bytes',async()=>{const blob=new Blob(['zip']);const result=await readWorkbookResponse({headers:headers(XLSX_TYPE,"attachment; filename=roster-1-20300101T000000000Z.xlsx; filename*=UTF-8''"+encodeURIComponent('活动名单-1-20300101T000000000Z.xlsx')),blob:async()=>blob});expect(result.blob).toBe(blob);expect(result.filename).toBe('活动名单-1-20300101T000000000Z.xlsx')})
test.each(['application/json','text/html','text/csv'])('wrong mime %s rejected before reading body',async type=>{const blob=vi.fn();await expect(readWorkbookResponse({headers:headers(type),blob})).rejects.toThrow();expect(blob).not.toHaveBeenCalled()})
test.each(['inline; filename=roster-1-20300101T000000000Z.xlsx','attachment; filename=../../evil.xlsx',"attachment; filename*=UTF-8''%ZZ",'attachment','attachment; filename=evil.exe'])('unsafe disposition rejected: %s',async name=>{await expect(readWorkbookResponse({headers:headers(XLSX_TYPE,name),blob:async()=>new Blob(['x'])})).rejects.toThrow()})
test('empty and interrupted downloads fail instead of saving',async()=>{await expect(readWorkbookResponse({headers:headers(),blob:async()=>new Blob([])})).rejects.toThrow();await expect(readWorkbookResponse({headers:headers(),blob:async()=>{throw new Error('connection reset')}})).rejects.toThrow('connection reset')})
test('export is in auth metadata scope, other routes unchanged',()=>{expect(isAuthContextRead('/api/manager/events/1/registrations/export')).toBe(true);expect(isAuthContextRead('/api/manager/events/1/registrations/export','POST')).toBe(false);expect(isAuthContextRead('/api/manager/events/1/capacity')).toBe(false)})
