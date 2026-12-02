// @vitest-environment jsdom
import { test, expect, vi, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import MyRegistrations from './MyRegistrations.vue'
import {withAuthContext} from '../auth-context.js'
const contextA='a'.repeat(43),contextB='b'.repeat(43),contextA2='c'.repeat(43)
const wrappers=[]
afterEach(()=>{wrappers.forEach(w=>w.unmount());wrappers.length=0;sessionStorage.clear()})
const item={registrationId:'11',eventId:'1',eventTitle:'棋社交流',clubName:'棋社',startsAt:'2030-01-03T00:00:00.000Z',deadline:'2030-01-02T00:00:00.000Z',eventLifecycle:'PUBLISHED',registrationClosed:false,round:'3',version:'7',participationState:'WAITLISTED',registeredAt:'2030-01-01T00:00:00.123Z',waitlistPosition:2,publicCancellationReason:null}
const page=(items=[item],extra={})=>({items,page:0,size:20,totalElements:items.length,totalPages:1,...extra})
const detail=(extra={})=>({current:{...item},activity:{...item,location:'教室'},history:page([{historyId:'5',round:'3',versionAfter:'7',action:'PROMOTE',fromState:'WAITLISTED',toState:'PROMOTED',occurredAt:item.registeredAt,activityCancellationReason:null,ownCancellationReason:null}]),...extra})
const button=(w,text)=>w.findAll('button').find(b=>b.text()===text)
const setup=(request,raw=false)=>{const w=mount(MyRegistrations,{props:{userId:'10',request:raw?request:async(...args)=>withAuthContext(await request(...args),contextA)}});wrappers.push(w);return w}
const api=(read)=>vi.fn(async(url,options)=>url==='/api/auth/me'?{userId:'10',role:'STUDENT'}:read(url,options))
function deferred(){let resolve,reject;const promise=new Promise((a,b)=>{resolve=a;reject=b});return {promise,resolve,reject}}

test('shows latest current row, snapshot position and own history without writing',async()=>{
 const request=api(u=>({data:u.includes('/11?')?detail():page()}));const w=setup(request);await flushPromises();expect(w.text()).toContain('我的报名');expect(w.findAll('tbody tr')).toHaveLength(1);expect(w.text()).toContain('当前候补位置 2');await button(w,'查看本人详情与历史').trigger('click');await flushPromises();expect(w.text()).toContain('轮次历史');expect(w.text()).toContain('第 3 轮');expect(w.text()).not.toContain('版本 7');expect(w.text()).toContain('历史状态不计入当前名额');expect(request.mock.calls.every(([,o])=>!o?.method)).toBe(true)
})
test('empty list differs from transport failure and retry',async()=>{
 let fail=true;const w=setup(api(()=>{if(fail)throw new Error('网络中断');return {data:page([])}}));await flushPromises();expect(w.get('[role="alert"]').text()).toContain('网络中断');expect(w.text()).not.toContain('没有符合条件');fail=false;await button(w,'重试读取').trigger('click');await flushPromises();expect(w.text()).toContain('当前没有符合条件的报名记录')
})
test('list pages and filter use server totals; explicit refresh returns first page',async()=>{
 const request=api(u=>({data:page([item],{page:u.includes('page=1')?1:0,totalElements:21,totalPages:2})}));const w=setup(request);await flushPromises();await button(w,'下一页').trigger('click');await flushPromises();expect(request.mock.calls.some(([u])=>u.includes('page=1'))).toBe(true);await button(w,'刷新结果').trigger('click');await flushPromises();expect(w.text()).toContain('第 1 / 2 页');await w.get('select').setValue('PROMOTED');await flushPromises();expect(request.mock.calls.some(([u])=>u.includes('page=0')&&u.includes('participationState=PROMOTED'))).toBe(true)
})
test('history pagination and absent legacy history remain separate from current',async()=>{
 const request=api(u=>({data:u.includes('/11?')?detail({history:page([],{totalElements:21,totalPages:2})}):page()}));const w=setup(request);await flushPromises();await button(w,'查看本人详情与历史').trigger('click');await flushPromises();expect(w.text()).toContain('没有保留的历史记录');await button(w,'下一页').trigger('click');await flushPromises();expect(request.mock.calls.some(([u])=>u.includes('historyPage=1'))).toBe(true);await button(w,'返回我的报名').trigger('click');await flushPromises();expect(w.text()).toContain('我的报名')
})
test('cancelled activity and student cancellation have distinct causes and no write buttons',async()=>{
 const cancelled={...item,participationState:'CANCELLED',eventLifecycle:'CANCELLED',waitlistPosition:null,publicCancellationReason:'活动公开原因'};const request=api(u=>({data:u.includes('/11?')?detail({current:cancelled,activity:{...cancelled,location:'教室'},history:page([{historyId:'6',round:'1',versionAfter:'2',action:'STUDENT_CANCEL',fromState:'WAITLISTED',toState:'CANCELLED',occurredAt:item.registeredAt,ownCancellationReason:'个人原因',activityCancellationReason:null}])}):page([cancelled])}));const w=setup(request);await flushPromises();expect(w.text()).toContain('已主动取消');expect(w.text()).toContain('活动已取消');await button(w,'查看本人详情与历史').trigger('click');await flushPromises();expect(w.text()).toContain('本人取消原因：个人原因');expect(w.text()).toContain('活动已取消：活动公开原因');expect(w.text()).not.toContain('当前候补位置');expect(w.findAll('button').some(b=>['取消报名','重新报名','导出'].includes(b.text()))).toBe(false)
})
test('refresh replaces dynamic position with promoted status',async()=>{
 let promoted=false;const w=setup(api(()=>({data:page([{...item,...(promoted?{participationState:'PROMOTED',waitlistPosition:null}:{})}])})));await flushPromises();expect(w.text()).toContain('当前候补位置 2');promoted=true;await button(w,'刷新结果').trigger('click');await flushPromises();expect(w.text()).toContain('已转正（有效占额）');expect(w.text()).not.toContain('当前候补位置')
})
test('changed real Session before reading blocks and clears old recovery',async()=>{
 sessionStorage.setItem('registration:10:1','old');sessionStorage.setItem('registration:20:1','other');const request=vi.fn(async()=>({userId:'20',role:'STUDENT'}));const w=setup(request);await flushPromises();expect(request).toHaveBeenCalledTimes(1);expect(w.emitted('identity-changed')).toHaveLength(1);expect(sessionStorage.getItem('registration:10:1')).toBeNull();expect(sessionStorage.getItem('registration:20:1')).toBe('other');expect(w.text()).not.toContain('棋社交流')
})
test('account changes while GET is in flight; foreign result never appears',async()=>{
 const pending=deferred();let user='10';const request=vi.fn(async u=>u==='/api/auth/me'?{userId:user,role:'STUDENT'}:pending.promise);const w=setup(request);await flushPromises();user='20';pending.resolve({data:page([{...item,eventTitle:'乙的秘密'}])});await flushPromises();expect(w.text()).not.toContain('乙的秘密');expect(w.emitted('identity-changed')).toHaveLength(1);expect(w.text()).toContain('登录身份已变化')
})
test('late old success and error cannot replace latest filter result or loading state',async()=>{
 const pending=deferred();let reads=0;const request=api(()=>++reads===1?pending.promise:{data:page([{...item,eventTitle:'最新筛选'}])});const w=setup(request);await flushPromises();await w.get('select').setValue('EFFECTIVE');await flushPromises();expect(w.text()).toContain('最新筛选');pending.resolve({data:page([{...item,eventTitle:'旧响应'}])});await flushPromises();expect(w.text()).toContain('最新筛选');expect(w.text()).not.toContain('旧响应');expect(w.text()).not.toContain('正在读取')
})
test('late failure does not erase new response and unmount ignores result',async()=>{
 const pending=deferred();let reads=0;const w=setup(api(()=>++reads===1?pending.promise:{data:page()}));await flushPromises();await button(w,'刷新结果').trigger('click');await flushPromises();pending.reject(new Error('旧失败'));await flushPromises();expect(w.text()).not.toContain('旧失败');expect(w.text()).toContain('棋社交流');const late=deferred();const other=setup(api(()=>late.promise));await flushPromises();other.unmount();wrappers.pop();late.resolve({data:page()});await flushPromises();expect(other.emitted('identity-changed')).toBeUndefined()
})
test('prop identity change invalidates old request even if old server returns',async()=>{
 const pending=deferred();let user='10',reads=0;const w=setup(vi.fn(async u=>u==='/api/auth/me'?{userId:user,role:'STUDENT'}:++reads===1?pending.promise:{data:page([{...item,eventTitle:'新账号'}])}));await flushPromises();user='20';await w.setProps({userId:'20'});await flushPromises();pending.resolve({data:page([{...item,eventTitle:'旧账号'}])});await flushPromises();expect(w.text()).toContain('新账号');expect(w.text()).not.toContain('旧账号')
})
test('401 and detail404 do not masquerade as empty list',async()=>{
 const w=setup(api(u=>{if(u.includes('/11?'))throw Object.assign(new Error('missing'),{status:404});return {data:page()}}));await flushPromises();await button(w,'查看本人详情与历史').trigger('click');await flushPromises();expect(w.text()).toContain('记录不存在或不可访问');expect(w.text()).not.toContain('没有符合条件');const other=setup(vi.fn().mockRejectedValue(Object.assign(new Error('expired'),{status:401})));await flushPromises();expect(other.emitted('identity-changed')).toHaveLength(1)
})

test('returning focus revalidates actual Session and clears idle old-account records',async()=>{
 let user='10';const request=vi.fn(async u=>u==='/api/auth/me'?{userId:user,role:'STUDENT'}:{data:page()});const w=setup(request);await flushPromises();expect(w.text()).toContain('棋社交流');user='20';window.dispatchEvent(new Event('focus'));await w.vm.$nextTick();expect(w.text()).not.toContain('棋社交流');await flushPromises();expect(w.emitted('identity-changed')).toHaveLength(1);expect(w.text()).toContain('登录身份已变化')
})
test('empty stale page with positive total offers first-page refresh',async()=>{
 const request=api(u=>({data:page([],{totalElements:21,totalPages:2,page:u.includes('page=1')?1:0})}));const w=setup(request);await flushPromises();expect(w.text()).toContain('当前页已无记录');expect(w.text()).not.toContain('没有符合条件');await button(w,'刷新结果').trigger('click');await flushPromises();expect(request.mock.calls.filter(([u])=>u.includes('/api/registrations/me?')).at(-1)[0]).toContain('page=0');expect(w.text()).not.toContain('PUBLISHED')
})

// 原S32-ID-01缺陷探针转为正确行为回归：B的响应无论账号是否切回A都不能显示。
test('S32-ID-01 A→B→A discards the B response and stops further requests',async()=>{
 let authenticatedUser='10',finish;const request=vi.fn(async url=>{
  if(url==='/api/auth/me')return withAuthContext({userId:authenticatedUser,role:'STUDENT'},contextA)
  authenticatedUser='20';return new Promise(resolve=>finish=()=>{authenticatedUser='10';resolve(withAuthContext({data:page([{...item,eventTitle:'B_PRIVATE_SENTINEL'}])},contextB))})
 });sessionStorage.setItem('registration:10:1','original');const w=setup(request,true);await flushPromises();finish();await flushPromises();expect(w.text()).not.toContain('B_PRIVATE_SENTINEL');expect(w.emitted('identity-changed')).toHaveLength(1);expect(sessionStorage.getItem('registration:10:1')).toBeNull();const calls=request.mock.calls.length;window.dispatchEvent(new Event('focus'));await flushPromises();expect(request).toHaveBeenCalledTimes(calls)
})
test('same-account relogin while query is in flight changes context and blocks display',async()=>{
 let reads=0;const request=vi.fn(async url=>url==='/api/auth/me'?withAuthContext({userId:'10',role:'STUDENT'},++reads===1?contextA:contextA2):withAuthContext({data:page()},contextA));const w=setup(request,true);await flushPromises();expect(w.text()).not.toContain('棋社交流');expect(w.emitted('identity-changed')).toHaveLength(1)
})
test.each([0,1,2])('missing context at request stage %s clears results and recovery',async stage=>{
 let n=0;const request=vi.fn(async url=>{const body=url==='/api/auth/me'?{userId:'10',role:'STUDENT'}:{data:page()};return n++===stage?body:withAuthContext(body,contextA)});sessionStorage.setItem('registration:10:1','original');const w=setup(request,true);await flushPromises();expect(w.emitted('identity-changed')).toHaveLength(1);expect(w.text()).not.toContain('棋社交流');expect(sessionStorage.getItem('registration:10:1')).toBeNull()
})
test.each([0,1,2])('invalid context at request stage %s fails closed',async stage=>{
 let n=0;const request=vi.fn(async url=>withAuthContext(url==='/api/auth/me'?{userId:'10',role:'STUDENT'}:{data:page()},n++===stage?'not-a-valid-context':contextA));const w=setup(request,true);await flushPromises();expect(w.emitted('identity-changed')).toHaveLength(1);expect(w.text()).not.toContain('棋社交流')
})
test.each([0,1,2])('network failure at request stage %s preserves unconfirmed intent without writing',async stage=>{
 let n=0;const request=vi.fn(async url=>{if(n++===stage)throw new TypeError('offline');return withAuthContext(url==='/api/auth/me'?{userId:'10',role:'STUDENT'}:{data:page()},contextA)});sessionStorage.setItem('registration:10:1','unconfirmed');const w=setup(request,true);await flushPromises();expect(w.emitted('identity-changed')).toBeUndefined();expect(sessionStorage.getItem('registration:10:1')).toBe('unconfirmed');expect(w.text()).not.toContain('棋社交流');expect(request.mock.calls.every(([,o])=>!o?.method)).toBe(true)
})

test('cancellation identity rejection clears parent private data without reads or deleting intent',async()=>{
 const request=api(u=>({data:u.includes('/11?')?detail():page()}));const w=setup(request);await flushPromises();await button(w,'查看本人详情与历史').trigger('click');await flushPromises();sessionStorage.setItem('cancellation:10:1','original');const before=request.mock.calls.length;w.findComponent({name:'StudentCancellation'}).vm.$emit('changed',null);await flushPromises();expect(w.text()).not.toContain('棋社交流');expect(request.mock.calls.length).toBe(before);expect(sessionStorage.getItem('cancellation:10:1')).toBe('original');window.dispatchEvent(new Event('focus'));await flushPromises();expect(request.mock.calls.length).toBe(before)
})
