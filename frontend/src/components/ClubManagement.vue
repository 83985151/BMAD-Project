<script setup>
import { onMounted, ref } from 'vue'
const props = defineProps({ request: { type: Function, required: true } })
const clubs = ref([]), managers = ref([]), busy = ref(false), error = ref(''), message = ref('')
const loaded = ref(false)
const editing = ref(null), name = ref(''), description = ref(''), targets = ref({})
async function refresh() {
  const [nextClubs, nextManagers] = await Promise.all([props.request('/api/admin/clubs'), props.request('/api/admin/club-managers')])
  clubs.value = nextClubs; managers.value = nextManagers; loaded.value = true
  targets.value = Object.fromEntries(nextManagers.map(m => [m.userId, m.clubId ?? '']))
}
async function act(work, saved = true) {
  if (busy.value) return
  busy.value = true; error.value = ''; message.value = ''
  let committed = false
  try { await work(); committed = saved; await refresh(); message.value = saved ? '已保存，列表已刷新。' : '列表已刷新。' }
  catch (e) { error.value = committed ? `已保存，但列表刷新失败，请刷新列表确认结果。${e.message || ''}` : (e.message || '操作失败，请刷新后重试。') }
  finally { busy.value = false }
}
function edit(club) { editing.value = club.clubId; name.value = club.name; description.value = club.description }
function clear() { editing.value = null; name.value = ''; description.value = '' }
async function save() {
  await act(async () => { await props.request(editing.value ? `/api/admin/clubs/${editing.value}` : '/api/admin/clubs', { method: editing.value ? 'PUT' : 'POST', body: JSON.stringify({ name: name.value, description: description.value }) }); clear() })
}
async function disable(club) {
  if (!window.confirm(`停用“${club.name}”？已有活动、报名及负责人归属将保留；停用后不能恢复，名称永久保留。`)) return
  await act(async () => { await props.request(`/api/admin/clubs/${club.clubId}/disable`, { method: 'POST' }); if (editing.value === club.clubId) clear() })
}
async function assign(manager) { await act(() => props.request(`/api/admin/club-managers/${manager.userId}/membership`, { method: 'PUT', body: JSON.stringify({ clubId: targets.value[manager.userId] || null }) })) }
onMounted(() => act(async () => {}, false))
</script>

<template>
  <section aria-labelledby="club-title">
    <h2 id="club-title">社团管理</h2>
    <p>停用保留历史与负责人归属，禁止新业务及负责人写操作；首版不提供恢复。</p>
    <p v-if="error" role="alert">{{ error }}</p><p v-if="message" role="status">{{ message }}</p>
    <button type="button" :disabled="busy" @click="act(async () => {}, false)">刷新列表</button>
    <form @submit.prevent="save">
      <h3>{{ editing ? '编辑社团' : '创建社团' }}</h3>
      <label>社团名称<input v-model="name" required :disabled="busy || clubs.some(c => c.clubId === editing && c.status === 'DISABLED')" /></label>
      <label>简介<textarea v-model="description" :disabled="busy" /></label>
      <p>名称去除首尾空白后1–100字符，大小写不敏感且全局唯一；简介最多1000字符。</p>
      <button :disabled="busy" type="submit">保存社团</button>
      <button v-if="editing" :disabled="busy" type="button" @click="clear">取消编辑</button>
    </form>
    <table><caption>全部社团</caption><thead><tr><th>名称</th><th>简介</th><th>状态</th><th>操作</th></tr></thead><tbody>
      <tr v-for="club in clubs" :key="club.clubId"><td>{{ club.name }}</td><td>{{ club.description }}</td><td>{{ club.status === 'ACTIVE' ? '启用' : '停用' }}</td><td><button :disabled="busy" @click="edit(club)">编辑 {{ club.name }}</button><button v-if="club.status === 'ACTIVE'" :disabled="busy" @click="disable(club)">停用 {{ club.name }}</button></td></tr>
      <tr v-if="!clubs.length"><td colspan="4">{{ busy ? '加载中…' : error ? '列表加载失败，请刷新重试。' : loaded ? '暂无社团' : '等待加载' }}</td></tr>
    </tbody></table>
    <h3>负责人归属</h3>
    <p>一位负责人最多归属一个社团，保存后下一次请求生效。账号停用状态与社团停用状态分别管理。</p>
    <p>请逐位选择社团并保存，未保存的选择会在刷新后重置。</p>
    <p v-if="!managers.length">{{ busy ? '负责人加载中…' : error ? '负责人列表加载失败，请刷新重试。' : loaded ? '暂无负责人' : '等待加载' }}</p>
    <div v-for="manager in managers" :key="manager.userId">
      <label>{{ manager.username }}（{{ manager.accountStatus === 'ACTIVE' ? '账号启用' : '账号停用' }}）<select v-model="targets[manager.userId]" :disabled="busy" :aria-label="`${manager.username}的社团`"><option value="">未分配</option><option v-for="club in clubs" :key="club.clubId" :value="club.clubId">{{ club.name }}{{ club.status === 'DISABLED' ? '（停用）' : '' }}</option></select></label>
      <button :disabled="busy" @click="assign(manager)">保存 {{ manager.username }} 归属</button>
    </div>
  </section>
</template>
