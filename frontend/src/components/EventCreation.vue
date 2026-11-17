<script setup>
import ManagerRoster from './ManagerRoster.vue'
const rosterEvent = ref(null)
const emit = defineEmits(['identity-changed'])
function rosterIdentityChanged() {
  ++listGeneration; ++detailGeneration; ++submissionGeneration; controller?.abort()
  events.value = []; selected.value = null; rosterEvent.value = null
  Object.assign(form, empty()); errors.value = {}; message.value = ''
  emit('identity-changed')
}
import EventEditor from './EventEditor.vue'
import EventRegistrationClosure from './EventRegistrationClosure.vue'
import EventCapacity from './EventCapacity.vue'
import EventResubmit from './EventResubmit.vue'
import { reactive, ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ request: { type: Function, required: true }, userId: { type: String, required: true } })
const empty = () => ({ title: '', content: '', location: '', capacity: '', deadline: '', startsAt: '' })
const form = reactive(empty()); const formElement = ref(null)
const errors = ref({}); const message = ref(''); const busy = ref(false)
const loading = ref(false); const listError = ref(''); const events = ref([]); const selected = ref(null)
const markerKey = `event-creation-submission:${props.userId}`
let savedMarker = false
try { savedMarker = sessionStorage.getItem(markerKey) !== null } catch {}
const unknown = ref(savedMarker); const checked = ref(false)
const unknownMessage = '提交结果未知，可能已保存。请先检查本社团创建结果，必要时请管理员核实，勿重复提交相同活动。'
if (savedMarker) message.value = unknownMessage
let listGeneration = 0; let detailGeneration = 0; let submissionGeneration = 0; let active = true; let controller
const labels = { PENDING_REVIEW: '待审核', REJECTED: '已驳回', PUBLISHED: '已发布', CANCELLED: '已取消' }
const status = value => labels[value] || value
const length = value => [...value].length
const unicodeTrim = value => value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')
const beijingInstant = value => new Date(`${value}+08:00`)
const beijingTime = value => value ? new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' }).format(new Date(value)) : '历史信息未补齐'
async function focusError() { await nextTick(); formElement.value?.querySelector('[aria-invalid="true"]')?.focus() }
async function load() {
  const generation = ++listGeneration; const submission = submissionGeneration
  const qualifies = unknown.value && !busy.value; const previous = selected.value
  ++detailGeneration; selected.value = null; events.value = []
  loading.value = true; listError.value = ''; checked.value = false
  try {
    const result = await props.request('/api/manager/events')
    if (!active || generation !== listGeneration || submission !== submissionGeneration) return
    events.value = result
    selected.value = previous ? result.find(event => event.eventId === previous.eventId && event.clubId === previous.clubId) || null : null
    checked.value = qualifies && unknown.value
  } catch (e) {
    if (!active || generation !== listGeneration || submission !== submissionGeneration) return
    events.value = []; selected.value = null; listError.value = e.message || '无法读取当前社团创建结果。'
  } finally { if (generation === listGeneration && submission === submissionGeneration) loading.value = false }
}
async function read(eventId) {
  const generation = ++detailGeneration; const list = listGeneration; const submission = submissionGeneration
  selected.value = null; listError.value = ''
  try {
    const result = await props.request(`/api/manager/events/${eventId}/review-result`).then(result => ({ ...result.event, latestOutcome: result.latestOutcome }))
    if (active && generation === detailGeneration && list === listGeneration && submission === submissionGeneration) selected.value = result
  } catch (e) {
    if (active && generation === detailGeneration && list === listGeneration && submission === submissionGeneration) listError.value = e.message || '无法读取活动，归属可能已变更。'
  }
}
function validate() {
  const fields = {}
  for (const [name, max] of [['title', 100], ['content', 5000], ['location', 200]]) {
    const value = name === 'content' ? form[name] : unicodeTrim(form[name])
    if (!unicodeTrim(value) || length(value) > max) fields[name] = `必填，最多${max}个Unicode字符。`
  }
  if (!/^[1-9][0-9]*$/.test(String(form.capacity)) || Number(form.capacity) > 2147483647) fields.capacity = '容量须为正整数，最大2147483647。'
  for (const name of ['deadline', 'startsAt']) if (!form[name] || !Number.isFinite(beijingInstant(form[name]).getTime())) fields[name] = '请填写有效的北京时间。'
  if (!fields.deadline && !fields.startsAt && beijingInstant(form.deadline) >= beijingInstant(form.startsAt)) fields.startsAt = '开始时间须晚于报名截止时间。'
  errors.value = fields
  if (Object.keys(fields).length) { focusError(); return false }
  return true
}
async function submit() {
  if (busy.value || unknown.value || !validate()) return
  try { sessionStorage.setItem(markerKey, 'pending') }
  catch { message.value = '无法保存提交恢复标记，请启用本页会话存储后再提交。'; return }
  const submission = ++submissionGeneration
  ++listGeneration; ++detailGeneration; loading.value = false; checked.value = false
  busy.value = true; message.value = ''; selected.value = null
  controller = new AbortController(); const signal = controller.signal
  const timeout = setTimeout(() => controller?.abort(), 15000)
  try {
    const result = await Promise.race([
      props.request('/api/manager/events', { method: 'POST', signal, body: JSON.stringify({
        title: unicodeTrim(form.title), content: form.content, location: unicodeTrim(form.location), capacity: Number(form.capacity),
        deadline: beijingInstant(form.deadline).toISOString(), startsAt: beijingInstant(form.startsAt).toISOString()
      }) }),
      new Promise((_, reject) => signal.addEventListener('abort', () => reject(new DOMException('提交等待超时或已离开页面', 'AbortError')), { once: true }))
    ])
    sessionStorage.removeItem(markerKey)
    if (!active || submission !== submissionGeneration) return
    unknown.value = false; selected.value = result; Object.assign(form, empty()); errors.value = {}
    message.value = `活动 ${result.eventId} 已提交，状态：待审核。`
    load()
  } catch (e) {
    const uncertain = !e.status || e.status >= 500
    if (!uncertain) sessionStorage.removeItem(markerKey)
    if (!active || submission !== submissionGeneration) return
    errors.value = e.fieldErrors || {}
    if (uncertain) {
      unknown.value = true; checked.value = false
      sessionStorage.setItem(markerKey, 'unknown'); message.value = unknownMessage
    } else { message.value = e.message || '提交未成功，请检查输入。'; focusError() }
  } finally { clearTimeout(timeout); controller = null; if (submission === submissionGeneration) busy.value = false }
}
function closureUpdated(event) {
  if (!selected.value || selected.value.eventId !== event.eventId || selected.value.clubId !== event.clubId) return
  edited({ ...event, latestOutcome: selected.value.latestOutcome })
}
function edited(event) {
  ++detailGeneration; ++listGeneration; loading.value = false
  selected.value = event; events.value = events.value.map(current => current.eventId === event.eventId ? event : current)
}
function capacityUpdated(event) {
  edited({ ...selected.value, ...event })
}
function newActivity() {
  if (!checked.value) return
  Object.assign(form, empty()); errors.value = {}; unknown.value = false; checked.value = false
  message.value = '请填写另一项新活动，勿重交结果未知的活动。'
}
onMounted(load)
onBeforeUnmount(() => { active = false; ++listGeneration; ++detailGeneration; controller?.abort() })
</script>

<template>
  <section aria-labelledby="event-create-title">
    <h2 id="event-create-title">创建活动并提交审核</h2>
    <p>当前社团由系统读取。提交后为待审核，尚未发布。所有时间按北京时间（Asia/Shanghai，UTC+08:00）填写和显示，服务器校验截止时间。</p>
    <p v-if="message" role="status">{{ message }}</p>
    <form ref="formElement" @submit.prevent="submit" novalidate>
      <fieldset :disabled="busy || unknown">
        <label>标题<input v-model="form.title" id="event-title" name="title" :aria-invalid="errors.title ? 'true' : undefined" :aria-describedby="errors.title ? 'event-title-error' : undefined" required /><span id="event-title-error" role="alert" v-if="errors.title">{{ errors.title }}</span></label>
        <label>内容（纯文本）<textarea v-model="form.content" id="event-content" name="content" :aria-invalid="errors.content ? 'true' : undefined" :aria-describedby="errors.content ? 'event-content-error' : undefined" required /><span id="event-content-error" role="alert" v-if="errors.content">{{ errors.content }}</span></label>
        <label>地点<input v-model="form.location" id="event-location" name="location" :aria-invalid="errors.location ? 'true' : undefined" :aria-describedby="errors.location ? 'event-location-error' : undefined" required /><span id="event-location-error" role="alert" v-if="errors.location">{{ errors.location }}</span></label>
        <label>容量<input v-model="form.capacity" id="event-capacity" name="capacity" :aria-invalid="errors.capacity ? 'true' : undefined" :aria-describedby="errors.capacity ? 'event-capacity-error' : undefined" type="number" min="1" max="2147483647" step="1" required /><span id="event-capacity-error" role="alert" v-if="errors.capacity">{{ errors.capacity }}</span></label>
        <label>报名截止时间<input v-model="form.deadline" id="event-deadline" name="deadline" :aria-invalid="errors.deadline ? 'true' : undefined" :aria-describedby="errors.deadline ? 'event-deadline-error' : undefined" type="datetime-local" step="0.001" required /><span id="event-deadline-error" role="alert" v-if="errors.deadline">{{ errors.deadline }}</span></label>
        <label>活动开始时间<input v-model="form.startsAt" id="event-startsAt" name="startsAt" :aria-invalid="errors.startsAt ? 'true' : undefined" :aria-describedby="errors.startsAt ? 'event-startsAt-error' : undefined" type="datetime-local" step="0.001" required /><span id="event-startsAt-error" role="alert" v-if="errors.startsAt">{{ errors.startsAt }}</span></label>
        <p v-if="errors.request" role="alert">{{ errors.request }}</p>
        <button type="submit" :disabled="busy || unknown">{{ busy ? '提交中…' : '提交审核' }}</button>
      </fieldset>
    </form>
    <h3>本社团创建结果</h3>
    <button type="button" :disabled="loading || busy" @click="load">{{ loading ? '读取中…' : '检查／刷新创建结果' }}</button>
    <p v-if="listError" role="alert">{{ listError }}</p>
    <p v-else-if="!loading && events.length === 0">当前社团暂无活动记录。</p>
    <ul><li v-for="event in events" :key="event.eventId"><button type="button" @click="read(event.eventId)">{{ event.title || '历史活动（信息未补齐）' }} · {{ event.eventId }} · {{ status(event.lifecycle) }}</button></li></ul>
    <button v-if="unknown && checked" type="button" @click="newActivity">已检查结果，开始填写另一项新活动</button>
    <article v-if="selected" aria-label="活动结果">
      <h3>{{ selected.title || '历史活动' }}</h3>
      <p>活动标识：{{ selected.eventId }}；社团标识：{{ selected.clubId }}；状态：{{ status(selected.lifecycle) }}</p>
      <p v-if="selected.lifecycle === 'CANCELLED' && selected.publicCancellationReason" style="white-space: pre-wrap" data-testid="public-cancellation-reason">公开取消原因：{{ selected.publicCancellationReason }}</p>
      <p style="white-space: pre-wrap">{{ selected.content }}</p>
      <p>地点：{{ selected.location }}；容量：{{ selected.capacity }}</p>
      <p>北京时间 — 截止：{{ beijingTime(selected.deadline) }}；开始：{{ beijingTime(selected.startsAt) }}；创建：{{ beijingTime(selected.createdAt) }}</p>
      <EventCapacity :key="`capacity:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" @saved="capacityUpdated" @verified="capacityUpdated" />
      <p v-if="selected.latestOutcome" style="white-space: pre-wrap">处理结果：{{ selected.latestOutcome.action }}；意见：{{ selected.latestOutcome.opinion }}</p>
      <EventRegistrationClosure :key="`${userId}:${selected.clubId}:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" @saved="closureUpdated" @verified="closureUpdated" />
      <EventResubmit v-if="selected.lifecycle === 'REJECTED'" :event="selected" :user-id="userId" :request="request" @saved="edited" @verified="edited" />
      <EventEditor :key="selected.eventId" :event="selected" :user-id="userId" :request="request" @saved="edited" @verified="edited" />
      <button type="button" @click="rosterEvent = rosterEvent === selected.eventId ? null : selected.eventId">查看报名名单</button><ManagerRoster v-if="rosterEvent === selected.eventId" :key="`roster:${userId}:${selected.eventId}`" :event-id="selected.eventId" :user-id="userId" :request="request" @identity-changed="rosterIdentityChanged" />
    </article>
  </section>
</template>
