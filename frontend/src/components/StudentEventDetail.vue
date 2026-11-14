<script setup>
import { onMounted, onBeforeUnmount, watch, ref } from 'vue'
import StudentRegistration from './StudentRegistration.vue'
const props=defineProps({userId:{type:String,default:''},eventId:{type:[String,Number],required:true},request:{type:Function,required:true}})
const emit=defineEmits(['back'])
const detail=ref(null),busy=ref(true),error=ref(''),notFound=ref(false)
const statusLabels={OPEN:'可报名',FULL:'名额已满',MANUALLY_CLOSED:'报名已关闭',DEADLINE_REACHED:'报名已截止'}
const shanghaiFormatter=new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'})
function formatShanghai(value){const parts=Object.fromEntries(shanghaiFormatter.formatToParts(new Date(value)).map(part=>[part.type,part.value]));return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}:${parts.second}`}
let active=true,generation=0
async function load(){
 const turn=++generation,id=String(props.eventId)
 const valid=()=>active&&turn===generation&&id===String(props.eventId)
 busy.value=true;error.value='';notFound.value=false;detail.value=null
 try{const result=await props.request('/api/student/events/'+id);if(valid())detail.value=result}
 catch(e){if(valid()){notFound.value=e.status===404;error.value=notFound.value?'活动不存在或当前不可见。':(e.message||'活动详情加载失败，请稍后重试。')}}
 finally{if(valid())busy.value=false}
}
watch(()=>props.eventId,load)
onBeforeUnmount(()=>{active=false;generation++})
onMounted(load)
</script>

<template>
 <section aria-labelledby="student-event-detail-title">
  <h2 id="student-event-detail-title">{{detail?.title||'活动详情'}}</h2>
  <button type="button" @click="emit('back')">返回活动列表</button>
  <p v-if="busy" role="status">活动详情加载中…</p>
  <template v-else-if="detail">
   <p>{{detail.content}}</p>
   <dl>
    <dt>社团</dt><dd>{{detail.clubName}}</dd>
    <dt>地点</dt><dd>{{detail.location}}</dd>
    <dt>开始时间</dt><dd>{{formatShanghai(detail.startsAt)}}（Asia/Shanghai）</dd>
    <dt>报名截止</dt><dd>{{formatShanghai(detail.deadline)}}（Asia/Shanghai）</dd>
    <dt>活动容量</dt><dd>{{detail.capacity}}</dd>
    <dt>有效报名人数</dt><dd>{{detail.occupiedCount}}</dd>
    <dt>剩余名额</dt><dd>{{detail.remainingCapacity}}</dd>
    <dt>报名状态</dt><dd>{{statusLabels[detail.registrationStatus]||detail.registrationStatus}}</dd>
   </dl>
   <p>状态计算时间：{{formatShanghai(detail.evaluatedAt)}}（Asia/Shanghai）</p>
  </template>
  <div v-else>
   <p role="alert">{{error}}</p>
   <button v-if="!notFound" type="button" @click="load">重试详情</button>
  </div>
 <StudentRegistration :key="String(eventId)+':'+userId" v-if="userId" :event-id="eventId" :user-id="userId" :request="request" :open="!!detail && ['OPEN','FULL'].includes(detail.registrationStatus)" @changed="load" />
 </section>
</template>
