// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import EventResubmit from './EventResubmit.vue'
const event = {eventId:'9007199254740993',clubId:'9',title:'活动',content:'<script>literal</script>',location:'地点',capacity:3,deadline:'2030-01-02T00:12:13.456Z',startsAt:'2030-01-03T06:23:45.789Z',createdAt:'2030-01-01T00:00:00.123Z',lifecycle:'REJECTED',editToken:'"snapshot"'}
const deferred = () => {let resolve,reject;const promise=new Promise((a,b)=>{resolve=a;reject=b});return {promise,resolve,reject}}
const button=(w,label)=>w.findAll('button').find(b=>b.text().includes(label))
const connect = request => (url, options) => Promise.resolve(request(url, options)).then(result => url.endsWith('/review-result') ? {event:result,reviewToken:result.editToken,latestOutcome:{action:'REJECT',opinion:'请修改'}} : result)
const create=request=>mount(EventResubmit,{props:{event,userId:'7',request:connect(request)}})
async function begin(w){await button(w,'修改驳回活动并重新提交').trigger('click');await flushPromises()}
afterEach(()=>{sessionStorage.clear();vi.useRealTimers();document.body.innerHTML=''})
test('reads current snapshot, roundtrips Beijing milliseconds and sends only six fields and If-Match',async()=>{
 const request=vi.fn(async(url,o)=>o?.method?{...event,title:'修改',editToken:'"next"'}:event);const w=create(request);await begin(w)
 expect(w.get('[name="deadline"]').element.value).toBe('2030-01-02T08:12:13.456');expect(w.get('[name="startsAt"]').element.value).toBe('2030-01-03T14:23:45.789')
 await w.get('[name="title"]').setValue(' 修改 ');await w.get('form').trigger('submit');await flushPromises()
 const [url,o]=request.mock.calls.find(([,o])=>o?.method);expect(url).toBe('/api/manager/events/'+event.eventId+'/resubmit');expect(o.method).toBe('POST');expect(o.headers['If-Match']).toBe(event.editToken)
 const body=JSON.parse(o.body);expect(Object.keys(body).sort()).toEqual(['capacity','content','deadline','location','startsAt','title']);expect(body.deadline).toBe(event.deadline);expect(body.startsAt).toBe(event.startsAt);expect(body.title).toBe('修改');expect(w.text()).toContain('活动已重新提交');expect(w.emitted('saved')[0][0].title).toBe('修改')
})
test.each([400,409,403,404])('server %s preserves input with no automatic save replay',async status=>{
 const request=vi.fn((url,o)=>o?.method?Promise.reject(Object.assign(new Error('拒绝'),{status,fieldErrors:{location:'地点错误'}})):Promise.resolve(event));const w=create(request);await begin(w)
 await w.get('[name="title"]').setValue('保留输入');await w.get('form').trigger('submit');await flushPromises();expect(w.get('[name="title"]').element.value).toBe('保留输入');expect(w.text()).toContain('拒绝');expect(w.get('[name="location"]').attributes('aria-invalid')).toBe('true');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
})
test('client validation focuses invalid field and cancellation does not write',async()=>{
 const request=vi.fn().mockResolvedValue(event);const w=mount(EventResubmit,{attachTo:document.body,props:{event,userId:'7',request:connect(request)}});await begin(w)
 await w.get('[name="title"]').setValue(' ');await w.get('[name="capacity"]').setValue('1.5');await w.get('form').trigger('submit');await nextTick();expect(document.activeElement.name).toBe('title');expect(w.get('[name="title"]').attributes('aria-describedby')).toBe('edit-title-error')
 await button(w,'取消编辑').trigger('click');expect(w.find('form').exists()).toBe(false);expect(request).toHaveBeenCalledTimes(1);w.unmount()
})
test.each([undefined,500])('unknown outcome %s blocks saves, persists user/event-only marker, requires fresh verification and explicit acceptance',async status=>{
 const request=vi.fn((url,o)=>o?.method?Promise.reject(Object.assign(new Error('offline'),{status})):Promise.resolve(event));const w=create(request);await begin(w);await w.get('[name="title"]').setValue('保留');await w.get('form').trigger('submit');await flushPromises()
 expect(w.text()).toContain('重提结果未知');expect(sessionStorage.getItem('rejected-event-resubmit:7:'+event.eventId)).toBe('unknown');expect(sessionStorage.length).toBe(1)
 await w.get('form').trigger('submit');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 await button(w,'核实最新活动').trigger('click');await flushPromises();expect(w.get('[name="title"]').element.value).toBe('保留');expect(w.find('script').exists()).toBe(false)
 await button(w,'使用核实内容').trigger('click');expect(w.get('[name="title"]').element.value).toBe(event.title);expect(sessionStorage.length).toBe(0)
})
test('timeout and late save response cannot claim success or replay; marker survives re-entry',async()=>{
 vi.useFakeTimers();const save=deferred();const request=vi.fn((url,o)=>o?.method?save.promise:Promise.resolve(event));const w=create(request);await begin(w);await w.get('form').trigger('submit')
 await vi.advanceTimersByTimeAsync(15000);await flushPromises();expect(w.text()).toContain('重提结果未知');expect(request.mock.calls[1][1].signal.aborted).toBe(true)
 save.resolve(event);await flushPromises();expect(w.emitted('saved')).toBeUndefined();w.unmount()
 const again=create(vi.fn().mockResolvedValue(event));expect(again.text()).toContain('重提结果未知');expect(button(again,'修改驳回活动并重新提交')).toBeUndefined()
 const other=mount(EventResubmit,{props:{event:{...event,eventId:'2'},userId:'7',request:vi.fn()}});expect(other.text()).not.toContain('重提结果未知')
})
test.each(['read','save'])('late %s response cannot overwrite a newly selected event',async mode=>{
 const delayed=deferred();const request=vi.fn((url,o)=>mode==='save'&&!o?.method?Promise.resolve(event):delayed.promise);const w=create(request)
 await button(w,'修改驳回活动并重新提交').trigger('click');if(mode==='save'){await flushPromises();await w.get('form').trigger('submit')}
 await w.setProps({event:{...event,eventId:'2',title:'第二项'}});delayed.resolve(event);await flushPromises();expect(w.find('form').exists()).toBe(false);expect(w.emitted('saved')).toBeUndefined();expect(w.text()).not.toContain('活动已重新提交')
})
test('verification response cannot replace later inputs; unknown published state never permits editing',async()=>{
 const check=deferred();const request=vi.fn().mockResolvedValueOnce(event).mockImplementationOnce(()=>check.promise);const w=create(request);await begin(w);await button(w,'核实最新活动').trigger('click')
 // Simulates an already queued input event while a read is outstanding.
 await w.get('[name="title"]').setValue('后来输入');check.resolve({...event,title:'旧响应'});await flushPromises();expect(w.get('[name="title"]').element.value).toBe('后来输入');expect(w.find('[aria-label="核实结果"]').exists()).toBe(false)
 sessionStorage.setItem('rejected-event-resubmit:7:'+event.eventId,'unknown');const published=create(vi.fn().mockResolvedValue({...event,lifecycle:'PUBLISHED'}));await button(published,'核实最新活动').trigger('click');await flushPromises();expect(button(published,'使用核实内容')).toBeUndefined();expect(published.text()).toContain('当前状态不允许重提')
})


test('fresh read that has left pending state cannot open an editable form',async()=>{
 const request=vi.fn().mockResolvedValue({...event,lifecycle:'PUBLISHED'});const w=create(request);await begin(w)
 expect(w.find('form').exists()).toBe(false);expect(w.text()).toContain('当前状态不允许重提');expect(request).toHaveBeenCalledTimes(1);w.unmount()
})


test.each(['initial','verification'])('stalled %s GET times out without losing input and can be retried',async mode=>{
 vi.useFakeTimers();const never=deferred();const request=mode==='initial'?vi.fn().mockImplementationOnce(()=>never.promise).mockResolvedValue(event):vi.fn().mockResolvedValueOnce(event).mockImplementationOnce(()=>never.promise).mockResolvedValue(event)
 const w=create(request)
 if(mode==='verification'){await begin(w);await w.get('[name="title"]').setValue('保留输入');await button(w,'核实最新活动').trigger('click')}else await button(w,'修改驳回活动并重新提交').trigger('click')
 await vi.advanceTimersByTimeAsync(15000);await flushPromises();expect(w.text()).toContain('核实等待超时')
 if(mode==='verification'){expect(w.get('[name="title"]').element.value).toBe('保留输入');await button(w,'核实最新活动').trigger('click')}else await button(w,'修改驳回活动并重新提交').trigger('click')
 await flushPromises();expect(w.text()).not.toContain('正在核实');expect(w.find('form').exists()).toBe(true);w.unmount()
})

test('409 blocks another save until explicit verification acceptance',async()=>{
 const request=vi.fn((url,o)=>o?.method?Promise.reject(Object.assign(new Error('旧快照'),{status:409})):Promise.resolve(event));const w=create(request);await begin(w)
 await w.get('form').trigger('submit');await flushPromises();await w.get('form').trigger('submit');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 expect(w.get('button[type="submit"]').attributes('disabled')).toBeDefined();await button(w,'核实最新活动').trigger('click');await flushPromises();await button(w,'使用核实内容').trigger('click')
 expect(w.get('button[type="submit"]').attributes('disabled')).toBeUndefined();w.unmount()
})

test('nonpending verification can explicitly finish and clear its recovery marker',async()=>{
 sessionStorage.setItem('rejected-event-resubmit:7:'+event.eventId,'unknown');const w=create(vi.fn().mockResolvedValue({...event,lifecycle:'CANCELLED'}))
 await button(w,'核实最新活动').trigger('click');await flushPromises();expect(w.emitted('verified')).toBeUndefined()
 await button(w,'已核实，结束编辑').trigger('click');expect(sessionStorage.getItem('rejected-event-resubmit:7:'+event.eventId)).toBeNull();expect(w.text()).not.toContain('重提结果未知');expect(w.find('form').exists()).toBe(false);expect(w.emitted('verified')[0][0].lifecycle).toBe('CANCELLED');w.unmount()
})

test('confirmed save stays successful when storage marker removal throws',async()=>{
 const request=vi.fn((url,o)=>Promise.resolve(o?.method?{...event,title:'已保存'}:event));const w=create(request);await begin(w)
 const spy=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage failure')})
 await w.get('form').trigger('submit');await flushPromises();expect(w.text()).toContain('活动已重新提交');expect(w.text()).not.toContain('重提结果未知');expect(w.emitted('saved')[0][0].title).toBe('已保存');spy.mockRestore();w.unmount()
})

test('re-entry with unreadable storage requires verification and writes nothing',async()=>{
 const spy=vi.spyOn(Storage.prototype,'getItem').mockImplementation(()=>{throw new Error('storage read failure')});const request=vi.fn();const w=create(request)
 expect(w.text()).toContain('重提结果未知');expect(w.find('form').exists()).toBe(false);expect(request).not.toHaveBeenCalled();spy.mockRestore();w.unmount()
})

test('keyboard focus moves into editing and returns to its entry on cancel',async()=>{
 const w=mount(EventResubmit,{attachTo:document.body,props:{event,userId:'7',request:connect(vi.fn().mockResolvedValue(event))}});await begin(w);await nextTick();expect(document.activeElement.name).toBe('title')
 await button(w,'取消编辑').trigger('click');await nextTick();expect(document.activeElement.textContent).toContain('修改驳回活动并重新提交');w.unmount()
})


test('accepted UTC year 9999 still roundtrips when Beijing crosses year 10000',async()=>{
 const boundary={...event,deadline:'9999-12-31T18:00:00.123Z',startsAt:'9999-12-31T19:00:00.456Z'}
 const request=vi.fn().mockResolvedValue(boundary);const w=create(request);await begin(w)
 expect(w.get('[name="deadline"]').element.value).toBe('10000-01-01T02:00:00.123');expect(w.get('[name="startsAt"]').element.value).toBe('10000-01-01T03:00:00.456')
 await w.get('form').trigger('submit');await flushPromises();const body=JSON.parse(request.mock.calls.find(([,o])=>o?.method)[1].body)
 expect(body.deadline).toBe(boundary.deadline);expect(body.startsAt).toBe(boundary.startsAt);w.unmount()
})
