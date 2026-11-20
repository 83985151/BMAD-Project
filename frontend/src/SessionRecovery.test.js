// @vitest-environment jsdom
import {test, expect, vi, afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import App from './App.vue'
afterEach(()=>vi.unstubAllGlobals())
test.each(['admin401','network','json','header','csrf','offline'])('Session recovery %s',async mode=>{
 let session=false, login=false, revoked=false, csrfCount=0, fail=true
 const user={userId:'1',username:'admin',role:'ADMIN'}
 vi.stubGlobal('fetch',vi.fn(async url=>{
  if(url==='/api/auth/login'){session=true;login=true;return {ok:true,headers:new Headers({'X-Auth-Context':'a'.repeat(43)})}}
  if(url==='/api/auth/recover'){session=false;revoked=true;return {ok:true,status:204}}
  if(url==='/api/auth/csrf'){csrfCount++;if(login && mode==='offline')throw Error('offline');if(login && mode==='csrf' && csrfCount===3)throw Error('csrf');return {ok:true,json:async()=>({token:'local-placeholder'})}}
  if(url==='/api/auth/me'){
   if(!session)return {ok:false,status:401}
   if(fail && mode==='network')throw Error('network')
   return {ok:true,headers:new Headers(fail && mode==='header'?{}:{'X-Auth-Context':'a'.repeat(43)}),json:async()=>{if(fail && mode==='json')throw Error('json');return user}}
  }
  if(url==='/api/admin/accounts')return fail && mode==='admin401'?{ok:false,status:401}:{ok:true,json:async()=>[]}
  return {ok:true,json:async()=>[]}
 }))
 const w=mount(App,{global:{stubs:{ClubManagement:true}}});await flushPromises();await w.vm.login();await flushPromises()
 expect(w.vm.identity).toBe(null);expect(w.vm.busy).toBe(false);expect(w.find('[role="alert"]').exists()).toBe(true)
 if(mode==='offline'){expect(session).toBe(true);expect(revoked).toBe(false);expect(w.text()).toContain('会话状态未知');expect(w.find('button[type="submit"]').exists()).toBe(false)}
 else {expect(session).toBe(false);expect(revoked).toBe(true);expect(w.get('button[type="submit"]').attributes('disabled')).toBeUndefined();fail=false;await w.vm.login();expect(w.vm.identity.username).toBe('admin')}
 w.unmount()
})

test.each(['missing-post-header','recover-conflict','lost-recovery-response'])('conditional recovery %s',async mode=>{
 let session=false, recoverCalls=0, postCalls=0, meCalls=0;const target='a'.repeat(43),newer='b'.repeat(43)
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return {ok:true,json:async()=>({token:'placeholder'})}
  if(url==='/api/auth/login'){postCalls++;session=true;return {ok:true,headers:new Headers(mode==='missing-post-header'?{}:{'X-Auth-Context':target})}}
  if(url==='/api/auth/me'){meCalls++;if(!session)return{ok:false,status:401};if(meCalls===2 && mode!=='missing-post-header')throw Error('read failed');return{ok:true,headers:new Headers({'X-Auth-Context':mode==='recover-conflict'?newer:target}),json:async()=>({userId:'1',username:'current',role:'STUDENT'})}}
  if(url==='/api/auth/recover'){recoverCalls++;expect(options.headers['X-Expected-Auth-Context']).toBe(target);if(mode==='recover-conflict')return{ok:false,status:409,json:async()=>({code:'AUTH_CONTEXT_CHANGED'})};if(recoverCalls===1)throw Error('response lost');session=false;return{ok:true,status:204}}
  if(url==='/api/auth/logout')throw Error('unconditional logout forbidden')
  return{ok:true,json:async()=>[]}
 }))
 const w=mount(App,{global:{stubs:{StudentEventBrowser:true}}});await flushPromises();await w.vm.login();expect(w.vm.busy).toBe(false);if(mode==='recover-conflict'){expect(w.vm.identity.username).toBe('current');expect(w.vm.authContext).toBe(newer);expect(recoverCalls).toBe(1);expect(meCalls).toBe(3);w.unmount();return}expect(w.vm.identity).toBe(null);expect(w.text()).toContain('会话状态未知');await w.vm.login();expect(postCalls).toBe(1);await w.vm.recoverSession();if(mode==='lost-recovery-response'){expect(session).toBe(true);expect(recoverCalls).toBe(1);expect(w.vm.identity.username).toBe('current')}else{expect(w.vm.identity.username).toBe('current');expect(recoverCalls).toBe(mode==='recover-conflict'?1:0)}w.unmount()
})
