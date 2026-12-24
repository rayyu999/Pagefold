# 折角 · Pagefold

折角是 Android 8.0 及以上版本的离线电子书阅读器。应用内置六篇样书，支持导入 TXT 和文字型 EPUB，也可以在线搜书，下载后离线阅读。

[下载 0.1.1-beta.2 APK](https://github.com/rayyu999/Pagefold/releases/download/v0.1.1-beta.2/Pagefold-0.1.1-beta.2.apk) · [SHA-256 校验文件](https://github.com/rayyu999/Pagefold/releases/download/v0.1.1-beta.2/Pagefold-0.1.1-beta.2.apk.sha256) · [发布说明](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.2) · [验证记录](docs/verification.md)

**预发布版，仅在 Android 15 模拟器上验证。** 已安装 0.1.1-beta.1 的读者可直接覆盖升级。如果已安装 0.1.0 调试版，请先保留原始书籍，记下阅读位置和折角，再卸载调试版。预发布版使用独立的发布签名，无法覆盖调试版。卸载会清除本机书架、阅读进度和折角。

## 在手机上试读

1. 下载并打开 APK。按 Android 的提示允许从当前来源安装。安装后打开「折角」。
2. 点击书架右上角的「导入」。用系统文件选择器选择一个 TXT 或 EPUB。导入成功后直接打开正文。
3. 轻点左右两侧翻页，或左右拖动。拖动超过正文宽度的 30% 后松手可翻页。轻点中间显示工具栏。
4. 轻点右上角添加折角。打开「目录 → 折角」可查看、跳转或删除。点击上方「书架」返回。
5. 点书架右上角的齿轮，或在正文工具栏中打开「设置」。两处共用字号、行距、字体和纸张颜色。纸张颜色也用于书架。实际字体取决于设备的字体库。
6. 重新打开同一本书。检查上次阅读的原文和已加的折角。

阅读和导入可以离线进行。应用使用系统文件选择器，无需读取整个设备。导入时会在应用私有目录保存正文。移动或删除源文件不会影响书架。清除应用数据或卸载会删除本机书架、折角和进度。请保留原始书籍。

## 在线搜书

[搜书页面](docs/screenshots/online-search.png) · [搜索结果](docs/screenshots/online-results.png)

1. 点击书架右上角的放大镜。输入书名并点击「搜索」，或点选推荐书名。
2. 查看结果中的书名、书源和格式。相同书名可能对应不同版本。点击「下载并导入」即可加入书架并打开。下载期间可以取消。
3. 已导入的版本显示「继续阅读」。断网时，直接从书架打开已保存的书。

| 书源 | 可搜索的内容 | 获取方式 |
| --- | --- | --- |
| [传硕公版书](https://github.com/JINGBODAI/ChineseClassicaPublicBooks/tree/d7f74662e9fd2ca4f604efa71b9edc89f666e0bc) | 随应用提供的 199 条书目，支持简体和繁体书名 | 在本机匹配书名。选书后从 GitHub 下载 EPUB，核对大小和 Git 文件标识 |
| [中文维基文库](https://zh.wikisource.org/) | 在线按标题检索。可能包含全书、分卷和单篇 | 通过 [WS Export](https://wikisource.org/wiki/Wikisource:WS_Export) 生成 EPUB。内容和完整度取决于来源页 |

只打开搜书页不会联网。提交搜索时，折角会将书名发给中文维基文库。选择下载时，相应服务会收到所选作品的请求。折角不上传书架和阅读记录。书源暂时不可用时，可试用另一来源或稍后重试。请遵守书源的使用条款和所在地的版权规定。

## 手动检查更新

1. 点击书架右上角的齿轮。查看已安装的版本和更新渠道。
2. 选择「正式版」或「预发布版」。前者只接收正式版，后者同时接收两类版本。首次安装时，渠道与安装包类型一致。应用会记住选择。切换渠道不会触发下载或降级。
3. 点击「检查更新」。应用按需查询 GitHub 发布列表，不在后台自动检查更新。书籍、折角和进度留在本机。遇到网络错误，请重新检查或打开 [GitHub 发布页](https://github.com/rayyu999/Pagefold/releases)。
4. 发现新版本时，点击「下载并安装」。应用会核对文件大小、SHA-256、包名、版本和签名。若 Android 要求授权，请允许折角安装应用，返回后点击「立即安装」。由你在系统安装器中确认安装。

如果 GitHub 限制查询，应用会尝试读取公开发布页。无法核实版本时，应用会提示重试。若缺少可信的安装包信息，可从对应的发布页查看附件。

## 格式范围

| 输入 | 可以读取的内容 | 限制 |
| --- | --- | --- |
| TXT | UTF-8、带 BOM 的 UTF-16、GB18030。识别常见中英文章节标题 | 单个文件最多 8 MiB |
| EPUB | 根据 OPF 的 spine 顺序读取 XHTML 正文、标题和作者 | 原文件最多 32 MiB，每个读取的条目最多 4 MiB，累计解压最多 24 MiB |

EPUB 按正文文件分章。原型忽略样式、图片、脚本和音视频。带加密清单的 EPUB 暂不导入。纯扫描版没有可读正文。阅读位置以原文偏移保存，页面下方显示全书进度。再次导入字节相同的文件会打开现有记录。应用不会自动合并内容不同的同名书。

## 开发与检查

在 Android Studio 中打开此目录。使用 JDK 17、Android SDK 35、Build Tools 35.0.1 和随项目提供的 Gradle 8.9 Wrapper。应用包名为 `app.pagefold`。

远程 CI 在推送、拉取请求或手动触发后执行 `./gradlew testDebugUnitTest assembleDebug assembleRelease`。CI 存档调试包和测试报告。推送或手动触发时还会存档未签名发布包。签名在 CI 外完成。构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。单测报告位于 `app/build/reports/tests/testDebugUnitTest/index.html`。

- [设计稿](design/pagefold-mockup.html)可离线打开。用《潮汐图书馆》演示交互。刷新后重置。文件导入和持久化请使用 Android 版。
- [图标与页面说明](design/README.md)说明颜色、尺寸和手势。
- [产品规格](docs/superpowers/specs/2026-12-24-pagefold-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-pagefold.md)说明首版范围。
- [设置和更新规格](docs/superpowers/specs/2026-12-24-pagefold-updates-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-pagefold-updates.md)说明更新渠道和安装检查。
- [设备检查清单](docs/device-checks.md)列出需要在设备上验证的操作。
- [中文搜书规格](docs/superpowers/specs/2026-12-24-online-books-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-online-books.md)说明书源、检索与下载流程。
