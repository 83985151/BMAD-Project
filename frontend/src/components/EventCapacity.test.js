// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EventCapacity from './EventCapacity.vue'
const event = {eventId:'9007199254740993',clubId:'9',title:'活动',capacity:3,lifecycle:'PUBLISHED',registrationClosed:false,editToken:'"one"'}
const view = (overrides={}) => ({event,registrationCapacityReady:true,occupied:2,remaining:1,adjustable:true,...overrides})
const button = (w,text) => w.findAll('button').find(b=>b.text().includes(text))
const deferred = () => {let resolve,reject;const promise=new Promise((yes,no)=>{resolve=yes;reject=no});return {promise,resolve,reject}}
const wrappers=[]
async function setup(request=vi.fn().mockResolvedValue(view())) {const w=mount(EventCapacity,{props:{event,userId:'7',request}});wrappers.push(w);await flushPromises();return w}
async function submit(w,value='5') {await w.get('input').setValue(value);await w.get('form').trigger('submit');await button(w,'确认保存容量').trigger('click');await flushPromises()}
afterEach(()=>{wrappers.forEach(w=>w.unmount());wrappers.length=0;vi.restoreAllMocks();sessionStorage.clear();vi.useRealTimers()})
test('missing adapter shows unknown counts and blocks confirmation',async()=>{
 const request=vi.fn().mockResolvedValue(view({registrationCapacityReady:false,occupied:null,remaining:null,adjustable:false}));const w=await setup(request)
 expect(w.text()).toContain('未取得');expect(w.text()).not.toContain('真实占额（含已转正）：0');expect(w.text()).toContain('尚未就绪');await w.get('form').trigger('submit');expect(button(w,'确认保存容量')).toBeUndefined();expect(request).toHaveBeenCalledTimes(1)
})
test('explicit confirmation PATCH carries capacity only and exact token, parent receives full event',async()=>{
 const saved={...event,capacity:5,editToken:'"two"'};const request=vi.fn().mockResolvedValueOnce(view()).mockResolvedValue(view({event:saved,remaining:3}));const w=await setup(request)
 await w.get('input').setValue('5');await w.get('form').trigger('submit');expect(request).toHaveBeenCalledTimes(1);await button(w,'确认保存容量').trigger('click');await flushPromises()
 const [url,options]=request.mock.calls[1];expect(url).toBe(`/api/manager/events/${event.eventId}/capacity`);expect(options.method).toBe('PATCH');expect(options.headers['If-Match']).toBe(event.editToken);expect(JSON.parse(options.body)).toEqual({capacity:5});expect(w.emitted('saved')[0][0]).toEqual(saved);expect(w.text()).toContain('容量已保存')
})
test('invalid integer and below occupied inputs block, editing invalidates confirmation',async()=>{
 const request=vi.fn().mockResolvedValue(view());const w=await setup(request)
 for(const value of ['0','-1','1.5','2147483648','1']){await w.get('input').setValue(value);await w.get('form').trigger('submit');expect(button(w,'确认保存容量')).toBeUndefined()}
 await w.get('input').setValue('5');await w.get('form').trigger('submit');expect(button(w,'确认保存容量')).toBeDefined();await w.get('input').setValue('6');expect(button(w,'确认保存容量')).toBeUndefined();expect(request).toHaveBeenCalledTimes(1)
})
test('closed activity confirmation states no promotion or reopening',async()=>{
 const w=await setup(vi.fn().mockResolvedValue(view({event:{...event,registrationClosed:true}})));await w.get('input').setValue('5');await w.get('form').trigger('submit');expect(w.get('[aria-label="容量确认"]').text()).toContain('不递补、不重开')
})
test.each([400,401,403,404])('server %s preserves input and field feedback without replay',async status=>{
 const request=vi.fn().mockResolvedValueOnce(view()).mockRejectedValueOnce(Object.assign(new Error('拒绝'),{status,fieldErrors:{capacity:'服务器拒绝'}}));const w=await setup(request);await submit(w);expect(w.get('input').element.value).toBe('5');expect(w.text()).toContain('服务器拒绝');expect(request).toHaveBeenCalledTimes(2)
})
test.each([undefined,500,409])('uncertain or conflict %s requires GET and explicit acceptance retaining input',async status=>{
 const request=vi.fn().mockResolvedValueOnce(view()).mockRejectedValueOnce(Object.assign(new Error('冲突'),{status})).mockResolvedValue(view({event:{...event,capacity:4,editToken:'"new"'},remaining:2}));const w=await setup(request);await submit(w);await w.get('form').trigger('submit');expect(request).toHaveBeenCalledTimes(2)
 await button(w,'核实最新容量').trigger('click');await flushPromises();expect(w.get('input').element.value).toBe('5');expect(button(w,'检查并确认容量').attributes('disabled')).toBeDefined();await button(w,'采用最新快照').trigger('click');expect(w.get('input').element.value).toBe('5');expect(button(w,'检查并确认容量').attributes('disabled')).toBeUndefined();expect(request.mock.calls.filter(([,o])=>o?.method==='PATCH')).toHaveLength(1)
})
test('persistent unknown marker prevents remount replay until verification accepted',async()=>{
 sessionStorage.setItem(`event-capacity:7:${event.eventId}`,'pending');const w=await setup();expect(w.text()).toContain('结果未知');expect(w.find('[aria-label="容量核实结果"]').exists()).toBe(true);await button(w,'采用最新快照').trigger('click');expect(sessionStorage.getItem(`event-capacity:7:${event.eventId}`)).toBeNull()
})
test('read response during typing cannot overwrite input or advance snapshot',async()=>{
 const read=deferred();const request=vi.fn().mockResolvedValueOnce(view()).mockReturnValueOnce(read.promise);const w=await setup(request);await button(w,'核实最新容量').trigger('click');await w.get('input').setValue('9');read.resolve(view({event:{...event,capacity:8}}));await flushPromises();expect(w.get('input').element.value).toBe('9');expect(w.text()).toContain('再次核实');expect(w.text()).toContain('当前容量：3')
})
test('old identity and old event requests cannot replace new selection',async()=>{
 const first=deferred();const request=vi.fn().mockReturnValueOnce(first.promise).mockResolvedValue(view({event:{...event,eventId:'2',capacity:6}}));const w=mount(EventCapacity,{props:{event,userId:'7',request}});wrappers.push(w);await w.setProps({userId:'8',event:{...event,eventId:'2',capacity:6}});await flushPromises();first.resolve(view());await flushPromises();expect(w.get('input').element.value).toBe('6');expect(w.text()).toContain('当前容量：6')
})
test('timeout blocks replay, preserves marker and ignores late PATCH',async()=>{
 vi.useFakeTimers();const pending=deferred();const request=vi.fn().mockResolvedValueOnce(view()).mockReturnValueOnce(pending.promise);const w=await setup(request);await w.get('input').setValue('5');await w.get('form').trigger('submit');await button(w,'确认保存容量').trigger('click');await vi.advanceTimersByTimeAsync(15001);expect(w.text()).toContain('结果未知');pending.resolve(view({event:{...event,capacity:5}}));await flushPromises();expect(w.emitted('saved')).toBeUndefined();expect(w.get('input').element.value).toBe('5');expect(sessionStorage.getItem(`event-capacity:7:${event.eventId}`)).not.toBeNull()
})
test('failed GET and deadline-disabled view remain visibly blocked',async()=>{
 const failed=await setup(vi.fn().mockRejectedValue(new Error('网络读取失败')));expect(failed.text()).toContain('网络读取失败');expect(button(failed,'检查并确认容量').attributes('disabled')).toBeDefined();const expired=await setup(vi.fn().mockResolvedValue(view({adjustable:false})));expect(expired.text()).toContain('不允许调整容量')
})


test('first latest snapshot initializes untouched input but never overwrites an edit during initial GET',async()=>{
 const latest=view({event:{...event,capacity:8},remaining:6})
 const untouched=await setup(vi.fn().mockResolvedValue(latest));expect(untouched.get('input').element.value).toBe('8')
 const pending=deferred();const request=vi.fn().mockReturnValue(pending.promise)
 const edited=mount(EventCapacity,{props:{event,userId:'8',request}});wrappers.push(edited)
 await edited.get('input').setValue('9');pending.resolve(latest);await flushPromises()
 expect(edited.get('input').element.value).toBe('9');expect(edited.text()).toContain('再次核实')
})

test('verification plainly shows latest closure readiness and ability to adjust',async()=>{
 const request=vi.fn().mockResolvedValueOnce(view()).mockResolvedValue(view({event:{...event,registrationClosed:true},registrationCapacityReady:false,adjustable:false,occupied:null,remaining:null}))
 const w=await setup(request);await button(w,'核实最新容量').trigger('click');await flushPromises()
 const panel=w.get('[aria-label="容量核实结果"]');expect(panel.text()).toContain('报名状态：已手动关闭');expect(panel.text()).toContain('容量协作：未就绪');expect(panel.text()).toContain('允许调整：否');expect(panel.text()).toContain('不递补、不重开')
 request.mockResolvedValue(view());await button(w,'核实最新容量').trigger('click');await flushPromises()
 const refreshed=w.get('[aria-label="容量核实结果"]');expect(refreshed.text()).toContain('报名状态：未手动关闭');expect(refreshed.text()).toContain('容量协作：已就绪');expect(refreshed.text()).toContain('允许调整：是')
})

test.each(['success','rejection'])('settled stale %s cannot clear a newer same-user/event remount marker',async outcome=>{
 const pending=deferred();const oldRequest=vi.fn().mockResolvedValueOnce(view()).mockReturnValueOnce(pending.promise)
 const old=await setup(oldRequest);await old.get('input').setValue('5');await old.get('form').trigger('submit');await button(old,'确认保存容量').trigger('click')
 if(outcome==='success')pending.resolve(view({event:{...event,capacity:5}}))
 else pending.reject(Object.assign(new Error('old request rejected'),{status:400}))
 // Settle the request race before unmount, while its save continuation is still queued.
 await Promise.resolve();await Promise.resolve();old.unmount()
 const key=`event-capacity:7:${event.eventId}`;sessionStorage.setItem(key,'newer-pending')
 const current=mount(EventCapacity,{props:{event,userId:'7',request:vi.fn().mockResolvedValue(view())}});wrappers.push(current)
 await flushPromises();expect(sessionStorage.getItem(key)).toBe('newer-pending');expect(current.text()).toContain('结果未知');expect(button(current,'检查并确认容量').attributes('disabled')).toBeDefined();expect(old.emitted('saved')).toBeUndefined()
})

test('storage getItem failure requires verification and never replays a write',async()=>{
 vi.spyOn(Storage.prototype,'getItem').mockImplementation(()=>{throw new Error('storage read denied')})
 const request=vi.fn().mockResolvedValue(view());const w=await setup(request)
 expect(w.text()).toContain('结果未知');expect(w.find('[aria-label="容量核实结果"]').exists()).toBe(true);await w.get('form').trigger('submit')
 expect(request.mock.calls.some(([,options])=>options?.method==='PATCH')).toBe(false);expect(button(w,'检查并确认容量').attributes('disabled')).toBeDefined()
})

test('storage setItem failure dispatches no PATCH and keeps input',async()=>{
 const request=vi.fn().mockResolvedValue(view());const w=await setup(request)
 vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('storage write denied')})
 await submit(w,'7');expect(w.get('input').element.value).toBe('7');expect(w.text()).toContain('无法保存恢复标记');expect(request.mock.calls.some(([,options])=>options?.method==='PATCH')).toBe(false)
})

test('storage removeItem failure during verification preserves recovery and input and stays blocked',async()=>{
 const key=`event-capacity:7:${event.eventId}`;sessionStorage.setItem(key,'pending');const request=vi.fn().mockResolvedValue(view());const w=await setup(request);await w.get('input').setValue('7')
 vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage removal denied')})
 await button(w,'采用最新快照').trigger('click');expect(w.text()).toContain('无法清除恢复标记');expect(w.get('input').element.value).toBe('7');expect(sessionStorage.getItem(key)).toBe('pending');expect(button(w,'检查并确认容量').attributes('disabled')).toBeDefined();expect(request).toHaveBeenCalledTimes(1)
})

test.each([200,400])('storage cleanup failure after current save %s preserves input and recovery marker',async status=>{
 const request=vi.fn().mockResolvedValueOnce(view())
 if(status===200)request.mockResolvedValueOnce(view({event:{...event,capacity:7}}))
 else request.mockRejectedValueOnce(Object.assign(new Error('字段拒绝'),{status:400}))
 const w=await setup(request);vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage removal denied')})
 await submit(w,'7');expect(w.get('input').element.value).toBe('7');expect(sessionStorage.getItem(`event-capacity:7:${event.eventId}`)).toBe('pending');expect(request.mock.calls.filter(([,options])=>options?.method==='PATCH')).toHaveLength(1)
 expect(w.text()).toContain(status===200?'容量已保存':'字段拒绝')
})


test('keyboard focus follows confirmation verification and explicit return to input',async()=>{
 const request=vi.fn().mockResolvedValue(view());const w=mount(EventCapacity,{attachTo:document.body,props:{event,userId:'7',request}});wrappers.push(w);await flushPromises()
 const input=w.get('input');input.element.focus();await input.setValue('5');await w.get('form').trigger('submit');await flushPromises()
 expect(document.activeElement).toBe(w.get('[aria-label="容量确认"]').element)
 await button(w,'返回修改').trigger('click');await flushPromises();expect(document.activeElement).toBe(input.element)
 await button(w,'核实最新容量').trigger('click');await flushPromises();expect(document.activeElement).toBe(w.get('[aria-label="容量核实结果"]').element)
 await button(w,'采用最新快照').trigger('click');await flushPromises();expect(document.activeElement).toBe(input.element);expect(input.element.value).toBe('5')
})
