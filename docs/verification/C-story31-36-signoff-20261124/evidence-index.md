# 集中签收固定来源索引

本索引复用历史来源条目；旧AC3本地定位及旧等待合并状态由下列最新固定入口替代。归档SHA不冒充全部被测树。

# 固定证据与源码绑定索引

主清单：checklist.md。所有结果为既有执行，本次仅阅读。仓库链接均指向固定提交，不用当前分支浮动页面冒充被测版本。

| 范围 | 固定归档/实际合并 | 被测源码与限制 |
|---|---|---|
| 3.1 首次报名 | [6a55d54](https://github.com/83985151/BMAD-Project/tree/6a55d547f354bfbd33f3f2639fbf00d850c1951b)；PR33 merge 72db280436d005403474c6f661c972a81bfedeeb | HTTP baseline 13743c8e41cf0fd5ff5d3877a1d2b8be38f90f12，integrationMain 889d2a3106130657631090c0d4d5689ea9c6921c，加当时未提交 overlay/verificationSources；归档提交不是完整被测树替代物 |
| 3.1 再报名 | b858fbbb7e133506e84466b3093b4b0446a9829c；PR49 merge 19e43adf03b1e9bca006718a7f1c4e92cd6ad686；PR53 merge 56745f9b4e796323c449dc50c4a99287bedaa052 | HTTP baseline 72db280436d005403474c6f661c972a81bfedeeb 加 overlay；内部验证 baseline b468371b810d51adca5665023e19b035185a9738。A PR53 review5905809492为切片签收，浏览器补证非阻断 |
| 查询 closeout | PR56 head e10e482ea835e5272ad3e20442060b31395b7b1f；merge f253c4ea5354a55e6b76e0ef01ad689fa97f7c68 | 测试基线18af6db2b3fd588b969e21356e0aa3a99f6f378c；B最终签收2.4/2.5，不能写成3.1已签收；C AC1–7无新实现/执行缺口 |
| 3.2 我的报名 | [PR58 head](https://github.com/83985151/BMAD-Project/tree/9461757781ef966b017a4341bf2174119f2c97b1)；merge3494e3f70d42330c58cc13d9e4cedd8130632aae | sourceHead f253c4ea5354a55e6b76e0ef01ad689fa97f7c68，加verificationSources；检查25a34da阶段仅文档差异。A reviews5909952091/5910182278；不要求文档阶段重跑 |
| 3.3 取消 | [PR61 head](https://github.com/83985151/BMAD-Project/tree/4f86694f64ea26eb9d0424cc86a0cb756fbe1066)；merge233950940ee256a81f2403b944d4f84a17072241 | baseline db0716aca42cd79e79b03adc5c5ce53667008610 加 overlay哈希；A5918938539代码批准；取消服务/仓库至main未变 |
| 3.4 容量适配 | b8c12403720a8651d5c3e35e6c1bfeeeb5b30dd0 | baseline80250f6ff0142410b867e45baa0ab6902af1fce0 加hash；4个MySQL服务用例，不冒充HTTP |
| 3.4 活动取消集成 | cd9328e50ca32d935f7112255701423641b73e43 | baseline802b03f49d11b85fd79bb150a5d6f92d0ce518b1 加hash；6个MySQL服务用例；B2.6/2.7/2.8已关闭 |
| 3.4 AC3 | [已提交AC3包及历史报告](https://github.com/83985151/BMAD-Project/tree/5f6e82860a02faf18b69da3d8bdc9f2aa11b6cd2/docs/verification/C-story34-ac3-partial-20261121) | 修正版绑定233950940ee256a81f2403b944d4f84a17072241的111项代码配置CRLF等价；测试overlay8f613c5d7482ceb31aaf92f6a93b499ddffbed32b5b4188cffeb2e03e6ecae52。首轮完整运行树UNKNOWN；不能反向套用修正版绑定 |
| 3.5 名单 | [PR63 head](https://github.com/83985151/BMAD-Project/tree/063eac43349ee415a4b9cffce7905277ab70211a)；merge1264f923ae97b4a03c9362fc585d3929330e52a3 | baselinefc5c85a7160b3252d94a89dadc1f5ad8842e21d2 加overlay哈希；A5935641312仅代码范围批准 |
| 3.6 导出 | [PR65 head](https://github.com/83985151/BMAD-Project/tree/689124fc934696112d4a22fed18b6682e31b1d60)；mergeef12c4cf4a0f3a0006c79f5dd70129fc823e0c6e | baseline10089ebf2b932293b241d9f1728054f17c10f0e1 加overlay哈希；A5952117382批准676c9d3afe882685c5b712bbeaf9f1732c140839；其后至689仅README/交付摘要，无产品差异；至main报名后端/ManagerRoster.vue不变 |
| 身份修复第一轮 | PR67 head33f6f57c85559e1465fdcf55b3f593651dcc99f1；merge39ca09ce9f0c06556448b2ed8131853837504c51 | A5959779841：319+临时探针1=320是测试项口径，不是320验收用例；保留旧PR66失败 |
| 登录修复/浏览器 | [固定浏览器摘要](https://github.com/83985151/BMAD-Project/blob/cc9fc9c488587e9e27f7773ed630d54ba8923352/docs/verification/C-pr74-browser-20261121/README.md) | 产品d547a1dfec0a771be7971c424d0f8cacfc5a736d；JAR374fc0ae941d20965ae891b8e774ba3395a767631fd4a251c0547941e5709be1；工具6f06c3a02a56ab90ed20df476899a56f213a6ebe。A5990425141；后续至main App新增管理员审计入口，身份分支无变更 |
| Q-14 正式批次 | [固定摘要](https://github.com/83985151/BMAD-Project/blob/bf6576ed70d83dec2725596a410d65955a4e3fd0/docs/verification/C-story32-q14-formal-20261121/README.md) | 产品4d72d3b2a3d0efb182dfe285b054e81d0cabe309；工具PR73 merge6f06c3a02a56ab90ed20df476899a56f213a6ebe（head4b261bb2414965818a0b6ce5011b07d7655e9d1a）；JARf704ae4d3ab2b4f634513134aed533ce7dcf7d63ec5992f20a28ec54ae51300d；A6004205973限定批准 |
| 公共查询性能 | 33d2cbb06d3a2cfe0ded9a4bc47542cd4b6573fd，merge3d442982f16c193555355ae80223a29916b04282；B补充在PR56 | C被测2b31b1413b0f834ba67132075017e09932e41465；B非空18af6db2b3fd588b969e21356e0aa3a99f6f378c；不同数据条件分别记录 |

实际实现核对包括：报名/取消服务与仓库、容量服务、查询服务/仓库、名单RR快照/全量导出读取、XLSX文本单元格与失败路径、前端身份上下文与下载上下文。源码快照见code-source-index.json；变更影响结果见code-impact.json。未构建或重新运行。

正式评审链接：
- [PR53限定评审](https://github.com/83985151/BMAD-Project/pull/53#pullrequestreview-5905809492)
- [PR63名单评审](https://github.com/83985151/BMAD-Project/pull/63#pullrequestreview-5935641312)
- [PR65导出评审](https://github.com/83985151/BMAD-Project/pull/65#pullrequestreview-5952117382)
- [PR74登录修复评审](https://github.com/83985151/BMAD-Project/pull/74#pullrequestreview-5990425141)
- [PR75本批Q-14评审](https://github.com/83985151/BMAD-Project/pull/75#pullrequestreview-6004205973)

API只是补充正式评审/PR状态，Git祖先与merge日志才是本次合并证据。具体API读取失败记录保留，不作否定推断。


## 最新已发布补充

- [AC3 PARTIAL共享包](https://github.com/83985151/BMAD-Project/blob/5f6e82860a02faf18b69da3d8bdc9f2aa11b6cd2/docs/verification/C-story34-ac3-partial-20261121/README.md)，PR77实际merge d2320ac027b654bac40630ee29a8063f0d2bb2ab。
- Q14 PR75实际merge24757f6b55213d379eac2460d62c9d9b41501a54。
- [PR79增量报告](https://github.com/83985151/BMAD-Project/blob/560bb6163c46e3a3974bdc05309b724712bf9576/docs/verification/C-story43-remediation/report.md)，仅增量状态与投影历史引用，不替代旧故事专项。
- 当前正式Story及已确认规则固定入口为https://github.com/83985151/BMAD-Project/tree/d502e151fffe614d69b75ea3f42d78832d20e591/_bmad-output/planning-artifacts/club-event-registration 。
