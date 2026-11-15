# C｜Story 3.2｜认证上下文响应归属 ID-D1 落地记录

## 确认来源及最终责任

- [ID-D1完整提案](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6889867075)。
- [A批准机制并确定最终分工](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6890374759)：C统一设计、编码、接线、测试和集中交付，A对整体正式评审；此前A/C拆分编码方案撤回。
- [B一致同意及撤回旧安排](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6891339127)：B只在实际接口依赖时协作，不安排额外代码评审。

以上批准设计与分工，不代表本地实现已经独立复核、正式验收或合并。[S32-D2固定版本](https://github.com/83985151/BMAD-Project/blob/a404450e30c60366bfcf624ad2f82bd2d0d137a0/docs/design/story32-query-acceptance-draft.md)业务DTO、Q-13、只读RR及Q-14保持不变。

## 实现细节（C的技术选择）

`LoginAuthentication`包装已通过AuthenticationManager的数据库认证结果。每次登录生成32字节SecureRandom，Base64URL无填充得到43字符；标记是该Authentication对象的final字段，与实际Principal共同保存在SecurityContext中。不是userId/Session ID/CSRF的编码，不具认证权限，不接受它作为客户端凭据，也不放入DTO或持久化数据库。

标记随一次登录稳定，包括普通读取和CSRF刷新；同账号重登也创建新Authentication和新随机标记。失败登录不生成成功上下文，原有登录失败清理逻辑保留。登出/Session失效使旧Session不能继续认证，账号撤销仍由既有ExpiredSessionFilter在CSRF前拒绝，不改变BR-09。开始处理后才被撤销的在途请求仍遵守BR-09既有边界；其响应保留原上下文，前端须重新确认而不能据旧响应恢复参与。

`AuthContextFilter`仅加入SecurityFilterChain，不作为独立Servlet组件重复注册。它在Session认证/撤销及授权之后，从本请求SecurityContextHolder里的LoginAuthentication捕获标记，进入业务处理前写响应头，之后不重读共享HttpSession属性；并发登录使用新SecurityContext，不修改旧请求的认证对象。不能绑定、缺失或非法标记时仅在覆盖的读取拒绝401 AUTH_REQUIRED，不产生无标记私有200；旧Session没有该认证类型时要求重新登录，不临时补造标记。

只覆盖GET `/api/auth/me`、`/api/registrations/me`、`/api/registrations/me/{registrationId}`，增加`X-Auth-Context`，均no-store；普通单活动/me、登录、CSRF、写接口和其他页面接口不增加此响应头要求。现有Session Cookie、角色/归属授权、CSRF和数据库事务都保留。接收该响应头不需要GET携带CSRF。现有Vite同源/api代理没有自定义剥离响应头规则，不需要B另改共享接口或CORS。

## 客户端消费

`auth-context.js`用WeakMap传递内部响应元数据，JSON和Object.keys不增加业务字段。App请求封装只为三个GET从响应头取值并校验43字符Base64URL格式。页面记录查询前标记，要求查询响应及查询后标记均等于它，同时检查实际userId、STUDENT和请求代际；只有全部通过才展示当前/历史结果。

缺失、非法或不一致即清结果和旧账号报名恢复上下文、阻止自动读取并要求重新进入。普通网络失败只清本次显示为错误态，保留未确认原请求，不回放POST、不盲目删除恢复意图。标记不保存到localStorage/sessionStorage，不作认证或授权凭证。

## 验证与边界

实际结果、源码哈希和清理见[集中交付记录](../story32-my-registrations-local-results.md)。组件和真实Session HTTP分别留证；真实HTTP在三个读取中暂停已按B Principal处理的请求，期间同浏览器重新登录A，断言响应数据属于B、头等于当时捕获的B标记且不同于当前A标记。另覆盖普通稳定、同账号重登、登出、撤销、真实容器Session失效及伪造标记不能认证。

本次不宣称真实浏览器跨标签E2E或Vite代理运行验收；自然Session超时的计时等待未单独执行，实际HttpSession.invalidate、登出和撤销均有定向覆盖。Q-14仍NOT_RUN，故事不标done。Story3.2及ID-D1独立复核已通过，后续由A整体正式评审；不安排B额外评审。独立运行器归档未完成和另行清理核验的边界见集中交付记录，不将独立产品测试通过写成运行器全流程通过。
