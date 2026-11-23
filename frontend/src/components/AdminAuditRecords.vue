<script setup>
import { onMounted, ref } from 'vue'
const props = defineProps({ request: { type: Function, required: true } })
const objectType=ref(''); const objectId=ref(''); const action=ref(''); const actorUserId=ref(''); const from=ref(''); const to=ref('')
const records=ref([]); const nextCursor=ref(null); const detail=ref(null); const loading=ref(false); const error=ref(''); const fieldErrors=ref({})
let submitted={objectType:'',objectId:'',action:'',actorUserId:'',from:'',to:''}; let pendingCursor=null
const formatter=new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',fractionalSecondDigits:3,hour12:false})
const draft=()=>({objectType:objectType.value,objectId:objectId.value,action:action.value,actorUserId:actorUserId.value,from:from.value,to:to.value})
function query(filters,cursor){const p=new URLSearchParams();Object.entries(filters).forEach(([k,v])=>{if(v)p.set(k,v)});if(cursor)p.set('after',cursor);return p.toString()}
async function load(next=false){if(loading.value)return;const filters=next?submitted:draft();const cursor=next?(pendingCursor??nextCursor.value):null;loading.value=true;error.value='';fieldErrors.value={};if(!next){detail.value=null;records.value=[];nextCursor.value=null;pendingCursor=null}try{const page=await props.request(`/api/admin/audit-records?${query(filters,cursor)}`);submitted={...filters};records.value=page.records;nextCursor.value=page.nextCursor??null;pendingCursor=null}catch(e){error.value=e.message||'读取操作记录失败';fieldErrors.value=e.fieldErrors||{};if(e.fieldErrors?.after){nextCursor.value=null;pendingCursor=null;records.value=[];error.value="游标版本不支持，请点击查询刷新首屏。"}else if(next)pendingCursor=cursor}finally{loading.value=false}}
async function read(id){if(loading.value)return;loading.value=true;error.value='';detail.value=null;try{detail.value=await props.request(`/api/admin/audit-records/${encodeURIComponent(id)}`)}catch(e){error.value=e.message||'读取操作详情失败'}finally{loading.value=false}}
const showTime=v=>v?formatter.format(new Date(v)):'未提供'
onMounted(()=>load())
</script>
<template>
 <section aria-label="管理员操作记录"><h2>操作记录</h2><form @submit.prevent="load(false)">
  <label>对象类型<select v-model="objectType" :aria-invalid="fieldErrors.objectType?'true':undefined"><option value="">全部</option><option>EVENT</option><option>REGISTRATION</option></select><span v-if="fieldErrors.objectType" role="alert">{{fieldErrors.objectType}}</span></label>
  <label>对象 ID<input v-model="objectId" inputmode="numeric" :aria-invalid="fieldErrors.objectId?'true':undefined"/><span v-if="fieldErrors.objectId" role="alert">{{fieldErrors.objectId}}</span></label>
  <label>操作<select v-model="action" :aria-invalid="fieldErrors.action?'true':undefined"><option value="">全部</option><option>APPROVE</option><option>REJECT</option><option>CANCEL</option><option>ADMIN_CANCEL</option></select><span v-if="fieldErrors.action" role="alert">{{fieldErrors.action}}</span></label>
  <label>操作者 ID<input v-model="actorUserId" inputmode="numeric" :aria-invalid="fieldErrors.actorUserId?'true':undefined"/><span v-if="fieldErrors.actorUserId" role="alert">{{fieldErrors.actorUserId}}</span></label><label>起始时间<input v-model="from" type="text" placeholder="2026-11-19T00:00:00+08:00" :aria-invalid="fieldErrors.from?'true':undefined"/><span v-if="fieldErrors.from" role="alert">{{fieldErrors.from}}</span></label><label>结束时间<input v-model="to" type="text" placeholder="2026-11-20T00:00:00+08:00" :aria-invalid="fieldErrors.to?'true':undefined"/><span v-if="fieldErrors.to" role="alert">{{fieldErrors.to}}</span></label><button :disabled="loading">{{loading?'读取中…':'查询'}}</button>
 </form><p v-if="error" role="alert">{{error}}</p><p v-if="!loading&&!error&&!records.length">没有符合条件的操作记录。</p>
 <table v-if="records.length"><thead><tr><th>时间</th><th>对象</th><th>社团</th><th>操作</th><th>操作者</th><th>原因</th><th></th></tr></thead><tbody><tr v-for="r in records" :key="r.recordId"><td>{{showTime(r.occurredAt)}}</td><td>{{r.objectTitle}}（{{r.objectId}}）</td><td>{{r.clubName}}（{{r.clubId}}）</td><td>{{r.action}}</td><td>{{r.actorUsername}}（{{r.actorUserId}}）</td><td style="white-space:pre-wrap">{{r.reason}}</td><td><button type="button" :disabled="loading" @click="read(r.recordId)">查看</button></td></tr></tbody></table>
 <button v-if="nextCursor" type="button" :disabled="loading" @click="load(true)">下一页</button><article v-if="detail" aria-label="操作记录详情"><h3>{{detail.action}} · {{detail.objectTitle}}</h3><p>记录 {{detail.recordId}}；对象 {{detail.objectType}} {{detail.objectId}}</p><p>社团 {{detail.clubName}}（{{detail.clubId}}）；操作者 {{detail.actorUsername}}（{{detail.actorUserId}}）</p><p>时间 {{showTime(detail.occurredAt)}}</p><p style="white-space:pre-wrap">{{detail.recordId.startsWith('REVIEW:')?'审核意见：'+(detail.opinion??''):detail.objectType==='REGISTRATION'?'管理员处置原因：'+(detail.reason??''):'公开原因：'+(detail.publicReason??'')}}</p></article>
 </section>
</template>
