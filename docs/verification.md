# 折角 0.1.1-beta.11 验证记录

2026-12-31，发布 0.1.1-beta.11 预发布版（构建号 12），内置开源精简版思源宋体（Noto Serif SC，SIL OFL 1.1，覆盖 GB2312 + Big5 常用简繁汉字共 8,857 字及标点，生僻字自动回退系统字体）解决国产 Android 手机切换宋体无效问题，并新增 EPUB 正文插图显示（`.pf` v3 兼容旧版 v1/v2，支持自适应分页排版、夜间底衬与轻点全屏双指缩放查看）。未在实体手机上验证。

[beta.10 验证记录](verification-0.1.1-beta.10.md)

## 本地与主分支 CI

- 本地执行 `./gradlew --no-daemon testDebugUnitTest assembleDebug assembleRelease`，调试构建、未签名发布构建和全部 **66 项单测**通过（0 失败 / 0 错误 / 0 跳过）。
- [主分支 CI](https://github.com/rayyu999/Pagefold/actions/runs/52931672045) 在提交 `fb6f66c` 上完成两种构建并存档未签名发布包，`Pagefold-tests` 报告 66 项单测全部通过（`BookDownloadTest=7`、`BookImporterTest=22`、`BookSourcesTest=11`、`LibraryDeleteTest=4`、`OnlineBooksTest=8`、`ReadingStateTest=4`、`UpdateTest=10`）。
- 新增回归单测 `extractsInlineEpubImagesWithDimensionsAndPersistsInV3Format`，覆盖 EPUB `<img>` / `<svg><image>` 插图提取、尺寸解析、小图标过滤、`.pf` v3 读写兼容，以及 `LibraryDeleteTest` 的 `.media` 插图目录清理测试。

## 模拟器检查

| 操作 | 观察结果 |
| --- | --- |
| 调试包打开《潮汐图书馆》切换「宋体 / 黑体」 | 宋体直接使用内置思源宋体渲染（书架书名、章节标题与正文均有明显衬线笔画），设置面板字体按钮同步预览字形；切换黑体即时生效 |
| 调试包打开含内嵌图表的 `.pf` v3 书籍并轻点插图 | 图表居中嵌入正文与图注之间、无多余行距撑高且不裁切；轻点插图打开全屏缩放浮层（支持双指缩放、双击放大与轻点关闭） |
| 公开 `beta.10` 经「设置 → 预发布版 → 检查更新」升级 `beta.11` | 首次检查即检测到 `0.1.1-beta.11`；完成下载、安装授权和覆盖升级，`versionCode=12`、`versionName=0.1.1-beta.11`，设备内 `base.apk` SHA-256 与公开附件完全一致 |

## 发布和升级

- [预发布版附件](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.11)来自主分支 CI 提交 `fb6f66c` 的未签名发布包，经 `zipalign -f -p 4` 对齐和原发布证书签名（`apksigner` v2 和 v3 校验通过）。包名为 `app.pagefold`，构建号 12，最低 API 26，目标 API 35。
- 签名证书 SHA-256 为 `a35c3f160b167131d791b306565be726a451fb2dc29ea1d84dc4c5acbb2e6e3a`，与公开的 `v0.1.1-beta.1` 至 `v0.1.1-beta.10` 完全一致。
- APK 文件大小为 `6,389,786` 字节，SHA-256 为 `878f6aea84284ad0157f689b17463918d34b288108bd8aaca827960451c5007f`。匿名下载的 APK 和校验文件与上传文件逐字节一致。

## 限制

- 未在实体手机、最低 Android 8.0 版本和多窗口模式下验证。
- 内置思源宋体覆盖 8,857 个常用简繁汉字，极少数古籍生僻字会自动回退系统字体；EPUB 矢量纯路径 `<svg>` 与加密资源暂不渲染。更多操作见[设备验收清单](device-checks.md)。
