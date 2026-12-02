<script setup>
import {ref,watch,toRaw,onBeforeUnmount} from 'vue'
import {authContextOf} from '../auth-context.js'
import {formatBeijingMinute} from '../time-display.js'
const props=defineProps({request:{type:Function,required:true},identity:{type:Object,required:true}})
const eventId=ref(''),view=ref('effective'),rows=ref([]),cursor=ref(null),selected=ref(null),reason=ref(''),message=ref(''),busy=ref(false),pending=ref(null),blocked=ref(false)
let active=true,generation=0
const id=v=>typeof v==='string'&&/^[1-9][0-9]*$/.test(v)&&BigInt(v)<=9223372036854775807n
const keys=(o,n)=>o&&typeof o==='object'&&!Array.isArray(o)&&Object.keys(o).sort().join(',')===n.sort().join(',')
const marker=()=>{const context=authContextOf(toRaw(props.identity));if(!id(props.identity.userId)||!context)throw Error('untrusted');return `admin-remediation:v1:${props.identity.userId}:${context}`}
function validIntent(x){return keys(x,['schema','eventId','registrationId','body'])&&x.schema===1&&id(x.eventId)&&id(x.registrationId)&&keys(x.body,['requestId','expectedRound','expectedVersion','action','abnormalType','reason'])&&/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(x.body.requestId)&&id(x.body.expectedRound)&&typeof x.body.expectedVersion==='string'&&/^(0|[1-9][0-9]*)$/.test(x.body.expectedVersion)&&BigInt(x.body.expectedVersion)<=9223372036854775807n&&x.body.action==='ADMIN_CANCEL'&&x.body.abnormalType==='MANUAL_POLICY_VIOLATION'&&typeof x.body.reason==='string'&&x.body.reason===x.body.reason.trim()&&[...x.body.reason].length>=1&&[...x.body.reason].length<=1000}
function restore(){try{const value=sessionStorage.getItem(marker());if(value!==null){const intent=JSON.parse(value);if(!validIntent(intent))throw Error('invalid');pending.value=intent;eventId.value=intent.eventId;message.value='写入结果未知；请手动以原请求核实。'}blocked.value=false}catch{blocked.value=true;message.value='恢复记录损坏或存储不可用，已阻止新处置；请恢复会话存储后重新进入。'}}
function save(intent){try{if(!validIntent(intent))throw Error('invalid');const value=JSON.stringify(intent);sessionStorage.setItem(marker(),value);if(sessionStorage.getItem(marker())!==value)throw Error('unreliable');return true}catch{blocked.value=true;message.value='无法可靠保存恢复记录，未发送处置请求。';return false}}
function clear(intent,key){try{const value=sessionStorage.getItem(key);if(value!==JSON.stringify(intent))throw Error('changed');sessionStorage.removeItem(key);if(sessionStorage.getItem(key)!==null)throw Error('not removed');pending.value=null;return true}catch{blocked.value=true;message.value='无法清除恢复记录，已阻止新处置；保留原请求供核实。';return false}}
restore()
onBeforeUnmount(()=>{active=false;generation++})
const current=(turn,owner)=>active&&turn===generation&&owner===props.identity
watch(()=>props.identity,()=>{generation++;rows.value=[];selected.value=null;pending.value=null;cursor.value=null;reason.value='';message.value='身份已变化，请重新进入。';busy.value=false;blocked.value=false;restore()})
function verify(body){if(!authContextOf(toRaw(props.identity))||authContextOf(body)!==authContextOf(toRaw(props.identity)))throw Error('身份已变化，请重新进入。')}
async function load(next=false){if(busy.value)return;if(!id(eventId.value)){message.value='请填写有效的活动编号，可从「全局活动」列表的 ID 列获取。';return}const turn=++generation,owner=props.identity;busy.value=true;try{const body=await props.request(`/api/admin/events/${eventId.value}/registrations?view=${view.value}${next&&cursor.value?'&after='+encodeURIComponent(cursor.value):''}`);if(!current(turn,owner))return;verify(body);rows.value=body.data.records.map(row=>({...row,registrationId:row.registrationId??row.registration_id,historyId:row.historyId??row.history_id,round:row.round??row.round_no,version:row.version??row.version_after,username:row.studentIdentifier??row.username,status:row.participationState??row.status??row.toState??row.to_state}));cursor.value=body.data.nextCursor;selected.value=null;message.value=''}catch(e){if(current(turn,owner)){rows.value=[];message.value=e.message}}finally{if(current(turn,owner))busy.value=false}}
async function submit(retry=false){if(busy.value||blocked.value)return;if(!retry){const normalized=reason.value.trim();if(!selected.value||[...normalized].length<1||[...normalized].length>1000){message.value='原因须为1–1000个Unicode码点。';return}pending.value={schema:1,eventId:eventId.value,registrationId:selected.value.registrationId,body:{requestId:crypto.randomUUID(),expectedRound:String(selected.value.round),expectedVersion:String(selected.value.version),action:'ADMIN_CANCEL',abnormalType:'MANUAL_POLICY_VIOLATION',reason:normalized}}}const intent=pending.value;if(!intent||!save(intent))return;const key=marker();const turn=++generation,owner=props.identity;busy.value=true;try{const body=await props.request(`/api/admin/events/${intent.eventId}/registrations/${intent.registrationId}/remediations`,{method:'POST',body:JSON.stringify(intent.body)});if(!current(turn,owner))return;verify(body);const receipt=body?.data?.receipt;if(!['REGISTRATION_ADMIN_CANCELLED','REMEDIATION_CONFIRMED'].includes(body.code)||!receipt||receipt.eventId!==intent.eventId||receipt.registrationId!==intent.registrationId||receipt.round!==intent.body.expectedRound||receipt.versionBefore!==intent.body.expectedVersion||receipt.stateAfter!=='ADMIN_CANCELLED'||receipt.reason!==intent.body.reason||receipt.abnormalType!==intent.body.abnormalType)throw Error('无法确认处置回执');if(clear(intent,key)){selected.value=null;message.value='处置已确认，请刷新名单。'}}catch(e){if(current(turn,owner)){if(['INVALID_REMEDIATION_INPUT','REMEDIATION_CONFLICT','REMEDIATION_REQUEST_MISMATCH','DEADLINE_REACHED','EVENT_CANCELLED','EVENT_NOT_OPEN','EVENT_NOT_FOUND','REGISTRATION_NOT_FOUND'].includes(e.code)){if(clear(intent,key))message.value=e.message}else message.value='写入结果未知；请手动以原请求核实，不要重复创建处置。'}}finally{if(current(turn,owner))busy.value=false}}
</script>
<template>
  <section aria-label="异常报名处置" class="remediation-page">
    <h2>异常报名处置</h2>
    <p>仅处置已人工核实的违规参与；管理员取消后禁止自助重报或恢复。</p>
    <p v-if="message" role="status">{{message}}</p>
    <div class="remediation-filters">
      <label>活动编号
        <input v-model="eventId" inputmode="numeric" placeholder="请输入活动编号" :disabled="busy||blocked||!!pending" />
      </label>
      <label>名单类型
        <select v-model="view" :disabled="busy||blocked||!!pending"><option value="effective">有效名单</option><option value="waitlisted">候补名单</option><option value="history">历史记录（仅查看）</option></select>
      </label>
      <div class="remediation-actions"><button type="button" :disabled="busy||blocked||!!pending" @click="load()">查询名单</button><button v-if="cursor" type="button" :disabled="busy||blocked||!!pending" @click="load(true)">下一页</button></div>
    </div>
    <p class="remediation-note">有效名单包含当前占额的报名；候补名单显示排队中的报名；历史记录仅供核对，不能在历史记录上执行取消。</p>
    <table><thead><tr><th>学生账号</th><th>状态</th><th>时间</th><th>操作</th></tr></thead><tbody><tr v-for="row in rows" :key="row.historyId??row.registrationId"><td>{{row.username}}</td><td>{{row.status}}</td><td>{{formatBeijingMinute(row.registeredAt??row.occurredAt)}}</td><td><button v-if="view!=='history'" :disabled="busy||blocked||!!pending||row.eligible===false||!['EFFECTIVE','PROMOTED','WAITLISTED'].includes(row.status)" @click="selected=row">管理员取消</button></td></tr></tbody></table>
    <form v-if="selected&&!pending" @submit.prevent="submit()"><p>确认管理员取消 {{selected.username}}；开放且截止前最多 FIFO 递补一人，手动关闭不递补。</p><label>内部原因（仅管理员可见）<textarea v-model="reason" /></label><button :disabled="busy||blocked">确认处置</button></form>
    <button v-if="pending" :disabled="busy||blocked" @click="submit(true)">以原请求核实结果</button>
  </section>
</template>

<style scoped>
.remediation-filters { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 18px 22px; max-width: 920px; margin: 24px 0 14px; }
.remediation-actions { grid-column: 1 / -1; display: flex; flex-wrap: wrap; gap: 10px; margin-top: 4px; }
.remediation-note { color: #64748b; font-size: .88rem; margin: 0 0 20px; }
@media (max-width: 640px) { .remediation-filters { grid-template-columns: 1fr; } }
</style>
