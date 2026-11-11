<script setup>
import { ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ request: { type: Function, required: true }, userId: { type: String, required: true } })
const queue = ref([]); const detail = ref(null); const opinion = ref(''); const message = ref(''); const busy = ref(false); const loading = ref(false)
const queueError = ref(false); const nextCursor = ref('0'); const hasNext = ref(false); const opinionError = ref(''); const opinionElement = ref(null)
let lastActivity = null
const validId = id => typeof id === 'string' && /^[1-9][0-9]*$/.test(id) && (id.length < 19 || (id.length === 19 && id <= '9223372036854775807'))
const beijing = value => {
  if (!value) return '未提供'
  return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', fractionalSecondDigits: 3, hourCycle: 'h23' }).format(new Date(value)) + '（北京时间）'
}
async function focusOpinion() { await nextTick(); opinionElement.value?.focus() }
const after = ref('0'); const confirmation = ref(''); const blocked = ref(false); const verifying = ref(false)
const marker = `event-review:${props.userId}`
let recovery
try { recovery = sessionStorage.getItem(marker); if (recovery && !validId(recovery)) { recovery = null; blocked.value = true; message.value = '恢复标记无效，请选择活动核实，并确认会话存储可用。' } } catch { blocked.value = true; message.value = '无法读取会话存储，请选择活动核实，恢复会话存储后才能提交。' }
if (recovery) { blocked.value = true; message.value = '上次审核结果未知，请先核实活动处理结果。' }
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
  try { const rows = await bounded(`/api/admin/event-reviews?afterId=${after.value}`); if (active && turn === generation) { queue.value = rows; hasNext.value = rows.length === 100; nextCursor.value = rows.at(-1)?.eventId || after.value } }
  catch (e) { if (active && turn === generation) { queueError.value = true; message.value = e.message } }
  finally { if (active && turn === generation) loading.value = false }
}
async function read(id) {
  if (busy.value || loading.value || !validId(id) || (blocked.value && validId(recovery) && recovery !== id)) return
  if (lastActivity !== id) { opinion.value = ''; opinionError.value = '' }
  lastActivity = id; detail.value = null
  const turn = ++generation; loading.value = true; confirmation.value = ''; verifying.value = false
  try {
    const latest = await bounded(`/api/admin/event-reviews/${id}`)
    if (!active || turn !== generation) return
    detail.value = latest
    if (blocked.value) { verifying.value = true; message.value = '已读取最新活动及审核历史。请核对后确认，当前意见保留。' }
  } catch (e) { if (active && turn === generation) message.value = e.message }
  finally { if (active && turn === generation) loading.value = false }
}
function verified() {
  if (!verifying.value) return
  try { sessionStorage.setItem(marker, detail.value.event.eventId); sessionStorage.removeItem(marker) } catch { message.value = '无法清除恢复标记，请启用会话存储后再试。'; return false }
  blocked.value = false; verifying.value = false; recovery = null; message.value = '已核实，请根据当前状态操作。'; return true
}
function confirm(action) {
  if (busy.value || loading.value || blocked.value || detail.value?.event.lifecycle !== 'PENDING_REVIEW') return
  const text = opinion.value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')
  if ([...text].length > 1000 || (action === 'reject' && !text)) { opinionError.value = '驳回意见必填；处理意见最多1000个Unicode字符。'; focusOpinion(); return }
  opinionError.value = ''; confirmation.value = action
}
async function submit() {
  if (!confirmation.value || blocked.value || busy.value || loading.value) return
  const action = confirmation.value; const id = detail.value.event.eventId; const token = detail.value.reviewToken
  try { sessionStorage.setItem(marker, id); recovery = id } catch { message.value = '无法保存恢复标记，请启用会话存储后再提交。'; return }
  busy.value = true; confirmation.value = ''; message.value = ''; const turn = ++generation
  try {
    const result = await bounded(`/api/admin/event-reviews/${id}/${action}`, { method: 'POST', headers: { 'If-Match': token }, body: JSON.stringify({ opinion: opinion.value }) }, true)
    if (!active || turn !== generation) return
    detail.value = result; blocked.value = true; verifying.value = true
    const cleaned = verified(); const warning = message.value
    message.value = `审核已完成：${result.event.lifecycle}。` + (cleaned ? '' : warning); queue.value = queue.value.filter(e => e.eventId !== id)
  } catch (e) {
    if (!active || turn !== generation) return
    const uncertain = !e.status || e.status >= 500
    blocked.value = uncertain || e.status === 409
    if (!uncertain) { try { sessionStorage.removeItem(marker) } catch {} }
    opinionError.value = e.fieldErrors?.opinion || ''; if (opinionError.value) focusOpinion()
    message.value = uncertain ? '审核结果未知，可能已提交。请核实活动及审核历史，勿重复提交。' : (e.message || '审核未成功')
  } finally { if (active && turn === generation) busy.value = false }
}
onMounted(load)
onBeforeUnmount(() => { active = false; ++generation; reader?.abort(); writer?.abort() })
</script>
<template>
  <section aria-label="活动审核">
    <h2>活动审核</h2>
    <button :disabled="busy || loading" @click="load(false)">刷新待审核队列</button>
    <button v-if="hasNext" :disabled="busy || loading" @click="load(true)">下一页</button>
    <p v-if="loading" role="status">读取中…</p><p v-if="message" role="status">{{ message }}</p>
    <p v-if="!loading && !queueError && !queue.length">当前页暂无待审核申请。</p>
    <ul><li v-for="event in queue" :key="event.eventId"><button :disabled="busy || loading || (blocked && validId(recovery) && recovery !== event.eventId)" @click="read(event.eventId)">{{ event.eventId }} · {{ event.title }}</button></li></ul>
    <button v-if="blocked && (validId(recovery) || detail)" :disabled="busy || loading" @click="read(recovery || detail?.event.eventId)">核实最新活动与审核历史</button>
    <article v-if="detail" aria-label="审核详情">
      <h3>{{ detail.event.title }}</h3><p>活动 {{ detail.event.eventId }}；社团 {{ detail.event.clubId }}；状态 {{ detail.event.lifecycle }}</p>
      <p style="white-space: pre-wrap">{{ detail.event.content }}</p><p>地点 {{ detail.event.location }}；容量 {{ detail.event.capacity }}；截止 {{ beijing(detail.event.deadline) }}；开始 {{ beijing(detail.event.startsAt) }}</p>
      <ol aria-label="审核历史"><li v-for="item in detail.history" :key="item.reviewId">{{ beijing(item.reviewedAt) }} · {{ item.actorUserId }} · {{ item.action }} · {{ item.opinion }}</li></ol>
      <label>处理意见<textarea ref="opinionElement" v-model="opinion" :disabled="busy" :aria-invalid="opinionError ? 'true' : undefined" :aria-describedby="opinionError ? 'review-opinion-error' : undefined" @input="confirmation = ''; opinionError = ''" /></label>
      <p v-if="opinionError" id="review-opinion-error" role="alert">{{ opinionError }}</p>
      <button v-if="verifying" @click="verified">已核对当前状态及审核历史</button>
      <template v-if="detail.event.lifecycle === 'PENDING_REVIEW'">
        <button :disabled="busy || blocked || loading" @click="confirm('approve')">通过并发布</button><button :disabled="busy || blocked || loading" @click="confirm('reject')">驳回</button>
      </template>
      <div v-if="confirmation" role="alert"><p>确认{{ confirmation === 'approve' ? '通过并发布此活动' : '驳回此活动并通知负责人修改重提' }}？</p><button :disabled="busy" @click="submit">确认提交</button><button @click="confirmation = ''">取消</button></div>
    </article>
  </section>
</template>
