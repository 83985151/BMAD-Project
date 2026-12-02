// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import App from './App.vue'
const response=(status,body={})=>({ok:status>=200&&status<300,status,headers:new Headers({'X-Auth-Context':'a'.repeat(43)}),json:async()=>body})
const event={eventId:'11',clubId:'9',title:'活动',content:'正文',location:'地点',capacity:1,deadline:'2030-01-02T00:00:00.123Z',startsAt:'2030-01-03T00:00:00.456Z',lifecycle:'PUBLISHED'}
const detail={event,cancellation:null,cancellationToken:'"snapshot"'}
const button=(w,label)=>w.findAll('button').find(b=>b.text()===label)
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
test('global event action opens only the selected cancellation form and returns to the list',async()=>{
 const second={...event,eventId:'22',title:'第二个活动'};const requested=[];let submitted=''
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  requested.push(url)
  if(url==='/api/auth/csrf')return response(200,{token:'current-token'})
  if(url==='/api/auth/me')return response(200,{userId:'7',username:'admin',role:'ADMIN'})
  if(url.startsWith('/api/admin/events'))return response(200,[event,second].map(item=>({...item,clubName:'社团',clubStatus:'ACTIVE',registrationClosed:false,createdAt:'2029-01-01T00:00:00.000Z'})))
  if(url==='/api/admin/event-cancellations?afterId=0')return response(200,[event,second])
  if(url==='/api/admin/event-cancellations/11')return response(200,detail)
  if(url==='/api/admin/event-cancellations/22')return response(200,{...detail,event:second})
  if(url==='/api/admin/event-cancellations/22/cancel'&&options.method==='POST'){submitted=url;return response(200,{...detail,event:{...second,lifecycle:'CANCELLED'},cancellation:{publicReason:'第二项原因'}})}
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await button(w,'全局活动').trigger('click');await flushPromises();expect(button(w,'活动下架')).toBeUndefined();await w.findAll('button').filter(b=>b.text()==='进入下架')[1].trigger('click');await flushPromises();expect(requested).toContain('/api/admin/event-cancellations/22');expect(requested).not.toContain('/api/admin/event-cancellations?afterId=0');expect(w.get('[aria-label="取消详情"]').text()).toContain('第二个活动');expect(w.find('tbody').exists()).toBe(false);await w.get('[aria-label="活动取消"] textarea').setValue('第二项原因');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises();expect(submitted).toBe('/api/admin/event-cancellations/22/cancel');await button(w,'返回全局活动').trigger('click');await flushPromises();expect(w.find('[aria-label="活动取消"]').exists()).toBe(false);expect(w.get('[aria-label="管理员全局活动"]')).toBeDefined();w.unmount()
})
test('pending cancellation can be verified from global activities after the event leaves the published list',async()=>{
 sessionStorage.setItem('event-cancellation:7','11')
 vi.stubGlobal('fetch',vi.fn(async url=>{
  if(url==='/api/auth/csrf')return response(200,{token:'current-token'})
  if(url==='/api/auth/me')return response(200,{userId:'7',username:'admin',role:'ADMIN'})
  if(url.startsWith('/api/admin/events?'))return response(200,[])
  if(url==='/api/admin/event-cancellations/11')return response(200,{...detail,event:{...event,lifecycle:'CANCELLED'}})
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await button(w,'全局活动').trigger('click');await flushPromises()
 await button(w,'核实上次下架结果').trigger('click');await flushPromises()
 expect(w.get('[aria-label="取消详情"]').text()).toContain('状态 已取消')
 expect(button(w,'已核对当前活动与取消结果')).toBeDefined()
 w.unmount()
})
test.each([200,401,403])('cancellation forwards CSRF and snapshot, handles %s without replay',async status=>{
 let expired=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'current-token'})
  if(url==='/api/auth/me')return response(expired?401:200,{userId:'7',username:'admin',role:'ADMIN'})
  if(url.startsWith('/api/admin/events?'))return response(200,[{...event,clubName:'社团'}])
  if(url.includes('event-cancellations')){
   if(options.method){writes++;expect(options.headers['If-Match']).toBe(detail.cancellationToken);expect(options.headers['X-CSRF-TOKEN']).toBe('current-token');expired=status!==200;return response(status,{...detail,event:{...event,lifecycle:'CANCELLED'},cancellation:{publicReason:'公开原因'}})}
   return response(200,url.includes('?')?[event]:detail)
  }
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await button(w,'全局活动').trigger('click');await flushPromises();await button(w,'进入下架').trigger('click');await flushPromises();const section=w.get('[aria-label="活动取消"]');await section.get('textarea').setValue('公开原因');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises();expect(writes).toBe(1)
 if(status!==200){expect(w.find('[aria-label="活动取消"]').exists()).toBe(false);expect(w.text()).toContain('登录')}
 else expect(w.text()).toContain('活动已取消')
 w.unmount()
})
test.each(['fetch','body'])('late old-account %s cannot clear the new identity or recover the old intent',async phase=>{
 let finish,account='7'
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(200,{userId:account,username:'admin'+account,role:'ADMIN'})
  if(url.startsWith('/api/admin/events?'))return response(200,[{...event,clubName:'社团'}])
  if(url.includes('event-cancellations')){if(options.method){if(phase==='fetch')return new Promise(resolve=>{finish=()=>resolve(response(401))});return {...response(401),json:()=>new Promise(resolve=>{finish=()=>resolve({})})};}return response(200,url.includes('?')?[event]:detail)}
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await button(w,'全局活动').trigger('click');await flushPromises();await button(w,'进入下架').trigger('click');await flushPromises();const section=w.get('[aria-label="活动取消"]');await section.get('textarea').setValue('保留旧账号原因');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 account='8';await w.vm.loadMe();await flushPromises();finish();await flushPromises()
 expect(w.text()).toContain('admin8');expect(w.text()).not.toContain('保留旧账号原因');expect(w.text()).not.toContain('上次取消结果未知');expect(sessionStorage.getItem('event-cancellation:7')).toBe('11');expect(sessionStorage.getItem('event-cancellation:8')).toBeNull();w.unmount()
})

test.each([{phase:'fetch',status:401},{phase:'body',status:401},{phase:'body',status:200}])('late same-account prior-session $phase/$status cannot replace or clear renewed identity',async({phase,status})=>{
 let finish,username='old-session'
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(200,{userId:'7',username,role:'ADMIN'})
  if(url.startsWith('/api/admin/events?'))return response(200,[{...event,clubName:'社团'}])
  if(url.includes('event-cancellations')){
   if(options.method){const payload={...detail,event:{...event,lifecycle:'CANCELLED'},cancellation:{publicReason:'迟到的旧会话结果'}};if(phase==='fetch')return new Promise(resolve=>{finish=()=>resolve(response(status,payload))});return {...response(status),json:()=>new Promise(resolve=>{finish=()=>resolve(payload)})}}
   return response(200,url.includes('?')?[event]:detail)
  }
  return response(200,[])
 }))
 const w=mount(App);await flushPromises();await button(w,'全局活动').trigger('click');await flushPromises();await button(w,'进入下架').trigger('click');await flushPromises();const section=w.get('[aria-label="活动取消"]');await section.get('textarea').setValue('当前原因');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 username='renewed-session';await w.vm.loadMe();await flushPromises();finish();await flushPromises()
 expect(w.text()).toContain('renewed-session');expect(w.vm.identity.userId).toBe('7');expect(w.find('[aria-label="活动取消"]').exists()).toBe(true);expect(w.text()).not.toContain('迟到的旧会话结果');expect(w.text()).not.toContain('活动已取消：CANCELLED');expect(sessionStorage.getItem('event-cancellation:7')).toBe('11');w.unmount()
})
