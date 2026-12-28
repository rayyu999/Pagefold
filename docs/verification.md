# 折角 0.1.1-beta.8 验证记录

2026-12-28，发布 0.1.1-beta.8 预发布版（构建号 9），修复部分 EPUB 所有章节均显示为书名的问题（择多选取 `nav`/`toc.ncx`、合并 Calibre 续页切片、拆分无目录文件内多章并跳过书内目录页），并支持打开或重导旧版同名假章书籍时自动修复目录。未在实体手机上验证。

[beta.7 验证记录](verification-0.1.1-beta.7.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **62 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/52269214884) 在提交 `878bead` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 62 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=19`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增 3 项回归单测覆盖 stub `nav` 与完整 `toc.ncx` 择优及 Calibre 续页合并、无目录且每页带书名 `<h1>` 与书内目录页的 EPUB 修复，以及旧版同名假章 `.pf` 自动修复。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包注入模拟旧版同名假章《彼得·林奇的成功投资》`.pf` 并打开 | 打开即自动修复为 `译者序`、`第1章 成为选股者`、`第2章 华尔街的蠢话`，点击右上角章节栏跳至 `第2章 华尔街的蠢话` 正常 |
| 公开 `beta.7` 经「设置 → 预发布版 → 检查更新」升级 `beta.8` | 首次检查即检测到 `0.1.1-beta.8`；完成下载、授权和覆盖升级，`versionCode=9`，`base.apk` SHA-256 与公开附件完全一致；升级后再次检查更新显示「当前已是最新版本」 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.8)来自主分支 CI 提交 `878bead` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 9，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.7` 完全一致。
- APK 文件大小为 `1,802,119` 字节，SHA-256 为 `0c0b0059451004a7f74c2a1793aa59a6a961793a204159ab823223765a40f496`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 仍依赖 EPUB 目录或常见中英文/古籍标题规律；极少数使用非标准标题样式且无目录的电子书可能仍需人工补充规则。更多操作见[设备验收清单](device-checks.md)。
