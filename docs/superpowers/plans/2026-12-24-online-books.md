# 折角中文搜书实施计划

> 按 Superpowers executing-plans 逐项执行，使用复选框记录结果。

**目标**　在书架搜索两个中文书源，下载后自动导入，打开已入库的书时恢复进度。

**架构**　查询和下载独立于书架的文件线程。书目类负责匹配、解析和地址构造。网络类负责限流、超时和下载。书库共用同一套解析和原子保存逻辑。原生搜书页负责展示和取消请求。

**工具**　Android API 26 至 35、Java 17、Gradle 8.9、JUnit 4、GitHub Actions。

**规格**　[中文搜书规格](../specs/2026-12-24-online-books-design.md)

## 统一约束

源码在 app/src/main/java/app/pagefold/，单测在 app/src/test/java/app/pagefold/。本机检查格式、语法和引用。远程 CI 执行 testDebugUnitTest 和 assembleDebug。发布包和签名密钥不进入仓库。

## 重点检查

- 查询中的特殊字符不能改变地址或插入额外参数。
- 任一来源不可用时，保留另一来源的结果。
- 搜索返回顺序颠倒时只显示最后一轮。
- 超限、损坏、取消和重定向都不能写入无效书籍。
- 同一书源再次导入时，保留折角和进度。不同来源的同名版本分别显示。

### Task 1: 目录与搜索

- [x] 在 OnlineBooksTest.java 添加书名匹配、同名版本、分页、命名空间、异常 JSON 和参数编码用例。
- [x] 校验仓库固定提交的 199 条书目，写入 app/src/main/assets/ 下的目录文件。OnlineBooks.java 生成两个来源的查询结果、稳定标识和下载地址。检查真实响应样本。

### Task 2: 下载和入库

- [x] 在 BookDownloadTest.java 验证内容长度、超限、错误文件、取消及临时文件清理。覆盖真实书目与文件不符的情况。
- [x] 在 BookDownload.java 限制请求、响应和临时文件。Library.java 复用 BookImporter.read 与原子保存。通过来源和书籍 ID 关联本地记录。验证重复打开及本地导入。

### Task 3: 界面与验收

- [x] 在 ShelfView.java 和 MainActivity.java 接入搜书及返回。BookSearchView.java 显示两个来源、搜索状态、下载、取消和继续阅读。核对旧回调失效。
- [x] 更新 README.md、设备检查清单和联网说明。执行 git diff --check，核对 XML、资源及相对链接。检查远程 CI 的单测和 APK 构建。用独立环境检查搜索、下载导入、断网、离开和重复打开。

[构建和设备验证记录](../../verification.md)
