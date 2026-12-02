// @vitest-environment jsdom
import {test,expect,vi,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import App from './App.vue'
afterEach(()=>vi.unstubAllGlobals())
const response=(body,context='a'.repeat(43))=>({ok:true,status:200,headers:new Headers(context==null?{}:{'X-Auth-Context':context}),json:async()=>body})
test('student menu opens own list; cross-tab identity change removes old context',async()=>{
 let user='10';const writes=[]
 vi.stubGlobal('fetch',vi.fn(async(url,options={})=>{if(options.method)writes.push(url);if(url==='/api/auth/csrf')return response({token:'only-test-token'});if(url==='/api/auth/me')return response({userId:user,username:'学生'+user,role:'STUDENT'});if(url.startsWith('/api/student/events'))return response({items:[],page:0,totalPages:0,totalElements:0});return response({code:'REGISTRATION_LIST',data:{items:[],page:0,size:20,totalPages:0,totalElements:0}})}))
 const w=mount(App);await flushPromises();await w.findAll('button').find(b=>b.text()==='我的报名').trigger('click');await flushPromises();expect(w.text()).toContain('当前没有符合条件的报名记录');expect(w.get('[aria-current="page"]').text()).toBe('我的报名');expect(w.find('[aria-labelledby="student-events-title"]').exists()).toBe(false)
 user='20';await w.findAll('button').find(b=>b.text()==='刷新结果').trigger('click');await flushPromises();expect(w.text()).toContain('登录身份已变化');expect(w.find('[aria-labelledby="my-registrations-title"]').exists()).toBe(false);expect(w.find('input[autocomplete="username"]').exists()).toBe(true);expect(writes).toHaveLength(0);w.unmount()
})

test.each([null,'invalid'])('shared request wrapper rejects missing/invalid private header %s',async marker=>{
 sessionStorage.setItem('registration:10:1','unconfirmed');let writes=0
 vi.stubGlobal('fetch',vi.fn(async(url,o={})=>{if(o.method)writes++;if(url==='/api/auth/csrf')return response({token:'test'});if(url==='/api/auth/me')return response({userId:'10',role:'STUDENT'});if(url.startsWith('/api/student/events'))return response({items:[],page:0,totalPages:0,totalElements:0});return response({code:'REGISTRATION_LIST',data:{items:[{eventTitle:'不应显示的响应'}]}},marker)}))
 const w=mount(App);await flushPromises();await w.findAll('button').find(b=>b.text()==='我的报名').trigger('click');await flushPromises();expect(w.text()).not.toContain('不应显示的响应');expect(w.text()).toContain('登录身份已变化');expect(sessionStorage.getItem('registration:10:1')).toBeNull();expect(writes).toBe(0);w.unmount();sessionStorage.clear()
})
test('shared wrapper network failure preserves original intent and never sends business write',async()=>{
 sessionStorage.setItem('registration:10:1','unconfirmed');const writes=[]
 vi.stubGlobal('fetch',vi.fn(async(url,o={})=>{if(o.method)writes.push(url);if(url==='/api/auth/csrf')return response({token:'test'});if(url==='/api/auth/me')return response({userId:'10',role:'STUDENT'});if(url.startsWith('/api/student/events'))return response({items:[],page:0,totalPages:0,totalElements:0});throw new TypeError('offline')}))
 const w=mount(App);await flushPromises();await w.findAll('button').find(b=>b.text()==='我的报名').trigger('click');await flushPromises();expect(w.find('[aria-labelledby="my-registrations-title"]').exists()).toBe(true);expect(w.text()).toContain('offline');expect(sessionStorage.getItem('registration:10:1')).toBe('unconfirmed');expect(writes).toHaveLength(0);w.unmount();sessionStorage.clear()
})

// ManagerRoster -> EventCreation -> App propagation retains pending writes.
test('manager roster identity rejection clears manager context and retains business intent',async()=>{
 sessionStorage.setItem('event-creation-submission:10','pending')
 vi.stubGlobal('fetch',vi.fn(async url=>{if(url==='/api/auth/csrf')return response({token:'test'});if(url==='/api/auth/me')return response({userId:'10',username:'old-manager',role:'CLUB_MANAGER'});return response([])}))
 const w=mount(App);await flushPromises()
 const creation=w.findComponent({name:'EventCreation'});expect(creation.exists()).toBe(true)
 creation.vm.$.setupState.events=[{eventId:'1',clubId:'1',title:'旧私有活动',lifecycle:'PUBLISHED'}]
 creation.vm.$.setupState.selected={eventId:'1',clubId:'1',title:'旧私有活动',lifecycle:'PUBLISHED'}
 creation.vm.$.setupState.view='detail'
 creation.vm.$.setupState.detailAction='roster'
 await w.vm.$nextTick()
 creation.findComponent({name:'ManagerRoster'}).vm.$emit('identity-changed')
 await flushPromises()
 expect(creation.emitted('identity-changed')).toHaveLength(1)
 expect(w.text()).not.toContain('old-manager');expect(w.text()).not.toContain('旧私有活动')
 expect(w.text()).toContain('登录身份已变化');expect(w.findComponent({name:'EventCreation'}).exists()).toBe(false)
 expect(sessionStorage.getItem('event-creation-submission:10')).toBe('pending')
 w.unmount();sessionStorage.clear()
})
