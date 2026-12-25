# 折角 0.1.1-beta.4 验证记录

2026-12-25，发布 0.1.1-beta.4 预发布版（构建号 5），新增已导入书籍删除、EPUB 真实封面提取与展示，并过滤维基文库通用站点 logo。未在实体手机上验证。

[书架真实封面](screenshots/shelf-covers.png) · [书架管理模式](screenshots/shelf-manage.png) · [beta.3 验证记录](verification-0.1.1-beta.3.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **51 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/51717713926) 在提交 `cf5b9c6` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 51 项单测全部通过（`BookDownloadTest=6`、`BookImporterTest=12`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=5`、`ReadingStateTest=3`、`UpdateTest=10`）。
- 新增测试覆盖样书识别与保护、非法标识拦截、`.pf` 与 `.cover` 及其临时文件清理、偏好键精准清理、EPUB 3 `cover-image`、EPUB 2 `<meta name="cover">`、guide XHTML `<img>` 与 SVG `<image>`、无效/超限/损坏/非光栅图忽略以及维基文库通用站点 logo 过滤。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 初始书架与长按样书（调试包） | 书架显示 6 本内置样书，不显示「管理」入口；长按样书不会删除 |
| 在线下载《How to Get Rich（英文）》并折角，再下载《荷塘月色》（调试包） | 书架「继续阅读」卡与网格展示真实封面与折角角标；`app_books` 下生成对应的 `.pf` 和 `.cover` 文件 |
| 进入「管理」模式并点按样书、按返回（调试包） | 样书置灰标为「内置样书」，点按不删除；系统返回退出管理模式 |
| 长按《How to Get Rich》点「取消」，再在管理模式确认删除（调试包） | 取消后书籍保留；确认删除后保持管理模式（7 本），`.pf` 与 `.cover` 均已删除，搜索页恢复「下载并导入」 |
| 在阅读器「目录」和「折角 0」空态抽屉底部点「从书架删除」《荷塘月色》（调试包） | 底部入口位置固定；确认删除后回到 6 本样书书架，「管理」入口消失，`app_books` 仅剩 6 个样书文件 |
| 在已发布的 beta.4 中删除并重新下载《荷塘月色》和《How to Get Rich（英文）》 | 《How to Get Rich》展示真实封面与折角角标，《荷塘月色》过滤掉维基文库通用 logo 后回退为默认排版封面；管理模式展示红色删除徽章与置灰样书 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.4)来自主分支 CI 提交 `cf5b9c6` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 5，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.3` 完全一致。
- APK 文件大小为 `1,765,189` 字节，SHA-256 为 `02400208bf5681581a0dba1e3df64627e1bdf7e6873f00112b1e6b265fba6d31`。匿名下载的 APK 和校验文件与上传文件逐字节一致。
- 在 Android 15 模拟器安装公开的 `v0.1.1-beta.3`，下载《荷塘月色》、翻至第 2 页（9%）并添加折角后，通过「设置 → 预发布版 → 检查更新」检测到 `0.1.1-beta.4`，完成下载、校验、授权和覆盖升级。已安装 `base.apk` 的 SHA-256 与公开附件一致；升级后打开《荷塘月色》，逐字比对当前页正文、9% 进度和折角状态完全一致；再次检查更新显示「当前已是最新版本」。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 维基文库通用站点 logo 会回退为默认排版封面；其它未遵循常见 OPF 封面规范或仅使用 SVG 封面的 EPUB 也会回退到默认封面。
- 旧版已导入且尚无 `.cover` 文件的 EPUB 不会自动补抓封面，需重新导入同一文件或删除后重新下载。更多操作见[设备验收清单](device-checks.md)。
