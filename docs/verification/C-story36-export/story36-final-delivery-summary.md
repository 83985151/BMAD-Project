# Story 3.6 最终本地交付摘要

状态：实现已集中完成，待 PR 前独立复核；本摘要不将 Story 3.6 标记为 done，也不把 WPS 人工打开扩大为完整故事验收。

## 作者验证

- 真实隔离 MySQL/Boot/Session HTTP 下载专项：8 方法、8 次执行，0 failure/error/skipped；覆盖授权、完整多页、空名单、危险文本、取消历史、续表、生成失败和并发快照。证据：`docs/verification/C-story36-export-http/`。
- 后端生成器与过滤器定向单测：8/8 通过；前端受影响范围：82/82 通过，生产构建通过。
- POI 依赖实际仲裁：`org.apache.poi:poi-ooxml:6.0.0`，Java 17；依赖树见 `dependency-tree.txt`。

## 独立复核

本地独立复核报告已确认“实现技术验证 PASS、故事验收 PARTIAL”；其代码/定向证据结论与作者证据不重复累计。Story 3.6 独立复核未完成，A 正式评审尚未完成；不得将代码评审批准扩大为故事完成。

## WPS 桌面打开

WPS Office `12.1.0.29690`，Windows 11 家庭中文版 `10.0.22000 build 22000`。五个实际 HTTP 样本均由 WPS 桌面打开（包括 complete.xlsx）：

- `complete.xlsx`：正常打开；四类工作表可见；中文列头、UTC时间和活动说明可读。\n- `cancelled.xlsx`：正常打开；四类工作表可见；当前有效/候补为 0；历史和公开取消说明可读。
- `continuation-test-boundary.xlsx`：正常打开；活动说明显示“报名历史 至 报名历史5”，续表标签可见，未见截断。
- `dangerous-text.xlsx`：正常打开；`=1+1中文😀`、`+SUM(1,2)`按普通文本显示，未执行公式。
- `empty.xlsx`：正常打开；活动说明、四类列头和空值保留，计数为 0。

五个样本均未出现修复、损坏或兼容性提示；未观察到外链或公式执行。原始记录与 SHA256：`wps-open-results-2026-11-18.json`。

## 仍未执行或 PARTIAL

- WPS 人工检查基于界面观察，未做 WPS 内部 XML/外链审计；外链结论为界面未观察到。
- 真实浏览器跨标签下载 E2E、Q-14 三分钟学生流程、完整规模 NFR、A 正式评审和独立 Story 3.6 复核仍 NOT_RUN/PARTIAL。
- 不修改 sprint-status，不标故事 done。


