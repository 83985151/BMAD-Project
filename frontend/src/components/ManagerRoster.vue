<script setup>
import { formatBeijingMinute } from '../time-display.js'
import { ref, watch, onBeforeUnmount } from 'vue'

import { saveWorkbook } from '../workbook-download.js'
import { authContextOf, validAuthContext } from '../auth-context.js'
const props = defineProps({ eventId: { type: String, required: true }, userId: { type: String, required: true }, request: { type: Function, required: true } })
const emit = defineEmits(['identity-changed'])
const result = ref(null), busy = ref(false), error = ref(''), blocked = ref(false)
const state = ref('EFFECTIVE'), page = ref(0)
const downloadBusy = ref(false), downloadError = ref(''), downloadStatus = ref('')
let downloadGeneration = 0, downloadController
let generation = 0, active = true, controller
function cancelDownload() { downloadGeneration++; downloadController?.abort(); downloadBusy.value = false; downloadError.value = ''; downloadStatus.value = '' }
const labels = { EFFECTIVE: '有效报名', PROMOTED: '已转正（有效占额）', WAITLISTED: '候补中', ADMIN_CANCELLED: '管理员取消', CANCELLED: '已主动取消', EVENT_INVALIDATED: '因活动取消而失效' }
const lifecycleLabels = { PUBLISHED: '已发布', PENDING_REVIEW: '待审核', REJECTED: '未通过审核', CANCELLED: '已取消' }
const actions = { REGISTER: '首次报名', REAPPLY: '重新报名', PROMOTE: '候补转正', ADMIN_CANCEL: '管理员取消', STUDENT_CANCEL: '本人取消', EVENT_CANCEL: '活动取消' }
function time(value) { return value ? formatBeijingMinute(value) : '未记录' }
function clearAccount() {
  cancelDownload(); generation++; controller?.abort(); result.value = null; busy.value = false; blocked.value = true
  error.value = '登录身份已变化，请重新登录并进入报名名单。'
  try { for (const key of Object.keys(sessionStorage)) if (key.startsWith(`registration:${props.userId}:`)) sessionStorage.removeItem(key) } catch {}
  emit('identity-changed')
}
async function load() {
  if (blocked.value) return
  controller?.abort(); controller = new AbortController()
  const signal = controller.signal, turn = ++generation, owner = props.userId, event = props.eventId
  const valid = () => active && turn === generation && props.userId === owner && props.eventId === event
  const matches = me => String(me?.userId) === owner && me?.role === 'CLUB_MANAGER'
  busy.value = true; result.value = null; error.value = ''
  try {
    const before = await props.request('/api/auth/me', { signal })
    if (!valid()) return
    const expectedContext = authContextOf(before)
    if (!matches(before) || !validAuthContext(expectedContext)) { clearAccount(); return }
    const params = new URLSearchParams({ view: state.value, page: String(page.value), size: '20' })
    const url = `/api/manager/events/${props.eventId}/registrations?${params}`
    const response = await props.request(url, { signal })
    if (!valid()) return
    if (authContextOf(response) !== expectedContext) { clearAccount(); return }
    const after = await props.request('/api/auth/me', { signal })
    if (!valid()) return
    if (!matches(after) || String(before.userId) !== String(after.userId) || authContextOf(after) !== expectedContext) { clearAccount(); return }
    result.value = response.data
  } catch (e) {
    if (!valid()) return
    if (e.status === 401 || e.authContextInvalid) { clearAccount(); return }
    result.value = null
    error.value = e.status === 404 ? '记录不存在或不可访问。' : (e.message || '报名记录加载失败，请重试。')
  } finally { if (valid()) busy.value = false }
}
async function download() {
  if (blocked.value || downloadBusy.value) return
  downloadController = new AbortController()
  const signal = downloadController.signal, turn = ++downloadGeneration, owner = props.userId, event = props.eventId
  const valid = () => active && !blocked.value && turn === downloadGeneration && props.userId === owner && props.eventId === event
  const matches = me => String(me?.userId) === owner && me?.role === 'CLUB_MANAGER'
  downloadBusy.value = true; downloadError.value = ''; downloadStatus.value = ''
  try {
    const before = await props.request('/api/auth/me', { signal })
    if (!valid()) return
    const context = authContextOf(before)
    if (!matches(before) || !validAuthContext(context)) { clearAccount(); return }
    const file = await props.request(`/api/manager/events/${event}/registrations/export`, { signal, responseType: 'workbook' })
    if (!valid()) return
    if (authContextOf(file) !== context) { clearAccount(); return }
    const after = await props.request('/api/auth/me', { signal })
    if (!valid()) return
    if (!matches(after) || authContextOf(after) !== context) { clearAccount(); return }
    saveWorkbook(file)
    downloadStatus.value = '已开始保存 Excel 文件；若浏览器报告下载失败，请手动重试。'
  } catch (e) {
    if (!valid()) return
    if (e.status === 401 || e.authContextInvalid) { clearAccount(); return }
    if (e.status === 404) { result.value = null; downloadError.value = '记录不存在或不可访问。' }
    else if (e.status === 403) downloadError.value = '没有下载权限。'
    else downloadError.value = 'Excel 下载失败，请手动重试。'
  } finally { if (valid()) downloadBusy.value = false }
}
function filter() { page.value = 0; load() }
function refresh() { page.value = 0; load() }
function move(delta) { page.value += delta; load() }
watch(() => [props.userId, props.eventId], () => { cancelDownload(); generation++; controller?.abort(); result.value = null; page.value = 0; state.value = 'EFFECTIVE'; blocked.value = false; load() })
function revalidate() { if (active && !blocked.value && document.visibilityState !== 'hidden') load() }
window.addEventListener('focus', revalidate)
document.addEventListener('visibilitychange', revalidate)
load()
onBeforeUnmount(() => { active = false; cancelDownload(); generation++; controller?.abort(); window.removeEventListener('focus', revalidate); document.removeEventListener('visibilitychange', revalidate) })
defineExpose({ load })
</script>

<template>
<section class="manager-roster" aria-label="负责人报名名单">
  <div class="manager-roster__heading"><div><h2>活动报名名单</h2><p>按当前有效、候补和历史分别查看。</p></div><button type="button" :disabled="blocked || downloadBusy" @click="download">{{downloadBusy ? '正在生成 Excel…' : '下载完整Excel名单'}}</button></div>
  <p class="manager-roster__export-note">Excel 包含有效、候补及全部历史，不受当前视图或分页限制。</p>
  <div class="manager-roster__toolbar"><label>名单视图<select v-model="state" @change="filter" :disabled="blocked"><option value="EFFECTIVE">当前有效（含已转正）</option><option value="WAITLISTED">当前候补</option><option value="HISTORY">历史变更</option></select></label><button type="button" class="manager-events__secondary" @click="refresh" :disabled="blocked">刷新名单</button></div>
  <p v-if="downloadError" role="alert">{{downloadError}}</p><p v-if="downloadStatus" role="status">{{downloadStatus}}</p>
  <p v-if="busy" role="status">正在读取名单…</p><p v-else-if="error" role="alert">{{error}}</p>
  <button v-if="error && !blocked" type="button" @click="load">重试读取</button>
  <template v-if="result && !busy && !error">
    <div class="manager-roster__activity"><div><h3>{{result.activity.title || '当前活动'}}</h3><p>{{lifecycleLabels[result.activity.lifecycle]}} · {{result.activity.registrationClosed ? '报名已关闭' : '报名未手动关闭'}} · 容量 {{result.activity.capacity}}</p></div><small>#{{result.activity.eventId || eventId}}</small></div>
    <p v-if="result.activity.lifecycle === 'CANCELLED'" class="manager-roster__notice">活动已取消，原有效及候补参与已失效，历史记录不代表当前参与。</p>
    <p v-if="result.activity.publicCancellationReason" class="manager-roster__notice">活动公开取消原因：{{result.activity.publicCancellationReason}}</p>
    <div class="manager-roster__stats"><div><span>当前有效</span><strong>{{result.summary.effectiveCount}}</strong><small>人</small></div><div><span>当前候补</span><strong>{{result.summary.waitlistedCount}}</strong><small>人</small></div><div><span>{{state === 'HISTORY' ? '历史变更条数' : '当前名单总人数'}}</span><strong>{{result.totalElements}}</strong><small>{{state === 'HISTORY' ? '条' : '人'}}</small></div></div>
    <p class="manager-roster__snapshot">读取时快照：{{time(result.evaluatedAt)}}。翻页重新读取，跨页不冻结名单。历史不计入当前参与人数。</p>
    <p v-if="!result.items.length" class="manager-roster__empty" role="status">{{result.totalElements ? '当前页没有记录，请刷新返回第一页。' : '当前视图没有记录。'}}</p>
    <div v-else class="manager-roster__table-wrap"><table :aria-label="state === 'HISTORY' ? '报名历史变更' : '当前报名名单'">
      <thead><tr><th scope="col">学生账号</th><th scope="col">报名记录</th><th scope="col">{{state === 'HISTORY' ? '变更内容' : '参与状态'}}</th><th scope="col">{{state === 'HISTORY' ? '变更时间' : '本轮报名时间'}}</th></tr></thead>
      <tbody><tr v-for="item in result.items" :key="item.historyId || item.registrationId"><td><strong>学生账号：{{item.studentIdentifier}}</strong><small v-if="state === 'HISTORY' && item.activityCancellationReason">活动公开取消原因：{{item.activityCancellationReason}}</small></td><td>#{{item.registrationId}} · 第 {{item.round}} 轮</td>
        <td v-if="state !== 'HISTORY'">{{labels[item.participationState]}}<small v-if="item.waitlistPosition != null">当前候补位置 {{item.waitlistPosition}}（读取时快照）</small></td>
        <td v-else>{{actions[item.action] || item.action}}：{{labels[item.fromState] || '无记录'}} → {{labels[item.toState]}}<small>版本 {{item.versionAfter}} · {{item.isLatestRound ? '最新轮次（不代表仍有效）' : '历史轮次'}}</small></td>
        <td>{{time(state === 'HISTORY' ? item.occurredAt : item.registeredAt)}}<small v-if="state === 'HISTORY'">本轮报名 {{time(item.roundRegisteredAt)}}</small></td></tr></tbody>
    </table></div>
    <nav v-if="result.totalPages > 0" aria-label="名单分页"><button type="button" class="manager-events__secondary" @click="move(-1)" :disabled="page === 0">上一页</button><span>第 {{page+1}} 页 / {{result.totalPages}} 页</span><button type="button" class="manager-events__secondary" @click="move(1)" :disabled="page+1 >= result.totalPages">下一页</button></nav>
  </template>
</section>
</template>
