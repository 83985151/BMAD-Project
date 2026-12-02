// @vitest-environment jsdom
import {expect,test,vi} from 'vitest'
import {flushPromises,mount} from '@vue/test-utils'
import StudentEventDetail from './StudentEventDetail.vue'
import {withAuthContext} from '../auth-context.js'

const detail={eventId:'11',title:'棋类交流',content:'完整活动内容',clubName:'棋社',startsAt:'2030-01-03T00:00:00.000Z',location:'教室',deadline:'2030-01-02T00:00:00.000Z',eventStatus:'PUBLISHED',capacity:5,occupiedCount:2,remainingCapacity:3,registrationStatus:'FULL',evaluatedAt:'2030-01-01T00:00:00.123Z'}
test('shows authoritative fields and Shanghai time without local qualification logic',async()=>{
 const previous=process.env.TZ;process.env.TZ='America/New_York'
 try{const request=vi.fn().mockResolvedValue(detail);const wrapper=mount(StudentEventDetail,{props:{eventId:'11',request}});await flushPromises()
  expect(request).toHaveBeenCalledWith('/api/student/events/11');expect(wrapper.text()).toContain('完整活动内容');expect(wrapper.text()).toContain('棋社');expect(wrapper.text()).toContain('教室');expect(wrapper.text()).toContain('2030/01/03 08:00');expect(wrapper.text()).toContain('2030/01/02 08:00');expect(wrapper.text()).not.toContain('08:00:00');expect(wrapper.text()).not.toContain('Asia/Shanghai');expect(wrapper.text()).not.toContain('状态计算时间')
  const facts=wrapper.findAll('.student-event-detail__facts > div');expect(facts).toHaveLength(9);expect(facts[1].get('dt').text()).toBe('地点');expect(facts[1].get('dd').text()).toBe('教室')
  expect(wrapper.text()).toContain('活动容量5');expect(wrapper.text()).toContain('有效报名人数2');expect(wrapper.text()).toContain('剩余名额3');expect(wrapper.text()).toContain('名额已满')
 }finally{process.env.TZ=previous}
})
test('distinguishes 404, retries transient failure and returns',async()=>{
 const request=vi.fn().mockRejectedValueOnce(Object.assign(new Error('not found'),{status:404}));const wrapper=mount(StudentEventDetail,{props:{eventId:'11',request}});await flushPromises()
 expect(wrapper.get('section').attributes('aria-labelledby')).toBe('student-event-detail-title');expect(wrapper.get('#student-event-detail-title').text()).toBe('活动详情');expect(wrapper.get('[role="alert"]').text()).toContain('不存在');expect(wrapper.text()).not.toContain('重试详情');await wrapper.get('button').trigger('click');expect(wrapper.emitted('back')).toHaveLength(1)
 const retry=vi.fn().mockRejectedValueOnce(new Error('离线')).mockResolvedValueOnce(detail);const second=mount(StudentEventDetail,{props:{eventId:'11',request:retry}});await flushPromises();expect(second.get('[role="alert"]').text()).toContain('离线')
 await second.findAll('button').find(b=>b.text()==='重试详情').trigger('click');await flushPromises();expect(second.text()).toContain('完整活动内容')
})
test('registration change refreshes authoritative detail counts',async()=>{
 const request=vi.fn(async url=>url.includes('/registrations/me')?{data:null}:{...detail,occupiedCount:4,remainingCapacity:1})
 const wrapper=mount(StudentEventDetail,{props:{eventId:'11',userId:'10',request}});await flushPromises()
 expect(wrapper.text()).toContain('有效报名人数4');const registration=wrapper.findComponent({name:'StudentRegistration'});registration.vm.$emit('changed');await flushPromises()
 expect(request.mock.calls.filter(c=>c[0]==='/api/student/events/11').length).toBeGreaterThan(1)
})
test('event switch rejects old failure and keeps new authoritative detail',async()=>{let rejectOld;const request=vi.fn(u=>u.endsWith('/1')?new Promise((_,reject)=>rejectOld=reject):Promise.resolve({...detail,title:'新活动',occupiedCount:4}));const w=mount(StudentEventDetail,{props:{eventId:'1',request}});await flushPromises();await w.setProps({eventId:'2'});await flushPromises();expect(w.text()).toContain('新活动');rejectOld(Object.assign(new Error('old denied'),{status:404}));await flushPromises();expect(w.text()).toContain('新活动');expect(w.text()).not.toContain('当前不可见');expect(w.text()).not.toContain('加载中');w.unmount()})
test('detail unmount ignores a late successful response',async()=>{let finish;const w=mount(StudentEventDetail,{props:{eventId:'1',request:vi.fn(()=>new Promise(resolve=>finish=resolve))}});await flushPromises();w.unmount();finish(detail);await flushPromises();expect(w.emitted('back')).toBeUndefined()})


// Component simulation only; this does not verify real HTTP, Session or database counts.
test('confirmed student cancellation refreshes detail occupied and remaining counts through registration changed',async()=>{
 sessionStorage.clear();let cancelled=false
 const tagged=body=>withAuthContext(body,'a'.repeat(43))
 const current=()=>({registrationId:'1',eventId:'11',round:'1',version:cancelled?'2':'1',participationState:cancelled?'CANCELLED':'EFFECTIVE'})
 const request=vi.fn(async(url,options)=>{
  if(url==='/api/auth/me')return tagged({userId:'10',role:'STUDENT'})
  if(options?.method==='POST'){cancelled=true;return tagged({code:'REGISTRATION_CANCELLED',data:{requestResult:{round:'1',stateAfter:'CANCELLED'},current:current()}})}
  if(url.endsWith('/registrations/me'))return {data:current()}
  return {...detail,capacity:1,occupiedCount:cancelled?0:1,remainingCapacity:cancelled?1:0}
 })
 const w=mount(StudentEventDetail,{props:{eventId:'11',userId:'10',request}});await flushPromises();expect(w.text()).toContain('有效报名人数1');expect(w.text()).toContain('剩余名额0');const reads=request.mock.calls.filter(c=>c[0]==='/api/student/events/11').length
 await w.findAll('button').find(b=>b.text()==='取消本人报名').trigger('click');await w.findAll('button').find(b=>b.text()==='确认取消').trigger('click');await flushPromises()
 expect(request.mock.calls.filter(c=>c[0]==='/api/student/events/11').length).toBeGreaterThan(reads);expect(w.text()).toContain('有效报名人数0');expect(w.text()).toContain('剩余名额1');w.unmount();sessionStorage.clear()
})
