<script setup>
import {ref,computed,onMounted,onBeforeUnmount} from 'vue'
const props=defineProps({eventId:{type:[String,Number],required:true},userId:{type:String,required:true},request:{type:Function,required:true},open:Boolean})
const emit=defineEmits(['changed'])
const current=ref(null),busy=ref(false),loading=ref(true),message=ref(''),pending=ref(null),verified=ref(false),known=ref(false),identityBlocked=ref(false)
const key=`registration:${props.userId}:${props.eventId}`
let active=true,controller,queryGeneration=0
const labels={EFFECTIVE:'报名成功',PROMOTED:'已转正',WAITLISTED:'候补中',CANCELLED:'已取消报名',EVENT_INVALIDATED:'活动取消，报名已失效'}
const errors={REGISTRATION_CLOSED:'报名已关闭，请核实本人结果。',DEADLINE_REACHED:'报名已截止，请核实本人结果。',EVENT_CANCELLED:'活动已取消，请查看本人结果及公开原因。',CLUB_DISABLED:'社团已停用，不能新增报名。',REQUEST_EXPIRED:'原请求已过期，请刷新本人结果。',REQUEST_MISMATCH:'请求与原意图不一致，请刷新本人结果。',REGISTRATION_CONFLICT:'报名状态已变化，请刷新本人结果。',INVALID_REGISTRATION_INPUT:'报名参数无效，请刷新后重试。'}
const canSubmit=computed(()=>!identityBlocked.value&&props.open&&known.value&&!pending.value&&!loading.value&&!busy.value&&(!current.value||current.value.participationState==='CANCELLED'))
function clear(){sessionStorage.removeItem(key);pending.value=null;verified.value=false}
async function bounded(url,options={}){const local=new AbortController();controller=local;const timer=setTimeout(()=>local.abort(),15000);try{return await Promise.race([props.request(url,{...options,signal:local.signal}),new Promise((_,reject)=>local.signal.addEventListener('abort',()=>reject(new Error('结果未知')),{once:true}))])}finally{clearTimeout(timer)}}
function blockIdentity(){queryGeneration++;current.value=null;known.value=false;verified.value=false;pending.value=null;identityBlocked.value=true;try{sessionStorage.removeItem(key)}catch{}message.value='登录身份已变化或无法确认，已停止原操作，请重新进入活动。'}
async function query(){if(busy.value||identityBlocked.value)return;const turn=++queryGeneration;const valid=()=>active&&turn===queryGeneration;verified.value=false;known.value=false;current.value=null;loading.value=true;try{
 const before=await bounded('/api/auth/me');if(!valid())return;if(String(before.userId)!==props.userId||(before.role&&before.role!=='STUDENT')){blockIdentity();return}
 const r=await bounded(`/api/events/${props.eventId}/registrations/me`);if(!valid())return
 const after=await bounded('/api/auth/me');if(!valid())return;if(String(after.userId)!==props.userId||(after.role&&after.role!=='STUDENT')||String(before.userId)!==String(after.userId)){blockIdentity();return}
 current.value=r.data;known.value=true;emit('changed');verified.value=!!pending.value;message.value=pending.value?'当前快照不证明原请求成败，请确认后重试原请求。':''
 }catch(e){if(valid()){current.value=null;known.value=false;verified.value=false;message.value=e.status===401?'会话已失效，请重新登录并进入活动。':'无法确认会话身份，请重新进入活动核实。'}}finally{if(active)loading.value=false}}
async function send(){if(busy.value||!pending.value)return;busy.value=true;verified.value=false;try{const me=await bounded('/api/auth/me');if(!active)return;if(String(me.userId)!==pending.value.studentId||String(props.eventId)!==pending.value.eventId){blockIdentity();return}const r=await bounded(`/api/events/${props.eventId}/registrations`,{method:'POST',body:JSON.stringify(pending.value.body)});if(!active)return;current.value=r.data;message.value=r.code==='REGISTRATION_EXISTS'?'已确认原报名结果。':(labels[r.data?.participationState]||'结果已确认');clear();emit('changed')}catch(e){if(!active)return;if(e.status&&e.status<500&&![401,403].includes(e.status)){clear();known.value=false;busy.value=false;await query();message.value=errors[e.code]||e.message}else message.value='结果尚未确认，请核实本人结果后确认重试原请求；重新登录后必须使用同一账号。'}finally{if(active)busy.value=false}}
async function start(){if(!canSubmit.value)return;try{const body={requestId:crypto.randomUUID(),expectedState:current.value?'CANCELLED':'ABSENT'};if(current.value){body.expectedRound=current.value.round;body.expectedVersion=current.value.version}const intent={studentId:props.userId,eventId:String(props.eventId),body};sessionStorage.setItem(key,JSON.stringify(intent));pending.value=intent;await send()}catch{message.value='无法保存请求，请启用会话存储。'}}
onMounted(()=>{try{const raw=sessionStorage.getItem(key);if(raw){const p=JSON.parse(raw);if(p.studentId===props.userId&&p.eventId===String(props.eventId)&&p.body?.requestId)pending.value=p;else pending.value={studentId:'invalid'}}}catch{pending.value={studentId:'invalid'}}query()})
onBeforeUnmount(()=>{active=false;queryGeneration++;controller?.abort()})
</script>
<template><section aria-labelledby="registration-title"><h3 id="registration-title">本人报名结果</h3>
<p v-if="loading" role="status">正在核实本人结果…</p><p v-else-if="current">{{labels[current.participationState]||current.participationState}}<span v-if="current.waitlistPosition!=null">，当前候补位置 {{current.waitlistPosition}}（读取时快照）</span><span v-if="current.publicCancellationReason">：{{current.publicCancellationReason}}</span></p><p v-else-if="known">当前没有报名记录。</p><p v-else>尚未取得本人结果。</p><p v-if="message" role="status">{{message}}</p>
<button type="button" :disabled="!canSubmit" @click="start">{{current?.participationState==='CANCELLED'?'重新报名':'报名／候补'}}</button><button type="button" :disabled="identityBlocked||busy||loading" @click="query">核实本人结果</button><button v-if="pending" type="button" :disabled="busy||loading||!verified" @click="send">确认同账号并重试原请求</button></section></template>

