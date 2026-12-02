// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EventCancellation from './EventCancellation.vue'
const event={eventId:'9007199254740993',clubId:'9',title:'申请',content:'<script>纯文本</script>',location:'地点',capacity:2,deadline:'2030-01-02T00:00:00Z',startsAt:'2030-01-03T00:00:00Z',lifecycle:'PUBLISHED'}
const detail={event,cancellation:null,cancellationToken:'"review-snapshot"',clubName:'书法社'}
const button=(w,label)=>w.findAll('button').find(b=>b.text()===label)
const create=request=>mount(EventCancellation,{props:{userId:'7',request}})
async function open(w){await flushPromises();await w.get('tbody button').trigger('click');await flushPromises();await w.get('textarea').setValue('公开原因')}
afterEach(()=>{vi.restoreAllMocks();sessionStorage.clear();vi.useRealTimers()})
test('queue detail confirmation and trusted snapshot request, reasons render as text',async()=>{
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...event,lifecycle:'CANCELLED'}}:url.includes('?')?[event]:detail)
 const w=create(request);await open(w);expect(w.find('script').exists()).toBe(false);expect(w.get('[aria-label="取消详情"]').text()).toContain('状态 已发布');expect(w.get('[aria-label="取消详情"]').text()).toContain('所属社团书法社');expect(w.get('[aria-label="取消详情"]').text()).not.toContain('社团 9');expect(w.text()).not.toContain('PUBLISHED')
 await w.get('textarea').setValue('公开原因');await button(w,'下架并取消活动').trigger('click');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(0);expect(w.get('[role="group"]').findAll('button').map(b=>b.text())).toEqual(['下架活动','返回修改']);expect(button(w,'下架并取消活动')).toBeUndefined()
 await button(w,'下架活动').trigger('click');await flushPromises();const [url,o]=request.mock.calls.find(([,o])=>o?.method)
 expect(url).toBe(`/api/admin/event-cancellations/${event.eventId}/cancel`);expect(o.headers['If-Match']).toBe(detail.cancellationToken);expect(JSON.parse(o.body)).toEqual({reason:'公开原因'});expect(w.text()).toContain('活动已取消：已取消');expect(w.get('[aria-label="取消详情"]').text()).toContain('状态 已取消');expect(w.text()).not.toContain('CANCELLED');expect(sessionStorage.length).toBe(0);w.unmount()
})
test('reject requires trimmed reason with Unicode limit and keeps user input',async()=>{
 const request=vi.fn(async url=>url.includes('?')?[event]:detail);const w=create(request);await open(w)
 const counter=()=>w.get('[data-testid="cancellation-reason-length"]').text()
 await w.get('textarea').setValue(' \u0085 ');expect(counter()).toContain('0/1000');expect(counter()).toContain('剩余 1000');await button(w,'下架并取消活动').trigger('click');expect(button(w,'下架活动')).toBeUndefined()
 await w.get('textarea').setValue(' \u0085😀\u3000 ');expect(counter()).toContain('1/1000');expect(counter()).toContain('剩余 999');expect(w.get('textarea').element.value).toBe(' \u0085😀\u3000 ')
 await w.get('textarea').setValue('😀'.repeat(1001));expect(counter()).toContain('1001/1000');expect(counter()).toContain('超限 1');await button(w,'下架并取消活动').trigger('click');expect(button(w,'下架活动')).toBeUndefined()
 const boundary=' \u0085'+'😀'.repeat(1000)+'\u3000 '
 await w.get('textarea').setValue(boundary);expect(counter()).toContain('1000/1000');expect(counter()).toContain('剩余 0');await button(w,'下架并取消活动').trigger('click');expect(button(w,'下架活动')).toBeDefined();await button(w,'返回修改').trigger('click');expect(w.get('textarea').element.value).toBe(boundary);w.unmount()
})
test.each([undefined,500,409])('failure %s keeps reason and requires explicit verification without replay',async status=>{
 const request=vi.fn(async(url,o)=>{if(o?.method)throw Object.assign(new Error('conflict'),{status});return url.includes('?')?[event]:detail})
 const w=create(request);await open(w);await w.get('textarea').setValue('保留原因');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 expect(w.get('textarea').element.value).toBe('保留原因');expect(button(w,'下架并取消活动').attributes('disabled')).toBeDefined();expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1)
 await button(w,'核实最新活动与取消结果').trigger('click');await flushPromises();await button(w,'已核对当前活动与取消结果').trigger('click');expect(button(w,'下架并取消活动').attributes('disabled')).toBeUndefined();w.unmount()
})
test('reentry marker survives timeout and late success never claims completion',async()=>{
 vi.useFakeTimers();let finish;const request=vi.fn((url,o)=>o?.method?new Promise(resolve=>{finish=resolve}):Promise.resolve(url.includes('?')?[event]:detail))
 const w=create(request);await open(w);await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await vi.advanceTimersByTimeAsync(15000);await flushPromises()
 expect(w.text()).toContain('取消结果未知');expect(sessionStorage.getItem('event-cancellation:7')).toBe(event.eventId);finish({...detail,event:{...event,lifecycle:'CANCELLED'}});await flushPromises();expect(w.text()).not.toContain('活动已取消');w.unmount()
 const again=create(request);await flushPromises();expect(again.text()).toContain('上次取消结果未知');expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1);again.unmount()
})
test('empty and failed queues show distinct feedback',async()=>{
 const empty=create(vi.fn().mockResolvedValue([]));await flushPromises();expect(empty.text()).toContain('暂无已发布活动');empty.unmount()
 const failed=create(vi.fn().mockRejectedValue(new Error('无权限')));await flushPromises();expect(failed.text()).toContain('无权限');expect(failed.text()).not.toContain('暂无已发布活动');failed.unmount()
})

test('reviewing a row preserves fetched continuation cursor',async()=>{
 const rows=Array.from({length:100},(_,i)=>({...event,eventId:String(i+1)}))
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...rows[0],lifecycle:'CANCELLED'}}:url.includes('afterId=100')?[{...event,eventId:'101'}]:url.includes('?')?rows:{...detail,event:rows[0]})
 const w=create(request);await open(w);await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 expect(w.findAll('tbody tr')).toHaveLength(99);await button(w,'下一页').trigger('click');await flushPromises();expect(request.mock.calls.some(([url])=>url.endsWith('afterId=100'))).toBe(true);expect(w.get('tbody tr').text()).toContain('101');w.unmount()
})
test('switch clears prior reason and old actionable detail before failed fetch; same verification keeps input',async()=>{
 const second={...event,eventId:'2'};let fail=false
 const request=vi.fn(async url=>{if(url.includes('?'))return [event,second];if(fail)throw new Error('读取失败');return detail})
 const w=create(request);await open(w);await w.get('textarea').setValue('旧原因');fail=true;await w.findAll('tbody button')[1].trigger('click');await flushPromises()
 expect(w.find('[aria-label="取消详情"]').exists()).toBe(false);expect(w.text()).toContain('读取失败');fail=false;await w.findAll('tbody button')[0].trigger('click');await flushPromises();expect(w.get('textarea').element.value).toBe('');w.unmount()
})
test('unavailable or malformed storage permits read-only selection and requires storage-backed acknowledgement',async()=>{
 const get=vi.spyOn(Storage.prototype,'getItem').mockImplementation(()=>{throw new Error('storage')})
 const request=vi.fn(async url=>url.includes('?')?[event]:detail);const w=create(request);await flushPromises();expect(w.text()).toContain('无法读取会话存储');expect(button(w,'核实最新活动与取消结果')).toBeUndefined()
 await w.get('tbody button').trigger('click');await flushPromises();expect(button(w,'下架并取消活动').attributes('disabled')).toBeDefined();get.mockRestore();const set=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('storage')});await button(w,'已核对当前活动与取消结果').trigger('click');expect(button(w,'下架并取消活动').attributes('disabled')).toBeDefined();expect(w.text()).toContain('无法清除恢复标记');set.mockRestore();await button(w,'已核对当前活动与取消结果').trigger('click');expect(button(w,'下架并取消活动').attributes('disabled')).toBeUndefined();expect(request.mock.calls.every(([url])=>!url.includes('undefined'))).toBe(true);w.unmount()
 sessionStorage.setItem('event-cancellation:7','invalid/id');const other=create(request);await flushPromises();expect(other.text()).toContain('恢复标记无效');expect(button(other,'核实最新活动与取消结果')).toBeUndefined();other.unmount();sessionStorage.setItem('event-cancellation:7','9223372036854775808');const overflow=create(request);await flushPromises();expect(overflow.text()).toContain('恢复标记无效');overflow.unmount()
})
test('confirmed success retains storage cleanup warning and can recover explicitly',async()=>{
 const request=vi.fn(async(url,o)=>o?.method?{...detail,event:{...event,lifecycle:'CANCELLED'}}:url.includes('?')?[event]:detail)
 const w=create(request);await open(w);const remove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('storage')})
 await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises();expect(w.text()).toContain('活动已取消：已取消');expect(w.text()).toContain('无法清除恢复标记');expect(sessionStorage.getItem('event-cancellation:7')).toBe(event.eventId)
 remove.mockRestore();await button(w,'已核对当前活动与取消结果').trigger('click');expect(sessionStorage.getItem('event-cancellation:7')).toBeNull();w.unmount()
})
test('server reason feedback links field, focuses it and clears on input',async()=>{
 const request=vi.fn(async(url,o)=>{if(o?.method)throw Object.assign(new Error('校验失败'),{status:400,fieldErrors:{reason:'后端原因错误'}});return url.includes('?')?[event]:detail})
 const w=mount(EventCancellation,{attachTo:document.body,props:{userId:'7',request}});await open(w);await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 expect(w.get('textarea').attributes('aria-invalid')).toBe('true');expect(w.get('textarea').attributes('aria-describedby')).toBe('cancellation-reason-error');expect(document.activeElement).toBe(w.get('textarea').element);expect(w.get('#cancellation-reason-error').text()).toBe('后端原因错误')
 await w.get('textarea').setValue('修正');expect(w.find('#cancellation-reason-error').exists()).toBe(false);await w.get('textarea').setValue('');await button(w,'下架并取消活动').trigger('click');expect(w.get('textarea').attributes('aria-invalid')).toBe('true');w.unmount()
})
test.each(['UTC','America/Los_Angeles'])('detail and audit display Beijing milliseconds independently of device %s',async tz=>{
 const old=process.env.TZ;process.env.TZ=tz
 try{const request=vi.fn(async url=>url.includes('?')?[event]:{...detail,event:{...event,deadline:'2030-01-02T00:00:00.123Z'},cancellation:{cancellationId:'1',cancelledAt:'2030-01-01T00:00:00.456Z',action:'CANCEL',publicReason:'<script>x</script>'}});const w=create(request);await open(w);expect(w.text()).toContain('2030/01/02 08:00');expect(w.text()).toContain('2030/01/01 08:00');expect(w.text()).not.toContain('08:00:00');expect(w.text()).not.toContain('（北京时间）');w.unmount()}finally{if(old===undefined)delete process.env.TZ;else process.env.TZ=old}
})

test('409 keeps the recovery marker across reentry until explicit verification',async()=>{
 const request=vi.fn(async(url,o)=>{if(o?.method)throw Object.assign(new Error('依赖未就绪'),{status:409});return url.includes('?')?[event]:detail})
 const w=create(request);await open(w);await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 expect(sessionStorage.getItem('event-cancellation:7')).toBe(event.eventId);w.unmount()
 const again=create(request);await flushPromises();expect(again.text()).toContain('上次取消结果未知')
 await button(again,'核实最新活动与取消结果').trigger('click');await flushPromises()
 expect(button(again,'下架并取消活动').attributes('disabled')).toBeDefined();expect(sessionStorage.getItem('event-cancellation:7')).toBe(event.eventId)
 await button(again,'已核对当前活动与取消结果').trigger('click');expect(sessionStorage.getItem('event-cancellation:7')).toBeNull()
 expect(request.mock.calls.filter(([,o])=>o?.method)).toHaveLength(1);again.unmount()
})

test('unknown write is resolved using the authoritative cancelled state and original public reason',async()=>{
 let writes=0
 const cancelled={...detail,event:{...event,lifecycle:'CANCELLED'},cancellation:{publicReason:'服务器保存的原原因',cancelledAt:'2030-01-01T00:00:00Z',actorUserId:'8'}}
 const request=vi.fn(async(url,o)=>{if(o?.method){writes++;throw new Error('断网')}return url.includes('?')?[event]:writes?cancelled:detail})
 const w=create(request);await open(w);await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 await button(w,'核实最新活动与取消结果').trigger('click');await flushPromises()
 expect(w.text()).toContain('状态 已取消');expect(w.text()).not.toContain('CANCELLED');expect(w.text()).toContain('服务器保存的原原因');expect(button(w,'下架并取消活动')).toBeUndefined()
 await button(w,'已核对当前活动与取消结果').trigger('click');expect(writes).toBe(1);expect(sessionStorage.getItem('event-cancellation:7')).toBeNull();w.unmount()
})

test('409 recovery uses the fresh published token only after another explicit confirmation',async()=>{
 const fresh={...detail,event:{...event,capacity:8},cancellationToken:'"latest-snapshot"'};let writes=0
 const request=vi.fn(async(url,o)=>{if(o?.method){writes++;if(writes===1)throw Object.assign(new Error('快照过期'),{status:409});expect(o.headers['If-Match']).toBe(fresh.cancellationToken);return {...fresh,event:{...fresh.event,lifecycle:'CANCELLED'}}}return url.includes('?')?[event]:writes?fresh:detail})
 const w=create(request);await open(w);await w.get('textarea').setValue('保留草稿');await button(w,'下架并取消活动').trigger('click');await button(w,'下架活动').trigger('click');await flushPromises()
 await button(w,'核实最新活动与取消结果').trigger('click');await flushPromises();expect(w.get('textarea').element.value).toBe('保留草稿');expect(w.text()).toContain('活动容量8 人')
 await button(w,'已核对当前活动与取消结果').trigger('click');expect(writes).toBe(1)
 await button(w,'下架并取消活动').trigger('click');expect(writes).toBe(1);await button(w,'下架活动').trigger('click');await flushPromises();expect(writes).toBe(2);w.unmount()
})

test.each(['queue','detail'])('successful %s read clears the old read error while preserving recovery guidance',async phase=>{
 sessionStorage.setItem('event-cancellation:7',event.eventId);let fail=true
 const request=vi.fn(async url=>{if(fail && (phase==='queue'?url.includes('?'):!url.includes('?')))throw new Error('旧读取错误');return url.includes('?')?[event]:detail})
 const w=create(request);await flushPromises();if(phase==='detail'){await button(w,'核实最新活动与取消结果').trigger('click');await flushPromises()}
 expect(w.text()).toContain('旧读取错误');fail=false;await button(w,phase==='queue'?'刷新已发布活动':'核实最新活动与取消结果').trigger('click');await flushPromises()
 expect(w.text()).not.toContain('旧读取错误');expect(sessionStorage.getItem('event-cancellation:7')).toBe(event.eventId)
 expect(w.text()).toContain(phase==='queue'?'上次取消结果未知':'请核对后确认');w.unmount()
})

test('confirmation has an accessible name, focuses confirmation, and returns focus to the reason',async()=>{
 const request=vi.fn(async url=>url.includes('?')?[event]:detail)
 const w=mount(EventCancellation,{attachTo:document.body,props:{userId:'7',request}});await open(w)
 await button(w,'下架并取消活动').trigger('click');await flushPromises()
 expect(w.get('[role="group"]').attributes('aria-labelledby')).toBe('cancellation-confirmation-title')
 expect(document.activeElement).toBe(button(w,'下架活动').element)
 await button(w,'返回修改').trigger('click');await flushPromises();expect(document.activeElement).toBe(w.get('textarea').element);expect(w.get('textarea').element.value).toBe('公开原因');w.unmount()
})
