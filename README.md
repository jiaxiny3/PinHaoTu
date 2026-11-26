# 拼好图 · PinHaoTu

轻量、离线的安卓拼图工具。支持纵向、横向、网格拼接，以及排序、预览和导出。

## 下载与安装

需要 Android 10 或更新版本。

**[下载最新 APK](https://github.com/jiaxiny3/PinHaoTu/releases/latest)**

打开发布页面，在 Assets 中下载以 .apk 结尾的文件，传到手机后点击安装。按手机提示允许浏览器或文件管理器安装此应用。后续下载新版 APK 覆盖安装即可。

GitHub 自动提供的 Source code ZIP / TAR.GZ 是开发源码，想使用软件请下载 APK。

[查看全部版本和更新说明](https://github.com/jiaxiny3/PinHaoTu/releases)

## 功能

- 一次选择多张照片，长按拖动排序。
- 纵向、横向和 2 / 3 列网格拼接。
- 调整间距、底色和输出宽度。
- 缩放预览，导出 JPG / PNG，保存到相册和分享。
- 本机处理，使用系统文件选择器授予的图片访问权限。

0.1.1 为早期体验版本。当前预览使用缩略图，放大清晰度、批量排序和撤销等改进见 [0.2 开发清单](DEVELOPMENT-0.2.md)。

## 问题反馈

在 [Issues](https://github.com/jiaxiny3/PinHaoTu/issues) 中说明手机型号、安卓版本、应用版本和复现步骤。截图请使用适合公开的测试图片。

## 开发与测试

源码使用原生 Android View 和 Java，最低 API 29，编译 API 35。

Android Studio 可以导入本目录，安装 SDK Platform 35 后使用项目 Gradle 配置构建。项目尚未包含 Gradle Wrapper。

本项目还提供 Windows PowerShell 构建脚本。设置 JAVA_HOME 指向 JDK 17，ANDROID_HOME 指向包含 Platform 35 和 Build Tools 35.0.0 的 Android SDK，然后执行：

~~~powershell
.\test.ps1
$env:PINHAO_SIGNING_PASSWORD = '<本机密钥密码>'
.\build.ps1
~~~

构建生成本地 dist 目录下的 APK。签名密钥位于本机 .keys，须由维护者单独备份。发布更新沿用同一签名。第三方开发者使用自己的签名生成独立测试包。

排版测试覆盖混合尺寸、顺序、间距与超长图限制。模拟器检查及真机测试范围见 [测试记录](TESTING.md)。

## 版本维护

- main 保存已核对的源码。
- 每次发布使用版本标签，例如 v0.1.1。
- 发布页附带签名 APK、SHA256 校验文件和版本说明。
- 修改后先验证构建与相关测试，再发布更新。
- 安装包由维护者在本机构建与签名，上传到 Releases。

许可证条款待项目所有者选择并添加。
