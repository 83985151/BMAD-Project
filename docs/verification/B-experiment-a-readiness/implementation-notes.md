# B实验A技术准备记录

2026-11-24。当前权威入口为`readiness.json`。准备工具已实现并完成本机定向验证；正式开展仍BLOCKED，`experimentExecuted=false`、实际候选评分NOT_RUN。没有修改产品、迁移、故事状态、全局安全设置或ACL。

## 实际结果

- 冻结基线b468371b810d51adca5665023e19b035185a9738，双包各34个文件逐字节与Git blob一致，ZIP SHA256相同，原包未改。
- 最终基础冒烟`experiment-a-3405988b64f1467e9fa5fcc041b83ffb`：构建输入不变、Boot健康、V1–V9、30+30条大整数/可区分映射夹具全字段一致；真实全表checksum只读相同、不可见content变化可检出、恢复后相同。缺失/错误CSRF均403，三角色正确token登录成功；端口释放、数据库删除、环境恢复均通过。
- `experiment-a-b589498031f5456a8a1a4c72c3a19b8c`：BuildTimeoutSeconds=1预期触发Maven超时，只停止自持树；portsReleased/databaseRemoved/environmentRestored均true。1秒只表示构建等待上限，不是整轮初始化及清理总时长。
- 较早`experiment-a-14ce9ba71c7e4a17b3a318c9bf684754`：AfterFixture故障注入后清理成功，保留当时工具版本范围。
- 根目录`smoke-result.json`及对应日志保留首次Java PipeImpl失败，不能当最新结论。短进程临时路径解决本机启动问题，未改全局TEMP或系统策略；早期人工短TEMP成功及后续自动短TEMP成功各独立归档，不累计实验数量。
- 评分器审查修复后8/8合成测试通过，原始工具stdout的转录摘要见`review-fix-tests.json`；不冒称保存了不存在的原始文件或执行UTC。旧4项日志保留原时点。优化模式、外层/嵌套泄漏、映射错、大ID、非法游标、缺失checksum均覆盖；不计实验成绩。
- B主机无模型初始上下文及canary拒读机制通过，MCP配置为空、apps=false；详见`isolation-assessment.md`，不等于C最终配置通过。

## 评审处理

内部三层检查的15条发现逐条登记在实施规格，相关工具问题已修复。最后真实冒烟绑定实际工具SHA256及当时仓库HEAD/dirty，最终源码与其中入口/夹具/评分器哈希一致；HEAD不冒充未提交文件版本。B工具仍按B→C交叉评审，内部检查不替代C正式批准。

## 保留的硬门槛

C实际宿主的同一最终配置必须同时通过初始上下文、资料拒读、正常工具/依赖缓存/loopback和MCP/Apps工具清单验证；当前探测配置不得直接当开发配置。精确模型及推理设置、X的BMAD运行依赖与实际注入、新的同日共同窗口仍待落实，不补填原2026-11-16执行日期，不重复确认已冻结业务。任何缺项不开跑。

## 仓库交接增量

按用户要求，原封存双包及manifest逐字节复制到docs/testing/experiment-a/packages，三个入口默认读取该路径，外部PackageDirectory仍兼容。此增量只改变材料位置/默认路径，不改变夹具、评分或隔离结论；原冒烟记录保留原工具哈希，不冒称对新路径版本重跑了Boot。新增路径以包核验/定向工具检查验证。
