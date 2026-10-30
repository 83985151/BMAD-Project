<script setup>
import { ref, onMounted } from 'vue'
const state = ref('checking')
const message = ref('正在检查后端与数据库连接…')
async function check() {
  state.value = 'checking'
  message.value = '正在检查后端与数据库连接…'
  try {
    const response = await fetch('/api/system/health', { signal: AbortSignal.timeout(5000) })
    const result = await response.json()
    if (!response.ok || result.status !== 'UP') throw new Error('unavailable')
    state.value = 'ready'
    message.value = '后端与数据库连接正常。'
  } catch {
    state.value = 'unavailable'
    message.value = '暂未连接后端或数据库，请按 README 启动服务后重试。'
  }
}
onMounted(check)
</script>

<template>
  <main>
    <p class="eyebrow">社团活动报名与名额管理</p>
    <h1>基础工程检查</h1>
    <p>这里用于三位成员核对开发环境。登录、活动和报名功能将按故事逐步实现。</p>
    <section aria-labelledby="status-title">
      <h2 id="status-title">连接状态</h2>
      <p role="status" :class="state">{{ message }}</p>
      <button type="button" :disabled="state === 'checking'" @click="check">重新检查</button>
    </section>
    <p class="note">当前页面不会使用模拟名额或伪造登录结果代替业务功能。</p>
  </main>
</template>
