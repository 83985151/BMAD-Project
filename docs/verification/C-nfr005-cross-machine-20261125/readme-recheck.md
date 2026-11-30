# NFR-005 README 修订后定向复验

- C 已告知 PR #91 获批并合并。本轮操作说明固定为 README 提交 93d5ce1355554fdf41f253680f5c63ea165371b9。
- C 在 F:\BMAD-NFR005 实查 HEAD 为 c73d1ce57b3b43a7f4f622a384070ae91d7b29b9。git status --short 显示上轮运行态 JSON 为已修改。复验前保留这份证据。
- 三项定向复验结果见下方。
- Git 下载排错复验 PASS。使用 Clash 7890 和 HTTP/1.1 克隆至 F:\BMAD-NFR005-recheck，退出码 0，检出固定产品提交 c73d1ce57b3b43a7f4f622a384070ae91d7b29b9，git status --short 无输出。
- npm 缓存与代理重试复验 PASS。在 F:\BMAD-NFR005 调用 Stop-Dev.ps1 后，使用原 F 盘缓存、prefer-offline、Clash 7890 HTTPS 代理及 no-progress 执行 npm ci，退出码 0，4 秒安装 165 个包。保留 esbuild 0.28.2 postinstall allow-scripts 警告。
- 停机后 verify.ps1 复验通过。按修订 README 在子 PowerShell 使用 F 盘缓存和 Clash 代理，2026-11-25 23:21:07（北京时间）结束，退出 0。环境恢复专项报告 54 项通过，原警告保留。前端 33 文件 403 项通过，构建成功。后端 546 项报告含 248 项通过、298 项跳过，0 失败、0 错误。
- 重启与普通运行态检查复验 PASS。先备份上一轮 JSON，Start-Dev.ps1 于 2026-11-25 23:22:31（北京时间）完成打包并报告环境就绪。启动打包跳过测试，测试结果以之前的 verify.ps1 为准。Test-LocalDev.ps1 共 8 项通过，本轮脱敏 JSON 已生成，未执行可选停库恢复。
- 最终停止复验 PASS。Stop-Dev.ps1 确认前端、后端和独立 MySQL 正常停止，数据和凭据保留。3307、8080、5173 均无监听。

定向复验结论：PASS。按 PR #91 修订 README 验证 Git 代理与 HTTP/1.1、npm 缓存与代理、停机后 verify、重启后普通运行态检查及最终停止。首次失败、环境恢复警告及后端条件跳过均保留，停库恢复未执行。待 B 登记。原始运行态输出见 [本轮 JSON](readme-recheck-runtime.json)。
