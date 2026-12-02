// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import App from './App.vue'
const response=(status,body={})=>({ok:status>=200&&status<300,status,headers:new Headers({'X-Auth-Context':'a'.repeat(43)}),json:async()=>body})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
const clickButton=async(w,label)=>{const button=w.findAll('button').find(b=>b.text()===label);expect(button).toBeDefined();await button.trigger('click');await flushPromises()}
const openCreate=w=>clickButton(w,'＋ 创建活动')
const openEvent=(w,action)=>clickButton(w,action)
test.each([401,403])('manager %s expiration clears form and never replays POST',async status=>{
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(options.method){writes++;expect(options.headers['X-CSRF-TOKEN']).toBe('token');expired=true;return response(status)}
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await openCreate(w)
 for(const [name,value] of Object.entries({title:'活动',content:'正文',location:'地点',capacity:'1',registrationStartsAt:'2030-01-01T00:00:00',deadline:'2030-01-02T00:00:00',startsAt:'2030-01-03T00:00:00'}))await w.get(`[name="${name}"]`).setValue(value)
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
 const w=mount(App);await flushPromises();await openCreate(w)
 for(const [name,value]of Object.entries({title:'活动',content:'正文',location:'保留地点',capacity:'1',registrationStartsAt:'2030-01-01T00:00:00',deadline:'2030-01-02T00:00:00',startsAt:'2030-01-03T00:00:00'}))await w.get(`[name="${name}"]`).setValue(value)
 await w.get('form').trigger('submit');await flushPromises()
 const input=w.get('[name="location"]');expect(input.element.value).toBe('保留地点');expect(input.attributes('aria-invalid')).toBe('true')
 expect(w.get('#'+input.attributes('aria-describedby')).text()).toBe('后端地点专属错误');expect(writes).toBe(1)
 expect(sessionStorage.getItem('event-creation-submission:7')).toBeNull()
})

test.each([200,401,403])('App forwards If-Match with current CSRF for PUT %s and never replays',async status=>{
 const event={eventId:'11',clubId:'9',title:'活动',content:'正文',location:'地点',capacity:1,deadline:'2030-01-02T00:00:00.123Z',startsAt:'2030-01-03T00:00:00.456Z',lifecycle:'PENDING_REVIEW',editToken:'"fingerprint"'}
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'current-token'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(options.method==='PUT'){writes++;expect(options.headers['If-Match']).toBe(event.editToken);expect(options.headers['X-CSRF-TOKEN']).toBe('current-token');expired=status!==200;return response(status,event)}
  return response(200,url.endsWith('/events')?[event]:url.endsWith('/review-result')?{event,latestOutcome:null}:event)
 }))
 const w=mount(App);await flushPromises();await openEvent(w,'编辑')
 await w.get('[aria-label="编辑待审核活动"] form').trigger('submit');await flushPromises();expect(writes).toBe(1)
 if(status!==200){expect(w.find('[aria-label="编辑待审核活动"]').exists()).toBe(false);expect(w.text()).toContain('登录')}
 else expect(w.text()).toContain('修改已保存')
 w.unmount()
})


test.each([200,401,403])('closure forwards actual headers and empty body, preserves opinion or clears identity on %s',async status=>{
 const event={eventId:'11',clubId:'9',title:'关闭活动',content:'正文',location:'地点',capacity:1,deadline:'2030-01-02T00:00:00Z',startsAt:'2030-01-03T00:00:00Z',lifecycle:'PUBLISHED',registrationClosed:false,editToken:'"closure"'}
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,o={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'current-token'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(o.method==='POST'){
   writes++;expect(o.headers['If-Match']).toBe(event.editToken);expect(o.headers['X-CSRF-TOKEN']).toBe('current-token');expect(o.headers['Content-Type']).toBe('application/json');expect(o.body).toBe('{}');expired=status!==200
   return response(status,{event:{...event,registrationClosed:true},closureToken:'"closed"',eligible:false,code:'REGISTRATION_CLOSED',message:'报名已关闭'})
  }
  if(url.endsWith('/registration-closure'))return response(200,{event,closureToken:event.editToken,eligible:true,message:'可关闭'})
  return response(200,url.endsWith('/events')?[event]:{event,latestOutcome:{action:'APPROVE',opinion:'审核意见必须保留'}})
 }))
 const w=mount(App);await flushPromises();await openEvent(w,'关闭报名')
 const button=label=>w.findAll('button').find(b=>b.text()===label)
 await button('核实／刷新关闭结果').trigger('click');await flushPromises();expect(w.text()).toContain('审核意见必须保留')
 await w.get('[aria-label="关闭报名"]').findAll('button').find(b=>b.text()==='关闭报名').trigger('click')
 await button('确认关闭报名').trigger('click');await flushPromises();expect(writes).toBe(1)
 if(status===200){expect(w.text()).toContain('审核意见必须保留');expect(w.text()).toContain('报名已关闭')}
 else {expect(w.find('[aria-label="关闭报名"]').exists()).toBe(false);expect(w.text()).toContain('登录')}
 w.unmount()
})

test.each([200,401,403])('App forwards capacity PATCH token and CSRF %s, clears expired identity without replay',async status=>{
 const event={eventId:'11',clubId:'9',title:'活动',content:'正文',location:'地点',capacity:3,deadline:'2030-01-02T00:00:00Z',startsAt:'2030-01-03T00:00:00Z',lifecycle:'PUBLISHED',registrationClosed:false,editToken:'"capacity-token"'}
 const snapshot=e=>({event:e,registrationCapacityReady:true,occupied:2,remaining:e.capacity-2,adjustable:true})
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'capacity-csrf'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'manager',role:'CLUB_MANAGER'})
  if(options.method==='PATCH'){writes++;expect(options.headers['If-Match']).toBe(event.editToken);expect(options.headers['X-CSRF-TOKEN']).toBe('capacity-csrf');expect(JSON.parse(options.body)).toEqual({capacity:5});expired=status!==200;return response(status,snapshot({...event,capacity:5}))}
  return response(200,url.endsWith('/capacity')?snapshot(event):url.endsWith('/events')?[event]:url.endsWith('/review-result')?{event,latestOutcome:null}:event)
 }))
 const w=mount(App);await flushPromises();await openEvent(w,'编辑')
 const section=w.get('[aria-label="容量调整"]');await section.get('input').setValue('5');await section.get('form').trigger('submit');await section.findAll('button').find(b=>b.text()==='确认保存容量').trigger('click');await flushPromises();expect(writes).toBe(1)
 if(status!==200){expect(w.find('[aria-label="容量调整"]').exists()).toBe(false);expect(w.text()).toContain('登录')}
 else expect(w.text()).toContain('容量已保存')
 w.unmount()
})
