# C｜阶段验收及PR34、PR35增量、PR38复核｜统一归档索引

归档基线main：80250f6ff0142410b867e45baa0ab6902af1fce0。仅整理既有结果，没有重跑测试、修改业务或故事状态。以下为C实测/评审记录，不替代团队最终核对。

|材料与报告|被测提交|实际结果|验证边界及相关PR|
|---|---|---|---|
|[查询性能](C-query-performance/report.md)|2b31b1413b0f834ba67132075017e09932e41465|列表/搜索/详情各100次，失败0，P95为16.0402/12.2726/5.8480ms|空报名、同机HTTP；非并发、非Epic3非空集成；方案PR28、实现PR31/32|
|[PR34独立评审](C-pr34-review/review.md)|c03922328acc671e9cbd307d20e0649efca2f3f3|后端23、前端55、环境恢复29通过，8条锁等待证据|Story2.6 B侧准备，非C生产适配器/真实Session HTTP；[PR34](https://github.com/83985151/BMAD-Project/pull/34)|
|[PR35冲突增量](C-pr35-delta-0475ddb/review.md)|0475ddbb0ee8f5aa51201758b2e4392b6008c34c|前端79、环境恢复32通过|仅合并冲突增量，未重跑MySQL；[PR35](https://github.com/83985151/BMAD-Project/pull/35)|
|[PR38独立评审](C-pr38-review/review.md)|1a4b8699644fd52e73e68b64490df8a65294fe32|后端21、前端58、环境恢复54通过，5组锁等待|Story2.8准备，失效使用夹具，非C生产取消集成；[PR38](https://github.com/83985151/BMAD-Project/pull/38)|

PR38报告中的V8编号问题：**当时待确认，后续已解决**（依据本次归档指示）；保留原报告当时的事实和评审建议，不倒写历史。

PR35原始评审已由PR36归档，见[既有索引](C-pr35-evidence.md)，本轮不复制。PR34的maven-output.txt与mysql-console.txt原始字节完全一致，只保留后者；安装日志、手动评审草稿和旧本地manifest保留来源工作区，不新增重复归档。PR34报告仅修正归档导航，未改测试结果。其他选取材料按来源文件原始字节复制入工作区，Git入库换行转换另按blob校验，不能混同。

[归档manifest](C-stage-evidence-manifest.json)覆盖本次其余26个文件，SHA-256与bytes均针对最终Git暂存区blob原始字节（不含blob头），不是工作区字节，也不使用换行规范化比对。manifest不含自身，避免自引用。保留脚本与300条逐请求原始记录，不收录凭据XML、密码、Cookie/CSRF或私有数据库目录。
