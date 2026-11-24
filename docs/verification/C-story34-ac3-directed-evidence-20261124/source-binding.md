# 完整运行源码、配置绑定

被测产品固定提交 `d502e151fffe614d69b75ea3f42d78832d20e591`，Git树 `a83fce9a21a9efa180325a3ec955b143f8632693`。原本机 runtime-source.zip SHA256 为 `eb32b2eb13c8a06e35939d4dc79a6a9b9fb85d28ba03bf84fa693942cc8b2fdf`。本次只读复算：1371/1371 文件与 full-source-manifest.json 完全匹配；1369个已跟踪文件与固定提交 blob 逐文件比对，仅允许 CRLF/LF检出差异，其他差异0。两新增测试覆盖文件以原始字节放在 [source/overlays.zip](source/overlays.zip)；source/下同名文本仅为去除行尾空白、统一LF的阅读副本，其 SHA256 也在完整manifest内。产品差异0。

共享定位由固定提交 + 完整原始字节哈希manifest + 两覆盖文件组成，不复制整份源码zip或历史专项包。manifest保留所有1371项，含无关已跟踪文件以完整绑定原树；不代表这些文件被执行。原manifest中基线路径可在固定提交定位，覆盖路径对应source/overlays.zip内部原始相对路径。原始所有材料保留本机且未覆盖。

[配置](runtime-config-preserved.ini)、[Maven参数](maven-arguments.json)、[构建产物哈希](compiled-artifacts.json)、[实际classpath文件哈希](loaded-classpath-files.json)、[原摘要](summary.json)、[来源映射](provenance.json)。路径使用 `<RUN_WORKTREE>`、`<MAVEN_REPOSITORY>`、`<MYSQL_HOME>` 别名；脱敏前后哈希均记录，不能拿脱敏文件哈希声称等于原字节。classpath/构建产物哈希在本次执行后采集；运行树清单在执行前采集并于执行后及本次准备复核一致。配置实例路径脱敏，其端口/选项保留；原配置完整字节SHA在provenance中。账号口令不在配置里。

源码保留了未被选中的历史方法，Maven仅选择 `#ac3ThreeWriters` 两参数，不能把源码方法数当执行数。此提交及覆盖文件是实际运行对象，不是未来材料PR的动态HEAD。
