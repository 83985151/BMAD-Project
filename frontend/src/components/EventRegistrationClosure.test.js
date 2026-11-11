// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EventRegistrationClosure from './EventRegistrationClosure.vue'
const event={eventId:'9007199254740993',clubId:'9',lifecycle:'PUBLISHED',registrationClosed:false,editToken:'"snapshot"'}
const result=(closed=false)=>({event:{...event,registrationClosed:closed},closureToken:closed?'"closed"':event.editToken,eligible:!closed,code:closed?'REGISTRATION_CLOSED':'REGISTRATION_OPEN',message:closed?'报名已关闭':'可关闭'})
const button=(w,label)=>w.findAll('button').find(b=>b.text()===label)
const deferred=()=>{let resolve,reject;const promise=new Promise((a,b)=>{resolve=a;reject=b});return {promise,resolve,reject}}
const create=request=>mount(EventRegistrationClosure,{props:{event,userId:'7',request}})
async function check(w){await button(w,'核实／刷新关闭结果').trigger('click');await flushPromises()}
async function close(w){await button(w,'关闭报名').trigger('click');await button(w,'确认关闭报名').trigger('click');await flushPromises()}
afterEach(()=>{sessionStorage.clear();vi.restoreAllMocks();vi.useRealTimers()})
test('requires fresh snapshot and explicit confirmation, posts only empty body and If-Match',async()=>{
 const request=vi.fn((url,o)=>Promise.resolve(result(o?.method==='POST'))),w=create(request)
 expect(button(w,'关闭报名')).toBeUndefined();await check(w);await button(w,'关闭报名').trigger('click');await button(w,'暂不关闭').trigger('click');expect(request).toHaveBeenCalledTimes(1)
 await close(w);const [url,o]=request.mock.calls[1];expect(url).toContain(event.eventId+'/registration-closure');expect(o.method).toBe('POST');expect(o.body).toBe('{}');expect(o.headers['If-Match']).toBe(event.editToken)
 expect(w.emitted('saved')[0][0].registrationClosed).toBe(true);expect(w.text()).toContain('报名已关闭');expect(sessionStorage.length).toBe(0);w.unmount()
})
test.each([400,401,403,404,409])('definite %s rejection requires verification and never replays',async status=>{
 const request=vi.fn((url,o)=>o?.method?Promise.reject(Object.assign(new Error('明确拒绝'),{status})):Promise.resolve(result())),w=create(request)
 await check(w);await close(w);expect(w.text()).toContain('明确拒绝');expect(button(w,'关闭报名')).toBeUndefined();expect(request).toHaveBeenCalledTimes(2);expect(sessionStorage.length).toBe(0);w.unmount()
})
test.each([undefined,500])('unknown %s persists marker and requires authoritative verification',async status=>{
 const request=vi.fn((url,o)=>o?.method?Promise.reject(Object.assign(new Error('未知'),{status})):Promise.resolve(result())),w=create(request)
 await check(w);await close(w);expect(w.text()).toContain('关闭结果未知');expect(sessionStorage.getItem('event-registration-closure:7:9:'+event.eventId)).toBe('pending');expect(button(w,'关闭报名')).toBeUndefined()
 w.unmount();const again=create(vi.fn().mockResolvedValue(result(true)));expect(again.text()).toContain('关闭结果未知');await check(again);expect(again.text()).toContain('报名已关闭');expect(button(again,'关闭报名')).toBeUndefined();expect(sessionStorage.length).toBe(0);again.unmount()
})
test('post timeout ignores late result and preserves marker across re-entry',async()=>{
 vi.useFakeTimers();const delayed=deferred(),request=vi.fn((url,o)=>o?.method?delayed.promise:Promise.resolve(result())),w=create(request)
 await check(w);await close(w);await vi.advanceTimersByTimeAsync(15000);await flushPromises();expect(w.text()).toContain('关闭结果未知');expect(request.mock.calls[1][1].signal.aborted).toBe(true)
 delayed.resolve(result(true));await flushPromises();expect(w.emitted('saved')).toBeUndefined();expect(sessionStorage.length).toBe(1);w.unmount()
})
test('stalled verification times out and can be retried',async()=>{
 vi.useFakeTimers();const request=vi.fn().mockImplementationOnce(()=>new Promise(()=>{})).mockResolvedValue(result()),w=create(request)
 await check(w);await vi.advanceTimersByTimeAsync(15000);await flushPromises();expect(button(w,'核实／刷新关闭结果').attributes('disabled')).toBeUndefined();await check(w);expect(button(w,'关闭报名')).toBeDefined();w.unmount()
})
test.each(['read','write'])('late %s cannot change new activity or its marker',async mode=>{
 const delayed=deferred(),request=vi.fn((url,o)=>mode==='write'&&!o?.method?Promise.resolve(result()):delayed.promise),w=create(request)
 if(mode==='write'){await check(w);await close(w)}else await check(w)
 sessionStorage.setItem('event-registration-closure:8:10:2','pending');await w.setProps({event:{...event,eventId:'2',clubId:'10'},userId:'8'})
 delayed.resolve(result(true));await flushPromises();expect(w.emitted('saved')).toBeUndefined();expect(w.emitted('verified')?.length||0).toBe(mode==='write'?1:0);expect(sessionStorage.getItem('event-registration-closure:8:10:2')).toBe('pending');if(mode==='write')expect(sessionStorage.getItem('event-registration-closure:7:9:'+event.eventId)).toBe('pending');w.unmount()
})
test('storage failure prevents write and confirmed response survives marker-removal failure',async()=>{
 const request=vi.fn((url,o)=>Promise.resolve(result(!!o?.method))),w=create(request);await check(w)
 const set=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('storage')});await close(w);expect(request).toHaveBeenCalledTimes(1);set.mockRestore()
 const remove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage')});await close(w);expect(w.emitted('saved')[0][0].registrationClosed).toBe(true);expect(w.text()).not.toContain('关闭结果未知');remove.mockRestore();w.unmount()
})
test('current server rejection never renders a close action',async()=>{
 const w=create(vi.fn().mockResolvedValue({...result(),eligible:false,code:'EVENT_STATE_REJECTED',message:'当前活动状态不允许关闭报名'}));await check(w);expect(button(w,'关闭报名')).toBeUndefined();expect(w.text()).toContain('当前活动状态不允许关闭报名');w.unmount()
})


test('open recovery GET retains uncertainty and marker and permits only a new explicit close confirmation',async()=>{
 vi.useFakeTimers();const delayed=deferred(),request=vi.fn((url,o)=>o?.method?delayed.promise:Promise.resolve(result())),w=create(request)
 await check(w);await close(w);await vi.advanceTimersByTimeAsync(15000);await flushPromises()
 expect(button(w,'关闭报名')).toBeUndefined();await check(w)
 expect(w.text()).toContain('旧关闭请求可能仍会完成');expect(w.text()).toContain('重新明确确认');expect(sessionStorage.getItem('event-registration-closure:7:9:'+event.eventId)).toBe('pending')
 expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 delayed.resolve(result(true));await flushPromises();expect(w.emitted('saved')).toBeUndefined();expect(sessionStorage.length).toBe(1)
 await button(w,'关闭报名').trigger('click');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 request.mockImplementation((url,o)=>Promise.resolve(result(!!o?.method)));await button(w,'确认关闭报名').trigger('click');await flushPromises()
 expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(2);expect(sessionStorage.length).toBe(0);w.unmount()
})
test.each([{editToken:'"changed"'},{lifecycle:'CANCELLED'},{deadline:'2030-01-01T00:00:00Z'},{registrationClosed:true}])('same activity parent scalar change %o invalidates active confirmation',async change=>{
 const request=vi.fn().mockResolvedValue(result()),w=create(request);await check(w);await button(w,'关闭报名').trigger('click')
 await w.setProps({event:{...event,...change}});expect(w.find('[aria-label="确认关闭报名"]').exists()).toBe(false);expect(button(w,'关闭报名')).toBeUndefined();expect(request).toHaveBeenCalledTimes(1);w.unmount()
})
test('matching authoritative parent refresh preserves fresh eligibility and confirmation',async()=>{
 const request=vi.fn().mockResolvedValue(result()),w=create(request);await check(w);await w.setProps({event:{...result().event}});expect(button(w,'关闭报名')).toBeDefined()
 await button(w,'关闭报名').trigger('click');await w.setProps({event:{...result().event}});expect(w.find('[aria-label="确认关闭报名"]').exists()).toBe(true);w.unmount()
})

test('same identity stale parent snapshot aborts in-flight read and ignores its late result',async()=>{
 const delayed=deferred(),request=vi.fn().mockImplementation(()=>delayed.promise),w=create(request);await check(w)
 await w.setProps({event:{...event,editToken:'"new-parent"'}});expect(request.mock.calls[0][1].signal.aborted).toBe(true)
 delayed.resolve(result());await flushPromises();expect(w.emitted('verified')).toBeUndefined();expect(button(w,'关闭报名')).toBeUndefined();w.unmount()
})
