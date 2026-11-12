<script setup>
import { ref, watch, onBeforeUnmount, nextTick } from 'vue'
const props = defineProps({ event: { type: Object, required: true }, userId: { type: String, required: true }, request: { type: Function, required: true } })
const emit = defineEmits(['saved', 'verified'])
const capacity = ref(''); const snapshot = ref(null); const verified = ref(null)
const loading = ref(false); const busy = ref(false); const unknown = ref(false); const mustVerify = ref(false)
const confirmation = ref(false); const errors = ref({}); const message = ref(''); const field = ref(null)
const verificationPanel = ref(null); const confirmationPanel = ref(null)
let active = true; let generation = 0; let revision = 0; let reader; let writer
const marker = () => `event-capacity:${props.userId}:${props.event.eventId}`
const unknownMessage = '容量提交结果未知，可能已保存。请先核实最新结果，勿重复提交。'
function changed() { ++revision; confirmation.value = false; errors.value = {} }
function focus(target) { nextTick(() => { if (active) target.value?.focus() }) }
function returnEditing() { confirmation.value = false; focus(field) }
async function request(path, options, abort) {
  const timeout = setTimeout(() => abort.abort(), 15000)
  try {
    return await Promise.race([props.request(path, { ...options, signal: abort.signal }),
      new Promise((_, reject) => abort.signal.addEventListener('abort', () => reject(new DOMException('等待超时或已离开页面', 'AbortError')), { once: true }))])
  } finally { clearTimeout(timeout) }
}
async function load(initial = false) {
  if (busy.value || loading.value) return
  const current = ++generation; const inputRevision = revision; const abort = new AbortController(); reader = abort
  loading.value = true; confirmation.value = false; verified.value = null
  if (!initial) mustVerify.value = true
  try {
    const result = await request(`/api/manager/events/${props.event.eventId}/capacity`, {}, abort)
    if (!active || current !== generation) return
    if (inputRevision !== revision) { message.value = '输入已修改，当前输入保留；请再次核实最新结果。'; return }
    if (initial && !unknown.value) { snapshot.value = result; capacity.value = String(result.event.capacity) }
    else { verified.value = result; mustVerify.value = true; message.value = '已读取最新容量，请核对后采用快照。当前输入保留。'; focus(verificationPanel) }
    emit('verified', result.event)
  } catch (e) {
    if (active && current === generation) { mustVerify.value = true; message.value = e.message || '读取容量失败，请重试。' }
  } finally { if (reader === abort) reader = null; if (current === generation) loading.value = false }
}
function acceptVerified() {
  if (!verified.value) return
  try { sessionStorage.removeItem(marker()) } catch { message.value = '无法清除恢复标记，请启用会话存储。'; return }
  snapshot.value = verified.value; verified.value = null; unknown.value = false; mustVerify.value = false; confirmation.value = false
  message.value = '已采用核实快照，当前输入保留；请检查后重新确认。'; focus(field)
}
function validate() {
  errors.value = {}
  if (!/^[1-9][0-9]*$/.test(String(capacity.value)) || Number(capacity.value) > 2147483647)
    errors.value.capacity = '容量须为正整数，最大2147483647。'
  else if (snapshot.value?.occupied != null && Number(capacity.value) < snapshot.value.occupied)
    errors.value.capacity = `容量不能小于已取得占额：${snapshot.value.occupied}。保存时服务器会重新核对实际人数。`
  if (errors.value.capacity) { nextTick(() => field.value?.focus()); return false }
  return true
}
function confirm() {
  if (!snapshot.value?.adjustable || busy.value || loading.value || unknown.value || mustVerify.value || !validate()) return
  confirmation.value = true; focus(confirmationPanel)
}
async function save() {
  if (!confirmation.value || busy.value || loading.value || unknown.value || mustVerify.value || !snapshot.value?.adjustable || !validate()) return
  const key = marker(); const id = props.event.eventId; const current = ++generation; const abort = new AbortController()
  try { sessionStorage.setItem(key, 'pending') } catch { message.value = '无法保存恢复标记，请启用会话存储后再提交。'; return }
  writer = abort; busy.value = true; message.value = ''; confirmation.value = false; verified.value = null
  try {
    const result = await request(`/api/manager/events/${id}/capacity`, { method: 'PATCH', headers: { 'If-Match': snapshot.value.event.editToken }, body: JSON.stringify({ capacity: Number(capacity.value) }) }, abort)
    if (!active || current !== generation) return
    try { sessionStorage.removeItem(key) } catch {}
    snapshot.value = result; unknown.value = false; mustVerify.value = false; errors.value = {}
    message.value = '容量已保存。'; emit('saved', result.event)
  } catch (e) {
    if (!active || current !== generation) return
    const uncertain = !e.status || e.status >= 500
    if (!uncertain) { try { sessionStorage.removeItem(key) } catch {} }
    errors.value = e.fieldErrors || {}; mustVerify.value = uncertain || e.status === 409
    unknown.value = uncertain; message.value = uncertain ? unknownMessage : e.message || '容量未保存，请检查输入。'
  } finally { if (writer === abort) writer = null; if (current === generation) busy.value = false }
}
watch(() => `${props.userId}:${props.event.eventId}:${props.event.clubId}`, () => {
  ++generation; reader?.abort(); writer?.abort(); loading.value = false; busy.value = false
  snapshot.value = null; verified.value = null; errors.value = {}; confirmation.value = false; mustVerify.value = false
  capacity.value = String(props.event.capacity); ++revision
  try { unknown.value = sessionStorage.getItem(marker()) !== null } catch { unknown.value = true }
  message.value = unknown.value ? unknownMessage : ''; if (props.event.lifecycle === 'PUBLISHED' || unknown.value) load(true)
}, { immediate: true })
onBeforeUnmount(() => { active = false; ++generation; reader?.abort(); writer?.abort() })
</script>

<template>
  <section v-if="event.lifecycle === 'PUBLISHED' || unknown || verified" aria-label="容量调整">
    <h4>调整容量</h4>
    <p>已发布核心信息保持锁定。截止前可调额；手动关闭后不递补、不重开。资格及占额以保存时服务器核对结果为准。</p>
    <p v-if="unknown" role="status">{{ unknownMessage }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="snapshot">当前容量：{{ snapshot.event.capacity }}；真实占额（含已转正）：{{ snapshot.occupied ?? '未取得' }}；剩余名额：{{ snapshot.remaining ?? '未取得' }}</p>
    <p v-if="snapshot && !snapshot.registrationCapacityReady" role="status">报名容量协作尚未就绪，不能调整容量。</p>
    <p v-else-if="snapshot && !snapshot.adjustable">当前活动状态、社团状态或截止时间不允许调整容量。</p>
    <button type="button" :disabled="busy || loading" @click="load(false)">{{ loading ? '核实中…' : '核实最新容量' }}</button>
    <div v-if="verified" ref="verificationPanel" aria-label="容量核实结果" tabindex="-1">
      <p>最新容量：{{ verified.event.capacity }}；真实占额：{{ verified.occupied ?? '未取得' }}；剩余名额：{{ verified.remaining ?? '未取得' }}；状态：{{ verified.event.lifecycle }}</p>
      <p>报名状态：{{ verified.event.registrationClosed ? '已手动关闭，不递补、不重开' : '未手动关闭' }}；容量协作：{{ verified.registrationCapacityReady ? '已就绪' : '未就绪' }}；允许调整：{{ verified.adjustable ? '是' : '否' }}</p>
      <button type="button" @click="acceptVerified">已核对，采用最新快照并保留输入</button>
    </div>
    <form @submit.prevent="confirm" novalidate>
      <label>新容量<input ref="field" v-model="capacity" name="newCapacity" type="number" min="1" max="2147483647" step="1" :disabled="busy" :aria-invalid="errors.capacity ? 'true' : undefined" :aria-describedby="errors.capacity ? 'capacity-adjust-error' : undefined" @input="changed" /></label>
      <p v-if="errors.capacity" id="capacity-adjust-error" role="alert">{{ errors.capacity }}</p>
      <p v-if="errors.request" role="alert">{{ errors.request }}</p>
      <button type="submit" :disabled="busy || loading || unknown || mustVerify || !snapshot?.adjustable">检查并确认容量</button>
    </form>
    <div v-if="confirmation" ref="confirmationPanel" aria-label="容量确认" tabindex="-1">
      <p>确认将容量从 {{ snapshot.event.capacity }} 调整为 {{ capacity }}？{{ snapshot.event.registrationClosed ? '活动已关闭，不递补、不重开。' : '仅扩容且仍开放时按候补顺序递补。' }}</p>
      <button type="button" @click="save">确认保存容量</button>
      <button type="button" @click="returnEditing">返回修改</button>
    </div>
    <p v-if="busy" role="status">容量提交中…</p>
  </section>
</template>
