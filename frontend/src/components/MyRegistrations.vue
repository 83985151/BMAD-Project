<script setup>
import { ref, watch, onBeforeUnmount } from 'vue'
import StudentCancellation from './StudentCancellation.vue'
import { authContextOf, validAuthContext } from '../auth-context.js'
const props = defineProps({ userId: { type: String, required: true }, request: { type: Function, required: true } })
const emit = defineEmits(['identity-changed'])
const result = ref(null), busy = ref(false), error = ref(''), blocked = ref(false)
const selected = ref(null), state = ref(''), page = ref(0), historyPage = ref(0)
let generation = 0, active = true, controller
const labels = { EFFECTIVE: '有效报名', PROMOTED: '已转正（有效占额）', WAITLISTED: '候补中', ADMIN_CANCELLED: '管理员取消', CANCELLED: '已主动取消', EVENT_INVALIDATED: '因活动取消而失效' }
const lifecycleLabels = { PUBLISHED: '已发布', PENDING_REVIEW: '待审核', REJECTED: '未通过审核', CANCELLED: '已取消' }
const actions = { REGISTER: '首次报名', REAPPLY: '重新报名', PROMOTE: '候补转正', ADMIN_CANCEL: '管理员取消', STUDENT_CANCEL: '本人取消', EVENT_CANCEL: '活动取消' }
function time(value) { return value ? new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium', hourCycle: 'h23' }).format(new Date(value)) : '未记录' }
function clearAccount() {
  generation++; controller?.abort(); result.value = null; busy.value = false; blocked.value = true
  error.value = '登录身份已变化，请重新登录并进入我的报名。'
  try { for (const key of Object.keys(sessionStorage)) if (key.startsWith(`registration:${props.userId}:`)) sessionStorage.removeItem(key) } catch {}
  emit('identity-changed')
}
async function load() {
  if (blocked.value) return
  controller?.abort(); controller = new AbortController()
  const signal = controller.signal, turn = ++generation, owner = props.userId
  const valid = () => active && turn === generation && props.userId === owner
  const matches = me => String(me?.userId) === owner && me?.role === 'STUDENT'
  busy.value = true; result.value = null; error.value = ''
  try {
    const before = await props.request('/api/auth/me', { signal })
    if (!valid()) return
    const expectedContext = authContextOf(before)
    if (!matches(before) || !validAuthContext(expectedContext)) { clearAccount(); return }
    const params = selected.value ? new URLSearchParams({ historyPage: String(historyPage.value), historySize: '20' }) : new URLSearchParams({ page: String(page.value), size: '20' })
    if (!selected.value && state.value) params.set('participationState', state.value)
    const url = selected.value ? `/api/registrations/me/${selected.value}?${params}` : `/api/registrations/me?${params}`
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
function open(id) { selected.value = id; historyPage.value = 0; load() }
function back() { selected.value = null; load() }
function filter() { page.value = 0; load() }
function refresh() { if (selected.value) historyPage.value = 0; else page.value = 0; load() }
function move(delta) { if (selected.value) historyPage.value += delta; else page.value += delta; load() }
watch(() => props.userId, () => { generation++; controller?.abort(); result.value = null; selected.value = null; page.value = 0; historyPage.value = 0; blocked.value = false; load() })
function revalidate() { if (active && !blocked.value && document.visibilityState !== 'hidden') load() }
window.addEventListener('focus', revalidate)
document.addEventListener('visibilitychange', revalidate)
load()
onBeforeUnmount(() => { active = false; generation++; controller?.abort(); window.removeEventListener('focus', revalidate); document.removeEventListener('visibilitychange', revalidate) })
defineExpose({ load })
</script>

<template>
<section aria-labelledby="my-registrations-title">
  <h2 id="my-registrations-title">{{selected ? '本人报名详情与轮次历史' : '我的报名'}}</h2>
  <button v-if="selected" type="button" @click="back" :disabled="blocked">返回我的报名</button>
  <label v-else>参与状态<select v-model="state" @change="filter" :disabled="blocked"><option value="">全部状态</option><option v-for="(label,value) in labels" :key="value" :value="value">{{label}}</option></select></label>
  <button type="button" @click="refresh" :disabled="blocked">刷新结果</button>
  <p v-if="busy" role="status">正在读取本人报名…</p>
  <p v-else-if="error" role="alert">{{error}}</p>
  <button v-if="error && !blocked" type="button" @click="load">重试读取</button>
  <template v-if="result && !busy && !error">
    <template v-if="!selected">
      <p v-if="!result.items.length" role="status">{{result.totalElements ? '当前页已无记录，请刷新返回第一页。' : '当前没有符合条件的报名记录。'}}</p>
      <p v-else>共 {{result.totalElements}} 条当前报名记录；每个活动只显示最新轮次。</p>
      <article v-for="item in result.items" :key="item.registrationId">
        <h3>{{item.eventTitle || '活动信息未记录'}}</h3><p>{{item.clubName}}</p><p>开始：{{time(item.startsAt)}}；截止：{{time(item.deadline)}}（北京时间）</p><p>{{lifecycleLabels[item.eventLifecycle] || '状态未知'}} · {{item.registrationClosed ? '报名已关闭' : '报名未手动关闭'}}</p>
        <p>{{labels[item.participationState]}} · 第 {{item.round}} 轮</p>
        <p v-if="item.waitlistPosition != null">当前候补位置 {{item.waitlistPosition}}（读取时快照）</p>
        <p v-if="item.eventLifecycle === 'CANCELLED'">活动已取消：{{item.publicCancellationReason}}</p>
        <p>本轮报名：{{time(item.registeredAt)}}（北京时间）</p>
        <button type="button" @click="open(item.registrationId)">查看本人详情与历史</button>
      </article>
    </template>
    <template v-else>
      <h3>{{result.current.eventTitle || '活动信息未记录'}}</h3>
      <p>{{result.activity.clubName}} · {{result.activity.location || '地点未记录'}}</p>
      <p>开始：{{time(result.activity.startsAt)}}；截止：{{time(result.activity.deadline)}}（北京时间）</p>
      <p>活动：{{lifecycleLabels[result.activity.eventLifecycle] || '状态未知'}} · {{result.activity.registrationClosed ? '报名已关闭' : '报名未手动关闭'}}</p>
      <p>当前：{{labels[result.current.participationState]}} · 第 {{result.current.round}} 轮 · 版本 {{result.current.version}}</p>
      <p>本轮报名：{{time(result.current.registeredAt)}}（北京时间）</p>
      <p v-if="result.current.waitlistPosition != null">当前候补位置 {{result.current.waitlistPosition}}（读取时快照）</p>
      <p v-if="result.activity.publicCancellationReason">活动公开取消原因：{{result.activity.publicCancellationReason}}</p>
      <StudentCancellation :event-id="result.current.eventId" :user-id="userId" :request="request" :current="result.current" @changed="value => value === null ? clearAccount() : load()" />
      <h3>轮次历史（历史状态不计入当前名额）</h3>
      <p v-if="!result.history.items.length">没有保留的历史记录。</p>
      <article v-for="entry in result.history.items" :key="entry.historyId">
        <h4>第 {{entry.round}} 轮 · {{actions[entry.action]}}</h4>
        <p>{{entry.fromState ? labels[entry.fromState] : '无记录'}} → {{labels[entry.toState]}} · 版本 {{entry.versionAfter}} · {{time(entry.occurredAt)}}（北京时间）</p>
        <p v-if="entry.activityCancellationReason">活动公开取消原因：{{entry.activityCancellationReason}}</p>
        <p v-if="entry.ownCancellationReason">本人取消原因：{{entry.ownCancellationReason}}</p>
      </article>
    </template>
    <nav v-if="(selected ? result.history.totalPages : result.totalPages) > 1" :aria-label="selected ? '历史分页' : '报名分页'">
      <button type="button" :disabled="(selected ? historyPage : page) === 0" @click="move(-1)">上一页</button>
      <span>第 {{(selected ? historyPage : page)+1}} / {{selected ? result.history.totalPages : result.totalPages}} 页</span>
      <button type="button" :disabled="(selected ? historyPage+1 >= result.history.totalPages : page+1 >= result.totalPages)" @click="move(1)">下一页</button>
    </nav>
  </template>
</section>
</template>
