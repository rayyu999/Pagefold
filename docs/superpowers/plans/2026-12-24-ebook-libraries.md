# 折角书库与平台阅读实施计划

> 采用 Superpowers executing-plans。按顺序执行并记录验证结果。

**目标**　让读者从自选电子书库和作者书目获取 EPUB。将平台阅读放入单独分区。

**架构**　书目与网络请求分离。OPDS 解析器只生成同源下载项。平台结果使用独立类型。各来源独立查询。复用原有下载器、书架和阅读记录。

**工具**　Java 17、Android API 26 至 35、jsoup、JUnit 4 和 GitHub Actions。源码位于 app/src/main/java/app/pagefold/。测试位于 app/src/test/java/app/pagefold/。

**依据**　[书库与平台阅读规格](../specs/2026-12-24-ebook-libraries-design.md)

### Task 1: 书源与边界

- [ ] 在 BookSourcesTest.java 编写来源隔离、书名和作者匹配、OPDS 发现、分页、同源限制、假下载和微信读书结果测试。推送功能分支，检查远程 CI 的预期失败。
- [ ] 在 OnlineBooks.java、Opds.java、PlatformBooks.java 和 BookDownload.java 实现来源识别、受限查询和下载。使用公开书目核对书名、作者、文件大小和标识。保留传硕、维基文库的标识和初次打开位置。

### Task 2: 书库与检索

- [ ] 在 BookLibraries.java 实现本机配置、地址校验和启停。更新 BookSearchView.java。分开可导入和平台阅读。保护分页、重试、取消和过期回调。
- [ ] 更新 SettingsView.java 的联网说明和 app/build.gradle 的版本。检查差异、资源和引用。推送分支，由 GitHub Actions 执行 testDebugUnitTest、assembleDebug 和 assembleRelease。复核书源边界和阅读流程。

### Task 3: 验收与发布

- [ ] 用远程产物验证 Android 15 上的财经书搜索、下载、重复打开、书库配置、平台分区及升级。更新 README.md 和 docs/verification.md，注明限制。
- [ ] 快进主分支。核对主分支 CI 后，用原签名签署该次构建的 APK，核对证书、包名和版本。发布 v0.1.1-beta.3 及 SHA-256 文件，核对匿名下载与更新渠道。
