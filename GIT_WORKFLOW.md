

# 三人 Git 协作约定



## 1. 主分支



- `main` 是团队共同使用的主分支。

- 不直接向 `main` 提交个人开发修改。

- 功能或文档修改通过 Pull Request（PR）审查后合并。



## 2. 分支命名



每项任务创建独立分支，建议使用以下格式：



- `feat/A-login`：A 负责的登录功能。

- `feat/B-event-management`：B 负责的活动管理。

- `feat/C-registration`：C 负责的报名功能。

- `docs/A-prd`：A 负责的需求文档修改。

- `test/C-concurrency`：C 负责的并发测试。



## 3. 开始新任务



先获取最新的主分支，再创建自己的任务分支：



```powershell

git switch main

git pull origin main

git switch -c 分支名称

```



将“分支名称”替换为实际的任务分支名称。



## 4. 提交自己的修改



完成修改并检查后，明确指定需要提交的文件：



```powershell

git status

git diff

git add 实际修改的文件

git diff --cached

git commit -m "说明本次修改"

```



## 5. 上传并申请合并



第一次上传分支：



```powershell

git push -u origin 分支名称

```



然后在 GitHub 上创建 PR，目标分支选择 `main`。



后续在同一分支提交新修改时，执行 `git push` 即可更新远程分支和已有 PR。



## 6. 代码评审



- A 的 PR 由 B 审查。

- B 的 PR 由 C 审查。

- C 的 PR 由 A 审查。



作者负责修复问题，审查通过后再合并。



## 7. 协作注意事项



- 不要随意执行 `git add .`，提交前检查文件列表。

- 不要提交密码、访问令牌、个人凭据等敏感信息。

- 公共接口、数据库结构发生变化时，先与队友沟通。

- 每次合并后，其他成员应及时获取最新的 `main`。

- 代码合并前应完成相应的测试和审查。



