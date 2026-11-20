// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import App from './App.vue'

const response=(status,body={})=>({ok:status>=200&&status<300,status,headers:new Headers({'X-Auth-Context':'a'.repeat(43)}),json:async()=>body})
afterEach(()=>vi.unstubAllGlobals())

test('administrator opens the audit page and loads its records',async()=>{
 const requested=[]
 vi.stubGlobal('fetch',vi.fn(async url=>{
  requested.push(url)
  if(url==='/api/auth/csrf')return response(200,{token:'token'})
  if(url==='/api/auth/me')return response(200,{userId:'7',username:'admin',role:'ADMIN'})
  if(url==='/api/admin/accounts')return response(200,[])
  if(url.startsWith('/api/admin/audit-records?'))return response(200,{records:[],nextCursor:null})
  return response(200,[])
 }))
 const wrapper=mount(App);await flushPromises()
 const auditButton=wrapper.findAll('button').find(button=>button.text()==='操作记录')
 await auditButton.trigger('click');await flushPromises()
 expect(wrapper.find('[aria-label="管理员操作记录"]').exists()).toBe(true)
 expect(requested.some(url=>url.startsWith('/api/admin/audit-records?'))).toBe(true)
 wrapper.unmount()
})
