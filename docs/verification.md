# 折角 0.1.1-beta.9 验证记录

2026-12-31，发布 0.1.1-beta.9 预发布版（构建号 10），修复重新导入已存在 EPUB 时不覆盖旧缓存目录的问题，修复章节正则否定字符集跨行吞掉目录页多行的 bug，并增强旧缓存目录自动修复（跳过书首/书尾重复目录页与密集前缀假章）。未在实体手机上验证。

[beta.8 验证记录](verification-0.1.1-beta.8.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **63 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/52923277744) 在提交 `e540183` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 63 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=20`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增回归单测 `headingRegexNeverCrossesNewlinesAndSkipsInterleavedInlineToc`，覆盖章节正则不跨行以及穿插多行子标题的书内目录过滤。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包注入与实测 EPUB 同 SHA-256 的 7 章同名旧缓存 `.pf`，再直接点击「导入」重选该 EPUB | 无需删除旧书，本地目录直接刷新为完整 **123 章**（`推荐序`、`致谢`、`译者序`、`千禧版序言`、`引言 爱尔兰之行的启示` 等顺序完整） |
| 公开 `beta.8` 经「设置 → 预发布版 → 检查更新」升级 `beta.9` | 首次检查即检测到 `0.1.1-beta.9`；完成下载、授权和覆盖升级，`versionCode=10`，`base.apk` SHA-256 与公开附件完全一致；升级后再次检查更新显示「当前已是最新版本」 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.9)来自主分支 CI 提交 `e540183` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 10，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.8` 完全一致。
- APK 文件大小为 `1,802,119` 字节，SHA-256 为 `96e5cf9eecdef2a1879940169a6bd8f454d4b1e062c70cfb3d396aa34b004eb1`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 仍依赖 EPUB 目录或常见中英文/古籍标题规律；极少数使用非标准标题样式且无目录的电子书可能仍需人工补充规则。更多操作见[设备验收清单](device-checks.md)。
