# 折角 · Pagefold

折角是 Android 8.0 及以上版本的离线电子书阅读器。应用内置六篇样书，支持导入 TXT 和文字型 EPUB，也可以在线搜书，下载后离线阅读。

[下载 0.1.1-beta.11 APK](https://github.com/rayyu999/Pagefold/releases/download/v0.1.1-beta.11/Pagefold-0.1.1-beta.11.apk) · [SHA-256 校验文件](https://github.com/rayyu999/Pagefold/releases/download/v0.1.1-beta.11/Pagefold-0.1.1-beta.11.apk.sha256) · [发布说明](https://github.com/rayyu999/Pagefold/releases/tag/v0.1.1-beta.11) · [验证记录](docs/verification.md)

**预发布版，仅在 Android 15 模拟器上验证。** 已安装 0.1.1-beta.1 至 beta.10 的读者可直接覆盖升级。请保留原应用及其数据。如果已安装 0.1.0 调试版，请先保留原始书籍，记下阅读位置和折角，再卸载调试版。预发布版使用独立的发布签名，无法覆盖调试版。卸载会清除本机书架、阅读进度和折角。

## 在手机上试读

1. 下载并打开 APK。按 Android 的提示允许从当前来源安装。安装后打开「折角」。
2. 点击书架右上角的「导入」。用系统文件选择器选择一个 TXT 或 EPUB。导入成功后直接打开正文。
3. 轻点左右两侧翻页，或左右拖动。拖动超过正文宽度的 30% 后松手可翻页。轻点中间显示工具栏。
4. 轻点右上角添加折角。右上角折角左侧常驻显示当前章节名，轻点可直接打开目录（工具栏顶部标题同样可打开目录）。打开「目录 → 折角」可查看、跳转或删除。点击上方「书架」返回。
5. 点书架右上角的齿轮，或在正文工具栏中打开「设置」。两处共用字号、行距、字体和纸张颜色。纸张颜色也用于书架。宋体内置开源思源宋体（Noto Serif SC 精简版，覆盖常用简繁汉字，生僻字自动回退系统字体）；黑体使用系统无衬线字体。
6. 重新打开同一本书。检查上次阅读的原文和已加的折角。

阅读和导入可以离线进行。应用使用系统文件选择器，无需读取整个设备。导入时会在应用私有目录保存正文。移动或删除源文件不会影响书架。需要移除书架上的书（包括内置样书）时，可在书架长按封面、点「全部藏书」右侧的「管理」，或在阅读页「目录」抽屉底部点「从书架删除」。删除会清除本地副本、阅读进度和折角，不影响设备上的原文件；已删除的内置样书不会自动恢复。清除应用数据或卸载会删除本机书架、折角和进度。请保留原始书籍。

## 在线搜书

[搜书页](docs/screenshots/book-sources.png) · [财经书目](docs/screenshots/finance-results.png) · [平台阅读](docs/screenshots/platform-results.png)

点书架右上角的放大镜。默认打开「可导入」。试试下面两种方式。

- **在折角里读**。搜索「财经」「投资」或「李笑来」。选择《定投改变命运（第三版）》，点「下载并导入」。下载期间可以取消。导入后可以离线阅读。再次找到同一版本时，点「继续阅读」。
- **在平台上读**。搜索「彼得林奇」，切换到「平台阅读」。选择《彼得·林奇的成功投资（典藏版）》，点「去阅读」。系统会打开微信读书的作品页。平台决定是否需要登录、借阅或购买。折角不下载平台正文。结果页无法解析时，可点「到微信读书查看全部结果」。

### 可导入的书源

| 书源 | 搜索范围 | 获取方式 |
| --- | --- | --- |
| 自选书库 | 已启用的 OPDS 1.x 目录。可按书名、作者或书目标注的分类匹配 | 从书库所在站点直接获取 EPUB |
| 财经与管理 | 李笑来的[《定投改变命运》第三版](https://github.com/xiaolai/regular-investing-in-box)，以及[阮一峰免费书目](https://github.com/ruanyf/free-books)中的《任正非文集》和英文版《How to Get Rich》 | 在本机匹配书目。选书后从 GitHub 下载 EPUB，核对大小和 Git 文件标识 |
| [传硕公版书](https://github.com/JINGBODAI/ChineseClassicaPublicBooks/tree/d7f74662e9fd2ca4f604efa71b9edc89f666e0bc) | 199 条书目，支持简体和繁体书名 | 在本机匹配书名。选书后从 GitHub 下载 EPUB，核对大小和 Git 文件标识 |
| 开源古籍库 | [`shjwudp/shu`](https://github.com/shjwudp/shu/tree/61aa02363241bcf32574708f1ff06ed698fb646b)（MIT 许可）469 部中文公版 TXT（≤ 8 MiB），支持简繁体书名和作者匹配 | 在本机匹配书目。选书后从 GitHub 下载 TXT，核对大小和 Git 文件标识 |
| [中文维基文库](https://zh.wikisource.org/) | 在线按标题检索，默认过滤裁判文书和政务公告（主动搜索法律文书词时保留）。可能包含全书、分卷和单篇 | 通过 [WS Export](https://wikisource.org/wiki/Wikisource:WS_Export) 生成 EPUB。内容和完整度取决于来源页 |
| [古登堡计划](https://www.gutenberg.org/) | 在线检索 7.5 万+ 公版电子书（英文为主，含经典经济金融与部分中文公版书） | 通过官方 OPDS 接口搜索，直链下载带封面的 EPUB 3（404 时回退到无图版 EPUB） |

### 添加自己的书库

1. 打开「搜书 → 书库 → 添加书库」。输入书库名称和免登录的 HTTPS 地址。最多可保存 6 个书库。只添加你信任的书库。请勿填写密码、令牌或密钥。
2. 填写 OPDS 1.x 的 Atom 下载目录、带搜索入口的目录，或含 `{searchTerms}` 的搜索地址。折角可以从同源 OpenSearch 描述文件读取搜索地址。
3. 保存后返回「可导入」并搜索。静态目录只匹配已取回的条目。点「查看更多」可继续加载本页的结果或请求下一页。某个书库查询失败时，可单独重试。
4. 在「书库」中可改名、换地址、停用、启用或移除书库。换地址或移除书库后，仍可从书架打开原来的书。进度和折角保留在本机。

折角只接受标为直接获取或开放获取的 EPUB。折角会过滤购买、借阅、样章和间接获取链接。目录、搜索、分页和下载链接必须使用 HTTPS，且主机和端口与书库一致。折角不跟随书源重定向。请遵守书源的使用条款和所在地的版权规定。

### 联网与隐私

打开搜书页、编辑或保存书库时不联网。书库配置只保存在本机。折角不上传书架、进度或折角。

- 在「可导入」搜索时，中文维基文库和古登堡计划会收到关键词。折角也会查询已启用的书库。支持在线搜索的书库可能收到关键词。下载时，对应的服务会收到所选作品的请求。
- 在「平台阅读」搜索时，折角会把关键词发给微信读书。搜索后直接切换分区，折角会用同一关键词查询新分区。点选推荐词也会发起搜索。

## 手动检查更新

1. 点击书架右上角的齿轮。查看已安装的版本和更新渠道。
2. 选择「正式版」或「预发布版」。前者只接收正式版，后者同时接收两类版本。首次安装时，渠道与安装包类型一致。应用会记住选择。切换渠道不会触发下载或降级。
3. 点击「检查更新」。应用按需查询 GitHub 发布列表，不在后台自动检查更新。书籍、折角和进度留在本机。遇到网络错误，请重新检查或打开 [GitHub 发布页](https://github.com/rayyu999/Pagefold/releases)。
4. 发现新版本时，点击「下载并安装」。应用会核对文件大小、SHA-256、包名、版本和签名。若 Android 要求授权，请允许折角安装应用，返回后点击「立即安装」。由你在系统安装器中确认安装。

如果 GitHub 限制查询，应用会尝试读取公开发布页。无法核实版本时，应用会提示重试。若缺少可信的安装包信息，可从对应的发布页查看附件。

## 格式范围

| 输入 | 可以读取的内容 | 限制 |
| --- | --- | --- |
| TXT | UTF-8、带 BOM 的 UTF-16、GB18030。识别简繁体中英文及常见古籍章节标题 | 单个文件最多 8 MiB |
| EPUB | 根据 OPF 的 spine 顺序读取 XHTML 正文、标题和作者，优先按 `nav` / `toc.ncx`（含同文件 `#fragment` 锚点）分章 | 原文件最多 32 MiB，每个读取的条目最多 4 MiB，累计解压最多 24 MiB |

EPUB 按正文文件分章。书架会显示 EPUB 内嵌的封面图；没有封面或封面无效时回退到默认几何封面。正文阅读支持显示 EPUB 内嵌插图（轻点插图可全屏缩放查看），忽略复杂样式、脚本和音视频。带加密清单的 EPUB 暂不导入。纯扫描版没有可读正文。阅读位置以原文偏移保存，页面下方显示全书进度。再次导入字节相同的文件会打开现有记录。应用不会自动合并内容不同的同名书。

## 开发与检查

在 Android Studio 中打开此目录。使用 JDK 17、Android SDK 35、Build Tools 35.0.1 和随项目提供的 Gradle 8.9 Wrapper。应用包名为 `app.pagefold`。

远程 CI 在推送、拉取请求或手动触发后执行 `./gradlew testDebugUnitTest assembleDebug assembleRelease`。CI 存档调试包和测试报告。推送或手动触发时还会存档未签名发布包。签名在 CI 外完成。构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。单测报告位于 `app/build/reports/tests/testDebugUnitTest/index.html`。

- [设计稿](design/pagefold-mockup.html)可离线打开。用《潮汐图书馆》演示交互。刷新后重置。文件导入和持久化请使用 Android 版。
- [图标与页面说明](design/README.md)说明颜色、尺寸和手势。
- [产品规格](docs/superpowers/specs/2026-12-24-pagefold-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-pagefold.md)说明首版范围。
- [设置和更新规格](docs/superpowers/specs/2026-12-24-pagefold-updates-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-pagefold-updates.md)说明更新渠道和安装检查。
- [设备检查清单](docs/device-checks.md)列出需要在设备上验证的操作。
- [中文搜书规格](docs/superpowers/specs/2026-12-24-online-books-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-online-books.md)说明书源、检索与下载流程。
- [书库与平台阅读规格](docs/superpowers/specs/2026-12-24-ebook-libraries-design.md)和[实施计划](docs/superpowers/plans/2026-12-24-ebook-libraries.md)说明 OPDS、财经书目和平台阅读的范围。
