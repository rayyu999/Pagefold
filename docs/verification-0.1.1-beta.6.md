# 折角 0.1.1-beta.6 验证记录

2026-12-25，发布 0.1.1-beta.6 预发布版（构建号 7），默认过滤中文维基文库搜索结果中的裁判文书和政务公告，主动搜索法律文书词时保留结果，并修正整页被过滤后的分页状态。未在实体手机上验证。

[beta.5 验证记录](verification-0.1.1-beta.5.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **55 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/51745322758) 在提交 `643c6fb` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 55 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=12`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增单测 `filtersCourtVerdictsAndGovNoticesFromWikisourceUnlessExplicitlySearched`，覆盖非法律类查询追加排除词、客户端过滤简繁体裁判文书与政务公告、整页被过滤时 `next == -1`，以及主动搜索法律文书词时保留原结果。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包在「可导入」搜索 `财经` | 仅返回《定投改变命运（第三版）》《任正非文集》《How to Get Rich（英文）》，无判决书或政务公告 |
| 调试包在「可导入」搜索 `三体` | 无判决书，显示「本页没有可导入的版本」和「在微信读书查找「三体」」 |
| 调试包在「可导入」搜索 `荷塘月色` | 仅返回中文维基文库的《荷塘月色》，无判决书 |
| 调试包在「可导入」搜索 `天工开物` | 仅返回传硕公版书与开源古籍库条目，无判决书 |
| 公开 `beta.5` 经「设置 → 预发布版 → 检查更新」升级 `beta.6` | 首次检查遇瞬时网络失败后重试检测到 `0.1.1-beta.6`；完成下载、授权和覆盖升级，`versionCode=7`，`base.apk` SHA-256 与公开附件完全一致；升级后再次检查更新显示「当前已是最新版本」 |
| 升级后的签名版 `beta.6` 在「可导入」搜索 `财经` / `三体` | `财经` 仅返回 3 本财经书目，`三体` 无判决书并显示「在微信读书查找「三体」」 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.6)来自主分支 CI 提交 `643c6fb` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 7，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.5` 完全一致。
- APK 文件大小为 `1,793,927` 字节，SHA-256 为 `cb46a495c0809c902e4f886107eb35940269b7eebf4fe9a4d1dd11bcdf25e54c`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 过滤规则仅作用于中文维基文库搜索结果；主动搜索包含判决、裁定、调解、起诉、纠纷、批复、复函、专项整治等词时保留原结果。更多操作见[设备验收清单](device-checks.md)。
