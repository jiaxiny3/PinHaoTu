# 拼好图 · PinHaoTu

轻量、离线的安卓拼图工具。支持纵向、横向、网格拼接，以及排序、预览和导出。

## 下载与安装

需要 Android 10 或更新版本。

**[下载最新 APK](https://github.com/jiaxiny3/PinHaoTu/releases/latest)**

打开发布页面，在 Assets 中下载以 .apk 结尾的文件，传到手机后点击安装。按手机提示允许浏览器或文件管理器安装此应用。0.2 起可在应用内检查更新、下载并交由系统确认安装。0.1.1 用户首次升级需从此页面安装一次。

GitHub 自动提供的 Source code ZIP / TAR.GZ 是开发源码，想使用软件请下载 APK。

[查看全部版本和更新说明](https://github.com/jiaxiny3/PinHaoTu/releases)

## 功能

- 多图选择、单击删除、清空、多选整组拖动、边缘滚动、20 步撤销与重做、逆序。
- 纵向、横向和 2 / 3 列网格拼接。
- 调整间距、底色和输出宽度。
- 默认按屏幕分辨率读取源图预览，放大后读取当前区域细节，全屏查看。
- 智能压缩、省空间、无损导出，保存前显示真实字节数并查看实际编码效果。
- 排序区展开、折叠、拖动调节高度。
- 外部应用单张、批量和多次分享追加，重复图提醒，自动保存草稿与设置。
- GitHub Releases 更新检查、下载校验和系统安装。
- 图片处理在本机进行，网络用于 GitHub 版本检查与安装包下载。
- 分享或选择的图片复制到应用私有目录，以便重启后继续编辑。清空支持撤销，旧副本随无引用草稿清理。

0.2.0 为体验版本，最多 30 张，按内存预算限制输出至 1600 万像素和 30000 像素长边。发生缩小时会在预览和导出设置中标明。智能压缩会比较 PNG 与 JPG 的体积和像素误差，实际观感可在导出前查看。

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
- 每次发布使用版本标签，例如 v0.2.0。
- 发布页附带签名 APK、SHA256 校验文件和版本说明。
- 修改后先验证构建与相关测试，再发布更新。
- 安装包由维护者在本机构建与签名，上传到 Releases。

本项目采用 [MIT 许可证](LICENSE)，版权声明归 jiaxiny3。
