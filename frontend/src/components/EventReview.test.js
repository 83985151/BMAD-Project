// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EventReview from './EventReview.vue'
const event={eventId:'9007199254740993',clubId:'9',clubName:'棋社',title:'申请',content:'<script>纯文本</script>',location:'地点',capacity:2,deadline:'2030-01-02T00:00:00Z',startsAt:'2030-01-03T00:00:00Z',lifecycle:'PENDING_REVIEW'}
const detail={event,clubName:'棋社',history:[],reviewToken:'"review-snapshot"'}
const button=(w,label)=>w.findAll('button').find(b=>b.text()===label)
const create=request=>mount(EventReview,{props:{userId:'7',request}})
async function open(w){await flushPromises();await w.get('li button').trigger('click');await flushPromises()}
afterEach(()=>{vi.restoreAllMocks();sessionStorage.clear();vi.useRealTimers()})

test('starts with an application list and opens one review form at a time',async()=>{
 const request=vi.fn(async url=>url.includes('?')?[event]:detail)
 const w=create(request);await flushPromises()
 expect(w.find('[aria-label="审核详情"]').exists()).toBe(false)
 expect(w.get('.event-review__list').findAll('li')).toHaveLength(1)
 expect(w.get('.event-review__list').text()).toContain('棋社')
 expect(w.get('.event-review__list li > span').text()).toBe('棋社')
 await w.get('li button').trigger('click');await flushPromises()
 expect(w.find('.event-review__list').exists()).toBe(false)
 expect(w.get('[aria-label="审核详情"] textarea').exists()).toBe(true)
 expect(w.get('.event-review__facts').text()).toContain('棋社')
 await button(w,'返回审核列表').trigger('click')
 expect(w.get('.event-review__list').findAll('li')).toHaveLength(1)
 expect(request.mock.calls.filter(([url])=>url.includes('?'))).toHaveLength(1)
 w.unmount()
})
test('fills club name from the admin club list when the review API has not supplied it',async()=>{
 const oldEvent={...event,clubName:undefined}
 const request=vi.fn(async url=>url==='/api/admin/clubs'?[{clubId:'9',name:'棋社'}]:url.includes('?')?[oldEvent]:{...detail,clubName:undefined,event:oldEvent})
 const w=create(request);await flushPromises()
 expect(request).toHaveBeenCalledWith('/api/admin/clubs',expect.any(Object))
 expect(w.get('.event-review__list li > span').text()).toBe('棋社')
 await w.get('li button').trigger('click');await flushPromises()
 expect(w.get('.event-review__facts').text()).toContain('棋社')
 expect(w.text()).not.toContain('社团信息未提供')
 w.unmount()
})
test('queue detail confirmation and trusted snapshot request, opinions render as text',async()=>{
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...event,lifecycle:'PUBLISHED'}}:url.includes('?')?[event]:detail)
 const w=create(request);await open(w);expect(w.find('script').exists()).toBe(false)
 await button(w,'通过并发布').trigger('click');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(0)
 await button(w,'确认提交').trigger('click');await flushPromises();const [url,o]=request.mock.calls.find(([,o])=>o?.method)
 expect(url).toBe(`/api/admin/event-reviews/${event.eventId}/approve`);expect(o.headers['If-Match']).toBe(detail.reviewToken);expect(JSON.parse(o.body)).toEqual({opinion:''});expect(w.text()).toContain('PUBLISHED');expect(sessionStorage.length).toBe(0);w.unmount()
})
test('reject requires trimmed opinion with Unicode limit and keeps user input',async()=>{
 const request=vi.fn(async url=>url.includes('?')?[event]:detail);const w=create(request);await open(w)
 await w.get('textarea').setValue(' \u0085 ');await button(w,'驳回').trigger('click');expect(button(w,'确认提交')).toBeUndefined()
 await w.get('textarea').setValue('😀'.repeat(1001));await button(w,'驳回').trigger('click');expect(button(w,'确认提交')).toBeUndefined()
 await w.get('textarea').setValue('😀'.repeat(1000));await button(w,'驳回').trigger('click');expect(button(w,'确认提交')).toBeDefined();await button(w,'取消').trigger('click');expect(w.get('textarea').element.value).toBe('😀'.repeat(1000));w.unmount()
})
test.each([undefined,500,409])('failure %s keeps opinion and requires explicit verification without replay',async status=>{
 const request=vi.fn(async(url,o)=>{if(o?.method)throw Object.assign(new Error('conflict'),{status});return url.includes('?')?[event]:detail})
 const w=create(request);await open(w);await w.get('textarea').setValue('保留意见');await button(w,'驳回').trigger('click');await button(w,'确认提交').trigger('click');await flushPromises()
 expect(w.get('textarea').element.value).toBe('保留意见');expect(button(w,'通过并发布').attributes('disabled')).toBeDefined();expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 await button(w,'核实最新活动与审核历史').trigger('click');await flushPromises();await button(w,'已核对当前状态及审核历史').trigger('click');expect(button(w,'通过并发布').attributes('disabled')).toBeUndefined();w.unmount()
})
test('reentry marker survives timeout and late success never claims completion',async()=>{
 vi.useFakeTimers();let finish;const request=vi.fn((url,o)=>o?.method?new Promise(resolve=>{finish=resolve}):Promise.resolve(url.includes('?')?[event]:detail))
 const w=create(request);await open(w);await button(w,'通过并发布').trigger('click');await button(w,'确认提交').trigger('click');await vi.advanceTimersByTimeAsync(15000);await flushPromises()
 expect(w.text()).toContain('审核结果未知');expect(sessionStorage.getItem('event-review:7')).toBe(event.eventId);finish({...detail,event:{...event,lifecycle:'PUBLISHED'}});await flushPromises();expect(w.text()).not.toContain('审核已完成');w.unmount()
 const again=create(request);await flushPromises();expect(again.text()).toContain('上次审核结果未知');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1);again.unmount()
})
test('empty and failed queues show distinct feedback',async()=>{
 const empty=create(vi.fn().mockResolvedValue([]));await flushPromises();expect(empty.text()).toContain('暂无待审核申请');empty.unmount()
 const failed=create(vi.fn().mockRejectedValue(new Error('无权限')));await flushPromises();expect(failed.text()).toContain('无权限');expect(failed.text()).not.toContain('暂无待审核申请');failed.unmount()
})

test('reviewing a row preserves fetched continuation cursor',async()=>{
 const rows=Array.from({length:100},(_,i)=>({...event,eventId:String(i+1)}))
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...rows[0],lifecycle:'PUBLISHED'}}:url.includes('afterId=100')?[{...event,eventId:'101'}]:url.includes('?')?rows:{...detail,event:rows[0]})
 const w=create(request);await open(w);await button(w,'通过并发布').trigger('click');await button(w,'确认提交').trigger('click');await flushPromises()
 expect(w.findAll('li')).toHaveLength(99);await button(w,'下一页').trigger('click');await flushPromises();expect(request.mock.calls.some(([url])=>url.endsWith('afterId=100'))).toBe(true);expect(w.get('li').text()).toContain('101');w.unmount()
})
test('switch clears prior opinion and old actionable detail before failed fetch; same verification keeps input',async()=>{
 const second={...event,eventId:'2'};let fail=false
 const request=vi.fn(async url=>{if(url.includes('?'))return [event,second];if(fail)throw new Error('读取失败');return detail})
 const w=create(request);await open(w);await w.get('textarea').setValue('旧意见');await button(w,'返回审核列表').trigger('click');fail=true;await w.findAll('li button')[1].trigger('click');await flushPromises()
 expect(w.find('[aria-label="审核详情"]').exists()).toBe(false);expect(w.text()).toContain('读取失败');await button(w,'返回审核列表').trigger('click');fail=false;await w.findAll('li button')[0].trigger('click');await flushPromises();expect(w.get('textarea').element.value).toBe('');w.unmount()
})
test('unavailable or malformed storage permits read-only selection and requires storage-backed acknowledgement',async()=>{
 const get=vi.spyOn(Storage.prototype,'getItem').mockImplementation(()=>{throw new Error('storage')})
 const request=vi.fn(async url=>url.includes('?')?[event]:detail);const w=create(request);await flushPromises();expect(w.text()).toContain('无法读取会话存储');expect(button(w,'核实最新活动与审核历史')).toBeUndefined()
 await w.get('li button').trigger('click');await flushPromises();expect(button(w,'通过并发布').attributes('disabled')).toBeDefined();get.mockRestore();const set=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('storage')});await button(w,'已核对当前状态及审核历史').trigger('click');expect(button(w,'通过并发布').attributes('disabled')).toBeDefined();expect(w.text()).toContain('无法清除恢复标记');set.mockRestore();await button(w,'已核对当前状态及审核历史').trigger('click');expect(button(w,'通过并发布').attributes('disabled')).toBeUndefined();expect(request.mock.calls.every(([url])=>!url.includes('undefined'))).toBe(true);w.unmount()
 sessionStorage.setItem('event-review:7','invalid/id');const other=create(request);await flushPromises();expect(other.text()).toContain('恢复标记无效');expect(button(other,'核实最新活动与审核历史')).toBeUndefined();other.unmount();sessionStorage.setItem('event-review:7','9223372036854775808');const overflow=create(request);await flushPromises();expect(overflow.text()).toContain('恢复标记无效');overflow.unmount()
})
test('confirmed success retains storage cleanup warning and can recover explicitly',async()=>{
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...event,lifecycle:'PUBLISHED'}}:url.includes('?')?[event]:detail)
 const w=create(request);await open(w);const remove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage')})
 await button(w,'通过并发布').trigger('click');await button(w,'确认提交').trigger('click');await flushPromises();expect(w.text()).toContain('审核已完成：PUBLISHED');expect(w.text()).toContain('无法清除恢复标记');expect(sessionStorage.getItem('event-review:7')).toBe(event.eventId)
 remove.mockRestore();await button(w,'已核对当前状态及审核历史').trigger('click');expect(sessionStorage.getItem('event-review:7')).toBeNull();w.unmount()
})
test('server opinion feedback links field, focuses it and clears on input',async()=>{
 const request=vi.fn(async(url,o)=>{if(o?.method)throw Object.assign(new Error('校验失败'),{status:400,fieldErrors:{opinion:'后端意见错误'}});return url.includes('?')?[event]:detail})
 const w=mount(EventReview,{attachTo:document.body,props:{userId:'7',request}});await open(w);await button(w,'通过并发布').trigger('click');await button(w,'确认提交').trigger('click');await flushPromises()
 expect(w.get('textarea').attributes('aria-invalid')).toBe('true');expect(w.get('textarea').attributes('aria-describedby')).toBe('review-opinion-error');expect(document.activeElement).toBe(w.get('textarea').element);expect(w.get('#review-opinion-error').text()).toBe('后端意见错误')
 await w.get('textarea').setValue('修正');expect(w.find('#review-opinion-error').exists()).toBe(false);await w.get('textarea').setValue('');await button(w,'驳回').trigger('click');expect(w.get('textarea').attributes('aria-invalid')).toBe('true');w.unmount()
})
test.each(['UTC','America/Los_Angeles'])('detail and audit display Beijing milliseconds independently of device %s',async tz=>{
 const old=process.env.TZ;process.env.TZ=tz
 try{const request=vi.fn(async url=>url.includes('?')?[event]:{...detail,event:{...event,deadline:'2030-01-02T00:00:00.123Z'},history:[{reviewId:'1',reviewedAt:'2030-01-01T00:00:00.456Z',action:'REJECT',opinion:'x'}]});const w=create(request);await open(w);expect(w.text()).toContain('2030/01/02 08:00');expect(w.text()).toContain('2030/01/01 08:00');expect(w.text()).not.toContain('08:00:00');expect(w.text()).not.toContain('（北京时间）');w.unmount()}finally{if(old===undefined)delete process.env.TZ;else process.env.TZ=old}
})
