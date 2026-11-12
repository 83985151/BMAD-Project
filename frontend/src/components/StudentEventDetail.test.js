// @vitest-environment jsdom
import {expect,test,vi} from 'vitest'
import {flushPromises,mount} from '@vue/test-utils'
import StudentEventDetail from './StudentEventDetail.vue'

const detail={eventId:'11',title:'棋类交流',content:'完整活动内容',clubName:'棋社',startsAt:'2030-01-03T00:00:00.000Z',location:'教室',deadline:'2030-01-02T00:00:00.000Z',eventStatus:'PUBLISHED',capacity:5,occupiedCount:2,remainingCapacity:3,registrationStatus:'FULL',evaluatedAt:'2030-01-01T00:00:00.123Z'}
test('shows authoritative fields and Shanghai time without local qualification logic',async()=>{
 const previous=process.env.TZ;process.env.TZ='America/New_York'
 try{const request=vi.fn().mockResolvedValue(detail);const wrapper=mount(StudentEventDetail,{props:{eventId:'11',request}});await flushPromises()
  expect(request).toHaveBeenCalledWith('/api/student/events/11');expect(wrapper.text()).toContain('完整活动内容');expect(wrapper.text()).toContain('棋社');expect(wrapper.text()).toContain('教室');expect(wrapper.text()).toContain('2030-01-03 08:00:00');expect(wrapper.text()).toContain('2030-01-02 08:00:00');expect(wrapper.text()).toContain('2030-01-01 08:00:00');expect(wrapper.text()).toContain('Asia/Shanghai')
  expect(wrapper.text()).toContain('活动容量5');expect(wrapper.text()).toContain('有效报名人数2');expect(wrapper.text()).toContain('剩余名额3');expect(wrapper.text()).toContain('名额已满')
 }finally{process.env.TZ=previous}
})
test('distinguishes 404, retries transient failure and returns',async()=>{
 const request=vi.fn().mockRejectedValueOnce(Object.assign(new Error('not found'),{status:404}));const wrapper=mount(StudentEventDetail,{props:{eventId:'11',request}});await flushPromises()
 expect(wrapper.get('section').attributes('aria-labelledby')).toBe('student-event-detail-title');expect(wrapper.get('#student-event-detail-title').text()).toBe('活动详情');expect(wrapper.get('[role="alert"]').text()).toContain('不存在');expect(wrapper.text()).not.toContain('重试详情');await wrapper.get('button').trigger('click');expect(wrapper.emitted('back')).toHaveLength(1)
 const retry=vi.fn().mockRejectedValueOnce(new Error('离线')).mockResolvedValueOnce(detail);const second=mount(StudentEventDetail,{props:{eventId:'11',request:retry}});await flushPromises();expect(second.get('[role="alert"]').text()).toContain('离线')
 await second.findAll('button').find(b=>b.text()==='重试详情').trigger('click');await flushPromises();expect(second.text()).toContain('完整活动内容')
})
