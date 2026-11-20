<script setup>
import { ref, onMounted } from 'vue'
import { readWorkbookResponse } from './workbook-download.js'
import ClubManagement from './components/ClubManagement.vue'
import EventCreation from './components/EventCreation.vue'
import EventReview from './components/EventReview.vue'
import StudentEventBrowser from './components/StudentEventBrowser.vue'
import EventCancellation from './components/EventCancellation.vue'
import AdminGlobalEvents from './components/AdminGlobalEvents.vue'
import MyRegistrations from './components/MyRegistrations.vue'
import { withAuthContext, isAuthContextRead, validAuthContext } from './auth-context.js'
import { authFailureMessage, shouldClearIdentity } from './auth-feedback.js'
const studentSection = ref('events'); const adminSection = ref('clubs'); const cancellationEventId = ref(''); const requestGeneration = ref(0)
function openCancellation(eventId) { cancellationEventId.value = String(eventId); adminSection.value = 'cancellation' }
function openCancellationTab() { if (adminSection.value === 'cancellation') return; cancellationEventId.value = ''; adminSection.value = 'cancellation' }
function registrationIdentityChanged() { clearClientSession(); error.value = '登录身份已变化，请重新登录。' }
const username = ref(''); const password = ref(''); const identity = ref(null); const authContext = ref(null)
const error = ref(''); const busy = ref(false); const logoutBusy = ref(false); let csrf = ''
const roleLabels = { STUDENT:'学生', CLUB_MANAGER:'社团负责人', ADMIN:'系统管理员' }
const roleLabel = role => roleLabels[role] || '未知角色'
const accounts = ref([]); const accountBusy = ref(false)
const sessionRecovery = ref('ready'); let recoveryPending = null
async function recoverSession() {
  if (recoveryPending) return recoveryPending
  sessionRecovery.value = 'recovering'
  recoveryPending = (async () => {
    try {
      const tokenResponse = await fetch('/api/auth/csrf')
      if (!tokenResponse.ok) throw new Error('csrf unavailable')
      const token = (await tokenResponse.json()).token
      if (typeof token !== 'string' || !token) throw new Error('csrf invalid')
      const response = await fetch('/api/auth/logout', { method: 'POST', headers: { 'X-CSRF-TOKEN': token } })
      if (!response.ok && response.status !== 401) throw new Error('logout unconfirmed')
      sessionRecovery.value = 'ready'
      return true
    } catch { sessionRecovery.value = 'unknown'; error.value = '会话状态未知，请先重新确认并撤销会话。'; return false }
    finally { recoveryPending = null }
  })()
  return recoveryPending
}
function clearClientSession() { requestGeneration.value++; studentSection.value = 'events'; adminSection.value = 'clubs'; cancellationEventId.value = ''; identity.value = null; accounts.value = []; authContext.value = null; csrf = '' }
function requireAdminResponse(response, fallback) { if (response.status === 401) { clearClientSession(); throw new Error(authFailureMessage(401)) } if (!response.ok) throw new Error(fallback) }
async function loadAccounts() { if (identity.value?.role !== 'ADMIN') return; accountBusy.value=true; try { const r=await fetch('/api/admin/accounts'); requireAdminResponse(r,'无法读取账号列表。'); accounts.value=await r.json() } catch(e) { error.value=e.message } finally { accountBusy.value=false } }
async function changeAccountStatus(account) { try { if(!csrf) await loadCsrf(); const target=account.accountStatus==='ACTIVE'?'DISABLED':'ACTIVE'; const r=await fetch(`/api/admin/accounts/${account.userId}/status`,{method:'PATCH',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf},body:JSON.stringify({accountStatus:target})}); if(r.status===401){clearClientSession();throw new Error(authFailureMessage(401))} if(!r.ok){const body=await r.json().catch(()=>({}));throw new Error(body.code||'账号状态更新失败。')} await loadAccounts() } catch(e) { error.value=e.message } }
async function loadCsrf(expectedIdentity = identity.value) { const r = await fetch('/api/auth/csrf'); if (!r.ok) throw new Error('无法获取安全令牌，请稍后重试。'); const token = (await r.json()).token; if (!token) throw new Error('安全令牌响应无效，请稍后重试。'); if (expectedIdentity !== identity.value) throw new Error('身份已切换，请重新读取安全令牌。'); csrf = token }
async function applyMeResponse(response, expectedContext = null, isCurrent = () => true, clearInvalid = clearClientSession) {
  if (!isCurrent() || !response.ok) return false
  const context = response.headers?.get('X-Auth-Context')
  if (!validAuthContext(context) || (expectedContext && context !== expectedContext)) {
    clearInvalid(); throw Object.assign(new Error('登录身份已变化，请重新登录。'), { authContextInvalid: true })
  }
  let body
  try { body = await response.json() } catch (e) { if (isCurrent()) clearInvalid(); throw Object.assign(e, { authContextInvalid: true }) }
  if (!isCurrent()) return false
  if (!body || typeof body !== 'object' || Array.isArray(body) || body.userId == null || !body.role) { if (isCurrent()) clearInvalid(); throw Object.assign(new Error('身份响应无效。'), { authContextInvalid: true }) }
  identity.value = withAuthContext(body, context)
  authContext.value = context
  return true
}
async function loadMe() { if (sessionRecovery.value !== "ready") return false; const generation = requestGeneration.value, capturedIdentity = identity.value, capturedContext = authContext.value; const current = () => requestGeneration.value === generation && identity.value === capturedIdentity && authContext.value === capturedContext; const r = await fetch('/api/auth/me'); if (!current()) return false; if (r.ok) { await applyMeResponse(r, null, current); return true } if (shouldClearIdentity(r.status) && current()) clearClientSession(); throw new Error(authFailureMessage(r.status)) }
async function login() {
  if (sessionRecovery.value !== 'ready' || recoveryPending) return
  let generation = ++requestGeneration.value
  const current = () => requestGeneration.value === generation
  // Own failure cleanup invalidates older reads, while this login still owns its UI completion.
  const clearOwnFailure = () => { if (current()) { clearClientSession(); generation = requestGeneration.value } }
  let postSucceeded = false
  busy.value = true; error.value = ''
  try {
    if (!csrf) await loadCsrf()
    if (!current()) return
    const r = await fetch('/api/auth/login', { method:'POST', headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf}, body:JSON.stringify({username:username.value,password:password.value}) })
    if (!current()) return
    if (!r.ok) throw new Error('用户名或密码错误，或账号已停用。')
    postSucceeded = true
    const me = await fetch('/api/auth/me')
    if (!current()) return
    if (!me.ok) throw new Error('无法确认登录身份，请重新登录。')
    await applyMeResponse(me, null, current, clearOwnFailure)
    if (!current()) return
    password.value = ''; csrf = ''; await loadCsrf(identity.value)
    if (!current()) return
    if (identity.value?.role === 'ADMIN') {
      const response = await fetch('/api/admin/accounts')
      if (!current()) return
      if (!response.ok) throw new Error(authFailureMessage(response.status))
      const rows = await response.json()
      if (!current()) return
      accounts.value = rows
    }
  } catch(e) {
    if (current()) {
      if (postSucceeded) { clearOwnFailure(); await recoverSession() }
      if (current() && sessionRecovery.value === 'ready') error.value = e.message || '无法确认登录身份，请重试。'
    }
  } finally { if (current()) busy.value = false }
}
async function logout() { if (recoveryPending || sessionRecovery.value !== 'ready') return; requestGeneration.value++;  if (logoutBusy.value) return; logoutBusy.value = true; error.value = ''; try { if (!csrf) await loadCsrf(); const r = await fetch('/api/auth/logout', { method:'POST', headers:{'X-CSRF-TOKEN':csrf} }); if (!r.ok) throw new Error('退出登录失败，请稍后重试。'); clearClientSession(); await loadCsrf() } catch(e) { error.value = e.message } finally { logoutBusy.value = false } }
async function clubRequest(url, options = {}) {
  if (sessionRecovery.value !== "ready") throw new Error("会话状态未知，请先撤销会话。")
  const requestIdentity = identity.value
  const ensureIdentity = () => { if (requestIdentity !== identity.value) throw Object.assign(new Error('身份已切换，请重新读取当前账号的数据。'), { status: 409 }) }
  if (options.method && !csrf) await loadCsrf()
  ensureIdentity()
  const { responseType, ...fetchOptions } = options
  const r = await fetch(url, { ...fetchOptions, headers: { ...options.headers, 'Content-Type': 'application/json', ...(options.method ? { 'X-CSRF-TOKEN': csrf } : {}) } })
  ensureIdentity()
  if (!r.ok) {
    let body = {}; try { body = await r.json() } catch {}
    ensureIdentity()
    if (r.status === 401) {
      clearClientSession(); error.value = authFailureMessage(401)
      throw Object.assign(new Error(error.value), { status: 401 })
    }
    if (r.status === 403) {
      const syncGeneration = requestGeneration.value, syncIdentity = requestIdentity, syncContext = authContext.value
      const current = () => requestGeneration.value === syncGeneration && identity.value === syncIdentity && authContext.value === syncContext
      if (!current()) throw Object.assign(new Error('身份已变化，请重新读取。'), { status: 409 })
      const me = await fetch('/api/auth/me')
      if (!current()) throw Object.assign(new Error('身份已变化，请重新读取。'), { status: 409 })
      if (me.status === 401) {
        clearClientSession(); error.value = authFailureMessage(401)
        throw Object.assign(new Error(error.value), { status: 401 })
      }
      if (me.ok) {
        await applyMeResponse(me, syncContext, current)
        if (requestGeneration.value !== syncGeneration) throw Object.assign(new Error('身份已变化，请重新读取。'), { status: 409 })
        csrf = ''; await loadCsrf(identity.value)
        if (requestGeneration.value !== syncGeneration) throw Object.assign(new Error('身份已变化，请重新读取。'), { status: 409 })
      }
      throw Object.assign(new Error(body.message || authFailureMessage(403)), { status: 403 })
    }
    const failure = new Error(body.message || (identity.value?.role === 'ADMIN' ? '社团操作失败，请稍后重试。' : '活动操作失败，请检查输入或稍后重试。')); failure.status = r.status; failure.code = body.code; failure.data = body.data; failure.conflicts = body.conflicts; failure.fieldErrors = body.fieldErrors || {}; throw failure
  }
  const body = responseType === 'workbook' ? await readWorkbookResponse(r) : (r.status === 204 ? null : await r.json())
  ensureIdentity()
  return isAuthContextRead(url, options.method || 'GET') ? withAuthContext(body, r.headers?.get('X-Auth-Context')) : body
}
defineExpose({ clubRequest, loadMe, loadAccounts, changeAccountStatus, identity, accounts })
onMounted(async () => { try { await loadCsrf(); await loadMe() } catch(e) { error.value = e.message || '暂未连接后端，请按 README 启动服务后重试。' } })
</script>

<template>
  <main>
    <p class="eyebrow">社团活动报名与名额管理</p>
    <h1>{{ identity ? '社团活动系统' : '登录' }}</h1>
    <p v-if="error" role="alert" class="unavailable">{{ error }}</p>
    <section v-if="sessionRecovery !== 'ready'" aria-label="会话恢复"><p>会话状态未知；尚未确认退出，请先撤销会话。</p><button :disabled="sessionRecovery === 'recovering'" @click="recoverSession">重新确认并撤销会话</button></section>
    <section v-else-if="!identity" aria-labelledby="login-title">
      <h2 id="login-title">使用项目账号登录</h2>
      <form @submit.prevent="login">
        <label>用户名<input v-model="username" required autocomplete="username" /></label>
        <label>密码<input v-model="password" required type="password" autocomplete="current-password" /></label>
        <button type="submit" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
      </form>
    </section>
    <section v-else aria-labelledby="welcome-title">
      <h2 id="welcome-title">登录成功</h2>
      <p id="account-status" role="status">{{ identity.username }}（{{ roleLabel(identity.role) }}）</p>
      <nav aria-label="当前角色菜单"><a href="#account-status">账号与身份</a><span>当前权限：{{ roleLabel(identity.role) }}</span></nav>
      <section v-if="identity.role === 'ADMIN' && adminSection === 'clubs'" aria-labelledby="accounts-title"><h2 id="accounts-title">账号管理</h2><button type="button" @click="loadAccounts" :disabled="accountBusy">{{ accountBusy ? '刷新中…' : '刷新账号' }}</button><table v-if="accounts.length"><thead><tr><th>用户名</th><th>角色</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="account in accounts" :key="account.userId"><td>{{ account.username }}</td><td>{{ roleLabel(account.role) }}</td><td>{{ account.accountStatus }}</td><td><button type="button" @click="changeAccountStatus(account)">{{ account.accountStatus === 'ACTIVE' ? '停用' : '启用' }}</button></td></tr></tbody></table></section>
      <button type="button" :disabled="logoutBusy" @click="logout">{{ logoutBusy ? '退出中…' : '退出登录' }}</button>
    </section>
    <EventCreation v-if="identity?.role === 'CLUB_MANAGER'" :key="identity.userId" :user-id="identity.userId" :request="clubRequest" @identity-changed="registrationIdentityChanged" />
    <nav v-if="identity?.role === 'ADMIN'" aria-label="管理员功能"><button @click="adminSection='events'" :aria-current="adminSection === 'events' ? 'page' : undefined">全局活动</button><button @click="adminSection='review'" :aria-current="adminSection === 'review' ? 'page' : undefined">活动审核</button><button @click="openCancellationTab" :aria-current="adminSection === 'cancellation' ? 'page' : undefined">活动下架</button><button @click="adminSection='clubs'" :aria-current="adminSection === 'clubs' ? 'page' : undefined">账号与社团</button></nav>
    <AdminGlobalEvents v-if="identity?.role === 'ADMIN' && adminSection === 'events'" :key="identity.userId" :request="clubRequest" @cancel-event="openCancellation" />
    <EventReview v-if="identity?.role === 'ADMIN' && adminSection === 'review'" :key="identity.userId" :user-id="identity.userId" :request="clubRequest" />
    <nav v-if="identity?.role === 'STUDENT'" aria-label="学生功能"><button type="button" @click="studentSection='events'" :aria-current="studentSection === 'events' ? 'page' : undefined">浏览活动</button><button type="button" @click="studentSection='registrations'" :aria-current="studentSection === 'registrations' ? 'page' : undefined">我的报名</button></nav>
    <MyRegistrations v-if="identity?.role === 'STUDENT' && studentSection === 'registrations'" :key="identity.userId" :user-id="String(identity.userId)" :request="clubRequest" @identity-changed="registrationIdentityChanged" />
    <StudentEventBrowser v-if="identity?.role === 'STUDENT' && studentSection === 'events'" :key="identity.userId" :user-id="String(identity.userId)" :request="clubRequest" />
    <EventCancellation v-if="identity?.role === 'ADMIN' && adminSection === 'cancellation'" :key="`${identity.userId}:${cancellationEventId}`" :user-id="identity.userId" :initial-event-id="cancellationEventId" :request="clubRequest" />
    <ClubManagement v-if="identity?.role === 'ADMIN' && adminSection === 'clubs'" :request="clubRequest" />
    <p class="note">当前页面不会使用模拟名额或伪造登录结果代替业务功能。</p>
  </main>
</template>






