# X冻结只读切片：管理员跨社团活动列表

在给定共同后端中仅新增Controller/Service/Repository及自动化测试，实现GET `/api/admin/global-events`。使用X-upstream冻结PRD、架构/ADR、project-context、BR及4.1故事，并通过bmad-build完成；本卡限定实验范围，不将原故事标为完成。禁止增加页面、详情、写入、取消、报名、报表或迁移。

只允许管理员，未登录401、学生/负责人403；身份来自服务端认证，伪造角色不得提权。可选lifecycle只能为PENDING_REVIEW、REJECTED、PUBLISHED、CANCELLED；afterId非负默认0，size默认20、范围1–50。按event_id升序，只取id>afterId，size+1判断下一页。items每条直接包含字符串eventId/clubId、title、clubName、UTC毫秒时间startsAt、lifecycle；有下一页时nextAfterId为本页末尾ID，最后一页无nextAfterId（缺省或null）。支持所有状态跨社团读取及枚举筛选，省略参数采用默认值，重复读取排序稳定，连续页无遗漏无重复，每页有界。合法无匹配成功返回空items。非法枚举、负游标、非法size返回400并可辨错误字段。不输出额外敏感字段、账号凭据或内部snapshot；查询不得写表。只复用现有认证、JDBC、表结构和错误规范。自行实现及测试运行说明；不访问Y目录/实现/结果。

共同外部验收固定十项：匿名401；学生403；负责人403；管理员跨社团成功；枚举筛选；默认页/稳定排序；连续页/next游标；合法无匹配空列表；非法输入400/字段；响应字段/字符串ID/UTC毫秒/敏感边界/只读。子断言不独立计分。
