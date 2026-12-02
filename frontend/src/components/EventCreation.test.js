// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import EventCreation from './EventCreation.vue'
const event = { eventId:'9007199254740993', clubId:'9007199254740995', title:'活动', content:'<script>literal</script>', location:'地点', capacity:3, deadline:'2030-01-02T00:00:00Z', startsAt:'2030-01-03T00:00:00Z', createdAt:'2030-01-01T00:00:00Z', lifecycle:'PENDING_REVIEW' }
async function fill(w) {
 if (!w.find('form').exists()) await w.findAll('button').find(b => b.text().includes('创建活动')).trigger('click')
 for(const [field,value] of Object.entries({title:' 活动 ',content:'内容',location:' 地点 ',capacity:'3',registrationStartsAt:'2030-01-01T08:00:00',deadline:'2030-01-02T08:00:00',startsAt:'2030-01-03T08:00:00'})) await w.get(`[name="${field}"]`).setValue(value)
}
test('submits only allowed fields, displays pending, refreshes and re-reads exact string ID',async()=>{
 const request=vi.fn(async(url,options)=>options?.method?event:url.endsWith('/review-result')?{event,latestOutcome:null}:[event])
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit');await flushPromises()
 const body=JSON.parse(request.mock.calls.find(([,o])=>o?.method)[1].body)
 expect(Object.keys(body).sort()).toEqual(['capacity','content','deadline','location','registrationStartsAt','startsAt','title']);expect(body.title).toBe('活动');expect(body.capacity).toBe(3)
 expect(w.text()).toContain('已提交，状态：待审核');expect(w.get('article').text()).toContain(event.eventId)
 expect(w.get('article').find('script').exists()).toBe(false)
 await button(w,'返回活动列表').trigger('click');await button(w,'查看').trigger('click');await flushPromises();expect(request).toHaveBeenLastCalledWith('/api/manager/events/'+event.eventId+'/review-result')
 w.unmount();const refreshed=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();expect(refreshed.text()).toContain(event.eventId)
})
test('invalid fields stop POST and Unicode character limits permit emoji',async()=>{
 const request=vi.fn().mockResolvedValue([]);const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await button(w,'创建活动').trigger('click');await w.get('form').trigger('submit');await flushPromises()
 expect(request).toHaveBeenCalledTimes(1);expect(w.text()).toContain('必填')
 await fill(w);await w.get('[name="title"]').setValue('😀'.repeat(101));await w.get('form').trigger('submit');await flushPromises();expect(request).toHaveBeenCalledTimes(1)
 await w.get('[name="title"]').setValue('\u0085'+'😀'.repeat(100)+'\u0085');await w.get('[name="capacity"]').setValue('1.5');await w.get('form').trigger('submit');await flushPromises();expect(request).toHaveBeenCalledTimes(1)
})
test('registration opening is required and must precede the deadline',async()=>{
 const request=vi.fn().mockResolvedValue([]);const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises()
 await fill(w);await w.get('[name="registrationStartsAt"]').setValue('');await w.get('form').trigger('submit');await flushPromises()
 expect(w.text()).toContain('请填写有效的北京时间');expect(request).toHaveBeenCalledTimes(1)
 await w.get('[name="registrationStartsAt"]').setValue('2030-01-02T08:00:00');await w.get('form').trigger('submit');await flushPromises()
 expect(w.text()).toContain('报名开始时间须早于报名截止时间');expect(request).toHaveBeenCalledTimes(1)
 w.unmount()
})
test('selecting a cancelled result displays its public reason as plain text with line breaks',async()=>{
 const reason='场地不可用\n<script>window.cancelReasonExecuted=true</script><img src=x onerror="window.cancelReasonExecuted=true">'
 const cancelled={...event,lifecycle:'CANCELLED',publicCancellationReason:reason}
 const request=vi.fn(async url=>url.endsWith('/events')?[cancelled]:{event:cancelled,latestOutcome:null})
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises()
 expect(w.find('[data-testid="public-cancellation-reason"]').exists()).toBe(false)
 await button(w,'查看').trigger('click');await flushPromises()
 expect(request).toHaveBeenLastCalledWith(`/api/manager/events/${event.eventId}/review-result`)
 const shown=w.get('[data-testid="public-cancellation-reason"]')
 expect(shown.element.textContent).toBe('公开取消原因：'+reason);expect(shown.element.style.whiteSpace).toBe('pre-wrap')
 expect(shown.find('script').exists()).toBe(false);expect(shown.find('img').exists()).toBe(false);expect(window.cancelReasonExecuted).toBeUndefined()
 expect(w.get('[aria-label="活动结果"]').text()).toContain('已取消');w.unmount()
})
test('server field rejection preserves all input',async()=>{
 const request=vi.fn().mockResolvedValueOnce([]).mockRejectedValueOnce(Object.assign(new Error('截止无效'),{status:400,fieldErrors:{deadline:'必须晚于服务器时间'}}))
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit');await flushPromises()
 expect(w.get('[name="title"]').element.value).toBe(' 活动 ');expect(w.text()).toContain('必须晚于服务器时间');expect(w.text()).not.toContain('已提交')
})
test.each([undefined,500])('unknown %s prevents double submission and requires result check before new cleared form',async(status)=>{
 const request=vi.fn().mockResolvedValueOnce([]).mockRejectedValueOnce(Object.assign(new Error('offline'),{status})).mockResolvedValue([event])
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit');await flushPromises()
 expect(w.text()).toContain('提交结果未知');expect(w.find('form').exists()).toBe(false);expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 await button(w,'刷新列表').trigger('click');await flushPromises();expect(w.text()).toContain(event.eventId)
 await w.findAll('button').find(b=>b.text().includes('开始填写另一项')).trigger('click');expect(w.get('[name="title"]').element.value).toBe('');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
})
test('pending submission disables duplicate writes and successful response survives failed list refresh',async()=>{
 let finish;const request=vi.fn().mockResolvedValueOnce([]).mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve})).mockRejectedValueOnce(new Error('list offline'))
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit');expect(w.text()).toContain('提交中')
 await w.get('form').trigger('submit');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1);finish(event);await flushPromises()
 expect(w.text()).toContain('已提交，状态：待审核');expect(w.text()).toContain('list offline');expect(w.text()).not.toContain('提交结果未知')
})
test('loading, empty and failed current club lists remain distinct',async()=>{
 const w=mount(EventCreation,{props:{userId:'7',request:()=>new Promise(()=>{})}});await nextTick();expect(w.text()).toContain('读取中');expect(w.text()).not.toContain('暂无活动');w.unmount()
 const failed=mount(EventCreation,{props:{userId:'7',request:vi.fn().mockRejectedValue(new Error('归属不存在'))}});await flushPromises();expect(failed.text()).toContain('归属不存在');expect(failed.text()).not.toContain('暂无活动')
 const empty=mount(EventCreation,{props:{userId:'7',request:vi.fn().mockResolvedValue([])}});await flushPromises();expect(empty.text()).toContain('暂无活动')
})

afterEach(() => { sessionStorage.clear(); vi.useRealTimers(); document.body.innerHTML = '' })
const deferred = () => { let resolve, reject; const promise = new Promise((yes, no) => { resolve = yes; reject = no }); return { promise, resolve, reject } }
const button = (w, text) => w.findAll('button').find(b => b.text().includes(text))
test('superseded detail responses cannot replace latest selection', async () => {
 const one = deferred(), two = deferred(), second = {...event,eventId:'2',title:'第二项'}
 const request = vi.fn(url => url.endsWith('/events') ? Promise.resolve([event,second]) : url.endsWith('/2/review-result') ? two.promise : one.promise)
 const w = mount(EventCreation,{props:{userId:'7',request}}); await flushPromises()
 await w.findAll('tbody tr')[0].find('button').trigger('click');await button(w,'返回活动列表').trigger('click');await w.findAll('tbody tr')[1].find('button').trigger('click')
 two.resolve({event:second,latestOutcome:null}); await flushPromises(); one.resolve({event,latestOutcome:null}); await flushPromises()
 expect(w.get('article').text()).toContain('第二项'); expect(w.get('article').text()).not.toContain(event.eventId)
})
test.each(['failure','changed'])('reload %s clears former club results and ignores pending former detail',async mode=>{
 const detail = deferred(), reload = deferred(); let lists = 0
 const request = vi.fn(url => url.endsWith('/events') ? (++lists===1 ? Promise.resolve([event]) : reload.promise) : detail.promise)
 const w = mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await w.find('tbody tr button').trigger('click');await button(w,'返回活动列表').trigger('click')
 await button(w,'刷新列表').trigger('click');expect(w.findAll('tbody tr')).toHaveLength(0)
 if(mode==='failure')reload.reject(new Error('归属已失效'));else reload.resolve([{...event,eventId:'2',clubId:'other',title:'新社团'}])
 await flushPromises();detail.resolve({event,latestOutcome:null});await flushPromises()
 expect(w.find('article').exists()).toBe(false);expect(w.text()).not.toContain(event.eventId)
})
test('pre-submission list response cannot authorize a later unknown result',async()=>{
 const oldList=deferred(),post=deferred();let lists=0
 const request=vi.fn((url,options)=>options?.method?post.promise:(++lists===1?oldList.promise:Promise.resolve([event])))
 const w=mount(EventCreation,{props:{userId:'7',request}});await fill(w);await w.get('form').trigger('submit')
 post.reject(new Error('offline'));await flushPromises();oldList.resolve([event]);await flushPromises()
 expect(w.text()).toContain('提交结果未知');expect(button(w,'开始填写另一项')).toBeUndefined();expect(w.findAll('tbody tr')).toHaveLength(0)
 await button(w,'刷新列表').trigger('click');await flushPromises();expect(button(w,'开始填写另一项')).toBeDefined()
})
test('pending marker survives re-entry, is user-scoped, stores no fields and never replays POST',async()=>{
 const post=deferred();const request=vi.fn((url,o)=>o?.method?post.promise:Promise.resolve([event]))
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit')
 expect(sessionStorage.getItem('event-creation-submission:7')).toBe('pending');expect(sessionStorage.length).toBe(1)
 w.unmount();await flushPromises();const check=deferred();const recovery=vi.fn(()=>check.promise)
 const reentered=mount(EventCreation,{props:{userId:'7',request:recovery}});await nextTick()
 expect(reentered.text()).toContain('提交结果未知');expect(button(reentered,'开始填写另一项')).toBeUndefined()
 expect(reentered.find('form').exists()).toBe(false);expect(recovery).toHaveBeenCalledTimes(1)
 check.resolve([event]);await flushPromises();expect(button(reentered,'开始填写另一项')).toBeDefined()
 const other=mount(EventCreation,{props:{userId:'8',request:vi.fn().mockResolvedValue([])}});await flushPromises();expect(other.text()).not.toContain('提交结果未知')
 expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
})
test('bounded pending timeout aborts request, retains unknown marker and ignores late success',async()=>{
 vi.useFakeTimers();const post=deferred();const request=vi.fn((url,o)=>o?.method?post.promise:Promise.resolve([]))
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await fill(w);await w.get('form').trigger('submit')
 const options=request.mock.calls.find(([,o])=>o?.method)[1];expect(options.signal.aborted).toBe(false)
 await vi.advanceTimersByTimeAsync(15000);await flushPromises();expect(options.signal.aborted).toBe(true)
 expect(w.text()).toContain('提交结果未知');expect(w.text()).not.toContain('提交中');expect(sessionStorage.getItem('event-creation-submission:7')).toBe('unknown')
 post.resolve(event);await flushPromises();expect(w.text()).not.toContain('已提交，状态');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
})
test('links field errors to inputs and focuses the first invalid input',async()=>{
 const w=mount(EventCreation,{attachTo:document.body,props:{userId:'7',request:vi.fn().mockResolvedValue([])}});await flushPromises();await button(w,'创建活动').trigger('click');await w.get('form').trigger('submit');await nextTick()
 const input=w.get('[name="title"]');expect(input.attributes('aria-invalid')).toBe('true')
 expect(input.attributes('aria-describedby')).toBe('event-title-error');expect(w.get('#event-title-error').text()).toContain('必填');expect(document.activeElement).toBe(input.element);w.unmount()
})
test.each(['UTC','America/Los_Angeles'])('Beijing payload and visible time remain fixed under device TZ %s',async tz=>{
 const previous=process.env.TZ;process.env.TZ=tz
 try{
  const request=vi.fn(async(url,o)=>o?.method?event:url.endsWith('/review-result')?{event,latestOutcome:null}:[event]);const w=mount(EventCreation,{props:{userId:'7',request}})
  await flushPromises();await fill(w);await w.get('form').trigger('submit');await flushPromises()
  const sent=JSON.parse(request.mock.calls.find(([,o])=>o?.method)[1].body)
  expect(sent.deadline).toBe('2030-01-02T00:00:00.000Z');expect(sent.startsAt).toBe('2030-01-03T00:00:00.000Z')
  expect(w.get('article').text()).toContain('2030/01/02 08:00');expect(w.get('article').text()).not.toContain('08:00:00');expect(w.get('article').text()).not.toContain('（北京时间）');w.unmount()
 }finally{if(previous===undefined)delete process.env.TZ;else process.env.TZ=previous}
})


test('editor saved result updates parent list and selected detail',async()=>{
 const before={eventId:'11',clubId:'9',title:'原活动标题',content:'正文',location:'地点',capacity:3,deadline:'2030-01-02T00:00:00Z',startsAt:'2030-01-03T00:00:00Z',createdAt:'2030-01-01T00:00:00Z',lifecycle:'PENDING_REVIEW',editToken:'"old"'}
 const after={...before,title:'保存后的新标题',capacity:5,editToken:'"new"'}
 const request=vi.fn(async(url,o)=>o?.method==='PUT'?after:url.endsWith('/events')?[before]:url.endsWith('/review-result')?{event:before,latestOutcome:null}:before)
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await button(w,'编辑').trigger('click');await flushPromises()
 const editor=w.get('[aria-label="编辑待审核活动"]');await editor.get('[name="title"]').setValue(after.title)
 await editor.get('form').trigger('submit');await flushPromises();expect(w.get('[aria-label="活动结果"] h3').text()).toBe(after.title);expect(w.get('[aria-label="活动结果"]').text()).toContain('容量');await button(w,'返回活动列表').trigger('click');expect(w.get('tbody tr').text()).toContain(after.title);w.unmount()
})

test('view shows only activity information; ended registration disables closing in the list',async()=>{
 const past={...event,eventId:'1',lifecycle:'PUBLISHED',deadline:'2020-01-02T00:00:00Z'}
 const manual={...event,eventId:'2',lifecycle:'PUBLISHED',deadline:'2099-01-02T00:00:00Z',registrationClosed:true}
 const open={...event,eventId:'3',lifecycle:'PUBLISHED',deadline:'2099-01-02T00:00:00Z',registrationClosed:false}
 const request=vi.fn(async url=>url.endsWith('/events')?[past,manual,open]:{event:[past,manual,open].find(item=>url.includes(`/${item.eventId}/`)),latestOutcome:null})
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises()
 const rows=w.findAll('tbody tr')
 expect(w.text()).not.toContain('调整容量')
 expect(rows[0].findAll('button').find(item=>item.text()==='关闭报名').attributes('disabled')).toBeDefined()
 expect(rows[1].findAll('button').find(item=>item.text()==='关闭报名').attributes('disabled')).toBeDefined()
 expect(rows[2].findAll('button').find(item=>item.text()==='关闭报名').attributes('disabled')).toBeUndefined()
 await rows[0].findAll('button').find(item=>item.text()==='查看').trigger('click');await flushPromises()
 expect(w.get('[aria-label="活动结果"]').findAll('button')).toHaveLength(0)
 expect(w.find('[aria-label="关闭报名"]').exists()).toBe(false)
 expect(w.find('form').exists()).toBe(false)
 w.unmount()
})


test('published capacity save updates selected detail and list through parent without core edits', async () => {
 const published={...event,lifecycle:'PUBLISHED',registrationClosed:false,editToken:'"one"'}
 const saved={...published,capacity:5,editToken:'"two"'}
 const snapshot=e=>({event:e,registrationCapacityReady:true,occupied:2,remaining:e.capacity-2,adjustable:true})
 const request=vi.fn(async(url,options)=>options?.method==='PATCH'?snapshot(saved):url.endsWith('/capacity')?snapshot(published):url.endsWith('/events')?[published]:url.endsWith('/review-result')?{event:published,latestOutcome:{action:'APPROVE',opinion:'审核意见保留'}}:published)
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await button(w,'编辑').trigger('click');await flushPromises()
 expect(w.get('article').text()).toContain('审核意见保留');const section=w.get('[aria-label="容量调整"]');await section.get('input').setValue('5');await section.get('form').trigger('submit');await section.findAll('button').find(b=>b.text().includes('确认保存容量')).trigger('click');await flushPromises()
 expect(w.get('article').text()).toContain('容量：5');expect(w.get('article').text()).toContain('容量已保存');expect(w.get('article').text()).toContain('审核意见保留');expect(request.mock.calls.filter(([,o])=>o?.method==='PUT')).toHaveLength(0);w.unmount()
})

test.each(['success','unknown'])('rejected selection shows latest opinion and %s resubmit updates same ID only after acknowledgement',async mode=>{
 const rejected={...event,lifecycle:'REJECTED',editToken:'"edit"'};const pending={...rejected,title:'重提标题',lifecycle:'PENDING_REVIEW'};let posted=false
 const request=vi.fn(async(url,o)=>{
  if(o?.method==='POST'){posted=true;if(mode==='unknown')throw new Error('offline');return pending}
  if(url.endsWith('/events'))return [rejected]
  return {event:posted?pending:rejected,latestOutcome:{action:'REJECT',opinion:'最新驳回意见'},reviewToken:'"review"'}
 })
 const w=mount(EventCreation,{props:{userId:'7',request}});await flushPromises();await button(w,'修改重提').trigger('click');await flushPromises();expect(w.text()).toContain('最新驳回意见')
 const panel=()=>w.get('[aria-label="修改驳回活动并重新提交"]');await panel().get('[name="title"]').setValue('重提标题');await panel().get('form').trigger('submit');await flushPromises()
 if(mode==='unknown'){
  await button(w,'核实最新活动').trigger('click');await flushPromises();expect(panel().get('[name="title"]').element.value).toBe('重提标题');expect(w.get('[aria-label="活动结果"] h3').text()).toBe(rejected.title);expect(sessionStorage.getItem('rejected-event-resubmit:7:'+event.eventId)).toBe('unknown')
  await button(w,'已核实，结束编辑').trigger('click');await flushPromises();expect(sessionStorage.getItem('rejected-event-resubmit:7:'+event.eventId)).toBeNull()
 }
 expect(w.get('[aria-label="活动结果"] h3').text()).toBe('重提标题');expect(w.get('[aria-label="活动结果"]').text()).toContain(event.eventId);expect(w.find('[aria-label="修改驳回活动并重新提交"]').exists()).toBe(false);await button(w,'返回活动列表').trigger('click');expect(w.get('tbody tr').text()).toContain('重提标题');w.unmount()
})
