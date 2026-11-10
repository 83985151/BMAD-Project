// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import App from './App.vue'
const response=(status,body={})=>({ok:status>=200&&status<300,status,json:async()=>body})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
test.each([401,403])('manager %s expiration clears form and never replays POST',async status=>{
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(options.method){writes++;expect(options.headers['X-CSRF-TOKEN']).toBe('token');expired=true;return response(status)}
  return response(200,[])
 }))
 const w=mount(App);await flushPromises()
 for(const [name,value] of Object.entries({title:'活动',content:'正文',location:'地点',capacity:'1',deadline:'2030-01-02T00:00:00',startsAt:'2030-01-03T00:00:00'}))await w.get(`[name="${name}"]`).setValue(value)
 await w.get('form').trigger('submit');await flushPromises();expect(writes).toBe(1);expect(w.text()).toMatch(/登录/);expect(w.find('[name="title"]').exists()).toBe(false);expect(w.find('[role="alert"]').exists()).toBe(true)
})

test('App forwards POST fieldErrors to adjacent accessible feedback, preserves input and never replays',async()=>{
 let writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(options.method){writes++;return response(400,{message:'字段校验失败',fieldErrors:{location:'后端地点专属错误'}})}
  return response(200,[])
 }))
 const w=mount(App);await flushPromises()
 for(const [name,value]of Object.entries({title:'活动',content:'正文',location:'保留地点',capacity:'1',deadline:'2030-01-02T00:00:00',startsAt:'2030-01-03T00:00:00'}))await w.get(`[name="${name}"]`).setValue(value)
 await w.get('form').trigger('submit');await flushPromises()
 const input=w.get('[name="location"]');expect(input.element.value).toBe('保留地点');expect(input.attributes('aria-invalid')).toBe('true')
 expect(w.get('#'+input.attributes('aria-describedby')).text()).toBe('后端地点专属错误');expect(writes).toBe(1)
 expect(sessionStorage.getItem('event-creation-submission:7')).toBeNull()
})
