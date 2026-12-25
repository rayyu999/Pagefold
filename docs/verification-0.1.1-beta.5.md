# 折角 0.1.1-beta.5 验证记录

2026-12-25，发布 0.1.1-beta.5 预发布版（构建号 6），允许删除内置样书（且不再自动恢复），并接入古登堡计划（Project Gutenberg）与开源古籍库（`shjwudp/shu`，469 部 MIT 许可中文公版 TXT）。未在实体手机上验证。

[古登堡计划搜索结果](screenshots/gutenberg-results.png) · [书架真实封面](screenshots/shelf-gutenberg.png) · [beta.4 验证记录](verification-0.1.1-beta.4.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **54 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/51738996946) 在提交 `2d6abe3` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 54 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=12`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=7`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增单测覆盖古登堡计划 OPDS 解析、导航项过滤、下载量文案忽略与同源分页限制；`shjwudp/shu` 简繁体与作者检索、嵌套路径编码与恶意/超限行拦截；TXT 下载 Git SHA-1 校验与 8 MiB 上限；以及允许删除 `sample-*` 样书同时继续拦截非法 ID。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包删除全部内置样书（长按、阅读器「目录」底部、「管理」模式）并强制重启 | 首次打开即显示「管理」入口；逐本删完后显示 `0 本书` 与空书架提示；强制停止并重启后仍为 `0 本书`，`app_books` 为空 |
| 公开 `beta.4` 给《潮汐图书馆》翻页（18%）并加折角，再经「设置 → 预发布版 → 检查更新」升级 `beta.5` | 检测到 `0.1.1-beta.5` 并完成下载、授权和覆盖升级；`base.apk` 摘要与公开附件一致；升级后《潮汐图书馆》正文、18% 进度与折角完全一致；再次查更新显示「当前已是最新版本」 |
| 在升级后的 `beta.5` 长按删除内置样书《潮汐图书馆》，强制停止并重启 | 重启后仍为 5 本书，《潮汐图书馆》没有重新出现 |
| 在「可导入」搜索 `finance` 并下载第一本古登堡计划书籍 | 显示 *Random Reminiscences of Men and Events*、*Lombard Street* 等多本 `古登堡计划 · EPUB` 结果；下载打开后书架展示其真实 EPUB 封面 |
| 在「可导入」搜索 `天工开物` | 依次展示《天工开物》（`传硕公版书 · EPUB`）、《天工开物》（`开源古籍库 · TXT`，作者宋應星）及维基文库匹配；点击首项（传硕公版书 EPUB）下载并打开正常，书架展示其真实封面。开源古籍库 TXT 的下载与 Git SHA-1 校验由 `BookDownloadTest` 覆盖 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.5)来自主分支 CI 提交 `2d6abe3` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 6，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.4` 完全一致。
- APK 文件大小为 `1,793,927` 字节，SHA-256 为 `0307c5007b0c15202d8ab75ba2fe22c5d34088c2e894e15b73a597ac8af5092b`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 模拟器本次自动化点击命中了《天工开物》的首项（传硕公版书 EPUB），未单独在模拟器界面点击第二项（开源古籍库 TXT）完成端到端下载。
- 古登堡计划以英文公版书和经典经济/金融著作为主，中文公版书数量有限；开源古籍库排除超过 8 MiB 的《蜀山剑侠传》（11.7 MiB）。现代版权书籍仍可通过「平台阅读」跳转微信读书。更多操作见[设备验收清单](device-checks.md)。
