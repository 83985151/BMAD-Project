# Story2.5 非空报名详情集成功能与性能补证

日期：2026-11-15。固定主线 `18af6db2b3fd588b969e21356e0aa3a99f6f378c`，成功运行 `8a490ee244b7`。B按用户授权补齐缺少的定向执行证据；本结果待后续集中核对，不冒充C独立重跑或整故事正式批准，不自动标done。

本次从Git逐一导出100个生产源码/配置/迁移及准备脚本，全新目录离线构建JAR，使用项目-gs/-s配置。不是沿用已有target或旧JAR，运行前后及归档时均核对Git字节和SHA256；源码清单与JAR哈希见summary/source-manifest。

## 真实执行

- 独立MySQL 8.4.13、随机端口与临时库，全新Boot实际应用V1–V9（9条成功）。JDK17.0.18，同机loopback；未操作日常3307数据库。
- 1000条受控活动（800 PUBLISHED、200 PENDING_REVIEW），目标活动由夹具创建，不冒称真实创建/审核链路。
- 5名测试学生通过真实数据库账号、Session及CSRF报名；容量2时前两名EFFECTIVE、第三名WAITLISTED，真实负责人将容量扩到3，生产容量服务将第三名PROMOTED，第四/五名WAITLISTED。
- 另两名学生的CANCELLED、EVENT_INVALIDATED为直接SQL负向状态夹具，明确不是实际学生取消或活动取消流程，也不编造取消历史。汇总占额=2 EFFECTIVE+1 PROMOTED=3，候补2及两种取消状态不计占额，capacity=3、remainingCapacity=0、FULL。
- 真实登录学生GET `/api/student/events/1`；每次校验HTTP200、目标ID、capacity=3、occupiedCount=3、remainingCapacity=0、FULL。

| 指标 | 结果 |
| --- | --- |
| 计划/实际采样 | 100 / 100，单组串行，无重试 |
| HTTP或业务失败 | 0 |
| 最近秩P95（第95项） | 5.1591 ms |
| 阈值 | ≤2000ms，通过 |
| 查询前后七表 | 完整有序快照一致，零业务写入 |
| 清理 | 本次Boot和MySQL退出，进程环境原值恢复 |

计时为Stopwatch单调时钟，从发起HTTP到完整响应返回，JSON解析及业务断言在结束时点之后；统一超时10秒。失败保留且排序按无穷值，不能以快速失败改善P95。只有1次功能预检在正式100次之前，明确不计样本；未安排专门预热。本轮不重跑原列表/搜索/空报名各100次，也不与旧300次相加成一组。

before/after.json含club_event、registration_current/history/request/queue、event_cancellation_history、event_review_history完整有序查询结果，两份字节相同；不包含app_user密码摘要或Session/Cookie。受控数据只有测试信息。setup-http-results共享副本仅移除容量快照editToken，未改业务结果；原始执行记录仍私有保留。

## 边界与失败记录

这是当前数据集下的非空详情功能/串行性能补证，不是公网、并发负载、页面渲染耗时或全部NFR验收，不代表Story3.3学生取消/递补完成。本次样本目标只有7条当前记录，不声称代表任意历史规模；1000指活动数据量。

首次尝试6ce849e7e902在Maven构建阶段因本地运行器未正确引用含点参数而失败，未启动数据库或采样；failure.json/build.log/cleanup原始记录保留。本次成功修正参数引用及容量token读取，使用另一个全新运行目录，不覆盖失败、不将失败当通过。已完成后不再为了数字重复运行。

## 交付

目录包含逐请求100行、摘要、源码哈希、真实准备响应、前后快照、构建/Boot日志、清理记录及执行器副本。未包含my.ini、口令、加密凭据、数据库目录或JAR。后续与Story2.4视口补证、原PR31/32评审及C空报名性能证据集中交付，不单独开PR。

## 独立清理复核更正

原运行器只检查启动器退出，独立CIM检查发现该实例残留一个MySQL子进程。已按本次my.ini精确路径、PID及创建时间核对归属并关闭，再次独立查询残留为0。cleanup.json与summary追加更正，cleanup-launcher-only-original.json保留原判断，原summary私有保留；未改采样数据或重新执行100次。最终结果以独立清理完成时间为准。cleanup-finalizer.ps1.txt为实际补充清理脚本，不冒充原运行器已具备此检查。
