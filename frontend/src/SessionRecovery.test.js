// @vitest-environment jsdom
import {test, expect, vi, afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import App from './App.vue'
afterEach(()=>vi.unstubAllGlobals())
test.each(['admin401','network','json','header','csrf','offline'])('Session recovery %s',async mode=>{
 let session=false, login=false, revoked=false, csrfCount=0, fail=true
 const user={userId:'1',username:'admin',role:'ADMIN'}
 vi.stubGlobal('fetch',vi.fn(async url=>{
  if(url==='/api/auth/login'){session=true;login=true;return {ok:true}}
  if(url==='/api/auth/logout'){session=false;revoked=true;return {ok:true,status:204}}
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
