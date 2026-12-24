# 折角应用设置和更新实施计划

> 使用 Superpowers executing-plans 逐项实施。使用复选框记录验证状态。

**目标**　在书架提供应用设置和手动检查更新，交付可安装的 GitHub 预发布 APK。

**架构**　设置视图复用原生阅读控件。将版本选择、GitHub 访问和 Android 安装校验分开。网络操作使用独立线程，避免阻塞离线书架。

**工具**　Java 17、Android SDK 35、Gradle 8.9、JUnit 4、GitHub Releases。

**规格**　[应用设置和更新规格](../specs/2026-12-24-pagefold-updates-design.md)

## 统一约束

最低 API 26，目标 API 35。只允许 HTTPS。发布源为 rayyu999/Pagefold。使用用户指定的发布可见性和签名策略。发布材料中排除本地密钥、缓存和调试包。下文 Java 文件位于 app/src/main/java/app/pagefold/，测试位于 app/src/test/java/app/pagefold/。

## 重点检查

- 比较 beta.10 和 beta.2，避免字符串排序错误。
- 正式版渠道同时排除带后缀的版本和标记为预发布的记录。
- 解析公开页面时排除正文中的假标签。未知结果不可显示为已是最新。
- 关闭设置或切换渠道后，旧检查不得覆盖当前状态。
- 缺包、地址不符、校验失败和签名不符时，不打开安装器。

## 任务 1　版本和发布源

- [x] 先写 UpdateTest.java，覆盖数值排序、渠道筛选、版本回退、限流和不可信附件。
- [x] 在 Releases.java 中实现版本比较、JSON 和公开页面解析。在 UpdateClient.java 中处理网络超时、请求边界和校验。
- [x] 运行版本及导入回归测试。核对无有效发布和不可安装的返回值。

## 任务 2　设置和下载

- [x] 在 ShelfView.java 与 MainActivity.java 中接入设置和返回。抽取 ReaderView.java 的阅读控件，复用原有偏好键。
- [x] 创建 SettingsView.java。显示版本、主题、渠道、检查结果、重试和发布入口。关闭或切换时使旧回调失效。
- [x] 实现安装包检查及系统安装入口。限制文件分享范围。检查权限拒绝和安装取消。
- [x] 在独立设备环境检查设置、离线错误、渠道持久化和返回路径。

## 任务 3　预发布

- [x] 更新 app/build.gradle、README.md、构建配置和忽略规则。核对仓库初次提交的文件。
- [x] 验证测试和发布构建。签名密钥保存在工作区外。检查包名、版本和签名。
- [x] 将源码推送至 GitHub。创建 v0.1.1-beta.1 预发布，上传 APK 和校验文件。比对本地与远端摘要，检查真实更新源。

[构建、发布和升级验证记录](../../verification-0.1.1-beta.1.md)
