<script setup>
import { formatBeijingMinute } from '../time-display.js'
import ManagerRoster from './ManagerRoster.vue'
const emit = defineEmits(['identity-changed'])
function rosterIdentityChanged() {
  ++listGeneration; ++detailGeneration; ++submissionGeneration; controller?.abort()
  events.value = []; selected.value = null; view.value = 'list'; detailAction.value = null
  Object.assign(form, empty()); errors.value = {}; message.value = ''
  emit('identity-changed')
}
import EventEditor from './EventEditor.vue'
import EventRegistrationClosure from './EventRegistrationClosure.vue'
import EventCapacity from './EventCapacity.vue'
import EventResubmit from './EventResubmit.vue'
import { reactive, ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ request: { type: Function, required: true }, userId: { type: String, required: true } })
const empty = () => ({ title: '', content: '', location: '', capacity: '', registrationStartsAt: '', deadline: '', startsAt: '' })
const form = reactive(empty()); const formElement = ref(null)
const errors = ref({}); const message = ref(''); const busy = ref(false)
const loading = ref(false); const listError = ref(''); const events = ref([]); const selected = ref(null)
const view = ref('list'); const detailAction = ref(null); const detailLoading = ref(false)
const currentTime = ref(Date.now())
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
const beijingTime = value => value ? formatBeijingMinute(value) : '历史信息未补齐'
async function focusError() { await nextTick(); formElement.value?.querySelector('[aria-invalid="true"]')?.focus() }
async function load() {
  const generation = ++listGeneration; const submission = submissionGeneration
  const qualifies = unknown.value && !busy.value; const previous = selected.value
  ++detailGeneration; selected.value = null; events.value = []; detailLoading.value = false
  loading.value = true; listError.value = ''; checked.value = false
  try {
    const result = await props.request('/api/manager/events')
    if (!active || generation !== listGeneration || submission !== submissionGeneration) return
    events.value = result
    selected.value = previous && view.value === 'detail' ? result.find(event => event.eventId === previous.eventId && event.clubId === previous.clubId) || null : null
    checked.value = qualifies && unknown.value
  } catch (e) {
    if (!active || generation !== listGeneration || submission !== submissionGeneration) return
    events.value = []; selected.value = null; listError.value = e.message || '无法读取当前社团创建结果。'
  } finally { if (generation === listGeneration && submission === submissionGeneration) loading.value = false }
}
async function read(eventId) {
  const generation = ++detailGeneration; const list = listGeneration; const submission = submissionGeneration
  selected.value = null; listError.value = ''; detailLoading.value = true
  try {
    const result = await props.request(`/api/manager/events/${eventId}/review-result`).then(result => ({ ...result.event, latestOutcome: result.latestOutcome }))
    if (active && generation === detailGeneration && list === listGeneration && submission === submissionGeneration) selected.value = result
  } catch (e) {
    if (active && generation === detailGeneration && list === listGeneration && submission === submissionGeneration) listError.value = e.message || '无法读取活动，归属可能已变更。'
  } finally { if (generation === detailGeneration) detailLoading.value = false }
}
function openCreate() {
  if (busy.value || unknown.value) return
  ++detailGeneration; selected.value = null; detailAction.value = null; view.value = 'create'
}
function backToList() {
  if (busy.value) return
  ++detailGeneration; selected.value = null; detailAction.value = null; detailLoading.value = false; view.value = 'list'
}
function openEvent(eventId, action = null) {
  if (busy.value || loading.value || (action && actionDisabled(events.value.find(event => event.eventId === eventId), action))) return
  detailAction.value = action; view.value = 'detail'; read(eventId)
}
const registrationEnded = event => !!event?.registrationClosed || (Number.isFinite(Date.parse(event?.deadline)) && currentTime.value >= Date.parse(event.deadline))
const actionDisabled = (event, action) => !event || (action === 'close' && (event.lifecycle !== 'PUBLISHED' || registrationEnded(event))) || (action === 'edit' && event.lifecycle === 'PUBLISHED' && currentTime.value >= Date.parse(event.deadline))
const actionsFor = event => event.lifecycle === 'PENDING_REVIEW' ? ['edit', 'roster']
  : event.lifecycle === 'REJECTED' ? ['resubmit', 'roster']
  : event.lifecycle === 'PUBLISHED' ? ['edit', 'close', 'roster'] : ['roster']
const actionLabels = { edit: '编辑', resubmit: '修改重提', close: '关闭报名', roster: '报名名单' }
function validate() {
  const fields = {}
  for (const [name, max] of [['title', 100], ['content', 5000], ['location', 200]]) {
    const value = name === 'content' ? form[name] : unicodeTrim(form[name])
    if (!unicodeTrim(value) || length(value) > max) fields[name] = `必填，最多${max}个Unicode字符。`
  }
  if (!/^[1-9][0-9]*$/.test(String(form.capacity)) || Number(form.capacity) > 2147483647) fields.capacity = '容量须为正整数，最大2147483647。'
  for (const name of ['registrationStartsAt', 'deadline', 'startsAt']) if (!form[name] || !Number.isFinite(beijingInstant(form[name]).getTime())) fields[name] = '请填写有效的北京时间。'
  if (!fields.registrationStartsAt && !fields.deadline && beijingInstant(form.registrationStartsAt) >= beijingInstant(form.deadline)) fields.registrationStartsAt = '报名开始时间须早于报名截止时间。'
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
  ++listGeneration; ++detailGeneration; loading.value = false; checked.value = false; events.value = []
  busy.value = true; message.value = ''; selected.value = null
  controller = new AbortController(); const signal = controller.signal
  const timeout = setTimeout(() => controller?.abort(), 15000)
  try {
    const result = await Promise.race([
      props.request('/api/manager/events', { method: 'POST', signal, body: JSON.stringify({
        title: unicodeTrim(form.title), content: form.content, location: unicodeTrim(form.location), capacity: Number(form.capacity),
        registrationStartsAt: beijingInstant(form.registrationStartsAt).toISOString(), deadline: beijingInstant(form.deadline).toISOString(), startsAt: beijingInstant(form.startsAt).toISOString()
      }) }),
      new Promise((_, reject) => signal.addEventListener('abort', () => reject(new DOMException('提交等待超时或已离开页面', 'AbortError')), { once: true }))
    ])
    sessionStorage.removeItem(markerKey)
    if (!active || submission !== submissionGeneration) return
    unknown.value = false; selected.value = result; detailAction.value = null; view.value = 'detail'; Object.assign(form, empty()); errors.value = {}
    message.value = `活动 ${result.eventId} 已提交，状态：待审核。`
    load()
  } catch (e) {
    const uncertain = !e.status || e.status >= 500
    if (!uncertain) sessionStorage.removeItem(markerKey)
    if (!active || submission !== submissionGeneration) return
    errors.value = e.fieldErrors || {}
    if (uncertain) {
      unknown.value = true; checked.value = false; view.value = 'list'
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
  view.value = 'create'; message.value = '请填写另一项新活动，勿重交结果未知的活动。'
}
let clock
onMounted(() => { load(); clock = setInterval(() => { currentTime.value = Date.now() }, 1000) })
onBeforeUnmount(() => { active = false; ++listGeneration; ++detailGeneration; controller?.abort(); clearInterval(clock) })
</script>

<template>
  <section class="manager-events" aria-labelledby="manager-events-title">
    <div class="manager-events__heading">
      <div>
        <h2 id="manager-events-title">{{ view === 'list' ? '活动列表' : view === 'create' ? '创建活动' : (selected?.title || '活动详情') }}</h2>
        <p>{{ view === 'list' ? '查看本社团的活动与审核进度。' : view === 'create' ? '填写活动信息并提交管理员审核。' : detailAction ? '办理当前活动事项。' : '查看活动信息。' }}</p>
      </div>
      <div class="manager-events__heading-actions">
        <button v-if="view !== 'list'" type="button" class="manager-events__secondary" :disabled="busy" @click="backToList">返回活动列表</button>
        <button v-if="view === 'list'" type="button" :disabled="busy || unknown" @click="openCreate">＋ 创建活动</button>
      </div>
    </div>
    <p v-if="message" role="status">{{ message }}</p>

    <template v-if="view === 'list'">
      <div class="manager-events__toolbar">
        <span>共 {{ events.length }} 个活动</span>
        <button type="button" class="manager-events__secondary" :disabled="loading || busy" @click="load">{{ loading ? '读取中…' : '刷新列表' }}</button>
      </div>
      <p v-if="listError" role="alert">{{ listError }}</p>
      <p v-else-if="loading" role="status">正在读取活动…</p>
      <div v-else-if="events.length" class="manager-events__table-wrap">
        <table aria-label="本社团活动列表">
          <thead><tr><th scope="col">活动</th><th scope="col">地点</th><th scope="col">活动开始</th><th scope="col">报名截止</th><th scope="col">审核状态</th><th scope="col">操作</th></tr></thead>
          <tbody>
            <tr v-for="event in events" :key="event.eventId">
              <td><strong>{{ event.title || '历史活动（信息未补齐）' }}</strong><small>#{{ event.eventId }}</small></td>
              <td>{{ event.location || '未记录' }}</td>
              <td>{{ beijingTime(event.startsAt) }}</td>
              <td>{{ beijingTime(event.deadline) }}</td>
              <td><span class="manager-events__badge" :class="`manager-events__badge--${(event.lifecycle || '').toLowerCase()}`">{{ status(event.lifecycle) }}</span></td>
              <td><div class="manager-events__row-actions">
                <button type="button" class="manager-events__secondary" @click="openEvent(event.eventId)">查看</button>
                <button v-for="action in actionsFor(event)" :key="action" type="button" class="manager-events__secondary" :disabled="actionDisabled(event, action)" :title="actionDisabled(event, action) ? '报名已关闭或已到截止时间' : undefined" @click="openEvent(event.eventId, action)">{{ actionLabels[action] }}</button>
              </div></td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="manager-events__empty"><p>{{ unknown && !checked ? '请刷新列表，核对刚才的提交结果。' : '当前社团暂无活动记录。' }}</p><button v-if="!unknown" type="button" @click="openCreate">创建第一个活动</button></div>
      <button v-if="unknown && checked" type="button" class="manager-events__recovery" @click="newActivity">已检查结果，开始填写另一项新活动</button>
    </template>

    <template v-else-if="view === 'create'">
      <p class="manager-events__hint">当前社团由系统读取。提交后活动进入待审核。报名开始须早于截止，截止须早于活动开始。</p>
      <form ref="formElement" @submit.prevent="submit" novalidate>
        <fieldset :disabled="busy || unknown">
          <label>标题<input v-model="form.title" id="event-title" name="title" :aria-invalid="errors.title ? 'true' : undefined" :aria-describedby="errors.title ? 'event-title-error' : undefined" required /><span id="event-title-error" role="alert" v-if="errors.title">{{ errors.title }}</span></label>
          <label>内容（纯文本）<textarea v-model="form.content" id="event-content" name="content" :aria-invalid="errors.content ? 'true' : undefined" :aria-describedby="errors.content ? 'event-content-error' : undefined" required /><span id="event-content-error" role="alert" v-if="errors.content">{{ errors.content }}</span></label>
          <label>地点<input v-model="form.location" id="event-location" name="location" :aria-invalid="errors.location ? 'true' : undefined" :aria-describedby="errors.location ? 'event-location-error' : undefined" required /><span id="event-location-error" role="alert" v-if="errors.location">{{ errors.location }}</span></label>
          <label>容量<input v-model="form.capacity" id="event-capacity" name="capacity" :aria-invalid="errors.capacity ? 'true' : undefined" :aria-describedby="errors.capacity ? 'event-capacity-error' : undefined" type="number" min="1" max="2147483647" step="1" required /><span id="event-capacity-error" role="alert" v-if="errors.capacity">{{ errors.capacity }}</span></label>
          <label>报名开始时间<input v-model="form.registrationStartsAt" id="event-registration-startsAt" name="registrationStartsAt" :aria-invalid="errors.registrationStartsAt ? 'true' : undefined" :aria-describedby="errors.registrationStartsAt ? 'event-registration-startsAt-error' : undefined" type="datetime-local" step="60" required /><span id="event-registration-startsAt-error" role="alert" v-if="errors.registrationStartsAt">{{ errors.registrationStartsAt }}</span></label>
          <label>报名截止时间<input v-model="form.deadline" id="event-deadline" name="deadline" :aria-invalid="errors.deadline ? 'true' : undefined" :aria-describedby="errors.deadline ? 'event-deadline-error' : undefined" type="datetime-local" step="60" required /><span id="event-deadline-error" role="alert" v-if="errors.deadline">{{ errors.deadline }}</span></label>
          <label>活动开始时间<input v-model="form.startsAt" id="event-startsAt" name="startsAt" :aria-invalid="errors.startsAt ? 'true' : undefined" :aria-describedby="errors.startsAt ? 'event-startsAt-error' : undefined" type="datetime-local" step="60" required /><span id="event-startsAt-error" role="alert" v-if="errors.startsAt">{{ errors.startsAt }}</span></label>
          <p v-if="errors.request" role="alert">{{ errors.request }}</p>
          <button type="submit" :disabled="busy || unknown">{{ busy ? '提交中…' : '提交审核' }}</button>
        </fieldset>
      </form>
    </template>

    <template v-else>
      <p v-if="detailLoading" role="status">正在读取活动详情…</p>
      <p v-if="listError" role="alert">{{ listError }}</p>
      <article v-if="selected" class="manager-events__detail" :class="{ 'manager-events__detail--roster': detailAction === 'roster' }" aria-label="活动结果">
        <template v-if="detailAction !== 'roster'">
        <div class="manager-events__detail-head"><div><h3>{{ selected.title || '历史活动' }}</h3><span class="manager-events__badge" :class="`manager-events__badge--${selected.lifecycle.toLowerCase()}`">{{ status(selected.lifecycle) }}</span></div><span>#{{ selected.eventId }}</span></div>
        <p class="manager-events__description" style="white-space: pre-wrap">{{ selected.content }}</p>
        <dl class="manager-events__facts">
          <div><dt>地点</dt><dd>{{ selected.location || '未记录' }}</dd></div><div><dt>容量</dt><dd>{{ selected.capacity }}</dd></div>
          <div><dt>报名开始</dt><dd>{{ selected.registrationStartsAt ? beijingTime(selected.registrationStartsAt) : '发布后即开放（历史活动）' }}</dd></div>
          <div><dt>报名截止</dt><dd>{{ beijingTime(selected.deadline) }}</dd></div>
          <div><dt>活动开始</dt><dd>{{ beijingTime(selected.startsAt) }}</dd></div><div><dt>创建时间</dt><dd>{{ beijingTime(selected.createdAt) }}</dd></div>
        </dl>
        <p v-if="selected.lifecycle === 'CANCELLED' && selected.publicCancellationReason" class="manager-events__note" style="white-space: pre-wrap" data-testid="public-cancellation-reason">公开取消原因：{{ selected.publicCancellationReason }}</p>
        <p v-if="selected.latestOutcome" class="manager-events__note" style="white-space: pre-wrap">处理结果：{{ selected.latestOutcome.action }}；意见：{{ selected.latestOutcome.opinion }}</p>
        </template>
        <div v-if="detailAction" class="manager-events__action-panel">
          <EventCapacity v-if="detailAction === 'edit' && selected.lifecycle === 'PUBLISHED'" :key="`capacity:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" @saved="capacityUpdated" @verified="capacityUpdated" />
          <EventRegistrationClosure v-if="detailAction === 'close'" :key="`${userId}:${selected.clubId}:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" @saved="closureUpdated" @verified="closureUpdated" />
          <EventResubmit v-if="detailAction === 'resubmit' && selected.lifecycle === 'REJECTED'" :key="`resubmit:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" auto-open @saved="edited" @verified="edited" />
          <EventEditor v-if="detailAction === 'edit' && selected.lifecycle === 'PENDING_REVIEW'" :key="`edit:${selected.eventId}`" :event="selected" :user-id="userId" :request="request" auto-open @saved="edited" @verified="edited" />
          <ManagerRoster v-if="detailAction === 'roster'" :key="`roster:${userId}:${selected.eventId}`" :event-id="selected.eventId" :user-id="userId" :request="request" @identity-changed="rosterIdentityChanged" />
        </div>
      </article>
    </template>
  </section>
</template>
