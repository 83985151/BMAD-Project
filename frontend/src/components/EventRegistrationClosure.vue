<script setup>
import { ref, watch, onBeforeUnmount, nextTick } from 'vue'
const props=defineProps({ event: { type:Object, required:true }, userId: { type:String, required:true }, request: { type:Function, required:true } })
const emit=defineEmits(['saved','verified'])
const snapshot=ref(null), busy=ref(false), unknown=ref(false), confirming=ref(false), message=ref(''), recoveredOpen=ref(false)
const closeElement=ref(null), confirmationElement=ref(null)
async function openConfirmation() {
  confirming.value=true
  await nextTick(); confirmationElement.value?.focus()
}
async function dismissConfirmation() {
  confirming.value=false
  await nextTick(); closeElement.value?.focus()
}
let generation=0, active=true, controller
const key=()=>`event-registration-closure:${props.userId}:${props.event.clubId}:${props.event.eventId}`
const current=(n)=>active && generation===n
const unknownText='关闭结果未知，可能已关闭。请先核实最新结果，不会自动重放请求。'
function reset() {
  ++generation; controller?.abort(); controller=null
  snapshot.value=null; busy.value=false; confirming.value=false; recoveredOpen.value=false
  try { unknown.value=sessionStorage.getItem(key())!==null } catch { unknown.value=true }
  message.value=unknown.value?unknownText:''
}
watch([()=>props.userId,()=>props.event.clubId,()=>props.event.eventId],reset,{immediate:true})
const scalarSnapshot=event=>[event.editToken,event.lifecycle,event.deadline,event.registrationClosed]
watch([()=>props.event.editToken,()=>props.event.lifecycle,()=>props.event.deadline,()=>props.event.registrationClosed],()=>{
  if(snapshot.value && scalarSnapshot(props.event).every((value,index)=>value===scalarSnapshot(snapshot.value.event)[index])) return
  reset()
})
async function perform(write=false) {
  if(busy.value || (write && ((unknown.value && !recoveredOpen.value) || !snapshot.value?.eligible || !confirming.value))) return
  const n=++generation, marker=key(), eventId=props.event.eventId
  if(write) {
    try { sessionStorage.setItem(marker,'pending') }
    catch { confirming.value=false; message.value='无法保存恢复标记，请启用会话存储后再关闭报名。'; return }
  }
  busy.value=true; confirming.value=false; recoveredOpen.value=false
  const abort=new AbortController(); controller=abort
  const timeout=setTimeout(()=>abort.abort(),15000)
  try {
    const result=await Promise.race([
      props.request(`/api/manager/events/${eventId}/registration-closure`,write?{method:'POST',headers:{'If-Match':snapshot.value.closureToken},body:'{}',signal:abort.signal}:{signal:abort.signal}),
      new Promise((_,reject)=>abort.signal.addEventListener('abort',()=>reject(new DOMException('等待超时','AbortError')),{once:true}))
    ])
    if(!current(n)) return
    snapshot.value=result
    if(!write && unknown.value && !result.event.registrationClosed) {
      recoveredOpen.value=true
      message.value='核实结果当前仍开放，但旧关闭请求可能仍会完成。结果仍未知；如需再次执行同一幂等关闭，请重新明确确认，不会自动提交。'
    } else {
      unknown.value=false; message.value=result.message
      // A still-open recovery GET can overtake the old POST and cannot resolve it.
      try { sessionStorage.removeItem(marker) } catch {}
    }
    emit(write?'saved':'verified',result.event)
  } catch(e) {
    if(!current(n)) return
    snapshot.value=null
    if(write && (!e.status || e.status>=500)) { unknown.value=true; message.value=unknownText }
    else if(write) {
      try { sessionStorage.removeItem(marker) } catch {}; unknown.value=false
      message.value=(e.message || '关闭未成功。')+' 请核实最新结果后再操作。'
    } else message.value=(e.message || '无法核实关闭结果。')+(unknown.value?' '+unknownText:'')
  } finally {
    clearTimeout(timeout)
    if(current(n)) { busy.value=false; controller=null }
  }
}
onBeforeUnmount(()=>{active=false; ++generation; controller?.abort()})
</script>

<template>
  <section aria-label="关闭报名">
    <h4>负责人关闭报名</h4>
    <p>手动关闭后禁止新增有效或候补报名及自动转正；截止前仍可取消。活动、报名、候补及历史全部保留，首版不提供重新开放。</p>
    <p v-if="message" role="status">{{ message }}</p>
    <button type="button" :disabled="busy" @click="perform(false)">{{ busy ? '处理中…' : '核实／刷新关闭结果' }}</button>
    <button v-if="snapshot?.eligible && (!unknown || recoveredOpen) && !confirming" ref="closeElement" type="button" :disabled="busy" @click="openConfirmation">关闭报名</button>
    <div v-if="confirming" role="group" aria-label="确认关闭报名">
      <p>确定关闭此活动报名？关闭后不可重新开放，已有记录将保留。</p>
      <button ref="confirmationElement" type="button" :disabled="busy" @click="perform(true)">确认关闭报名</button>
      <button type="button" :disabled="busy" @click="dismissConfirmation">暂不关闭</button>
    </div>
  </section>
</template>
