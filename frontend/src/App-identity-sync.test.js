// @vitest-environment jsdom
import {test,expect,vi,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import App from './App.vue'
const oldCtx='a'.repeat(43),newCtx='b'.repeat(43)
const ok=(body,ctx=oldCtx)=>({ok:true,status:200,headers:new Headers({'X-Auth-Context':ctx}),json:async()=>body})
const fail403=()=>({ok:false,status:403,headers:new Headers(),json:async()=>({message:'禁止'})})
const csrf=()=>({ok:true,status:200,headers:new Headers(),json:async()=>({token:'csrf'})})
function setup(me, initialCtx=oldCtx){let meCalls=0;const fetch=vi.fn(async url=>url==='/api/auth/csrf'?csrf():url==='/api/auth/me'?(meCalls++===0?ok({userId:'1',username:'old',role:'STUDENT'},initialCtx):me):fail403());vi.stubGlobal('fetch',fetch);const wrapper=mount(App,{global:{stubs:{EventCreation:true,EventReview:true,StudentEventBrowser:true,EventCancellation:true,MyRegistrations:true,ClubManagement:true}}});return {wrapper,fetch}}
afterEach(()=>vi.restoreAllMocks())
test('login saves auth context',async()=>{const responses=0;const fetch=vi.fn(async(url,opts)=>url==='/api/auth/csrf'?csrf():url==='/api/auth/me'?ok({userId:'1',username:'old',role:'STUDENT'},oldCtx):url==='/api/auth/login'?ok({userId:'2',username:'new',role:'CLUB_MANAGER'},newCtx):fail403());vi.stubGlobal('fetch',fetch);const w=mount(App,{global:{stubs:{EventCreation:true,EventReview:true,StudentEventBrowser:true,EventCancellation:true,MyRegistrations:true,ClubManagement:true}}});await flushPromises();w.vm.username='new';w.vm.password='pw';await w.vm.login();expect(w.vm.identity.username).toBe('new');expect(fetch.mock.calls.find(([u])=>u==='/api/auth/login')[1].headers).toBeTruthy()})
test('login missing auth context clears identity',async()=>{const fetch=vi.fn(async(url)=>url==='/api/auth/csrf'?csrf():url==='/api/auth/me'?ok({userId:'1',username:'old',role:'STUDENT'},oldCtx):url==='/api/auth/login'?({ok:true,status:200,headers:new Headers(),json:async()=>({userId:'2',username:'new',role:'CLUB_MANAGER'})}):fail403());vi.stubGlobal('fetch',fetch);const w=mount(App,{global:{stubs:{EventCreation:true,EventReview:true,StudentEventBrowser:true,EventCancellation:true,MyRegistrations:true,ClubManagement:true}}});await flushPromises();w.vm.username='new';w.vm.password='pw';await w.vm.login();expect(w.vm.identity).toBe(null)})
test('403 synchronizes new identity and refreshes CSRF',async()=>{let count=0;const x=setup(ok({userId:'2',username:'new',role:'CLUB_MANAGER'},newCtx),newCtx);await flushPromises();x.wrapper.vm.identity={userId:'1',username:'old',role:'STUDENT'};x.wrapper.vm.clubRequest('/api/events/1',{method:'POST'}).catch(()=>{});await flushPromises();expect(x.wrapper.vm.identity.username).toBe('new');expect(x.fetch.mock.calls.filter(([u])=>u==='/api/auth/csrf').length).toBeGreaterThan(1)})
test('mismatched auth context clears old identity data',async()=>{const x=setup(ok({userId:'2',username:'new',role:'CLUB_MANAGER'},newCtx),oldCtx);await flushPromises();x.wrapper.vm.identity={userId:'1',username:'old',role:'STUDENT'};x.wrapper.vm.clubRequest('/api/events/1',{method:'POST'}).catch(()=>{});await flushPromises();expect(x.wrapper.vm.identity).toBe(null)})






test('startup loadMe late response cannot overwrite completed login',async()=>{let release;const pending=new Promise(r=>release=r);let firstMe=true;const fetch=vi.fn(async(url)=>{if(url==='/api/auth/csrf')return csrf();if(url==='/api/auth/me'&&firstMe){firstMe=false;return pending}if(url==='/api/auth/login')return ok({userId:'2',username:'new-user',role:'STUDENT'},newCtx);if(url==='/api/auth/me')return ok({userId:'2',username:'new-user',role:'STUDENT'},newCtx);return fail403()});vi.stubGlobal('fetch',fetch);const w=mount(App,{global:{stubs:{EventCreation:true,EventReview:true,StudentEventBrowser:true,EventCancellation:true,MyRegistrations:true,ClubManagement:true}}});await flushPromises();w.vm.username='new';w.vm.password='pw';const login=w.vm.login();await flushPromises();release(ok({userId:'1',username:'old-user',role:'STUDENT'},oldCtx));await login;await flushPromises();expect(w.vm.identity.username).toBe('new-user');expect(w.vm.authContext).toBe(newCtx)})
