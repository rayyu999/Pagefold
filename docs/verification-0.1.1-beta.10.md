# 折角 0.1.1-beta.10 验证记录

2026-12-31，发布 0.1.1-beta.10 预发布版（构建号 11），优化目录抽屉层级缩进与排版层次（保留 EPUB 嵌套层级并自动推断旧缓存/扁平目录的部分—章—节层级），优化阅读正文段落区分（增加段间距并自动为未缩进中文段落添加 2 字首行缩进），并修复带逗号章节标题（如「第10章 收益，收益，还是收益」）被漏匹配的问题。未在实体手机上验证。

[beta.9 验证记录](verification-0.1.1-beta.9.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **65 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/52927063572) 在提交 `b50cfee` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 65 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=21`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=4`、`UpdateTest=10`）。
- 新增 2 项回归单测 `preservesEpub3NavNestingLevelsAndMatchesCommaChapterTitles` 和 `readsLegacyV1AndPersistsV2ChapterLevelsAndInfersDisplayHierarchy`，覆盖 EPUB 3 `nav` 与 EPUB 2 `toc.ncx` 嵌套层级解析、`.pf` v1/v2 兼容读写、扁平目录层级推断、带逗号章节标题匹配及段落缩进判断。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包注入模拟旧版 v1 `.pf`（含「第一/三部分」「第9–11章」「第16–17章」与单换行无缩进段落）并打开正文与目录 | 目录自动呈现分组细线、加粗部分标题与子章 16dp 缩进；正文段落自动应用 2 字首行缩进与明显段间距，与段内换行清晰区分；内置样书《潮汐图书馆》原有 `　　` 缩进未被重复缩进 |
| 公开 `beta.9` 经「设置 → 预发布版 → 检查更新」升级 `beta.10` | 首次检查即检测到 `0.1.1-beta.10`；完成下载、安装授权和覆盖升级，`versionCode=11`、`versionName=0.1.1-beta.10`，设备内 `base.apk` SHA-256 与公开附件完全一致 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.10)来自主分支 CI 提交 `b50cfee` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 11，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.9` 完全一致。
- APK 文件大小为 `1,802,119` 字节，SHA-256 为 `049f1b4b5731bb8087e5267b40d64bd0d3e2d3649463cc4de790f73b58627251`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 仍依赖 EPUB 目录或常见中英文/古籍标题规律；极少数使用非标准标题样式且无目录的电子书可能仍需人工补充规则。更多操作见[设备验收清单](device-checks.md)。
