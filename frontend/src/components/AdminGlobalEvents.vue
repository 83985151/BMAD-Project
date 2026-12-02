<script setup>
import { onMounted, ref } from 'vue'
import { formatBeijingMinute } from '../time-display.js'
const props = defineProps({ request: { type: Function, required: true } })
const emit = defineEmits(['cancel-event'])
const keyword = ref(''); const clubId = ref(''); const lifecycle = ref('')
const rows = ref([]); const detail = ref(null); const loading = ref(false); const error = ref(''); const afterId = ref('0'); const hasNext = ref(false)
const fieldErrors = ref({})
let submitted = { keyword: '', clubId: '', lifecycle: '' }
const draft = () => ({ keyword: keyword.value.trim(), clubId: clubId.value, lifecycle: lifecycle.value })
function query(filters, cursor) {
  const params = new URLSearchParams({ afterId: cursor })
  if (filters.keyword) params.set('keyword', filters.keyword)
  if (filters.clubId) params.set('clubId', filters.clubId)
  if (filters.lifecycle) params.set('lifecycle', filters.lifecycle)
  return params.toString()
}
const show = value => value == null || value === '' ? '未提供' : value
const showTime = value => value ? formatBeijingMinute(value) : '未提供'
const registrationClosedNow = event => event.lifecycle !== 'PUBLISHED' || event.registrationClosed || event.deadlineReached !== false
const registrationState = event => registrationClosedNow(event) ? '已关闭' : '未关闭'
const lifecycleLabels = { PENDING_REVIEW: '待审核', REJECTED: '已驳回', PUBLISHED: '已发布', CANCELLED: '已下架' }
const lifecycleName = value => lifecycleLabels[value] || value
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
  <section class="admin-events" aria-label="管理员全局活动">
    <h2>全局活动查询</h2>
    <form class="admin-events__filters" @submit.prevent="load(false)">
      <label>活动或社团<input v-model="keyword" placeholder="搜索活动或社团名称" :aria-invalid="fieldErrors.keyword ? 'true' : undefined" /><span v-if="fieldErrors.keyword" role="alert">{{ fieldErrors.keyword }}</span></label>
      <label>社团 ID<input v-model="clubId" inputmode="numeric" placeholder="全部社团" :aria-invalid="fieldErrors.clubId ? 'true' : undefined" /><span v-if="fieldErrors.clubId" role="alert">{{ fieldErrors.clubId }}</span></label>
      <label>活动状态<select v-model="lifecycle"><option value="">全部状态</option><option value="PENDING_REVIEW">待审核</option><option value="REJECTED">已驳回</option><option value="PUBLISHED">已发布</option><option value="CANCELLED">已下架</option></select></label>
      <button type="submit" :disabled="loading">{{ loading ? '读取中…' : '查询' }}</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="!loading && !error && !rows.length">没有符合条件的活动。</p>
    <div class="admin-events__table-wrap" v-if="rows.length"><table><thead><tr><th>ID</th><th>活动</th><th>社团</th><th>开始时间</th><th>报名截止</th><th>活动状态</th><th>报名状态</th><th>操作</th></tr></thead><tbody>
      <tr v-for="event in rows" :key="event.eventId"><td>{{ event.eventId }}</td><td class="admin-events__title">{{ show(event.title) }}</td><td>{{ event.clubName }}</td><td>{{ showTime(event.startsAt) }}</td><td>{{ showTime(event.deadline) }}</td><td>{{ lifecycleName(event.lifecycle) }}</td><td><span class="admin-events__badge" :class="registrationClosedNow(event) ? 'admin-events__badge--closed' : 'admin-events__badge--open'">{{ registrationState(event) }}</span></td><td><div class="admin-events__actions"><button type="button" :disabled="loading" @click="read(event.eventId)">查看</button><button type="button" v-if="event.lifecycle === 'PUBLISHED'" @click="emit('cancel-event', event.eventId)">进入下架</button></div></td></tr>
    </tbody></table>
    </div>
    <button type="button" v-if="hasNext" :disabled="loading" @click="next">下一页</button>
    <article v-if="detail" class="admin-events__detail" aria-label="管理活动详情">
      <header class="admin-events__detail-head"><div><p class="admin-events__eyebrow">活动详情 · #{{ detail.eventId }}</p><h3>{{ show(detail.title) }}</h3></div><span class="admin-events__badge" :class="registrationClosedNow(detail) ? 'admin-events__badge--closed' : 'admin-events__badge--open'">报名{{ registrationState(detail) }}</span></header>
      <dl class="admin-events__facts">
        <div><dt>所属社团</dt><dd>{{ detail.clubName }}</dd></div>
        <div><dt>活动状态</dt><dd>{{ lifecycleName(detail.lifecycle) }}</dd></div>
        <div><dt>活动时间</dt><dd>{{ showTime(detail.startsAt) }}</dd></div>
        <div><dt>报名截止</dt><dd>{{ showTime(detail.deadline) }}</dd></div>
        <div><dt>活动地点</dt><dd>{{ show(detail.location) }}</dd></div>
        <div><dt>活动容量</dt><dd>{{ detail.capacity }} 人</dd></div>
      </dl>
      <div class="admin-events__content"><h4>活动内容</h4><p>{{ show(detail.content) }}</p></div>
      <div v-if="detail.publicCancellationReason" class="admin-events__content"><h4>下架原因</h4><p>{{ detail.publicCancellationReason }}</p></div>
    </article>
  </section>
</template>
