# 实验A：执行分工与Linux/CLI决定入口

## 当前分工

依据[C在PR99的正式评审](https://github.com/83985151/BMAD-Project/pull/99#pullrequestreview-6083508083)及用户要求处理本评审：B负责同一台B电脑上的正式Y→X执行、真实新模型会话和现场证据采集；C负责复核证据并纳入复盘，A核对方法可比性。B提交输出、时间、干预、验收及返工记录；C独立复核，不把B自测冒称独立结论。正式评分仍按冻结十项，公共评审结论与执行自报区分记录。冻结方案中原“C执行/B评估”是历史分工，本次只改人员安排，不改任务或指标；B既有先验知识记录为局限。

## 宿主方法状态：PENDING_TEAM_CONFIRMATION

截至本次核查，PR99只有上述REQUEST_CHANGES，没有A/C正式批准同机WSL2＋Codex CLI替代桌面的决定。用户已选择这一技术方案并授权准备，但不冒称团队方法已确认。正式决定入口为[PR99](https://github.com/83985151/BMAD-Project/pull/99)：请A/C在同一版一次记录接受或具体异议，并留下可定位评论/评审链接。无需再确认原任务、字段、指标或评分分母。

现场记录methodDecision只在实际决定发生后填写status=CONFIRMED、surface=codex-cli、approvedRevision=实际获批完整提交SHA及source=正式决定链接；当前模板保持PENDING_TEAM_CONFIRMATION/source=null。校验器只检查决定元数据格式，不查询GitHub或证明决定真实性；B/C须人工核对决定原文与适用版本，不能拿本说明或合成测试链接充当批准。

## 一次现场核验清单

1. B按[统一交接](linux-handoff.md)使用两个独立新模型会话，正常登录本人授权账号，不复制其他人的认证文件，不复用准备聊天。C不再承担正式执行或登录采集。
2. B逐组记录实际operator、executorRole=B、脱敏newSessionId、精确模型/推理、共享settings、能力和哈希；记录初始注入、对组/operator拒读与其他工具入口隔离。发现污染即停。
3. 用schemaVersion=2、scope=FINAL_EXECUTION_HOST及evidenceReviewerRole=C填写主记录；配置、profileSet与逐项证据使用同一正式scope，绑定本轮runId和profileSet哈希。operator是实际操作者的非秘密标识，不是账号令牌。旧C_FINAL_EXECUTION_HOST、B_HOST_ONLY等准备记录保留原样，不能通过改标签冒充现场证明。
4. B/C人工核对原始证据、决定链接、共同窗口和运行配置；完整记录只到PENDING_JOINT_REVIEW，非自动开跑。历史2026-11-27 14:00–19:00计划不证明现场设备/人员此刻可用。决定或现场核验未完成，保持BLOCKED。
