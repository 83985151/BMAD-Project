// @vitest-environment jsdom
import {test,expect,vi} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import Detail from './StudentEventDetail.vue'
const snapshot=n=>({title:'event',content:'content',clubName:'club',startsAt:'2090-01-03T00:00:00Z',deadline:'2090-01-02T00:00:00Z',location:'room',capacity:2,occupiedCount:n,remainingCapacity:2-n,registrationStatus:'OPEN',evaluatedAt:'2026-11-14T00:00:00Z'})
test('late pre-submit detail cannot replace post-submit authoritative count',async()=>{
 let finishOld,reads=0
 const request=vi.fn(async(u,o)=>{
  if(u==='/api/auth/me')return {userId:'10'}
  if(u==='/api/student/events/1'){reads++;if(reads===1)return new Promise(r=>finishOld=r);return snapshot(reads>=3?1:0)}
  if(o?.method)return {code:'REGISTRATION_CREATED',data:{participationState:'EFFECTIVE',round:'1',version:'1'}}
  return {data:null}
 })
 const w=mount(Detail,{props:{eventId:'1',userId:'10',request}})
 await flushPromises()
 await w.findAll('button').find(b=>b.text()==='报名／候补').trigger('click');await flushPromises()
 expect(w.text()).toContain('报名成功')
 expect(w.findAll('dd')[6].text()).toBe('1')
 finishOld(snapshot(0));await flushPromises()
 expect(w.findAll('dd')[6].text()).toBe('1')
 w.unmount()
})

test('shared-session account switch must not render B personal result under A identity',async()=>{
 const {default:App}=await import('../App.vue')
 let serverUser='10'
 const response=body=>({ok:true,status:200,headers:new Headers({'X-Auth-Context':'a'.repeat(43)}),json:async()=>body})
 vi.stubGlobal('fetch',vi.fn(async u=>{
  if(u==='/api/auth/csrf')return response({token:'test-only'})
  if(u==='/api/auth/me')return response({userId:serverUser,username:serverUser==='10'?'studentA':'studentB',role:'STUDENT'})
  if(u.startsWith('/api/student/events?'))return response({items:[{...snapshot(0),eventId:'1'}],page:0,totalPages:1,totalElements:1,evaluatedAt:'2026-11-14T00:00:00Z'})
  if(u==='/api/student/events/1')return response(snapshot(0))
  return response({data:serverUser==='10'?null:{participationState:'WAITLISTED',round:'2',version:'3',waitlistPosition:17}})
 }))
 const w=mount(App);await flushPromises()
 await w.findAll('button').find(b=>b.text()==='查看详情').trigger('click');await flushPromises()
 expect(w.text()).toContain('studentA');expect(w.text()).not.toContain('当前候补位置 17')
 serverUser='11' // another tab switched the browser's shared authenticated Session
 await w.findAll('button').find(b=>b.text()==='返回活动列表').trigger('click');await flushPromises()
 await w.findAll('button').find(b=>b.text()==='查看详情').trigger('click');await flushPromises()
 expect(w.text()).not.toContain('当前候补位置 17')
 w.unmount();vi.unstubAllGlobals()
})
