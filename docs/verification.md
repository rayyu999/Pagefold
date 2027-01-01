# 折角 0.1.1-beta.12 验证记录

2027-01-01，发布 0.1.1-beta.12 预发布版（构建号 13），优化正文中的章内小节标题与图表图注排版：导入 EPUB 时保留 `h1–h6` 及整行加粗/标题类小标题标记（`.pf` v4 兼容读取 v1–v3），对手机上已缓存的旧书与 TXT 也自动安全识别章内小标题并按左对齐、加粗、`1.08×` 字号与额外段前留白呈现；图注（如「图6-1 …」）自动居中弱化排版。未在实体手机上验证。

[beta.11 验证记录](verification-0.1.1-beta.11.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **67 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/53078099325) 在提交 `30e7af8` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 67 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=23`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=4`、`UpdateTest=10`）。
- 新增回归单测 `extractsEpubInlineSubheadingsPersistsV4AndDetectsHeuristicSubheadings`，覆盖 EPUB `<h2>` 与整行 `<strong>` 小标题提取、`.pf` v4 持久化读写，以及老缓存启发式识别（区分小标题、对话、图注与连续短行）。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包注入模拟旧版 v3 `.pf`（含章主标题、正文、章内小标题「溃疡药背后隐藏的10倍股」与图注「图6-1 …」）并打开正文 | 章内小标题自动左对齐、加粗并带明显段前留白，与 2 字缩进的正文及 `1.22×` 章主标题层次分明；图注居中弱化显示，无需重导旧书即可生效 |
| 公开 `beta.11` 经「设置 → 预发布版 → 检查更新」升级 `beta.12` | 首次检查即检测到 `0.1.1-beta.12`；完成下载、安装授权和覆盖升级，`versionCode=13`、`versionName=0.1.1-beta.12`，设备内 `base.apk` SHA-256 与公开附件完全一致 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.12)来自主分支 CI 提交 `30e7af8` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 13，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.11` 完全一致。
- APK 文件大小为 `6,393,882` 字节，SHA-256 为 `8b08aca3e4a3e27b2f1c7ea1e9310495fb2a32b3d915b16e534bc07085b485f5`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 内置思源宋体覆盖 8,857 个常用简繁汉字，极少数古籍生僻字会自动回退系统字体；EPUB 矢量纯路径 `<svg>` 与加密资源暂不渲染。更多操作见[设备验收清单](device-checks.md)。
