# 掌上阅读器 · Handheld Reader

面向安卓掌机的原生 Java 阅读器。支持 TXT、EPUB、MOBI、PDF、CBZ 和图片 ZIP，提供分页、连续滚动、书签和自定义手柄映射。

[下载最新正式版 APK](https://github.com/Exynos671/Android-Game-console-Reader-/releases/latest) · [版本说明](Release/README.txt)

## 阅读与双屏

- 按 L1 / R1 翻页，A 添加或移除书签，B 返回，START 打开菜单，SELECT 打开目录。
- 在「屏幕」里选择单屏、下屏控制、下屏续页、NDS 等大或下屏插图。「NDS 等大」按下屏比例居中显示正文，支持手动校准。
- 在「排版」里选择 GB 主题和像素体。中文像素字体采用 Fusion Pixel，许可文件随字体提供。

## Android 构建

使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。进入 android 目录后执行 ./gradlew assembleDebug，Windows 使用 gradlew.bat assembleDebug。正式包使用 assembleRelease，签名配置由 Release/keystore.properties 提供。应用入口位于 android/app/src/main/java/com/handheld/reader/MainActivity.java。

从旧版 Web 阅读器升级时请保留书籍原件并记录阅读位置。原生版需要重新导入旧版 Web 书库。