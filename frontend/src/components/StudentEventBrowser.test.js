// @vitest-environment jsdom
import {expect,test,vi} from 'vitest'
import {flushPromises,mount} from '@vue/test-utils'
import StudentEventBrowser from './StudentEventBrowser.vue'

const event={eventId:'11',title:'棋类交流',clubName:'棋社',startsAt:'2030-01-03T00:00:00.000Z',location:'教室',deadline:'2030-01-02T00:00:00.000Z',eventStatus:'PUBLISHED',registrationStatus:'OPEN'}
const page=(items=[event],number=0,pages=2)=>({items,page:number,size:20,totalElements:21,totalPages:pages,evaluatedAt:'2030-01-01T00:00:00.123Z'})
test('loads, searches and pages using the student contract',async()=>{
 const request=vi.fn().mockResolvedValueOnce(page()).mockResolvedValueOnce(page([],0,0))
 const wrapper=mount(StudentEventBrowser,{props:{request}});await flushPromises()
 expect(wrapper.get('table[aria-label="可浏览活动列表"] tbody tr').text()).toContain('棋类交流')
 expect(wrapper.text()).toContain('棋类交流');expect(wrapper.text()).toContain('可报名');expect(wrapper.text()).toContain('2030/01/03 08:00');expect(wrapper.text()).not.toContain('Asia/Shanghai')
 await wrapper.get('input').setValue(' 棋社 ');await wrapper.get('form').trigger('submit');await flushPromises()
 expect(request).toHaveBeenCalledWith('/api/student/events?page=0&size=20&keyword=%E6%A3%8B%E7%A4%BE');expect(wrapper.text()).toContain('没有找到')
 request.mockResolvedValueOnce(page()).mockResolvedValueOnce(page([event],1,2));await wrapper.get('input').setValue('');await wrapper.get('form').trigger('submit');await flushPromises();await wrapper.get('input').setValue('未提交草稿');await wrapper.findAll('button').find(b=>b.text()==='下一页').trigger('click');await flushPromises();expect(request).toHaveBeenCalledWith('/api/student/events?page=1&size=20');expect(wrapper.text()).toContain('第 2 / 2 页')
})
test('renders Shanghai time independently from the device timezone',async()=>{
 const previous=process.env.TZ;process.env.TZ='America/New_York'
 try{const wrapper=mount(StudentEventBrowser,{props:{request:vi.fn().mockResolvedValue(page([event],0,1))}});await flushPromises();expect(wrapper.text()).toContain('2030/01/03 08:00');expect(wrapper.text()).toContain('2030/01/02 08:00');expect(wrapper.text()).not.toContain('08:00:00')}
 finally{process.env.TZ=previous}
})
test('opens detail and returns to the same submitted search page',async()=>{
 const request=vi.fn().mockResolvedValueOnce(page()).mockResolvedValueOnce(page([event],0,2)).mockResolvedValueOnce(page([event],1,2)).mockResolvedValueOnce({...event,content:'详情',capacity:3,occupiedCount:1,remainingCapacity:2,evaluatedAt:'2030-01-01T00:00:00.000Z'})
 const wrapper=mount(StudentEventBrowser,{props:{request}});await flushPromises();await wrapper.get('input').setValue('棋社');await wrapper.get('form').trigger('submit');await flushPromises();await wrapper.findAll('button').find(b=>b.text()==='下一页').trigger('click');await flushPromises()
 await wrapper.findAll('button').find(b=>b.text()==='查看详情').trigger('click');await flushPromises();expect(wrapper.text()).toContain('详情');await wrapper.findAll('button').find(b=>b.text()==='返回活动列表').trigger('click');await flushPromises()
 expect(wrapper.get('input').element.value).toBe('棋社');expect(wrapper.text()).toContain('第 2 / 2 页');expect(request).toHaveBeenNthCalledWith(3,'/api/student/events?page=1&size=20&keyword=%E6%A3%8B%E7%A4%BE');expect(request).toHaveBeenNthCalledWith(4,'/api/student/events/11');expect(request).toHaveBeenCalledTimes(4)
})
test('clears stale rows while loading and distinguishes failure from empty',async()=>{
 let reject;const request=vi.fn().mockResolvedValueOnce(page()).mockResolvedValueOnce(page()).mockImplementationOnce(()=>new Promise((_,r)=>{reject=r}))
 const wrapper=mount(StudentEventBrowser,{props:{request}});await flushPromises();expect(wrapper.text()).toContain('棋类交流')
 await wrapper.get('input').setValue('棋社');await wrapper.get('form').trigger('submit');await flushPromises();await wrapper.findAll('button').find(b=>b.text()==='下一页').trigger('click');await flushPromises();expect(wrapper.text()).toContain('活动加载中');expect(wrapper.text()).not.toContain('棋类交流')
 reject(new Error('网络失败'));await flushPromises();expect(wrapper.get('[role="alert"]').text()).toContain('网络失败');expect(wrapper.text()).not.toContain('没有找到')
 await wrapper.get('input').setValue('未提交草稿');request.mockResolvedValueOnce(page([event],1,2));await wrapper.findAll('button').find(b=>b.text()==='重试').trigger('click');await flushPromises();expect(wrapper.text()).toContain('棋类交流');expect(request).toHaveBeenLastCalledWith('/api/student/events?page=1&size=20&keyword=%E6%A3%8B%E7%A4%BE')
})
