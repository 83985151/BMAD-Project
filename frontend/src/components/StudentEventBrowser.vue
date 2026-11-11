<script setup>
import { onMounted, ref } from 'vue'
const props=defineProps({request:{type:Function,required:true}})
const items=ref([]),keyword=ref(''),page=ref(0),size=ref(20),totalPages=ref(0),totalElements=ref(0)
const busy=ref(false),error=ref(''),loaded=ref(false),evaluatedAt=ref('')
const statusLabels={OPEN:'可报名',FULL:'名额已满',MANUALLY_CLOSED:'报名已关闭',DEADLINE_REACHED:'报名已截止'}
async function load(target=0){
 if(busy.value)return
 busy.value=true;error.value='';loaded.value=false;items.value=[]
 try{
  const query=new URLSearchParams({page:String(target),size:String(size.value)})
  if(keyword.value.trim())query.set('keyword',keyword.value.trim())
  const result=await props.request('/api/student/events?'+query)
  items.value=result.items;page.value=result.page;totalPages.value=result.totalPages;totalElements.value=result.totalElements;evaluatedAt.value=result.evaluatedAt;loaded.value=true
 }catch(e){error.value=e.message||'活动加载失败，请稍后重试。'}
 finally{busy.value=false}
}
function search(){load(0)}
onMounted(()=>load())
defineExpose({load})
</script>

<template>
 <section aria-labelledby="student-events-title">
  <h2 id="student-events-title">浏览活动</h2>
  <form role="search" @submit.prevent="search">
   <label>搜索活动或社团<input v-model="keyword" placeholder="输入活动标题或社团名称" /></label>
   <button type="submit" :disabled="busy">{{busy?'搜索中…':'搜索'}}</button>
  </form>
  <p v-if="error" role="alert">{{error}}</p>
  <button v-if="error" type="button" @click="load(page)">重试</button>
  <p v-else-if="busy" role="status">活动加载中…</p>
  <p v-else-if="loaded && !items.length" role="status">没有找到符合条件的活动。</p>
  <p v-if="loaded && items.length">共 {{totalElements}} 个活动，本页状态计算时间：{{evaluatedAt}}</p>
  <article v-for="event in items" :key="event.eventId">
   <h3>{{event.title}}</h3>
   <p>{{event.clubName}} · {{event.location}}</p>
   <p>开始：{{new Date(event.startsAt).toLocaleString()}}；报名截止：{{new Date(event.deadline).toLocaleString()}}</p>
   <strong>{{statusLabels[event.registrationStatus]||event.registrationStatus}}</strong>
  </article>
  <nav v-if="loaded && totalPages>1" aria-label="活动分页">
   <button type="button" :disabled="busy||page===0" @click="load(page-1)">上一页</button>
   <span>第 {{page+1}} / {{totalPages}} 页</span>
   <button type="button" :disabled="busy||page+1>=totalPages" @click="load(page+1)">下一页</button>
  </nav>
 </section>
</template>
