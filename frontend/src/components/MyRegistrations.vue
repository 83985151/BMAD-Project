<script setup>
import { formatBeijingMinute } from '../time-display.js'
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
function time(value) { return value ? formatBeijingMinute(value) : '未记录' }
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
<section class="my-registrations" aria-labelledby="my-registrations-title">
  <div class="my-registrations__header">
    <div><h2 id="my-registrations-title">{{selected ? '报名详情' : '我的报名'}}</h2><p>{{selected ? '查看当前参与结果与报名记录' : '按活动查看你的最新报名结果'}}</p></div>
    <button v-if="selected" class="my-registrations__secondary" type="button" @click="back" :disabled="blocked">返回我的报名</button>
  </div>
  <div class="my-registrations__toolbar">
    <label v-if="!selected">参与状态<select v-model="state" @change="filter" :disabled="blocked"><option value="">全部状态</option><option v-for="(label,value) in labels" :key="value" :value="value">{{label}}</option></select></label>
    <button class="my-registrations__secondary" type="button" @click="refresh" :disabled="blocked">刷新结果</button>
  </div>
  <p v-if="busy" role="status">正在读取本人报名…</p>
  <p v-else-if="error" role="alert">{{error}}</p>
  <button v-if="error && !blocked" type="button" @click="load">重试读取</button>
  <template v-if="result && !busy && !error">
    <template v-if="!selected">
      <p v-if="!result.items.length" role="status">{{result.totalElements ? '当前页已无记录，请刷新返回第一页。' : '当前没有符合条件的报名记录。'}}</p>
      <p v-else class="my-registrations__count">共 {{result.totalElements}} 条报名记录</p>
      <div v-if="result.items.length" class="my-registrations__table-wrap"><table>
        <thead><tr><th scope="col">活动</th><th scope="col">报名时间</th><th scope="col">参与状态</th><th scope="col">操作</th></tr></thead>
        <tbody><tr v-for="item in result.items" :key="item.registrationId">
          <td><strong>{{item.eventTitle || '活动信息未记录'}}</strong><small>{{item.clubName || '社团信息未记录'}} · {{time(item.startsAt)}} 开始</small><small v-if="item.eventLifecycle === 'CANCELLED'">活动已取消：{{item.publicCancellationReason || '原因未提供'}}</small></td>
          <td>{{time(item.registeredAt)}}</td>
          <td><span class="my-registrations__status" :class="{'my-registrations__status--active':['EFFECTIVE','PROMOTED'].includes(item.participationState),'my-registrations__status--waiting':item.participationState==='WAITLISTED'}">{{labels[item.participationState] || '状态未知'}}</span><small v-if="item.waitlistPosition != null">当前候补位置 {{item.waitlistPosition}}</small></td>
          <td><button type="button" class="my-registrations__secondary" @click="open(item.registrationId)">查看本人详情与历史</button></td>
        </tr></tbody>
      </table></div>
    </template>
    <template v-else>
      <div class="my-registrations__detail-head"><div><h3>{{result.current.eventTitle || '活动信息未记录'}}</h3><p>{{result.activity.clubName || '社团信息未记录'}}</p></div><span class="my-registrations__status" :class="{'my-registrations__status--active':['EFFECTIVE','PROMOTED'].includes(result.current.participationState),'my-registrations__status--waiting':result.current.participationState==='WAITLISTED'}">{{labels[result.current.participationState] || '状态未知'}}</span></div>
      <section class="my-registrations__section"><h3>当前报名</h3>
        <dl class="my-registrations__facts"><div><dt>报名时间</dt><dd>{{time(result.current.registeredAt)}}</dd></div><div><dt>报名轮次</dt><dd>第 {{result.current.round}} 轮</dd></div><div v-if="result.current.waitlistPosition != null"><dt>候补位置</dt><dd>第 {{result.current.waitlistPosition}} 位</dd></div></dl>
        <p v-if="result.activity.publicCancellationReason" class="my-registrations__notice">活动已取消：{{result.activity.publicCancellationReason}}</p>
        <StudentCancellation :event-id="result.current.eventId" :user-id="userId" :request="request" :current="result.current" @changed="value => value === null ? clearAccount() : load()" />
      </section>
      <section class="my-registrations__section"><h3>活动信息</h3><dl class="my-registrations__facts"><div><dt>地点</dt><dd>{{result.activity.location || '地点未记录'}}</dd></div><div><dt>活动开始</dt><dd>{{time(result.activity.startsAt)}}</dd></div><div><dt>报名截止</dt><dd>{{time(result.activity.deadline)}}</dd></div><div><dt>活动状态</dt><dd>{{lifecycleLabels[result.activity.eventLifecycle] || '状态未知'}}</dd></div></dl></section>
      <section class="my-registrations__section"><h3>轮次历史</h3><p class="my-registrations__hint">历史状态不计入当前名额。</p>
        <p v-if="!result.history.items.length">没有保留的历史记录。</p>
        <ol v-else class="my-registrations__history"><li v-for="entry in result.history.items" :key="entry.historyId"><div><strong>第 {{entry.round}} 轮 · {{actions[entry.action] || '状态更新'}}</strong><time>{{time(entry.occurredAt)}}</time></div><p>{{entry.fromState ? labels[entry.fromState] : '未报名'}} → {{labels[entry.toState] || '状态未知'}}</p><p v-if="entry.activityCancellationReason">活动取消原因：{{entry.activityCancellationReason}}</p><p v-if="entry.ownCancellationReason">本人取消原因：{{entry.ownCancellationReason}}</p></li></ol>
      </section>
    </template>
    <nav class="my-registrations__pagination" v-if="(selected ? result.history.totalPages : result.totalPages) > 1" :aria-label="selected ? '历史分页' : '报名分页'">
      <button type="button" :disabled="(selected ? historyPage : page) === 0" @click="move(-1)">上一页</button>
      <span>第 {{(selected ? historyPage : page)+1}} / {{selected ? result.history.totalPages : result.totalPages}} 页</span>
      <button type="button" :disabled="(selected ? historyPage+1 >= result.history.totalPages : page+1 >= result.totalPages)" @click="move(1)">下一页</button>
    </nav>
  </template>
</section>
</template>

<style scoped>
.my-registrations__header,.my-registrations__toolbar,.my-registrations__detail-head{display:flex;align-items:center;justify-content:space-between;gap:16px;flex-wrap:wrap}
.my-registrations__header{padding-bottom:20px;border-bottom:1px solid #e7ecf5}
.my-registrations__header h2{margin:0 0 4px}
.my-registrations__header p,.my-registrations__detail-head p{margin:0;color:#71819b}
.my-registrations__toolbar{justify-content:flex-start;margin:20px 0;align-items:end}
.my-registrations__toolbar label{width:min(100%,280px)}
.my-registrations__toolbar button{min-height:44px}
.my-registrations__secondary{background:#eef3fc;color:#2449c5;box-shadow:none;white-space:nowrap}
.my-registrations__secondary:hover:not(:disabled){background:#e1eaff}
.my-registrations__count{color:#64748d;margin:8px 0 12px}
.my-registrations__table-wrap{overflow-x:auto}
.my-registrations__table-wrap table{min-width:720px;margin:0}
.my-registrations__table-wrap td strong,.my-registrations__table-wrap td small,.my-registrations__table-wrap td .my-registrations__status+small{display:block}
.my-registrations__table-wrap td small{color:#71819b;margin-top:4px}
.my-registrations__status{display:inline-flex;padding:5px 11px;border-radius:999px;background:#f0f2f6;color:#53637c;font-size:.82rem;font-weight:700;white-space:nowrap}
.my-registrations__status--active{background:#e7f7ee;color:#137345}
.my-registrations__status--waiting{background:#fff3dc;color:#995c10}
.my-registrations__detail-head{align-items:start;padding:4px 0 22px}
.my-registrations__detail-head h3{font-size:1.3rem;margin:0 0 5px}
.my-registrations .my-registrations__section{border-top:1px solid #e7ecf5;margin:0;padding:22px 0 0}
.my-registrations .my-registrations__section+.my-registrations__section{margin-top:22px}
.my-registrations__section h3{margin:0 0 16px}
.my-registrations__facts{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:18px 24px;margin:0 0 20px}
.my-registrations__facts div{min-width:0}
.my-registrations__facts dt{font-size:.83rem;color:#71819b}
.my-registrations__facts dd{margin:4px 0 0;font-weight:650;overflow-wrap:anywhere}
.my-registrations__notice{background:#fff4e5;border-radius:9px;padding:12px 15px}
.my-registrations .my-registrations__section :deep(section[aria-label="取消本人报名"]){border:0;margin:0;padding:0}
.my-registrations .my-registrations__section :deep(section[aria-label="取消本人报名"] button+button){margin-left:10px}
.my-registrations__hint{color:#71819b;font-size:.85rem;margin:0 0 12px}
.my-registrations .my-registrations__history{list-style:none;padding:0;margin:0 0 12px}
.my-registrations .my-registrations__history li{border-bottom:1px solid #e7ecf5;padding:14px 0;margin:0}
.my-registrations__history li:last-child{border-bottom:0}
.my-registrations__history li>div{display:flex;justify-content:space-between;gap:12px;flex-wrap:wrap}
.my-registrations__history time{color:#71819b;font-size:.87rem}
.my-registrations__history p{margin:5px 0 0;color:#53647e}
.my-registrations__pagination{justify-content:flex-end}
@media(max-width:700px){.my-registrations__facts{grid-template-columns:repeat(2,minmax(0,1fr))}.my-registrations__toolbar label{flex:1 1 220px}.my-registrations__toolbar button{flex:0 0 auto}}
</style>
