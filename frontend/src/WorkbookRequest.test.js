// @vitest-environment jsdom
import {test,expect,vi,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import App from './App.vue'
import {authContextOf} from './auth-context.js'
import {XLSX_TYPE} from './workbook-download.js'
const context='a'.repeat(43),wrappers=[]
afterEach(()=>{wrappers.splice(0).forEach(w=>w.unmount());vi.unstubAllGlobals()})
function reply(status,body,headers={}){return{status,ok:status>=200&&status<300,headers:new Headers(headers),json:async()=>body}}
async function setup(download){const fetch=vi.fn(async(url,opts)=>url==='/api/auth/csrf'?reply(200,{token:'csrf'}):url==='/api/auth/me'?reply(200,{userId:'10',role:'CLUB_MANAGER'},{'X-Auth-Context':context}):download(url,opts));vi.stubGlobal('fetch',fetch);const w=mount(App,{global:{stubs:{EventCreation:true}}});wrappers.push(w);await flushPromises();return{w,fetch}}
const good=()=>({...reply(200,null,{'Content-Type':XLSX_TYPE,'Content-Disposition':'attachment; filename=roster-1-20300101T000000000Z.xlsx','X-Auth-Context':context}),blob:async()=>new Blob(['zip'])})
test('App binary mode reads Blob and attaches internal session metadata without sending responseType',async()=>{const{w,fetch}=await setup(()=>good());const file=await w.vm.clubRequest('/api/manager/events/1/registrations/export',{responseType:'workbook'});expect(file.blob.size).toBe(3);expect(authContextOf(file)).toBe(context);expect(fetch.mock.calls.at(-1)[1]).not.toHaveProperty('responseType');expect(fetch.mock.calls.at(-1)[1].headers).not.toHaveProperty('X-CSRF-TOKEN')})
test.each([400,401,403,404,500])('App handles JSON error %s without reading it as workbook',async status=>{const blob=vi.fn();const{w}=await setup(()=>({...reply(status,{code:'ROSTER_EXPORT_FAILED',message:'失败'},{'Content-Type':'application/json'}),blob}));await expect(w.vm.clubRequest('/api/manager/events/1/registrations/export',{responseType:'workbook'})).rejects.toMatchObject({status});expect(blob).not.toHaveBeenCalled();if(status===401)expect(w.vm.identity).toBe(null)})
test('App rejects missing response identity marker',async()=>{const{w}=await setup(()=>({...good(),headers:new Headers({'Content-Type':XLSX_TYPE,'Content-Disposition':'attachment; filename=roster-1-20300101T000000000Z.xlsx'})}));await expect(w.vm.clubRequest('/api/manager/events/1/registrations/export',{responseType:'workbook'})).rejects.toMatchObject({authContextInvalid:true})})
test('App does not parse successful JSON as a workbook',async()=>{const{w}=await setup(()=>reply(200,{code:'INTERNAL_ERROR'},{'Content-Type':'application/json'}));await expect(w.vm.clubRequest('/api/manager/events/1/registrations/export',{responseType:'workbook'})).rejects.toThrow('不是 Excel')})
test('App detects identity change while reading binary body',async()=>{let release;const pending=new Promise(r=>release=r);const{w}=await setup(()=>({...good(),blob:()=>pending}));const download=w.vm.clubRequest('/api/manager/events/1/registrations/export',{responseType:'workbook'});await flushPromises();w.vm.identity={userId:'20',role:'CLUB_MANAGER'};release(new Blob(['zip']));await expect(download).rejects.toMatchObject({status:409})})
