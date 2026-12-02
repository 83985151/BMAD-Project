<script setup>
import { onMounted, ref } from 'vue'
const props = defineProps({ request: { type: Function, required: true } })
const clubs = ref([]), managers = ref([]), busy = ref(false), error = ref(''), message = ref('')
const loaded = ref(false)
const editing = ref(null), name = ref(''), description = ref(''), targets = ref({})
const screen = ref('list')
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
function edit(club) { editing.value = club.clubId; name.value = club.name; description.value = club.description; screen.value = 'form' }
function clear() { editing.value = null; name.value = ''; description.value = ''; screen.value = 'list' }
function create() { clear(); screen.value = 'form' }
function showMembership() { screen.value = 'membership' }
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
  <section aria-labelledby="club-title" class="club-page">
    <div class="club-page-heading">
      <div>
        <button v-if="screen !== 'list'" class="club-back" type="button" :disabled="busy" @click="clear">← 返回社团列表</button>
        <h2 id="club-title">{{ screen === 'list' ? '社团列表' : screen === 'membership' ? '负责人归属' : editing ? '编辑社团' : '新建社团' }}</h2>
        <p>{{ screen === 'list' ? '查看社团状态，创建新社团或管理负责人归属。' : screen === 'membership' ? '为社团负责人选择所属社团，保存后生效。' : '填写社团名称与简介后保存。' }}</p>
      </div>
      <div v-if="screen === 'list'" class="club-toolbar">
        <button type="button" class="club-secondary" :disabled="busy" @click="act(async () => {}, false)">刷新列表</button>
        <button type="button" class="club-secondary" :disabled="busy" @click="showMembership">负责人归属</button>
        <button type="button" :disabled="busy" @click="create">＋ 新建社团</button>
      </div>
    </div>
    <p v-if="error" role="alert">{{ error }}</p><p v-if="message" role="status">{{ message }}</p>
    <template v-if="screen === 'list'">
      <p class="club-note">停用后保留历史和负责人归属，禁止新业务；首版不提供恢复。</p>
      <div class="club-table-wrap"><table><thead><tr><th>名称</th><th>简介</th><th>状态</th><th>操作</th></tr></thead><tbody>
        <tr v-for="club in clubs" :key="club.clubId"><td class="club-name">{{ club.name }}</td><td class="club-description">{{ club.description || '—' }}</td><td><span class="club-status" :class="club.status === 'ACTIVE' ? 'club-status-active' : 'club-status-disabled'">{{ club.status === 'ACTIVE' ? '启用' : '停用' }}</span></td><td><div class="club-row-actions"><button class="club-secondary" :aria-label="`编辑 ${club.name}`" :disabled="busy" @click="edit(club)">编辑</button><button v-if="club.status === 'ACTIVE'" class="club-danger" :aria-label="`停用 ${club.name}`" :disabled="busy" @click="disable(club)">停用</button></div></td></tr>
        <tr v-if="!clubs.length"><td colspan="4">{{ busy ? '加载中…' : error ? '列表加载失败，请刷新重试。' : loaded ? '暂无社团，点击“新建社团”开始创建。' : '等待加载' }}</td></tr>
      </tbody></table></div>
    </template>
    <form v-else-if="screen === 'form'" class="club-form" @submit.prevent="save">
      <label>社团名称<input v-model="name" required :disabled="busy || clubs.some(c => c.clubId === editing && c.status === 'DISABLED')" /></label>
      <label>简介<textarea v-model="description" :disabled="busy" /></label>
      <p class="club-note">名称去除首尾空白后 1–100 字符，大小写不敏感且全局唯一；简介最多 1000 字符。</p>
      <div class="club-form-actions">
        <button :disabled="busy" type="submit">保存社团</button>
        <button class="club-secondary" :disabled="busy" type="button" @click="clear">取消</button>
      </div>
    </form>
    <div v-else class="club-memberships">
      <p class="club-note">这里列出系统中所有社团负责人账号，共 {{ managers.length }} 位。每位负责人最多归属一个社团；请逐行选择并保存。保存一行后会刷新列表，其他未保存的选择将重置。</p>
      <p v-if="!managers.length">{{ busy ? '负责人加载中…' : error ? '负责人列表加载失败，请刷新重试。' : loaded ? '暂无负责人' : '等待加载' }}</p>
      <div v-else class="club-table-wrap"><table class="club-manager-table"><thead><tr><th>负责人账号</th><th>账号状态</th><th>所属社团</th><th>操作</th></tr></thead><tbody>
        <tr v-for="manager in managers" :key="manager.userId">
          <td class="club-name">{{ manager.username }}</td>
          <td>{{ manager.accountStatus === 'ACTIVE' ? '启用' : '停用' }}</td>
          <td><label class="club-manager-select"><span class="sr-only">{{ manager.username }}的社团</span><select v-model="targets[manager.userId]" :disabled="busy" :aria-label="`${manager.username}的社团`"><option value="">未分配</option><option v-for="club in clubs" :key="club.clubId" :value="club.clubId">{{ club.name }}{{ club.status === 'DISABLED' ? '（停用）' : '' }}</option></select></label></td>
          <td><button :aria-label="`保存 ${manager.username} 归属`" :disabled="busy" @click="assign(manager)">保存归属</button></td>
        </tr>
      </tbody></table></div>
    </div>
  </section>
</template>

<style scoped>
.club-page-heading { display: flex; justify-content: space-between; align-items: flex-start; flex-wrap: wrap; gap: 16px 24px; margin-bottom: 20px; }
.club-page-heading h2 { margin: 0 0 6px; }
.club-page-heading p { margin: 0; color: #71819b; }
.club-toolbar { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin: 0; }
.club-back { background: transparent; color: #2b55dd; padding: 0 0 16px; box-shadow: none; }
.club-back:hover:not(:disabled) { background: transparent; box-shadow: none; }
.club-secondary { background: #eff3fc; color: #2449c5; }
.club-secondary:hover:not(:disabled) { background: #e1eaff; }
.club-danger { background: #fff1f1; color: #b33a49; }
.club-danger:hover:not(:disabled) { background: #ffe3e6; }
.club-note { color: #71819b; font-size: .9rem; }
.club-table-wrap { overflow-x: auto; }
.club-table-wrap table { min-width: 620px; }
.club-name { font-weight: 700; }
.club-description { max-width: 360px; overflow-wrap: anywhere; }
.club-status { display: inline-flex; padding: 4px 11px; border-radius: 999px; font-size: .82rem; font-weight: 700; }
.club-status-active { background: #e8f8ed; color: #227844; }
.club-status-disabled { background: #f1f3f7; color: #68758d; }
.club-form { max-width: 760px; margin: 28px 0 12px; }
.club-form-actions, .club-row-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
.club-form-actions { justify-content: flex-end; margin-top: 8px; }
.club-row-actions button { white-space: nowrap; }
.club-memberships { width: 100%; }
.club-manager-table { min-width: 680px; }
.club-manager-table td { vertical-align: middle; }
.club-manager-select { min-width: 220px; }
.club-manager-select select { min-height: 40px; }
.club-manager-table button { white-space: nowrap; }
.sr-only { position: absolute; width: 1px; height: 1px; padding: 0; margin: -1px; overflow: hidden; clip: rect(0, 0, 0, 0); white-space: nowrap; border: 0; }
@media (max-width: 600px) {
  .club-page-heading { display: grid; }
  .club-form-actions { justify-content: stretch; }
  .club-form-actions button { flex: 1 1 auto; }
  .club-row-actions { gap: 8px; }
}
</style>
