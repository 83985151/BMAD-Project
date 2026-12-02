<script setup>
import { formatBeijingMinute } from '../time-display.js'
import { onMounted, onBeforeUnmount, watch, ref } from 'vue'
import StudentRegistration from './StudentRegistration.vue'
const props=defineProps({userId:{type:String,default:''},eventId:{type:[String,Number],required:true},request:{type:Function,required:true}})
const emit=defineEmits(['back'])
const detail=ref(null),busy=ref(true),error=ref(''),notFound=ref(false)
const statusLabels={OPEN:'可报名',FULL:'名额已满',NOT_STARTED:'报名未开始',MANUALLY_CLOSED:'报名已关闭',DEADLINE_REACHED:'报名已截止'}
const formatShanghai = formatBeijingMinute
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
 <section class="student-event-detail" aria-labelledby="student-event-detail-title">
  <header class="student-event-detail__header"><div><p class="student-event-detail__eyebrow">活动详情</p><h2 id="student-event-detail-title">{{detail?.title||'活动详情'}}</h2><p v-if="detail" class="student-event-detail__subtitle">{{detail.clubName}} · {{detail.location}}</p></div><button type="button" class="manager-events__secondary" @click="emit('back')">返回活动列表</button></header>
  <p v-if="busy" role="status">活动详情加载中…</p>
  <template v-else-if="detail">
   <div class="student-event-detail__status"><span class="student-events__status" :class="`student-events__status--${(detail.registrationStatus || '').toLowerCase()}`">{{statusLabels[detail.registrationStatus]||detail.registrationStatus}}</span><span>剩余 {{detail.remainingCapacity}} / {{detail.capacity}} 名额</span></div>
   <div class="student-event-detail__content"><h3>活动介绍</h3><p>{{detail.content}}</p></div>
   <h3 class="student-event-detail__section-title">活动与报名信息</h3><dl class="student-event-detail__facts">
    <div><dt>社团</dt><dd>{{detail.clubName}}</dd></div>
    <div><dt>地点</dt><dd>{{detail.location}}</dd></div>
    <div><dt>开始时间</dt><dd>{{formatShanghai(detail.startsAt)}}</dd></div>
    <div><dt>报名开始</dt><dd>{{detail.registrationStartsAt ? formatShanghai(detail.registrationStartsAt) : '发布后即开放（历史活动）'}}</dd></div>
    <div><dt>报名截止</dt><dd>{{formatShanghai(detail.deadline)}}</dd></div>
    <div><dt>活动容量</dt><dd>{{detail.capacity}}</dd></div>
    <div><dt>有效报名人数</dt><dd>{{detail.occupiedCount}}</dd></div>
    <div><dt>剩余名额</dt><dd>{{detail.remainingCapacity}}</dd></div>
    <div><dt>报名状态</dt><dd>{{statusLabels[detail.registrationStatus]||detail.registrationStatus}}</dd></div>
   </dl>
  </template>
  <div v-else>
   <p role="alert">{{error}}</p>
   <button v-if="!notFound" type="button" @click="load">重试详情</button>
  </div>
 <div v-if="userId" v-show="!!detail" class="student-event-detail__participation"><StudentRegistration :key="String(eventId)+':'+userId" :event-id="eventId" :user-id="userId" :request="request" :open="!!detail && ['OPEN','FULL'].includes(detail.registrationStatus)" @changed="load" /></div>
 </section>
</template>
