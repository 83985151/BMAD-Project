// @vitest-environment jsdom
import { expect, test, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ClubManagement from './ClubManagement.vue'
import { nextTick } from 'vue'
const club = { clubId: '9007199254740993', name: '棋社', description: '简介', status: 'ACTIVE' }
function setup() {
 let rows = [{...club}]
 const request = vi.fn(async (url, options) => {
   if (options?.method === 'POST' && url.endsWith('/disable')) rows = rows.map(c => ({...c,status:'DISABLED'}))
   else if (options?.method === 'PUT' && !url.includes('membership')) rows = rows.map(c => ({...c,...JSON.parse(options.body)}))
   else if (options?.method === 'POST') rows.push({...club,...JSON.parse(options.body),clubId:'9007199254740997'})
   return url.includes('club-managers') ? [{ userId:'9007199254740995', username:'manager', accountStatus:'ACTIVE', clubId:null }] : rows.map(c=>({...c}))
 })
 return { request, wrapper:mount(ClubManagement,{props:{request}}) }
}
async function openCreate(wrapper) { await wrapper.findAll('button').find(b=>b.text().includes('新建社团')).trigger('click') }
async function openMembership(wrapper) { await wrapper.findAll('button').find(b=>b.text()==='负责人归属').trigger('click') }
const rowButton = (wrapper, label) => wrapper.findAll('button').find(b => b.attributes('aria-label') === label)
test('list, form and membership are separate views',async()=>{
 const {wrapper}=setup(); await flushPromises()
 expect(rowButton(wrapper,'编辑 棋社').text()).toBe('编辑')
 expect(rowButton(wrapper,'停用 棋社').text()).toBe('停用')
 expect(wrapper.find('table').exists()).toBe(true); expect(wrapper.find('form').exists()).toBe(false); expect(wrapper.find('select').exists()).toBe(false)
 await openCreate(wrapper)
 expect(wrapper.find('form').exists()).toBe(true); expect(wrapper.find('table').exists()).toBe(false)
 await wrapper.findAll('button').find(b=>b.text().includes('返回社团列表')).trigger('click')
 await openMembership(wrapper)
 expect(wrapper.find('select').exists()).toBe(true); expect(wrapper.find('form').exists()).toBe(false); expect(wrapper.find('.club-manager-table').exists()).toBe(true)
})
test('loads persisted data and creates with refresh without claiming an initial save',async()=>{
 const {wrapper,request}=setup(); await flushPromises()
 expect(wrapper.text()).toContain('棋社'); expect(wrapper.text()).toContain('列表已刷新'); expect(wrapper.text()).not.toContain('已保存')
 await openCreate(wrapper)
 await wrapper.get('input').setValue('新社团'); await wrapper.get('textarea').setValue('内容'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(request).toHaveBeenCalledWith('/api/admin/clubs',{method:'POST',body:JSON.stringify({name:'新社团',description:'内容'})}); expect(wrapper.text()).toContain('已保存'); expect(wrapper.get('table').text()).toContain('新社团')
})
test('assigns and unassigns using exact string IDs',async()=>{
 const {wrapper,request}=setup(); await flushPromises()
 await openMembership(wrapper)
 await wrapper.get('select').setValue(club.clubId)
 const button=wrapper.findAll('button').find(b=>b.attributes('aria-label')==='保存 manager 归属')
 await button.trigger('click'); await flushPromises()
 expect(request).toHaveBeenCalledWith('/api/admin/club-managers/9007199254740995/membership',{method:'PUT',body:JSON.stringify({clubId:club.clubId})})
 await wrapper.get('select').setValue(''); await button.trigger('click'); await flushPromises()
 expect(request).toHaveBeenLastCalledWith('/api/admin/club-managers')
 expect(request.mock.calls.some(([url,options])=>options?.body==='{"clubId":null}')).toBe(true)
})
test('multiple managers each have their own club selection and save action',async()=>{
 const managers=[{userId:'11',username:'alice',accountStatus:'ACTIVE',clubId:null},{userId:'12',username:'bob',accountStatus:'ACTIVE',clubId:null}]
 const request=vi.fn(async(url,options)=>{
  if(url==='/api/admin/clubs')return [club]
  if(url==='/api/admin/club-managers')return managers.map(manager=>({...manager}))
  const userId=url.split('/')[4]
  managers.find(manager=>manager.userId===userId).clubId=JSON.parse(options.body).clubId
  return null
 })
 const wrapper=mount(ClubManagement,{props:{request}});await flushPromises();await openMembership(wrapper)
 expect(wrapper.text()).toContain('共 2 位')
 expect(wrapper.findAll('select')).toHaveLength(2)
 await wrapper.get('select[aria-label="alice的社团"]').setValue(club.clubId)
 await wrapper.findAll('button').find(b=>b.attributes('aria-label')==='保存 alice 归属').trigger('click');await flushPromises()
 expect(managers[0].clubId).toBe(club.clubId);expect(managers[1].clubId).toBe(null)
 await wrapper.get('select[aria-label="bob的社团"]').setValue(club.clubId)
 await wrapper.findAll('button').find(b=>b.attributes('aria-label')==='保存 bob 归属').trigger('click');await flushPromises()
 expect(managers.map(manager=>manager.clubId)).toEqual([club.clubId,club.clubId])
 wrapper.unmount()
})
test('surfaces API failure without a success message',async()=>{
 const {wrapper,request}=setup(); await flushPromises(); request.mockRejectedValueOnce(new Error('社团名称已存在'))
 await openCreate(wrapper)
 await wrapper.get('input').setValue('重复'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.get('[role="alert"]').text()).toContain('社团名称已存在'); expect(wrapper.text()).not.toContain('已保存')
})
test('requires disable confirmation and disables editing reserved names',async()=>{
 const request=vi.fn(async()=>[{...club,status:'DISABLED'}]); const wrapper=mount(ClubManagement,{props:{request}}); await flushPromises()
 await rowButton(wrapper,'编辑 棋社').trigger('click')
 expect(wrapper.get('input').attributes('disabled')).toBeDefined(); expect(rowButton(wrapper,'停用 棋社')).toBeUndefined()
})

test('edits an existing club with PUT and confirms before disabling',async()=>{
 const {wrapper,request}=setup(); await flushPromises()
 await rowButton(wrapper,'编辑 棋社').trigger('click')
 await wrapper.get('input').setValue('修改后棋社'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(request).toHaveBeenCalledWith(`/api/admin/clubs/${club.clubId}`,{method:'PUT',body:JSON.stringify({name:'修改后棋社',description:'简介'})})
 const confirm=vi.spyOn(window,'confirm').mockReturnValue(false)
 try {
  expect(wrapper.get('table').text()).toContain('修改后棋社')
  const button=rowButton(wrapper,'停用 修改后棋社')
  await button.trigger('click'); await flushPromises()
  expect(request.mock.calls.some(([url])=>url.endsWith('/disable'))).toBe(false)
  confirm.mockReturnValue(true); await button.trigger('click'); await flushPromises()
  expect(request).toHaveBeenCalledWith(`/api/admin/clubs/${club.clubId}/disable`,{method:'POST'})
  expect(wrapper.get('table').text()).toContain('停用'); expect(rowButton(wrapper,'停用 修改后棋社')).toBeUndefined()
 } finally { confirm.mockRestore() }
})

test('reports committed save separately when refresh fails',async()=>{
 const {wrapper,request}=setup(); await flushPromises()
 request.mockResolvedValueOnce({...club,name:'已保存'}).mockRejectedValueOnce(new Error('离线'))
 await openCreate(wrapper)
 await wrapper.get('input').setValue('已保存'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.get('[role="alert"]').text()).toContain('已保存，但列表刷新失败')
})
test('returning to the list discards an unsaved edit before disabling',async()=>{
 const {wrapper}=setup(); await flushPromises()
 await rowButton(wrapper,'编辑 棋社').trigger('click'); await wrapper.get('input').setValue('未保存的草稿')
 await wrapper.findAll('button').find(b=>b.text().includes('返回社团列表')).trigger('click')
 const confirm=vi.spyOn(window,'confirm').mockReturnValue(true)
 try { await rowButton(wrapper,'停用 棋社').trigger('click'); await flushPromises() } finally { confirm.mockRestore() }
 await rowButton(wrapper,'编辑 棋社').trigger('click')
 expect(wrapper.get('input').element.value).toBe('棋社'); expect(wrapper.get('input').attributes('disabled')).toBeDefined()
 await wrapper.get('textarea').setValue('新简介'); await wrapper.get('form').trigger('submit'); await flushPromises()
 expect(wrapper.get('table').text()).toContain('新简介')
})
test('distinguishes loading, failure and a confirmed empty list',async()=>{
 const wrapper=mount(ClubManagement,{props:{request:()=>new Promise(()=>{})}})
 await nextTick()
 expect(wrapper.text()).toContain('加载中'); expect(wrapper.text()).not.toContain('暂无社团'); wrapper.unmount()
 const failed=mount(ClubManagement,{props:{request:vi.fn().mockRejectedValue(new Error('离线'))}}); await flushPromises()
 expect(failed.text()).toContain('列表加载失败'); expect(failed.text()).not.toContain('暂无社团')
 const empty=mount(ClubManagement,{props:{request:vi.fn().mockResolvedValue([])}}); await flushPromises(); expect(empty.text()).toContain('暂无社团')
})
