<script setup>
import { formatBeijingMinute } from '../time-display.js'
import { reactive, ref, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ event: { type: Object, required: true }, userId: { type: String, required: true }, request: { type: Function, required: true }, autoOpen: { type: Boolean, default: false } })
const emit = defineEmits(['saved', 'verified'])
const fields = [['title', '标题', 'text'], ['content', '内容（纯文本）', 'textarea'], ['location', '地点', 'text'], ['capacity', '容量', 'number'], ['registrationStartsAt', '报名开始时间', 'datetime-local'], ['deadline', '报名截止时间', 'datetime-local'], ['startsAt', '活动开始时间', 'datetime-local']]
const form = reactive({}); const errors = ref({}); const element = ref(null); const section = ref(null)
const editing = ref(false); const busy = ref(false); const checking = ref(false); const unknown = ref(false)
const message = ref(''); const verified = ref(null); const snapshot = ref(null); const needsVerification = ref(false)
const unknownMessage = '重提结果未知，可能已提交。请先核实最新活动，勿重复提交。'
let generation = 0; let revision = 0; let active = true; let controller; let reader
const trim = value => value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')
const local = value => {
  if (!value) return ''
  const date = new Date(new Date(value).getTime() + 8 * 3600000)
  const part = (number, size = 2) => String(number).padStart(size, '0')
  return `${part(date.getUTCFullYear(), 4)}-${part(date.getUTCMonth() + 1)}-${part(date.getUTCDate())}T${part(date.getUTCHours())}:${part(date.getUTCMinutes())}`
}
const instant = value => new Date(`${value.replace(/^(\d{5,})-/, (_, year) => `+${year.padStart(6, '0')}-`)}+08:00`)
const selectedInstant = name => snapshot.value?.[name] && form[name] === local(snapshot.value[name]) ? new Date(snapshot.value[name]) : instant(form[name])
const marker = () => `rejected-event-resubmit:${props.userId}:${props.event.eventId}`
function reset() {
  ++generation; controller?.abort(); reader?.abort(); controller = null; reader = null; busy.value = false; checking.value = false
  editing.value = false; snapshot.value = null; verified.value = null; errors.value = {}; message.value = ''; needsVerification.value = false
  try { unknown.value = sessionStorage.getItem(marker()) !== null } catch { unknown.value = true }
  if (unknown.value) message.value = unknownMessage
}
watch([() => props.userId, () => props.event.eventId, () => props.event.clubId], reset, { immediate: true })
onMounted(() => { if (props.autoOpen && !unknown.value) read(true) })
function useSnapshot(event) {
  if (event.lifecycle !== 'REJECTED') {
    snapshot.value = null; editing.value = false; verified.value = event
    message.value = '当前状态不允许重提，请核实最新活动。'; return false
  }
  snapshot.value = event
  for (const [name] of fields) form[name] = ['registrationStartsAt', 'deadline', 'startsAt'].includes(name) ? local(event[name]) : event[name] ?? ''
  ++revision; errors.value = {}; editing.value = true; verified.value = null; needsVerification.value = false; focusAt('[name="title"]'); return true
}
async function focusAt(selector) { await nextTick(); if (active) section.value?.querySelector(selector)?.focus() }
async function read(begin = false) {
  if (busy.value || checking.value) return
  const current = ++generation; const inputRevision = revision
  checking.value = true; verified.value = null
  const abort = new AbortController(); reader = abort
  const timeout = setTimeout(() => abort.abort(), 15000)
  try {
    const event = await Promise.race([
      props.request(`/api/manager/events/${props.event.eventId}/review-result`, { signal: abort.signal }).then(result => ({ ...result.event, editToken: result.reviewToken, latestOutcome: result.latestOutcome })),
      new Promise((_, reject) => abort.signal.addEventListener('abort', () => reject(new DOMException('核实等待超时，请重试', 'AbortError')), { once: true }))
    ])
    if (!active || current !== generation || inputRevision !== revision) return
    if (begin && !unknown.value) { if (useSnapshot(event)) message.value = '' }
    else { verified.value = event; needsVerification.value = true; message.value = '已读取服务器最新内容，请核对后选择是否使用。当前输入保留。'; focusAt('[aria-label="核实结果"]') }
    if (event.lifecycle === 'REJECTED') emit('verified', event)
  } catch (e) {
    if (active && current === generation) message.value = e.message || '核实失败，请稍后再试。'
  } finally { clearTimeout(timeout); if (reader === abort) reader = null; if (current === generation) checking.value = false }
}
function finishVerified() {
  if (!verified.value || verified.value.lifecycle === 'REJECTED') return
  let warning = ''
  try { sessionStorage.removeItem(marker()) } catch { message.value = '无法清除恢复标记，请启用会话存储后再试。'; return }
  const event = verified.value
  unknown.value = false; editing.value = false; needsVerification.value = false; verified.value = null
  message.value = '已核实当前状态，编辑已结束。' + warning; emit('verified', event); focusAt('[data-finish]')
}
function acceptVerified() {
  if (!verified.value) return
  const event = verified.value
  try { sessionStorage.removeItem(marker()) } catch { message.value = '无法清除恢复标记，请启用会话存储后再试。'; return }
  unknown.value = false; useSnapshot(event); message.value = '已载入核实内容，请检查并重新修改。'
}
async function focusError() { await nextTick(); element.value?.querySelector('[aria-invalid="true"]')?.focus() }
function validate() {
  const result = {}
  for (const [name, max] of [['title', 100], ['content', 5000], ['location', 200]]) {
    const value = name === 'content' ? form[name] : trim(form[name])
    if (!trim(value) || [...value].length > max) result[name] = `必填，最多${max}个Unicode字符。`
  }
  if (!/^[1-9][0-9]*$/.test(String(form.capacity)) || Number(form.capacity) > 2147483647) result.capacity = '容量须为正整数，最大2147483647。'
  for (const name of ['deadline', 'startsAt']) if (!form[name] || !Number.isFinite(instant(form[name]).getTime())) result[name] = '请填写有效的北京时间。'
  if (form.registrationStartsAt && !Number.isFinite(instant(form.registrationStartsAt).getTime())) result.registrationStartsAt = '请填写有效的北京时间。'
  if (form.registrationStartsAt && !result.registrationStartsAt && !result.deadline && selectedInstant('registrationStartsAt') >= selectedInstant('deadline')) result.registrationStartsAt = '报名开始时间须早于报名截止时间。'
  if (!result.deadline && !result.startsAt && selectedInstant('deadline') >= selectedInstant('startsAt')) result.startsAt = '开始时间须晚于报名截止时间。'
  errors.value = result
  if (Object.keys(result).length) { focusError(); return false }
  return true
}
async function save() {
  if (busy.value || checking.value || unknown.value || needsVerification.value || !editing.value || !validate()) return
  const key = marker(); const eventId = props.event.eventId; const current = ++generation
  try { sessionStorage.setItem(key, 'pending') } catch { message.value = '无法保存恢复标记，请启用会话存储后再保存。'; return }
  busy.value = true; verified.value = null; message.value = ''; checking.value = false
  const abort = new AbortController(); controller = abort
  const timeout = setTimeout(() => abort.abort(), 15000)
  try {
    const result = await Promise.race([
      props.request(`/api/manager/events/${eventId}/resubmit`, { method: 'POST', headers: { 'If-Match': snapshot.value.editToken }, signal: abort.signal,
        body: JSON.stringify({ title: trim(form.title), content: form.content, location: trim(form.location), capacity: Number(form.capacity),
          ...(form.registrationStartsAt ? { registrationStartsAt: selectedInstant('registrationStartsAt').toISOString() } : {}), deadline: selectedInstant('deadline').toISOString(), startsAt: selectedInstant('startsAt').toISOString() }) }),
      new Promise((_, reject) => abort.signal.addEventListener('abort', () => reject(new DOMException('保存等待超时或已离开页面', 'AbortError')), { once: true }))
    ])
    let warning = ''
    try { sessionStorage.removeItem(key) } catch { warning = ' 浏览器恢复提示未清除，下次进入时请先核实。' }
    if (!active || current !== generation) return
    unknown.value = false; editing.value = false; needsVerification.value = false; message.value = '活动已重新提交待审核，原有审核历史保留。' + warning; emit('saved', result); focusAt('[data-edit]')
  } catch (e) {
    const uncertain = !e.status || e.status >= 500
    if (!uncertain) { try { sessionStorage.removeItem(key) } catch {} }
    if (!active || current !== generation) return
    errors.value = e.fieldErrors || {}
    if (uncertain) {
      unknown.value = true; message.value = unknownMessage
      try { sessionStorage.setItem(key, 'unknown') } catch {}
    } else { needsVerification.value = e.status === 409; message.value = (e.message || '保存失败，请检查输入。') + (needsVerification.value ? ' 请先核实最新活动，再使用核实内容重新编辑。' : ''); focusError() }
  } finally {
    clearTimeout(timeout)
    if (current === generation) { busy.value = false; controller = null }
  }
}
function cancel() { if (busy.value) return; ++generation; reader?.abort(); checking.value = false; editing.value = false; verified.value = null; errors.value = {}; focusAt('[data-edit]') }
onBeforeUnmount(() => { active = false; ++generation; controller?.abort(); reader?.abort() })
</script>

<template>
  <section ref="section" aria-label="修改驳回活动并重新提交">
    <button data-edit v-if="!editing && !unknown && event.lifecycle === 'REJECTED'" type="button" :disabled="checking" @click="read(true)">修改驳回活动并重新提交</button>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="checking" role="status">正在核实最新活动…</p>
    <p v-if="snapshot?.latestOutcome" style="white-space: pre-wrap">处理意见：{{ snapshot.latestOutcome.opinion }}</p>
    <form v-if="editing" ref="element" @submit.prevent="save" @input="revision++; verified = null" novalidate>
      <fieldset :disabled="busy || unknown || checking">
        <label v-for="[name, label, type] in fields" :key="name">{{ label }}
          <textarea v-if="type === 'textarea'" v-model="form[name]" :name="name" :aria-invalid="errors[name] ? 'true' : undefined" :aria-describedby="errors[name] ? `edit-${name}-error` : undefined" />
          <input v-else v-model="form[name]" :type="type" :name="name" :step="type === 'datetime-local' ? '60' : '1'" :aria-invalid="errors[name] ? 'true' : undefined" :aria-describedby="errors[name] ? `edit-${name}-error` : undefined" />
          <span v-if="errors[name]" :id="`edit-${name}-error`" role="alert">{{ errors[name] }}</span>
        </label>
        <p v-if="errors.request" role="alert">{{ errors.request }}</p>
        <button type="submit" :disabled="needsVerification">{{ busy ? '保存中…' : '修改后重新提交审核' }}</button>
      </fieldset>
      <button type="button" :disabled="busy" @click="cancel">取消编辑</button>
    </form>
    <button v-if="editing || unknown" type="button" :disabled="busy || checking" @click="read(false)">核实最新活动</button>
    <article v-if="verified" aria-label="核实结果" tabindex="-1">
      <p>服务器活动 {{ verified.eventId }}；状态 {{ verified.lifecycle }}；标题 {{ verified.title }}</p>
      <p style="white-space: pre-wrap">{{ verified.content }}</p>
      <p>地点 {{ verified.location }}；容量 {{ verified.capacity }}；报名开始 {{ verified.registrationStartsAt ? formatBeijingMinute(verified.registrationStartsAt) : '发布后即开放' }}；报名截止 {{ formatBeijingMinute(verified.deadline) }}；活动开始 {{ formatBeijingMinute(verified.startsAt) }}</p>
      <button v-if="verified.lifecycle === 'REJECTED'" type="button" @click="acceptVerified">使用核实内容重新编辑</button>
      <template v-else><p>当前状态不允许重提，请核实后结束编辑。</p><button type="button" @click="finishVerified">已核实，结束编辑</button></template>
    </article>
    <p v-if="!editing && !unknown && !verified && event.lifecycle !== 'REJECTED'" data-finish tabindex="-1">当前活动已不处于驳回状态。</p>
  </section>
</template>
