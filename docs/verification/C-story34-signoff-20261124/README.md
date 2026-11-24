# Story3.4 剩余AC静态证据矩阵

2026-11-24，C作者静态盘点。fetch最新main `85fac488b710a544881bf7b76443c776ea35bf4a`，未启动环境/重跑/新增独立复核，未改Story/Sprint，盘点时未提交推送；本目录现按用户授权整理为文档分支交付。现行Story共6条AC；依据BR-02/03/04/05/06及project-context同活动锁/锁内人数/同事务约束。下列“证据齐备”是可提交A判断的技术证据覆盖，不等于A已签收整故事。被测提交分别保留，绝不归到最新main。

入口：PR40容量适配、PR44取消集成、PR77历史AC3归档、PR82定向证据；已核实四项合并位于main。AC3按PR82正式ACCEPT引用（用户正式告知及已发布文档），不重复裁定；SHRINK仅下限拒绝限定PASS，不证明成功缩容；runner尾部查询报错与另行无残留核验均保留。

|AC|验收要求|被测提交/覆盖绑定|执行人/性质|固定证据入口|结论|依据及边界|
|---|---|---|---|---|---|---|
|AC1|正整数及C<N拒绝；C=N/C>N合法，含PROMOTED，锁内实时人数|80250f6ff0142410b867e45baa0ab6902af1fce0 + verificationSources；B侧8c896bb2208a91c7333b6ac3657cf5d688063e48及pr32Sync分别保留|C作者生产适配4项；B作者容量23项，C评审B不等于重复执行|[docs/verification/C-capacity-production/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-capacity-production/summary.json)|证据齐备|fifoAudit下限含已转正；B容量边界输入/相等/锁后人数；PR82只补并发拒绝，绝非成功缩容|
|AC2|开放扩容同事务FIFO、候补不足仅转实际人数、不插队|80250f6ff0142410b867e45baa0ab6902af1fce0 + verificationSources；PR82 d502e151fffe614d69b75ea3f42d78832d20e591 + overlay|C作者；无本轮独立执行|[docs/verification/C-capacity-production/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-capacity-production/summary.json)|证据齐备|fifoAudit容量2→3仅转首位，再至10转剩余一位；PR82真实报名/扩容及FIFO断言。是与10→12等价边界，不伪称原样数字样本|
|AC4|扩容/转正数据库异常整体回滚容量、状态、人数、队列|80250f6ff0142410b867e45baa0ab6902af1fce0 + verificationSources；B侧容量准备按独立manifest|C作者rollback；B作者协作异常回滚，均为历史执行引用|[docs/verification/C-capacity-production/maven-output.txt](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-capacity-production/maven-output.txt)|证据齐备|生产适配rollback在registration_history插入数据库trigger抛错，确认容量/候补状态/版本还原；B协作异常覆盖容量/报名/历史，不以mock单独替代真实MySQL|
|AC5|关闭保留参与、截止前可取消不递补；活动取消统一失效、阻止恢复；本人/名单刷新|802b03f49d11b85fd79bb150a5d6f92d0ce518b1 +hash；e2b5e22eac5a2c20a8ab02f7d404ce48c5de1e15；名单fc5c85a7160b3252d94a89dadc1f5ad8842e21d2 +overlay|C作者服务/本人/名单；B作者主线HTTP；C正式复核B；名单历史独立执行另计不累加|[docs/verification/C-story35-manager-roster-http/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-story35-manager-roster-http/summary.json)|证据齐备|closedAndDeadline、真实取消与关闭刷新方法、B主线本人结果；后续名单技术证据补齐早期无入口。浏览器NOT_RUN/PARTIAL保持，不自动升级为必测|
|AC6|取消混合有效/转正/候补及旧取消，原子失效/失败回滚；双向竞争；本人/名单/导出无误标|802b03f49d11b85fd79bb150a5d6f92d0ce518b1 +hash；R03/R04 889d2a3106130657631090c0d4d5689ea9c6921c +hash；主线e2b5e22eac5a2c20a8ab02f7d404ce48c5de1e15；名单fc5c85a7160b3252d94a89dadc1f5ad8842e21d2；导出10089ebf2b932293b241d9f1728054f17c10f0e1 +hash|C作者取消集成6项、名单/导出；B作者竞争2项/收尾；C正式评审B，非新增独立运行|[docs/verification/B-story28-r03-r04/README.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-r03-r04/README.md)|证据齐备|mixedAndRepeat/rollback及报名取消双向锁；PR46补R03/R04逐行版本历史/请求/队列和拒绝零写，后续收尾签认；PR63/65补名单导出。旧PARTIAL不改写|

## 原始记录及后续追溯

- [_bmad-output/planning-artifacts/club-event-registration/stories/3-4-capacity-waitlist-integration.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/_bmad-output/planning-artifacts/club-event-registration/stories/3-4-capacity-waitlist-integration.md)
- [_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)
- [project-context.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/project-context.md)
- [backend/src/test/java/cn/edu/club/event/RegistrationCapacityMySqlTest.java](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/backend/src/test/java/cn/edu/club/event/RegistrationCapacityMySqlTest.java)
- [docs/verification/event-capacity-preparation.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/event-capacity-preparation.json)
- [docs/verification/C-event-cancellation-production/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-event-cancellation-production/summary.json)
- [docs/verification/C-event-cancellation-production/acceptance-results.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-event-cancellation-production/acceptance-results.json)
- [docs/verification/B-story28-joint-handoff/README.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-joint-handoff/README.md)
- [docs/verification/B-story28-r03-r04/R03.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-r03-r04/R03.json)
- [docs/verification/B-story28-r03-r04/R04.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-r03-r04/R04.json)
- [docs/verification/B-story28-r03-r04/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-r03-r04/summary.json)
- [docs/verification/story28-closeout-audit.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/story28-closeout-audit.md)
- [docs/verification/B-story28-main-acceptance/results.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/B-story28-main-acceptance/results.json)
- [docs/verification/C-story35-manager-roster-http/maven-output.txt](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-story35-manager-roster-http/maven-output.txt)
- [docs/verification/C-story36-export-http/summary.json](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-story36-export-http/summary.json)
- [docs/verification/C-story36-export-http/maven-output.txt](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-story36-export-http/maven-output.txt)
- [docs/verification/C-story34-ac3-directed-evidence-20261124/README.md](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-story34-ac3-directed-evidence-20261124/README.md)

早期PR44 acceptance-results的NOT_RUN/BLOCKED仅属当时服务层轮次，不以后来的证据改写。B-joint-handoff的R03/R04 PARTIAL由后续B-story28-r03-r04补齐，story28-closeout-audit记录PR46 C签认。B主线195条是内部断言，非195验收用例，且明确排除完整本人列表/名单/Excel；这些部分用后续PR63名单15执行与PR65导出8执行各自基线补充，不能相加或混称同一次联调。名单/导出历史独立记录不等于本轮重新执行。真实浏览器、WPS版本、断网/压力和NFR边界沿用既有记录；本轮技术矩阵未将其升级为新阻断或新增PASS。

五项技术证据可供A集中裁定，未发现需要立即补跑的具体必要缺口。不安排重复测试；若A对某项证据强度有具体异议，再针对对应断言处理。

## 给A的整故事签收草稿

A：请对Story3.4整故事签收作决定。本次仅静态整合既有固定证据：AC1/2/4由PR40生产容量适配及B容量边界与回滚记录支撑；AC5/6由PR44取消集成、PR46双向竞争补证、后续主线HTTP收尾和PR63/65本人/名单/导出技术记录共同支撑。AC3沿用PR82正式ACCEPT，不重开或扩大其范围。

EXPAND一轮PASS、SHRINK一轮仅下限拒绝限定PASS；runner清理查询曾报权限错误，后续C另行无残留核验记录保留。历史首轮EXPAND PASS、SHRINK FAIL及修正版限定PASS不改写。各被测提交、覆盖文件哈希、作者执行、正式评审和历史引用分别登记，不以代码批准替代整故事验收，不归并成最新main重跑。

请在保留上述真实范围及浏览器/NFR边界下判断是否整故事AC签收；本申请不自行更改Story/Sprint状态，正式决定后由B统筹登记。C本轮未启动服务、重跑或新增独立复核。材料发布不等于A整故事签收，Story3.4整体PARTIAL仍保留。
