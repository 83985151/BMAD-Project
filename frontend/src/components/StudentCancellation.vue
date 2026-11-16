<script setup>
import { ref, watch, onBeforeUnmount } from 'vue'
import { authContextOf, validAuthContext } from '../auth-context.js'
const props=defineProps({eventId:{type:[String,Number],required:true},userId:{type:String,required:true},request:{type:Function,required:true},current:Object})
const emit=defineEmits(['changed'])
const pending=ref(null),confirming=ref(false),reason=ref(''),busy=ref(false),message=ref(''),blocked=ref(false)
let generation=0,active=true
const key=()=>`cancellation:${props.userId}:${props.eventId}`
function restore(){generation++;pending.value=null;blocked.value=false;confirming.value=false;message.value='';try{const p=JSON.parse(sessionStorage.getItem(key())||'null');if(p?.studentId===props.userId&&p?.eventId===String(props.eventId)&&typeof p.body?.requestId==='string'&&/^[1-9][0-9]*$/.test(p.body?.expectedRound)&&/^[1-9][0-9]*$/.test(p.body?.expectedVersion)&&(p.status==='UNCONFIRMED'||p.status===undefined)){ const intent={...p,status:'UNCONFIRMED'};sessionStorage.setItem(key(),JSON.stringify(intent));pending.value=intent }}catch{message.value='无法读取原取消意图，请勿重复提交。';blocked.value=true}}
async function forget(){if(busy.value)return;if(blocked.value){const owner=props.userId,turn=generation;busy.value=true;try{const me=await props.request('/api/auth/me');if(!active||turn!==generation||owner!==props.userId)return;if(String(me?.userId)!==owner||me?.role!=='STUDENT'||!validAuthContext(authContextOf(me))){message.value='请使用原账号核实后再明确放弃本地恢复。';return}}catch{message.value='无法核实原账号，已保留本地恢复意图。';return}finally{if(active)busy.value=false}}sessionStorage.removeItem(key());pending.value=null;confirming.value=false;message.value='已明确放弃本地恢复；这不撤回可能已提交的取消。'}
function stop(){generation++;blocked.value=true;confirming.value=false;message.value='登录身份或会话已变化，已隐藏私有结果。原意图仍保留，仅原账号重新进入并明确确认后可恢复。';emit('changed',null)}
async function send(){if(busy.value||blocked.value)return;busy.value=true;const turn=generation,owner=props.userId,event=String(props.eventId);const valid=()=>active&&turn===generation&&owner===props.userId&&event===String(props.eventId);const matches=me=>String(me?.userId)===owner&&me?.role==='STUDENT';try{
 const before=await props.request('/api/auth/me');if(!valid())return;const context=authContextOf(before);if(!matches(before)||!validAuthContext(context)){stop();return}
 if(!pending.value){const body={requestId:crypto.randomUUID(),expectedRound:String(props.current.round),expectedVersion:String(props.current.version),reason:reason.value.trim()||null};const intent={studentId:owner,eventId:event,status:'UNCONFIRMED',body};sessionStorage.setItem(key(),JSON.stringify(intent));pending.value=intent}
 const response=await props.request(`/api/events/${event}/registrations/cancel`,{method:'POST',body:JSON.stringify(pending.value.body)});if(!valid())return;
 const after=await props.request('/api/auth/me');if(!valid())return;if(authContextOf(response)!==context||authContextOf(after)!==context||!matches(after)){stop();return}
 if(!['REGISTRATION_CANCELLED','CANCELLATION_CONFIRMED'].includes(response.code)||!response.data?.requestResult||!response.data.current)throw new Error('取消响应无法确认');
 sessionStorage.removeItem(key());pending.value=null;confirming.value=false;message.value=response.code==='CANCELLATION_CONFIRMED'?'已确认原取消操作；下面显示最新参与结果。':'取消已确认。';emit('changed',response.data.current)
 }catch(e){if(!valid())return;if(e.status===401||e.status===403||e.authContextInvalid){stop();return}if(e.status===409){message.value="取消请求被拒绝（"+(e.code||'CONFLICT')+"）。已保留原请求，请核实本人结果；不会自动修改参数或重试。";return}message.value=pending.value?'取消结果尚未确认。读取当前结果不能证明原请求成败；请明确确认后使用原请求恢复。':(e.message||'无法开始取消。')}finally{if(active)busy.value=false}}
watch(()=>[props.userId,String(props.eventId)],restore,{immediate:true})
onBeforeUnmount(()=>{active=false;generation++})
</script>
<template><section aria-label="取消本人报名"><p v-if="message" role="status">{{message}}</p><template v-if="!pending && !blocked && current && ['EFFECTIVE','PROMOTED','WAITLISTED'].includes(current.participationState)"><button :disabled="busy" @click="confirming=true">取消本人报名</button><div v-if="confirming"><p>确认退出当前轮次？再次报名将重新排队。</p><label>取消原因（可选）<textarea v-model="reason" /></label><button :disabled="busy || Array.from(reason.trim()).length>1000" @click="send">确认取消</button><button :disabled="busy" @click="confirming=false">返回</button></div></template><template v-if="pending"><p>保留了尚未确认的原取消意图。</p><button v-if="!blocked" :disabled="busy" @click="send">确认原账号并恢复原取消请求</button><button :disabled="busy" @click="forget">明确放弃本地恢复</button></template></section></template>



