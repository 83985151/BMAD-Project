<script setup>
import { formatBeijingMinute } from '../time-display.js'
import { computed, ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ request: { type: Function, required: true }, userId: { type: String, required: true }, initialEventId: { type: String, default: '' } })
const emit = defineEmits(['back'])
const queue = ref([]); const detail = ref(null); const reason = ref(''); const message = ref(''); const busy = ref(false); const loading = ref(false)
const queueError = ref(false); const nextCursor = ref('0'); const hasNext = ref(false); const reasonError = ref(''); const reasonElement = ref(null)
const readError = ref(''); const confirmationElement = ref(null)
const status = value => ({ PUBLISHED: '已发布', CANCELLED: '已取消', PENDING_REVIEW: '待审核', REJECTED: '已驳回' }[value] || '未知状态')
const reasonLength = computed(() => [...reason.value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')].length)
let lastActivity = null
const validId = id => typeof id === 'string' && /^[1-9][0-9]*$/.test(id) && (id.length < 19 || (id.length === 19 && id <= '9223372036854775807'))
const beijing = value => {
  if (!value) return '未提供'
  return formatBeijingMinute(value)
}
async function focusReason() { await nextTick(); reasonElement.value?.focus() }
const after = ref('0'); const confirmation = ref(''); const blocked = ref(false); const verifying = ref(false)
const marker = `event-cancellation:${props.userId}`
let recovery
try { recovery = sessionStorage.getItem(marker); if (recovery && !validId(recovery)) { recovery = null; blocked.value = true; message.value = '恢复标记无效，请选择活动核实，并确认会话存储可用。' } } catch { blocked.value = true; message.value = '无法读取会话存储，请选择活动核实，恢复会话存储后才能提交。' }
if (recovery) { blocked.value = true; message.value = '上次取消结果未知，请先核实活动取消结果。' }
let active = true; let generation = 0; let writer; let reader
async function bounded(url, options = {}, write = false) {
  const controller = new AbortController(); if (write) writer = controller; else reader = controller
  const timer = setTimeout(() => controller.abort(), 15000)
  try { return await Promise.race([props.request(url, { ...options, signal: controller.signal }), new Promise((_, reject) => controller.signal.addEventListener('abort', () => reject(new Error('等待超时，请核实最新结果')), { once: true }))]) }
  finally { clearTimeout(timer); if (write) writer = null; else reader = null }
}
async function load(next = false) {
  if (busy.value || loading.value) return
  const turn = ++generation; loading.value = true; queueError.value = false
  if (next) after.value = nextCursor.value
  else if (!next) after.value = '0'
  try { const rows = await bounded(`/api/admin/event-cancellations?afterId=${after.value}`); if (active && turn === generation) { readError.value = ''; queue.value = rows; hasNext.value = rows.length === 100; nextCursor.value = rows.at(-1)?.eventId || after.value } }
  catch (e) { if (active && turn === generation) { queueError.value = true; readError.value = e.message } }
  finally { if (active && turn === generation) loading.value = false }
}
async function read(id) {
  if (busy.value || loading.value || !validId(id) || (blocked.value && validId(recovery) && recovery !== id)) return
  if (lastActivity !== id) { reason.value = ''; reasonError.value = '' }
  lastActivity = id; detail.value = null
  const turn = ++generation; loading.value = true; confirmation.value = ''; verifying.value = false
  try {
    const latest = await bounded(`/api/admin/event-cancellations/${id}`)
    if (!active || turn !== generation) return
    detail.value = latest; readError.value = ''
    if (blocked.value) { verifying.value = true; message.value = '已读取最新活动及取消结果。请核对后确认，当前原因保留。' }
  } catch (e) { if (active && turn === generation) readError.value = e.message }
  finally { if (active && turn === generation) loading.value = false }
}
function verified() {
  if (!verifying.value) return
  try { sessionStorage.setItem(marker, detail.value.event.eventId); sessionStorage.removeItem(marker) } catch { message.value = '无法清除恢复标记，请启用会话存储后再试。'; return false }
  blocked.value = false; verifying.value = false; recovery = null; message.value = '已核实，请根据当前状态操作。'; return true
}
async function confirm(action) {
  if (busy.value || loading.value || blocked.value || detail.value?.event.lifecycle !== 'PUBLISHED') return
  const text = reason.value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')
  if ([...text].length > 1000 || !text) { reasonError.value = '公开原因去除首尾空白后须为1–1000个Unicode字符。'; focusReason(); return }
  reasonError.value = ''; confirmation.value = action
  await nextTick(); confirmationElement.value?.focus()
}
function returnToReason() { confirmation.value = ''; focusReason() }
async function submit() {
  if (!confirmation.value || blocked.value || busy.value || loading.value) return
  const action = confirmation.value; const id = detail.value.event.eventId; const token = detail.value.cancellationToken
  try { sessionStorage.setItem(marker, id); recovery = id } catch { message.value = '无法保存恢复标记，请启用会话存储后再提交。'; return }
  busy.value = true; confirmation.value = ''; message.value = ''; const turn = ++generation
  try {
    const result = await bounded(`/api/admin/event-cancellations/${id}/${action}`, { method: 'POST', headers: { 'If-Match': token }, body: JSON.stringify({ reason: reason.value }) }, true)
    if (!active || turn !== generation) return
    detail.value = result; blocked.value = true; verifying.value = true
    const cleaned = verified(); const warning = message.value
    message.value = `活动已取消：${status(result.event.lifecycle)}。` + (cleaned ? '' : warning); queue.value = queue.value.filter(e => e.eventId !== id)
  } catch (e) {
    if (!active || turn !== generation) return
    const uncertain = !e.status || e.status >= 500
    blocked.value = uncertain || e.status === 409
    if (!blocked.value) { try { sessionStorage.removeItem(marker) } catch {} }
    reasonError.value = e.fieldErrors?.reason || ''; if (reasonError.value) focusReason()
    message.value = uncertain ? '取消结果未知，可能已提交。请核实活动及取消结果，勿重复提交。' : (e.message || '取消未成功')
  } finally { if (active && turn === generation) busy.value = false }
}
onMounted(async () => { if (validId(props.initialEventId)) await read(props.initialEventId); else await load() })
onBeforeUnmount(() => { active = false; ++generation; reader?.abort(); writer?.abort() })
</script>
<template>
  <section aria-label="活动取消">
    <h2>活动取消</h2>
    <button v-if="initialEventId" type="button" :disabled="busy" @click="emit('back')">返回全局活动</button>
    <template v-else>
    <button :disabled="busy || loading" @click="load(false)">刷新已发布活动</button>
    <button v-if="hasNext" :disabled="busy || loading" @click="load(true)">下一页</button>
    </template>
    <p v-if="loading" role="status">读取中…</p><p v-if="message" role="status">{{ message }}</p>
    <p v-if="readError" role="alert">{{ readError }}</p>
    <p v-if="!initialEventId && !loading && !queueError && !queue.length">当前页暂无已发布活动。</p>
    <div v-if="!initialEventId && queue.length" class="cancellation-table-wrap">
      <table aria-label="已发布活动列表">
        <thead><tr><th scope="col">活动</th><th scope="col">地点</th><th scope="col">活动开始</th><th scope="col">报名截止</th><th scope="col">操作</th></tr></thead>
        <tbody>
          <tr v-for="event in queue" :key="event.eventId">
            <td><strong>{{ event.title }}</strong><small>#{{ event.eventId }}</small></td>
            <td>{{ event.location || '未提供' }}</td>
            <td>{{ beijing(event.startsAt) }}</td>
            <td>{{ beijing(event.deadline) }}</td>
            <td><button :disabled="busy || loading || (blocked && validId(recovery) && recovery !== event.eventId)" @click="read(event.eventId)">查看</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <button v-if="blocked && (validId(recovery) || detail)" :disabled="busy || loading" @click="read(recovery || detail?.event.eventId)">核实最新活动与取消结果</button>
    <article v-if="detail" aria-label="取消详情">
      <header class="cancellation-detail__head"><div><h3>{{ detail.event.title }}</h3><p>{{ detail.clubName || '社团信息未提供' }}</p></div><span class="cancellation-detail__status">状态 {{ status(detail.event.lifecycle) }}</span></header>
      <h4>活动信息</h4>
      <dl class="cancellation-detail__facts">
        <div><dt>活动名称</dt><dd>{{ detail.event.title }}</dd></div>
        <div><dt>所属社团</dt><dd>{{ detail.clubName || '社团信息未提供' }}</dd></div>
        <div><dt>活动地点</dt><dd>{{ detail.event.location || '未提供' }}</dd></div>
        <div><dt>活动容量</dt><dd>{{ detail.event.capacity }} 人</dd></div>
        <div><dt>活动开始</dt><dd>{{ beijing(detail.event.startsAt) }}</dd></div>
        <div><dt>报名截止</dt><dd>{{ beijing(detail.event.deadline) }}</dd></div>
      </dl>
      <div class="cancellation-detail__content"><h4>活动介绍</h4><p>{{ detail.event.content || '未提供' }}</p></div>
      <div v-if="detail.cancellation" class="cancellation-detail__content"><h4>下架记录</h4><p>{{ detail.cancellation.publicReason }}</p><small>下架时间 {{ beijing(detail.cancellation.cancelledAt) }}</small></div>
      <div v-if="detail.event.lifecycle === 'PUBLISHED'" class="cancellation-detail__form">
      <h4>填写下架原因</h4>
      <p>下架将取消活动，并使现有有效报名及候补失效。原因会向参与者公开。</p>
      <label>公开原因<textarea ref="reasonElement" v-model="reason" :disabled="busy" :aria-invalid="reasonError ? 'true' : undefined" :aria-describedby="reasonError ? 'cancellation-reason-error' : undefined" @input="confirmation = ''; reasonError = ''" /></label>
      <p aria-live="polite" data-testid="cancellation-reason-length">去除首尾空白后：{{ reasonLength }}/1000 个字符；{{ reasonLength > 1000 ? `超限 ${reasonLength - 1000}` : `剩余 ${1000 - reasonLength}` }} 个字符。</p>
      <p v-if="reasonError" id="cancellation-reason-error" role="alert">{{ reasonError }}</p>
      </div>
      <button v-if="verifying" @click="verified">已核对当前活动与取消结果</button>
      <div v-if="detail.event.lifecycle === 'PUBLISHED'" class="cancellation-detail__actions">
        <button v-if="!confirmation" :disabled="busy || blocked || loading" @click="confirm('cancel')">下架并取消活动</button>
        <div v-else role="group" aria-labelledby="cancellation-confirmation-title" aria-describedby="cancellation-confirmation-impact"><h4 id="cancellation-confirmation-title">确认永久取消此活动？</h4><p id="cancellation-confirmation-impact">全部当前有效、已转正和候补报名将因活动取消失效，不再递补，不能恢复参与。公开原因将向本人历史展示。</p><div class="cancellation-detail__confirm-buttons"><button ref="confirmationElement" :disabled="busy" @click="submit">下架活动</button><button type="button" :disabled="busy" @click="returnToReason">返回修改</button></div></div>
      </div>
    </article>
  </section>
</template>

<style scoped>
section {
  overflow-wrap: anywhere;
  min-width: 0;
}
button, textarea {
  box-sizing: border-box;
  max-width: 100%;
}
.cancellation-table-wrap { overflow-x: auto; margin-top: 20px; }
.cancellation-table-wrap table { width: 100%; min-width: 680px; border-collapse: collapse; }
.cancellation-table-wrap th { text-align: left; }
.cancellation-table-wrap th, .cancellation-table-wrap td { padding: 14px 16px; border-bottom: 1px solid #e3eaf5; }
.cancellation-table-wrap td strong { display: block; }
.cancellation-table-wrap td small { display: block; margin-top: 4px; color: #8190ab; }
.cancellation-table-wrap td button { min-width: 72px; }
.cancellation-detail__head { display:flex;justify-content:space-between;align-items:start;gap:20px;border-bottom:1px solid #e3eaf5;padding-bottom:18px;margin-bottom:22px }
.cancellation-detail__head h3 { margin:0 0 4px;font-size:1.3rem }
.cancellation-detail__head p { margin:0;color:#6d7d98 }
.cancellation-detail__status { white-space:nowrap;border-radius:999px;background:#e8f8ef;color:#137345;padding:5px 11px;font-weight:700 }
.cancellation-detail__facts { display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:20px 28px;margin:16px 0 24px }
.cancellation-detail__facts dt { color:#71819b;font-size:.85rem;margin-bottom:5px }
.cancellation-detail__facts dd { margin:0;font-weight:650;overflow-wrap:anywhere }
.cancellation-detail__content,.cancellation-detail__form { border-top:1px solid #e3eaf5;padding-top:20px;margin-top:24px }
.cancellation-detail__content p { white-space:pre-wrap }
.cancellation-detail__content small { color:#71819b }
.cancellation-detail__form textarea { display:block;width:100%;min-height:120px;margin-top:8px }
.cancellation-detail__actions{margin-top:20px}
.cancellation-detail__actions h4{margin:0 0 8px}
.cancellation-detail__confirm-buttons{display:flex;flex-wrap:wrap;gap:10px;margin-top:16px}
.cancellation-detail__confirm-buttons button+button{background:#eef3fc;color:#2449c5}
@media(max-width:700px) { .cancellation-detail__facts { grid-template-columns:repeat(2,minmax(0,1fr)) } }
@media(max-width:450px) { .cancellation-detail__facts { grid-template-columns:1fr } .cancellation-detail__head { flex-direction:column } }
</style>
