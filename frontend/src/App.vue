<script setup>
import { ref, onMounted } from 'vue'
const username = ref(''); const password = ref(''); const identity = ref(null)
const error = ref(''); const busy = ref(false); const logoutBusy = ref(false); let csrf = ''
async function loadCsrf() { const r = await fetch('/api/auth/csrf'); if (!r.ok) throw new Error('无法获取安全令牌，请稍后重试。'); const token = (await r.json()).token; if (!token) throw new Error('安全令牌响应无效，请稍后重试。'); csrf = token }
async function loadMe() { const r = await fetch('/api/auth/me'); if (r.ok) identity.value = await r.json() }
async function login() { busy.value = true; error.value = ''; try { if (!csrf) await loadCsrf(); const r = await fetch('/api/auth/login', { method:'POST', headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf}, body:JSON.stringify({username:username.value,password:password.value}) }); if (!r.ok) throw new Error('用户名或密码错误，或账号已停用。'); identity.value = await r.json(); password.value = ''; csrf = ''; await loadCsrf() } catch(e) { error.value = e.message } finally { busy.value = false } }
async function logout() { if (logoutBusy.value) return; logoutBusy.value = true; error.value = ''; try { if (!csrf) await loadCsrf(); const r = await fetch('/api/auth/logout', { method:'POST', headers:{'X-CSRF-TOKEN':csrf} }); if (!r.ok) throw new Error('退出登录失败，请稍后重试。'); identity.value = null; csrf = ''; await loadCsrf() } catch(e) { error.value = e.message } finally { logoutBusy.value = false } }
onMounted(async () => { try { await loadCsrf(); await loadMe() } catch { error.value = '暂未连接后端，请按 README 启动服务后重试。' } })
</script>

<template>
  <main>
    <p class="eyebrow">社团活动报名与名额管理</p>
    <h1>登录</h1>
    <p v-if="error" role="alert" class="unavailable">{{ error }}</p>
    <section v-if="!identity" aria-labelledby="login-title">
      <h2 id="login-title">使用项目账号登录</h2>
      <form @submit.prevent="login">
        <label>用户名<input v-model="username" required autocomplete="username" /></label>
        <label>密码<input v-model="password" required type="password" autocomplete="current-password" /></label>
        <button type="submit" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
      </form>
    </section>
    <section v-else aria-labelledby="welcome-title">
      <h2 id="welcome-title">登录成功</h2>
      <p role="status">{{ identity.username }}（{{ identity.role }}）</p>
      <button type="button" :disabled="logoutBusy" @click="logout">{{ logoutBusy ? '退出中…' : '退出登录' }}</button>
    </section>
    <p class="note">当前页面不会使用模拟名额或伪造登录结果代替业务功能。</p>
  </main>
</template>
