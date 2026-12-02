// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import App from './App.vue'
const response=(status,body={})=>({ok:status>=200&&status<300,status,headers:new Headers({'X-Auth-Context':'a'.repeat(43)}),json:async()=>body})
afterEach(()=>vi.unstubAllGlobals())
function setup(failure) {
 let token='first-token', expired=false, rows=[]
 const fetch=vi.fn(async(url,options={})=>{
   if(url==='/api/auth/csrf') return response(200,{token})
   if(url==='/api/auth/me') return response(expired?401:200,{userId:'1',username:'admin',role:'ADMIN',userId:'7'})
   if(url==='/api/auth/login') {
     expect(options.headers['X-CSRF-TOKEN']).toBe('new-token')
     expired=false; token='post-login-token'; return response(200,{userId:'1',username:'admin',role:'ADMIN',userId:'7'})
   }
   if(options.method==='POST') {
     expect(options.headers['X-CSRF-TOKEN']).toBe(token)
     if(failure) { expired=true; token='new-token'; return response(failure) }
     rows.push({clubId:'9007199254740993',...JSON.parse(options.body),status:'ACTIVE'}); return response(201,rows[0])
   }
   return response(200,url.includes('club-managers')?[]:rows.map(c=>({...c})))
 })
 vi.stubGlobal('fetch',fetch)
 return {fetch,wrapper:mount(App)}
}
async function openCreate(wrapper) { await wrapper.findAll('button').find(button=>button.text().includes('新建社团')).trigger('click') }
test('real child creates with the session token and shows refreshed persisted row',async()=>{
 const {wrapper,fetch}=setup(); await flushPromises()
 await openCreate(wrapper)
 await wrapper.get('input').setValue('新社团'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(fetch.mock.calls.some(([url,options])=>url==='/api/admin/clubs'&&options?.headers['X-CSRF-TOKEN']==='first-token')).toBe(true)
 expect(wrapper.get('table').text()).toContain('新社团')
})
test('account and club management appear on separate admin views',async()=>{
 const {wrapper}=setup(); await flushPromises()
 const menu=wrapper.get('nav[aria-label="管理员功能"]')
 expect(wrapper.find('#club-title').exists()).toBe(true)
 expect(wrapper.find('#accounts-title').exists()).toBe(false)
 await menu.findAll('button').find(button=>button.text()==='账号管理').trigger('click'); await flushPromises()
 expect(wrapper.find('#accounts-title').exists()).toBe(true)
 expect(wrapper.find('#club-title').exists()).toBe(false)
 await menu.findAll('button').find(button=>button.text()==='社团管理').trigger('click'); await flushPromises()
 expect(wrapper.find('#club-title').exists()).toBe(true)
 expect(wrapper.find('#accounts-title').exists()).toBe(false)
})
test.each([401,403])('expired %s stays visible after child unmount and relogins with fresh token',async status=>{
 const {wrapper,fetch}=setup(status); await flushPromises()
 await openCreate(wrapper)
 await wrapper.get('input').setValue('新社团'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.find('table').exists()).toBe(false); expect(wrapper.get('[role="alert"]').text()).toMatch(/登录/)
 await wrapper.get('input[autocomplete="username"]').setValue('admin'); await wrapper.get('input[type="password"]').setValue('password'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.text()).toContain('登录成功'); expect(wrapper.find('[role="alert"]').exists()).toBe(false)
 expect(fetch.mock.calls.filter(([url,options])=>url==='/api/admin/clubs'&&options?.method==='POST')).toHaveLength(1)
})
test('authenticated 403 refreshes token without replaying the write',async()=>{
 let current='old',writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf') return response(200,{token:current})
  if(url==='/api/auth/me') return response(200,{username:'admin',role:'ADMIN',userId:'7'})
  if(options.method) { writes++; if(writes===1){current='fresh';return response(403)} expect(options.headers['X-CSRF-TOKEN']).toBe('fresh'); return response(201,{}) }
  return response(200,[])
 }))
 const wrapper=mount(App); await flushPromises(); await openCreate(wrapper); await wrapper.get('input').setValue('社团'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(writes).toBe(1); expect(wrapper.find('form').exists()).toBe(true); expect(wrapper.find('table').exists()).toBe(false)
 await wrapper.get('form').trigger('submit'); await flushPromises(); expect(writes).toBe(2)
})

test('non-authentication errors without a server message use club feedback',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf') return response(200,{token:'token'})
  if(url==='/api/auth/me') return response(200,{username:'admin',role:'ADMIN',userId:'7'})
  return options.method ? response(500) : response(200,[])
 }))
 const wrapper=mount(App); await flushPromises(); await openCreate(wrapper); await wrapper.get('input').setValue('社团'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.get('[role="alert"]').text()).toBe('社团操作失败，请稍后重试。'); expect(wrapper.find('form').exists()).toBe(true)
})
