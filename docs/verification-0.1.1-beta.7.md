# 折角 0.1.1-beta.7 验证记录

2026-12-28，发布 0.1.1-beta.7 预发布版（构建号 8），增强 EPUB（`nav` / `toc.ncx` 及同文件 `#fragment` 锚点）与 TXT（简繁体、古籍、英文及旧单章书自动升级）分章节解析，新增阅读页右上角常驻当前章节栏并优化目录高亮与跳转。未在实体手机上验证。

[beta.6 验证记录](verification-0.1.1-beta.6.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **59 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/52207907653) 在提交 `f42020e` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 59 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=16`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增 4 项单测覆盖 EPUB 3 `nav` 同文件锚点（含非 ASCII 锚点）与 `landmarks` 过滤、EPUB 2 `toc.ncx` 嵌套 `<navPoint>` 与坏目录回退、单文件无目录 EPUB 正文分章，以及古籍/繁体/英文标题识别与普通散文防误拆。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包打开《潮汐图书馆》并点击折角与章节栏 | 右上角折角左侧显示 `第一章 退潮之后`，页脚显示 `第 1 / 3 章  ·  0%`；点击折角不误触章节栏且无遮挡；点击章节栏打开目录并显示 `林见微  ·  共 3 章` 和朱砂色左侧高亮条；点击 `第三章 涨潮之前` 直接跳转并收起工具栏 |
| 调试包下载并打开《天工开物》（开源古籍库 · TXT） | 自动识别出 **19 章**（`开篇`、`上篇·乃粒` 至 `中篇·燔石` 等），点击 `中篇·陶埏` 跳至章首，页眉与页脚同步更新为 `中篇·陶埏` / `第 8 / 19 章  ·  36%` |
| 公开 `beta.6` 经「设置 → 预发布版 → 检查更新」升级 `beta.7` | 首次检查即检测到 `0.1.1-beta.7`；完成下载、授权和覆盖升级，`versionCode=8`，`base.apk` SHA-256 与公开附件完全一致；升级后再次检查更新显示「当前已是最新版本」 |
| 升级后的签名版 `beta.7` 打开《潮汐图书馆》并跳转章节 | 右上角显示 `第一章 退潮之后`、页脚 `第 1 / 3 章  ·  0%`；点击章节栏打开目录显示 `林见微  ·  共 3 章`，点击 `第三章 涨潮之前` 跳至章首，页眉页脚更新为 `第三章 涨潮之前` / `第 3 / 3 章  ·  66%` |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.7)来自主分支 CI 提交 `f42020e` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 8，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.6` 完全一致。
- APK 文件大小为 `1,798,023` 字节，SHA-256 为 `58d0aa1c798255ea4c3fe8f6c7d4d20fe3767e50c139462ead9a6112d13a1726`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 古籍无规则标题、纯扫描版或结构异常的目录文件仍可能无法拆分，必要时回退为 spine 标题或单章显示。更多操作见[设备验收清单](device-checks.md)。
