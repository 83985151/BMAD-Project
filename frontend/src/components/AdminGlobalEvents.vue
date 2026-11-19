<script setup>
import { onMounted, ref } from 'vue'
const props = defineProps({ request: { type: Function, required: true } })
const emit = defineEmits(['cancel-event'])
const keyword = ref(''); const clubId = ref(''); const lifecycle = ref(''); const registrationClosed = ref('')
const rows = ref([]); const detail = ref(null); const loading = ref(false); const error = ref(''); const afterId = ref('0'); const hasNext = ref(false)
const fieldErrors = ref({})
const timeFormatter = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false })
let submitted = { keyword: '', clubId: '', lifecycle: '', registrationClosed: '' }
const draft = () => ({ keyword: keyword.value.trim(), clubId: clubId.value, lifecycle: lifecycle.value, registrationClosed: registrationClosed.value })
function query(filters, cursor) {
  const params = new URLSearchParams({ afterId: cursor })
  if (filters.keyword) params.set('keyword', filters.keyword)
  if (filters.clubId) params.set('clubId', filters.clubId)
  if (filters.lifecycle) params.set('lifecycle', filters.lifecycle)
  if (filters.registrationClosed) params.set('registrationClosed', filters.registrationClosed)
  return params.toString()
}
const show = value => value == null || value === '' ? '未提供' : value
const showTime = value => value ? timeFormatter.format(new Date(value)) : '未提供'
async function load(next = false) {
  if (loading.value) return
  const filters = next ? submitted : draft()
  const cursor = next ? (rows.value.at(-1)?.eventId || afterId.value) : '0'
  loading.value = true; error.value = ''; fieldErrors.value = {}; if (!next) detail.value = null
  try {
    const received = await props.request(`/api/admin/events?${query(filters, cursor)}`)
    submitted = { ...filters }
    if (next && received.length === 0) { hasNext.value = false; return }
    rows.value = received; afterId.value = cursor; hasNext.value = received.length === 100
  }
  catch (e) { error.value = e.message || '读取活动失败'; fieldErrors.value = e.fieldErrors || {} }
  finally { loading.value = false }
}
async function next() { await load(true) }
async function read(id) {
  if (loading.value) return
  loading.value = true; error.value = ''; detail.value = null
  try { detail.value = await props.request(`/api/admin/events/${id}`) }
  catch (e) { error.value = e.message || '读取活动详情失败' }
  finally { loading.value = false }
}
onMounted(() => load(false))
</script>

<template>
  <section aria-label="管理员全局活动">
    <h2>全局活动查询</h2>
    <form @submit.prevent="load(false)">
      <label>关键词<input v-model="keyword" :aria-invalid="fieldErrors.keyword ? 'true' : undefined" /><span v-if="fieldErrors.keyword" role="alert">{{ fieldErrors.keyword }}</span></label>
      <label>社团 ID<input v-model="clubId" inputmode="numeric" :aria-invalid="fieldErrors.clubId ? 'true' : undefined" /><span v-if="fieldErrors.clubId" role="alert">{{ fieldErrors.clubId }}</span></label>
      <label>生命周期<select v-model="lifecycle"><option value="">全部</option><option>PENDING_REVIEW</option><option>REJECTED</option><option>PUBLISHED</option><option>CANCELLED</option></select></label>
      <label>报名状态<select v-model="registrationClosed"><option value="">全部</option><option value="false">开放</option><option value="true">已手动关闭</option></select></label>
      <button type="submit" :disabled="loading">{{ loading ? '读取中…' : '查询' }}</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="!loading && !error && !rows.length">没有符合条件的活动。</p>
    <table v-if="rows.length"><thead><tr><th>ID</th><th>活动</th><th>社团</th><th>开始时间</th><th>报名截止</th><th>状态</th><th>报名</th><th>操作</th></tr></thead><tbody>
      <tr v-for="event in rows" :key="event.eventId"><td>{{ event.eventId }}</td><td>{{ show(event.title) }}</td><td>{{ event.clubName }}（{{ event.clubStatus }}）</td><td>{{ showTime(event.startsAt) }}</td><td>{{ showTime(event.deadline) }}</td><td>{{ event.lifecycle }}</td><td>{{ event.registrationClosed ? '已关闭' : '未关闭' }}</td><td><button type="button" :disabled="loading" @click="read(event.eventId)">查看</button><button type="button" v-if="event.lifecycle === 'PUBLISHED'" @click="emit('cancel-event', event.eventId)">进入下架</button></td></tr>
    </tbody></table>
    <button type="button" v-if="hasNext" :disabled="loading" @click="next">下一页</button>
    <article v-if="detail" aria-label="管理活动详情">
      <h3>{{ show(detail.title) }}</h3>
      <p>活动 {{ detail.eventId }}；社团 {{ detail.clubId }} · {{ detail.clubName }}（{{ detail.clubStatus }}）</p>
      <p>状态 {{ detail.lifecycle }}；报名{{ detail.registrationClosed ? '已关闭' : '未关闭' }}；容量 {{ detail.capacity }}</p>
      <p>开始 {{ showTime(detail.startsAt) }}；截止 {{ showTime(detail.deadline) }}；创建 {{ showTime(detail.createdAt) }}；地点 {{ show(detail.location) }}</p>
      <p style="white-space: pre-wrap">{{ show(detail.content) }}</p>
      <p v-if="detail.publicCancellationReason" style="white-space: pre-wrap">公开取消原因：{{ detail.publicCancellationReason }}</p>
      <button type="button" v-if="detail.lifecycle === 'PUBLISHED'" @click="emit('cancel-event', detail.eventId)">进入下架</button>
    </article>
  </section>
</template>
