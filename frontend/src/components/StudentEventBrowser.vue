<script setup>
import { formatBeijingMinute } from '../time-display.js'
import { onMounted, ref } from 'vue'
import StudentEventDetail from './StudentEventDetail.vue'
const props=defineProps({userId:{type:String,default:''},request:{type:Function,required:true}})
const items=ref([]),keyword=ref(''),committedKeyword=ref(''),page=ref(0),size=ref(20),totalPages=ref(0),totalElements=ref(0)
const busy=ref(false),error=ref(''),loaded=ref(false),evaluatedAt=ref('')
const lastRequest=ref({page:0,keyword:''})
const selectedEventId=ref(null)
const statusLabels={OPEN:'可报名',FULL:'名额已满',NOT_STARTED:'报名未开始',MANUALLY_CLOSED:'报名已关闭',DEADLINE_REACHED:'报名已截止'}
const formatShanghai = formatBeijingMinute
async function load(request={page:0,keyword:committedKeyword.value}){
 if(busy.value)return
 const snapshot={page:request.page,keyword:request.keyword};lastRequest.value=snapshot
 busy.value=true;error.value='';loaded.value=false;items.value=[]
 try{
  const query=new URLSearchParams({page:String(snapshot.page),size:String(size.value)})
  if(snapshot.keyword)query.set('keyword',snapshot.keyword)
  const result=await props.request('/api/student/events?'+query)
  items.value=result.items;page.value=result.page;totalPages.value=result.totalPages;totalElements.value=result.totalElements;evaluatedAt.value=result.evaluatedAt;loaded.value=true
 }catch(e){error.value=e.message||'活动加载失败，请稍后重试。'}
 finally{busy.value=false}
}
function search(){committedKeyword.value=keyword.value.trim();load({page:0,keyword:committedKeyword.value})}
function move(target){load({page:target,keyword:committedKeyword.value})}
function retry(){load(lastRequest.value)}
function openDetail(eventId){selectedEventId.value=eventId}
function closeDetail(){selectedEventId.value=null}
onMounted(()=>load({page:0,keyword:''}))
defineExpose({load})
</script>

<template>
 <StudentEventDetail v-if="selectedEventId" :event-id="selectedEventId" :user-id="userId" :request="request" @back="closeDetail" />
 <section v-else aria-labelledby="student-events-title">
  <h2 id="student-events-title">浏览活动</h2>
  <form role="search" @submit.prevent="search">
   <label>搜索活动或社团<input v-model="keyword" placeholder="输入活动标题或社团名称" /></label>
   <button type="submit" :disabled="busy">{{busy?'搜索中…':'搜索'}}</button>
  </form>
  <p v-if="error" role="alert">{{error}}</p>
  <button v-if="error" type="button" @click="retry">重试</button>
  <p v-else-if="busy" role="status">活动加载中…</p>
  <p v-else-if="loaded && !items.length" role="status">没有找到符合条件的活动。</p>
  <div v-if="loaded && items.length" class="student-events__summary"><span>共 {{totalElements}} 个活动</span><small>状态计算时间：{{formatShanghai(evaluatedAt)}}</small></div>
  <div v-if="items.length" class="student-events__table-wrap"><table aria-label="可浏览活动列表">
   <thead><tr><th scope="col">活动</th><th scope="col">社团</th><th scope="col">地点</th><th scope="col">活动开始</th><th scope="col">报名截止</th><th scope="col">报名状态</th><th scope="col">操作</th></tr></thead>
   <tbody><tr v-for="event in items" :key="event.eventId">
    <td><strong>{{event.title}}</strong><small v-if="event.registrationStartsAt">报名开始 {{formatShanghai(event.registrationStartsAt)}}</small><small v-else>发布后即开放</small></td>
    <td>{{event.clubName}}</td><td>{{event.location}}</td><td>{{formatShanghai(event.startsAt)}}</td><td>{{formatShanghai(event.deadline)}}</td>
    <td><span class="student-events__status" :class="`student-events__status--${(event.registrationStatus || '').toLowerCase()}`">{{statusLabels[event.registrationStatus]||event.registrationStatus}}</span></td>
    <td><button type="button" @click="openDetail(event.eventId)">查看详情</button></td>
   </tr></tbody>
  </table></div>
  <nav v-if="loaded && totalPages>1" aria-label="活动分页">
   <button type="button" :disabled="busy||page===0" @click="move(page-1)">上一页</button>
   <span>第 {{page+1}} / {{totalPages}} 页</span>
   <button type="button" :disabled="busy||page+1>=totalPages" @click="move(page+1)">下一页</button>
  </nav>
 </section>
</template>
