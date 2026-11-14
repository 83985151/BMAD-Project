# C｜Story 3.1｜报名与重报HTTP及页面本地交付记录

工作区F:/BMAD-C-registration-reapply，分支feat/C-story31-registration-completion，实际基线72db280436d005403474c6f661c972a81bfedeeb。已核实PR33与PR49合并，直接复用原事务、outcome映射、投影及历史有效证据，无新迁移。本文不改变故事或冲刺状态；本轮未提交推送、未创建PR或评论。

## AC结果与证据边界

AC1/2：学生详情增加首次报名、有效/候补结果及动态位置；提交成功和显式核实后刷新详情占额/剩余及本人快照。AC3：原requestId及完整前置条件恢复、明确重复反馈、并发幂等由现有事务及新增HTTP验证。AC4：复用原首次HTTP竞争证据，不重复压测。AC5/6：新增重报资格/真实Session与CSRF/严格JSON及投影失败回滚，页面错误和未知结果保护。AC7：合法主动取消夹具驱动重报HTTP与页面前置条件，实际学生取消动作及真实取消→重报留3.3。上述是本地交付与自动验证，不代表全部故事已通过正式评审/人工验收。

HTTP重报增量见[协议](design/registration-http-reapply-contract.md)：CANCELLED精确四字段，round/version是十进制正BIGINT字符串；ABSENT仍精确两字段。沿用现有码/公开DTO/no-store/同事务投影，前置字段是观察条件不是客户端目标状态。旧请求不能自动生成新意图或恢复旧参与。

页面把原studentId/eventId/fullbody保存在会话存储用于防误操作，不存Cookie或CSRF。先使用服务端/auth/me核对，换账号不重放；未知结果保持原意图，GET无记录不能判在途失败，不自动重试，显式确认才重发原body。加载失败不能冒充ABSENT，查询及提交互斥，组件卸载后迟到结果不更新界面。活动详情不可见时仍可独立读取本人结果/公开原因。

## 本轮实际验证

- 新HTTP专项RegistrationReapplyHttpMySqlTest：10项，0失败/错误/跳过，BUILD SUCCESS；真实Boot、数据库学生登录、Session/CSRF、MySQL8.4.13从空库实际应用V1–V9。含有效/候补重报及/me、真实三轮旧请求、四类资格拒绝、投影故障四表回滚、双Session同学生同请求并发、严格字段和本人隔离。学生取消由保留历史的SQL夹具准备，不称真实学生取消服务完成。
- 最终实例7e8495895968，完成2026-11-14T17:39:57+08:00，100项源码/配置/迁移运行前后哈希一致；实例停止/环境恢复/清理true。未运行旧42项；其缺轮次/版本的非法CANCELLED请求仍应400。
- 前端4文件25项全部通过，Vite build通过；新报名组件9项及详情刷新1项，其他为受影响回归。覆盖成功/候补/重复/重报/明确错误/未知结果/原body确认重试/同账号重新挂载不自动POST/换账号拒绝/查询在途禁重试/卸载迟到响应/详情计数刷新。属于Vitest jsdom组件测试，不是浏览器端到端。
- 独立复核提出未知查询误判和GET/POST竞态，均已修正回看，未发现剩余明确阻断。没有机械重跑历史42/49/14项，历史计数不与本轮累加。

[HTTP日志](verification/C-registration-reapply-http/maven-output.txt)、[HTTP摘要](verification/C-registration-reapply-http/summary.json)、[前端测试](verification/C-story31-frontend/test-output.txt)、[构建日志](verification/C-story31-frontend/build-output.txt)、[前端摘要](verification/C-story31-frontend/summary.json)。日志只证明各自执行范围，非CI或完整NFR验收。

## 剩余边界

未运行真实浏览器与Boot的全链路人工/自动E2E，页面行为依据组件测试，真实网络断开/超时不是本次HTTP专项的故障场景。已取消夹具不证明Story3.3学生取消或真实取消→重报。未实现3.2完整列表/历史页、名单、导出或管理员异常处置。已有前置故事验收登记仍由B统筹。HTTP字符串字段等本轮技术接线方案集中交独立复核，不虚构新增团队业务决定。仅为一个后续PR准备统一交付，不分层拆PR、不标完整故事done。

## 最终变更清单

- backend/src/main/java/cn/edu/club/registration/http/RegistrationInput.java
- backend/src/main/java/cn/edu/club/registration/http/RegistrationExceptionHandler.java
- backend/src/test/java/cn/edu/club/registration/RegistrationReapplyHttpMySqlTest.java
- scripts/Test-RegistrationReapplyHttp.ps1
- frontend/src/App.vue
- frontend/src/components/StudentEventBrowser.vue
- frontend/src/components/StudentEventDetail.vue
- frontend/src/components/StudentEventDetail.test.js
- frontend/src/components/StudentRegistration.vue
- frontend/src/components/StudentRegistration.test.js
- docs/design/registration-http-reapply-contract.md
- _bmad-output/implementation-artifacts/spec-story31-registration-completion.md
- docs/verification/C-registration-reapply-http/maven-output.txt
- docs/verification/C-registration-reapply-http/summary.json
- docs/verification/C-story31-frontend/test-output.txt
- docs/verification/C-story31-frontend/build-output.txt
- docs/verification/C-story31-frontend/summary.json
- docs/story31-registration-local-results.md

## 本轮前端独立复现修复接续

独立复现来源为用户提供的外部复核输入，逐字副本随本任务保存于frontend/src/components/Story31Independent.test.js；原独立目录未修改。作者在原任务工作区复制为回归后分别保存修复前/后实际输出；作者执行、独立复现输入与历史HTTP证据分别记录，不把复现来源当作第三方已签认修复结果。

AC4沿用的准确证据：固定提交[6a55d547f354bfbd33f3f2639fbf00d850c1951b原始HTTP日志](https://github.com/83985151/BMAD-Project/blob/6a55d547f354bfbd33f3f2639fbf00d850c1951b/docs/verification/C-registration-http-first/maven-output.txt#L83)的HTTP_LAST_PLACE，断言实现为同提交backend/src/test/java/cn/edu/club/registration/RegistrationHttpMySqlTest.java中的twoHttpStudentsCompeteForLastPlace。日志含两次真实HTTP响应和四表快照，恰一EFFECTIVE、一WAITLISTED；环境/迁移与源码哈希见同目录summary.json。属于已执行的42项之一，本轮未重跑、不累计。不能据此声称本轮页面端到端竞争已验证。

后端及迁移本轮不修改，沿用既有10项真实HTTP与MySQL证据。修复验证限相关前端及构建，jsdom不是完整浏览器E2E；重报SQL夹具不代表Story3.3真实取消→重报。manifest/config哈希和更多严格输入组合属于非阻断后续建议，本轮不据此扩展功能或测试矩阵。

### 本轮作者执行结果与增量复核交接

原两个独立复现复制到本任务Story31Independent.test.js后，修复前2项均失败，日志[before.txt](verification/C-story31-frontend-fixes/before.txt)；这属于作者执行独立复现输入，不冒充独立评审人对修复签认。修复后定向5文件31项通过、0失败，[after.txt](verification/C-story31-frontend-fixes/after.txt)；[生产构建](verification/C-story31-frontend-fixes/build.txt)通过。[摘要及7文件SHA256](verification/C-story31-frontend-fixes/summary.json)固定当前源码。原25项前端记录为历史阶段，不与31项累加；后端10项和AC4为历史引用，本轮未重跑。

Detail load采用请求代际、活动ID及存活状态，仅最新有效请求可写详情/错误/加载；活动变化重新加载并按用户+活动重建报名组件。本人query在/me前后核对真实Session主体，检测跨标签账号变化（包括查询在途变化）后清旧结果和恢复上下文，要求重新进入，不展示B结果于A上下文。一般网络/401核实失败仅清展示并保留原请求供同账号核实恢复，不能因无法确认就盲目丢弃意图或自动POST。

本轮实际代码/测试变更：StudentEventDetail.vue、StudentRegistration.vue、StudentEventDetail.test.js、StudentRegistration.test.js及新增Story31Independent.test.js；交付记录与C-story31-frontend-fixes四份证据同步更新。后端/迁移无本轮变化，故事不标done。保留jsdom非完整浏览器E2E、重报夹具非真实学生取消链路的边界。供C-评审与证据针对本次增量复核；未提交、推送或创建PR。

## 提交前独立复核与远程核对（2026-11-15）

用户转达独立增量复核通过，原两项阻断关闭且无新增阻断；[独立脱敏摘要](verification/C-story31-frontend-fixes/independent-review-summary.json)已随交付保存。独立执行为相关31项、补充5项及构建通过，原始日志以摘要内SHA256标识，仅提交必要摘要，不依赖队友访问本机目录；这些执行不累计为新增验收用例。开发执行见summary.json/before.txt/after.txt/build.txt，独立摘要与开发证据分别归属，历史HTTP与AC4引用不改写。

指定两生产文件SHA256已与独立摘要逐字核对：StudentEventDetail.vue=3A0CE4322A00A1C273A6E923C93B92F995A6380B19CB3408A32DCF2770BBE73B；StudentRegistration.vue=B28FB3E1EA63E227211F6184B94AF61D0154CCFD266B483951191D0342622D4E。提交后生产代码如变化须做对应增量复核。

本次fetch最新main为f71beeed881e59abfd43eed4a1422f8adb606a16，是任务基线72db280之后的验收测试、文档和证据增量；相关生产Java、前端和V1–V9均无增量，无机械全量重测或改写旧验证基线。任务继续以实际已验证72db280为父版本，本轮不额外合并main。用户现授权仅提交推送本任务分支，之前仅本地限制为历史阶段；不创建PR、评论、Approve或合并，Story3.1不标done。
