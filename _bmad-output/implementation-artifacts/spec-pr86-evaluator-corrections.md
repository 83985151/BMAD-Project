---
title: PR86评分与首轮记录修正
type: bugfix
created: 2026-11-24
status: done
route: oneshot
review_loop_iteration: 0
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

修正PR86评审指出的五项错误：区分X末页省略/null与Y必须省略游标；使合法空结果确实依赖筛选；400必须给出字段错误而非普通请求回显；学生和负责人伪造参数均不可提权；构建或测试失败保留固定十项的状态及不可计分原因，不把未执行算通过。两组同规、原验收要求/十项分母/冻结输入不变，正式实验继续BLOCKED。完成定向合成测试和记录逻辑验证，推送到原PR供C增量复核，不执行候选实验或改产品故事。

</frozen-after-approval>

## Implementation Notes

- 无未决业务选择或不可逆操作；仅更正私有工具、针对性测试、交接说明和准备证据。已有冻结资料及双包不修改。
- 代码入口：scripts/experiment-a/evaluate.py、test_evaluate.py、Invoke-Smoke.ps1；记录辅助脚本/定向测试按需小范围新增。
- 第8项每组从末尾记录中选定一个合法枚举，在游标后仍有异类数据且所选类为空。第9项接受结构化字段错误及明确文字错误，不接受仅query回显。
- 构建/测试门禁失败统一记录首轮十项NOT_RUN、passed=false与安全原因；分母10、通过0，候选测试实际计数另记，未计分不冒充实际接口失败。

- 工具入口恢复：uv在单次进程中使用项目.local临时目录并恢复环境，正常上下文成功；不改全局设置、安全策略或ACL。
- 定向合成评分器13/13、记录逻辑43/43通过，既有自持进程/迁移/输入保护回归及冻结包核验通过。没有候选产品或正式实验执行；正式状态BLOCKED不变。

## Review Triage Log

|问题|判定及处置|核实依据|
|---|---|---|
|通用错误加文本回显仍可能过第9项|medium，已修复|必须由字段关联的错误说明匹配；文字echo变体失败|
|合法should说明及错误数组被拒|medium，已修复|补充合法文字/数组容器兼容回归，不规定单一DTO结构|
|组合提权参数掩盖role单独提权|medium，已修复|两角色分别检查role、actorUserId和组合，单独role变体失败|
|提升attempt前结构校验不足|medium，已修复|校验组别、唯一1–10、布尔结果、冻结期望及合计；损坏attempt不能覆盖NOT_RUN|
|构建/evaluator完整进程路径测试不足|low，补充共享实际catch/提升函数验证及真实包失败入口；不扩展成完整数据库重跑|43项定向记录验证覆盖保存、拒绝及提升；未实测候选构建/测试失败全生命周期，不声明已执行，原真实冒烟范围保留|

- 独立复核续查：补齐“Parameter size is out of range”和“size参数必须…”两种明确错误说明，均加入定向回归；未发现其他新的可复现计分问题。
