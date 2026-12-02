// @vitest-environment jsdom
import { afterEach, describe, expect, test, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import App from './App.vue'
import { authFailureMessage, shouldClearIdentity } from './auth-feedback.js'

test('401 clears stale identity and asks for login', () => {
  expect(shouldClearIdentity(401)).toBe(true)
  expect(authFailureMessage(401)).toMatch(/登录/)
})

test('403 preserves authenticated identity and explains missing permission', () => {
  expect(shouldClearIdentity(403)).toBe(false)
  expect(authFailureMessage(403)).toMatch(/无权/)
})

const response = (status, body = {}) => ({
  ok: status >= 200 && status < 300,
  status,
  headers: new Headers(status >= 200 && status < 300 ? { 'X-Auth-Context': 'a'.repeat(43) } : {}),
  json: async () => body,
})

afterEach(() => vi.restoreAllMocks())

describe('App session feedback', () => {
  test.each([
    ['STUDENT', '学生'],
    ['CLUB_MANAGER', '社团负责人'],
    ['ADMIN', '系统管理员'],
  ])('renders the server role %s as %s', async (role, label) => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(response(200, { token: 'csrf' }))
      .mockResolvedValueOnce(response(200, { userId: '7', username: 'demo', role, accountStatus: 'ACTIVE' })))
    const wrapper = mount(App, { global: { stubs: { EventCancellation: true } } })
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toContain(label)
  })

  test('clears rendered identity after a later 401 response', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(response(200, { token: 'csrf' }))
      .mockResolvedValueOnce(response(200, { userId: '7', username: 'old-user', role: 'STUDENT', accountStatus: 'ACTIVE' }))
      .mockResolvedValueOnce(response(200, { items: [], page: 0, size: 20, totalElements: 0, totalPages: 0, evaluatedAt: '2030-01-01T00:00:00.000Z' }))
      .mockResolvedValueOnce(response(401)))
    const wrapper = mount(App, { global: { stubs: { EventCancellation: true } } })
    await flushPromises()
    expect(wrapper.text()).toContain('old-user')
    await expect(wrapper.vm.loadMe()).rejects.toThrow(/登录/)
    await flushPromises()
    expect(wrapper.text()).not.toContain('old-user')
    expect(wrapper.text()).toContain('使用项目账号登录')
  })

  test('preserves rendered identity after a later 403 response', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(response(200, { token: 'csrf' }))
      .mockResolvedValueOnce(response(200, { userId: '7', username: 'active-user', role: 'CLUB_MANAGER', accountStatus: 'ACTIVE' }))
      .mockResolvedValueOnce(response(200, [])) // manager creation results load
      .mockResolvedValueOnce(response(403)))
    const wrapper = mount(App, { global: { stubs: { EventCancellation: true } } })
    await flushPromises()
    await expect(wrapper.vm.loadMe()).rejects.toThrow(/无权/)
    await flushPromises()
    expect(wrapper.text()).toContain('active-user')
  })

  test('account list 401 clears admin identity and stale rows', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(response(200, { token: 'csrf' }))
      .mockResolvedValueOnce(response(200, { userId: '1', username: 'admin', role: 'ADMIN', accountStatus: 'ACTIVE' }))
      .mockResolvedValueOnce(response(200, [])) // 默认社团管理页读取社团
      .mockResolvedValueOnce(response(200, [])) // 默认社团管理页读取负责人
      .mockResolvedValueOnce(response(200, [{ userId: '2', username: 'student', role: 'STUDENT', accountStatus: 'ACTIVE' }]))
      .mockResolvedValueOnce(response(401)))
    const wrapper = mount(App, { global: { stubs: { EventCancellation: true } } })
    await flushPromises()
    await wrapper.get('nav[aria-label="管理员功能"]').findAll('button').find(button => button.text() === '账号管理').trigger('click')
    await wrapper.vm.loadAccounts()
    await flushPromises()
    expect(wrapper.text()).toContain('student')

    await wrapper.vm.loadAccounts()
    await flushPromises()

    expect(wrapper.text()).toContain('使用项目账号登录')
    expect(wrapper.text()).not.toContain('student')
  })

  test('status update 401 clears admin state without replaying the write', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(response(200, { token: 'csrf' }))
      .mockResolvedValueOnce(response(200, { userId: '1', username: 'admin', role: 'ADMIN', accountStatus: 'ACTIVE' }))
      .mockResolvedValueOnce(response(200, [])) // 默认社团管理页读取社团
      .mockResolvedValueOnce(response(200, [])) // 默认社团管理页读取负责人
      .mockResolvedValueOnce(response(401))
    vi.stubGlobal('fetch', fetchMock)
    const wrapper = mount(App, { global: { stubs: { EventCancellation: true } } })
    await flushPromises()

    await wrapper.vm.changeAccountStatus({ userId: '2', accountStatus: 'ACTIVE' })
    await flushPromises()

    expect(fetchMock).toHaveBeenCalledTimes(5)
    expect(wrapper.text()).toContain('使用项目账号登录')
    expect(wrapper.text()).not.toContain('student')
  })

})
