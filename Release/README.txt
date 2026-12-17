========================================
  掌上阅读器 Handheld Reader — Android 安装包 (Release)
  最新版本: 3.4.1  (versionCode 8)
  包名: com.handheld.reader
  构建时间: 2026-12-17
  构建工具: Capacitor 8 + Gradle 8.14.3 / AGP 8.13 / JDK 21 / SDK 36
========================================

【本文件夹内容】
- HandheldReader-3.4.1.apk   可安装的 Android APK（release 签名，非 debug / 非 test 版）
- HandheldReader-3.4.1.apk.sha256  APK 的 SHA-256 校验值
- HandheldReader-3.4.0 / 3.3.0 / 3.2.0 / 3.1.0 / 3.0.0 / 2.0.0 / 1.0.0  旧版本（保留备查）
- handheld-reader-release.keystore  签名密钥库（务必妥善保管）
- keystore.properties                签名配置（storeFile/storePassword/keyAlias/keyPassword）

【v3.4.1 更新内容】
※ 基于 v3.4.0（全屏书架、批量导入、三击 B 退出、旧 WebView 颜色兼容等）。
1. 修复打开阅读菜单（Start）时，新版两行底部控制栏遮挡正文最后几行的问题：
   分页与连续滚动模式都按实际栏高预留 5.5rem 底部留白。
2. 修复手柄“一功能双绑定”冲突确认后可能导致应用白屏/黑屏的崩溃：
   冲突时改为交换主按键（或安全清除备用按键），任何功能都不会丢失主绑定；
   按键徽标在遇到缺失绑定时也会安全显示“—”。
3. 修复全屏单本书架的方向键“死路”：从分类/搜索栏按下方向键现在能回到
   整宽书籍卡片，上下左右与 LB/RB 均可正常导航。
4. 修复批量导入/删除后焦点与当前显示书籍不同步（高亮消失、A/Start 误开旧书）：
   焦点会跟随当前显示的书籍重新同步。
5. 修复整页图片章节会沿用上一章文字页数、需要多按很多次才能翻过的问题：
   图片章节的有效页数固定为 1。
6. 修复每次打开书籍都会清空并重新测量整本书页码缓存的问题：
   排版（字号/行距/页边距/字体）未变化时复用本地已保存的页码索引，打开更快；
   仅在真正修改排版设置后失效重建。
7. CI/发布改进（不影响安装）：GitHub Actions 改为唯一 Release 工作流——
   Node 22 + JDK 21、不再重复 `cap add`、编译 `assembleRelease` 非调试构建、
   通过仓库 Secrets 注入签名密钥库，校验 APK 非 debuggable 后上传工件；
   推送 v* 标签时自动创建 GitHub Release 并附加已签名的 APK 与 SHA-256。
   旧的重复调试工作流已移除。

【安装方法】
1. 将 HandheldReader-3.4.1.apk 传到安卓掌机（数据线 / 网盘 / 微信均可）。
2. 在设备上打开该文件，允许“安装未知来源应用”后安装。
   或使用 ADB：adb install -r HandheldReader-3.4.1.apk

【重新构建（可选）】
前置: Node.js 22+、JDK 21、Android SDK 36 与 build-tools。
- Web 端构建:     npm ci && npm run build
- 同步原生资源:   npx cap sync android
- 编译:           cd android && gradlew assembleRelease
- 产物:           android/app/build/outputs/apk/release/app-release.apk
- 发布:           复制为 Release/HandheldReader-<版本>.apk 并生成 sha256

注意: Release 下的 keystore 与 keystore.properties 必须与正式签名一致；
密钥丢失将无法对同一包名发布升级。
SHA-256 校验值见 HandheldReader-3.4.1.apk.sha256。
========================================
