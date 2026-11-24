# C作者自查（材料准备，不是独立复核）

- 初次材料准备时已fetch，origin/main及材料分支起点为d502e151fffe614d69b75ea3f42d78832d20e591。被测提交固定不随材料PR改变。
- 原包delivery-sha256逐项复算一致；完整原始源码zip1371项匹配运行manifest；1369基线文件与固定Git blob仅CRLF/LF检出差异，其他差异0；两新增overlay原始字节与manifest一致。
- 两场景JSON及提取测试结果脱敏共享后结构/业务值与原件完全一致。PATCH/POST连接映射逐项匹配同活动锁等待记录。测试源码无super.read预取；生产super.adjust→authorized→lock；快照在super.lock返回后采集。
- EXPAND一轮PASS、SHRINK一轮下限拒绝限定PASS；保留失败runner、未完成最终清理字段的summary及另行清理核验；不将BUILD SUCCESS写成runner无错误。不虚构CIM原始堆栈，具体错误原因由同期工具会话作者观察记录说明。
- 本次只静态核对，不运行测试、不启动环境。没有A本轮独立执行、没有新增内部独立复核。
- 所有已使用固定仓库引用以本地Git对象核实路径；包内相对链接可定位。材料已提交、推送并发布于 [PR #82](https://github.com/83985151/BMAD-Project/pull/82)；修订前 PR 头与原分支已通过远端 Git 引用核实为 [`a761999ed695ceca579586f243d02884c35bbf03`](https://github.com/83985151/BMAD-Project/commit/a761999ed695ceca579586f243d02884c35bbf03)，固定材料入口见 README；本次只引用既有证据 SHA，不引用自身新 SHA；旧档案使用固定提交引用，不复制历史包。
- 本地路径/个人OS用户名以别名替换；完整Surefire XML、账号口令、数据库目录和全源码zip未纳入。两覆盖文件zip为必要原始字节，已展开检查；保留安全的随机密码生成代码，不包含运行秘密原值。日志/JSON检查无凭据赋值或个人路径原值。
- 文本以逐文件git diff --no-index --check检查新增内容，避免git diff --check忽略未跟踪文件；源阅读副本规范空白，zip保持原字节，不改运行对象。
- 既有证据已由 PR #82 发布；本次仅修正本目录 README/self-check 发布元信息并同步 SHA256SUMS 对应校验值，产品、PR81、Story及sprint均未改。根工作树原5项未跟踪文件及原stash保持。

AC3 专项正式 ACCEPT；Story 3.4 整体仍为 PARTIAL。专项签收不扩大为整故事完成，SHRINK 下限拒绝及 runner 清理查询报错边界保持。
