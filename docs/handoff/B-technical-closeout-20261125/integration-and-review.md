# B提供给C的集成与复盘材料

只汇总基线 `339ee352c1b1b912c3e10878a455410f9c3b4bd5` 已记录事实，不代写C的retrospective.md，不补造工时、轮次或实验收益。

## B交付范围与交叉评审

| 故事 | 功能 | 作者/评审 | 主线状态 | 故事入口 |
| --- | --- | --- | --- | --- |
| 1.3 | 管理员维护社团及负责人归属 | B / C | done | [1-3-club-management.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/1-3-club-management.md) |
| 2.1 | 负责人创建活动并提交待审核 | B / C | done | [2-1-create-event.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-1-create-event.md) |
| 2.2 | 负责人修改本社团待审核活动 | B / C | done | [2-2-edit-pending-event.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-2-edit-pending-event.md) |
| 2.3 | 管理员审核通过或驳回活动 | B / C | done | [2-3-review-event.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-3-review-event.md) |
| 2.6 | 负责人按规则修改已发布活动与容量 | B / C | done | [2-6-edit-published-capacity.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-6-edit-published-capacity.md) |
| 2.7 | 负责人手动关闭本社团活动报名 | B / C | done | [2-7-close-registration.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-7-close-registration.md) |
| 2.8 | 管理员填写原因下架已发布活动 | B / C | done | [2-8-take-down-event.md](../../../_bmad-output/planning-artifacts/club-event-registration/stories/2-8-take-down-event.md) |

基础工程/初始化/共享接口/环境准备属于B协作范围，不额外凑成第8个“完成故事”。A负责4.1/4.2，C负责3.1–3.6及4.3的既定部分；B对A的评审和对状态的登记不转移实现归属。C评B、B评A、A评C，各自正式签收范围单独引用。

## 可直接纳入复盘的事实

- 跨模块以同活动锁协调，活动模块写活动、报名服务写参与/队列；容量、关闭、下架和报名投影按既有契约集成。原接口准备通过不等于C真实生产适配已完成，后来联调证据单独登记。
- 固定源码/JAR/overlay、实际请求和数据库对照比单纯“测试通过”更能界定范围。PR82/85保留SHRINK下限拒绝、runner权限错误和后续清理证明，避免把局部正确包装成全流程成功。
- 原非空详情清理只看启动器退出，后独立核对并清理所属MySQL子进程；旧判断保留。后续工具采用自持进程/归属路径和端口核查，不按进程名清理其他实例。
- 环境工具迁移数硬编码及receipt外键问题一批处理，保留每个夹具断言、校验和与原失败；不是仅改9为10后宣称兼容。
- Q-14是固定6人12轮的loopback真人结果；评分工具13/43是准备测试，不能混成实验成绩；同一用例重复执行或多个层次不能相加为“更多验收用例”。
- 正式实验仍BLOCKED，缺C最终宿主的正式隔离/精确配置等证明；不把工具包已合并或新聊天当成开跑条件满足。

## 可采信与未知的数据

七条B故事的done状态可追溯；原测试数量、失败及修正按各报告原样使用。没有统一的计时日志可复算“B总开发小时/返工总轮次/规划投入”，本包这些字段保持null。不得从提交次数倒推工时，不给尚未开展的实验补收益，不据单故事差异×12推导可靠ROI。

具体技术取舍见[技术事实](technical-decisions.md)，各自原始证据与版本在[facts.json](facts.json)。后续C按正式结果写复盘，A补需求协作材料；B本包不代替C的NFR执行和实验报告。
