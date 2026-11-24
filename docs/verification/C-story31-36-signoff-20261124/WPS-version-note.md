# WPS五份/四份结果只读版本核对

日期：2026-11-21。只读Git对象和既有本地记录；未启动WPS/Excel、未运行测试、未修改旧证据/Story或sprint；本报告不纳入Story3.4 AC3共享目录。

## 按时间及来源区分

1. 早期环境失败记录 wps-open-failure-2026-11-18.json 是当时未找到软件的准备失败/NOT_RUN，不可用它否定后续桌面观察。
2. 676c9d3afe882685c5b712bbeaf9f1732c140839（2026-11-18 12:26:45+08）提交的JSON内部date为12:24:50.7531719+08，samples列5文件，但results只有cancelled、continuation-test-boundary、dangerous-text、empty四项，shared写All four。该版交付摘要也写四份实际打开。complete.xlsx当时列为样本、有哈希/字节数，不等于该版JSON已经记录其打开结果。
3. 689124fc934696112d4a22fed18b6682e31b1d60（同日15:24:27+08）为后续文档补充：README及最终交付摘要由四份改成五份，明确新增complete.xlsx正常打开、四类工作表可见、中文列头/UTC时间/活动说明可读，并把无修复等共享观察扩为五份。该提交未修改逐文件JSON。
4. 本地C-acceptance-audit-20261118-story36-main-increment.md另有后续核对，明确接受五样本打开PASS，并注明689的补充；属于既有核对/历史引用，不是本次新实测或独立桌面执行。
5. 当前main 24757f6b55213d379eac2460d62c9d9b41501a54沿用上述最终摘要与早期JSON；676、689、main的JSON字节SHA256相同（历史只读核实结果；共享固定JSON见下方链接）。没有发现更晚的JSON逐文件补录；有限搜索范围为相关Git路径历史、C3工作区docs/.local及工程现有.local记录，不声称全盘记录已穷尽。

## 核实结果与对旧清单的澄清

四/五差异有明确版本链：早期JSON四项实际观察，后续作者交付摘要补记第五份complete；不是可以仅按早期results.length=4推定第五份没有执行。最终五份打开具有既有后续作者文字记录，本次予以历史引用；逐文件机器JSON仍缺第五条是材料同步不完整，不能把后续摘要冒充具有原JSON时间戳的逐文件记录。

2026-11-21前一清单把complete列为“先找后续补充、否则PARTIAL”的条件，现在已经找到689及本地11-18补充，应补充读取该来源，不能继续把“未找到补充”当既定事实。本轮不改旧清单或原JSON、不补造open时间/截图、不把文档声明升级为本次独立观察。

按既有最终作者记录可复用五样本打开PASS；保留JSON四结果的来源/精确时间限制，Story3.6仍PARTIAL。没有因此新增产品缺陷或强制重开五个样本测试。未做WPS内部XML/外链审计的既有边界保留，不新增审计门槛。未来文档维护可链接补充说明，非本轮夹带修复。

## 固定引用

- [早期逐文件JSON](https://github.com/83985151/BMAD-Project/blob/676c9d3afe882685c5b712bbeaf9f1732c140839/docs/verification/C-story36-export/wps-open-results-2026-11-18.json)
- [早期四份摘要](https://github.com/83985151/BMAD-Project/blob/676c9d3afe882685c5b712bbeaf9f1732c140839/docs/verification/C-story36-export/story36-final-delivery-summary.md)
- [最终五份补充摘要](https://github.com/83985151/BMAD-Project/blob/689124fc934696112d4a22fed18b6682e31b1d60/docs/verification/C-story36-export/story36-final-delivery-summary.md)
- [后续补充提交差异](https://github.com/83985151/BMAD-Project/commit/689124fc934696112d4a22fed18b6682e31b1d60)

具体文件绑定以以上固定提交记录为准，本次不附本地核实JSON。无论四份还是五份，本项只涉及真实WPS界面观察，不能扩大为整个导出/安全/故事验收。

发布索引附记（2026-11-22）：本说明是11月21日只读版本核实的历史复用。最新已核实main为d2320ac，原文24757f6是当时快照，不声称原核对发生于今天；未新增原始JSON、时间戳、截图或软件执行。早期四项JSON与689124f后续第五份complete.xlsx文字补充并存，不能据此认定第五份未执行，也不把补记冒充早期逐文件原始记录。
