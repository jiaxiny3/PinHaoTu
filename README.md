# 拼好 · 安卓轻量拼图

一个离线运行的原生安卓小工具。暖白画布、绿色操作按钮，一屏完成选图、排版、预览和导出。

## 使用

需要 Android 10 或以上。安装 `dist/Pinhao-0.1.0.apk` 后：

1. 点击 **添加照片**，在系统选图器中多选图片。
2. 长按缩略图拖动排序；也可以点击缩略图，选择向前、向后移动或移除。
3. 选择 **纵向 / 横向 / 网格**。纵向统一宽度，横向统一高度，网格等比留白，保留完整照片。
4. 按需调整间距、背景、输出总宽度。网格中点击列数可切换 2 / 3 列，或进入背景设置。
5. 双指放大预览，拖动查看，双击复位。
6. 点击 **导出图片**，选择 JPG / PNG，保存到相册的 **Pinhao** 文件夹；保存后可以查看或分享。

软件不申请网络权限，也不申请整个相册的访问权限。只读取系统选择器授权的图片。原始照片不会被覆盖。

## 第一版范围

- 最多 30 张照片；输出总宽度可选 1080 / 1440 / 2048 像素。
- 间距可选 0 / 8 / 16 / 32 像素；背景可选白色、暖白和深色。
- 超长图按总像素和单边尺寸限制自动缩小；导出对话框显示实际尺寸。
- 导出逐张解码源照片，控制峰值内存；内存不足时提示降低宽度或减少照片。
- JPG 使用 94 质量；PNG 使用无损编码。预览使用缩略图，导出重新读取原图。
- 支持系统的 JPEG、PNG 等解码格式；实际格式兼容性由安卓系统决定。
- 旋转时保存选图与排版状态；没有跨次启动的草稿管理。
- 暂不包含自由拼贴、手动裁剪、截图重叠识别、台词拼接和滤镜。
- 当前安装包使用本项目的开发签名，用于本地体验；后续更新应继续使用同一签名。

## 源码与构建

无第三方运行时依赖，界面使用 Android SDK 原生 View；排版计算独立于安卓框架。

- `app/src/main/java/com/pinhao/app/MainActivity.java`：界面、选图、预览、相册导出。
- `app/src/main/java/com/pinhao/app/LayoutEngine.java`：横向、纵向、网格及尺寸限制。
- `tests/LayoutEngineTest.java`：尺寸、顺序、间距和随机排版测试。
- `tests/device_smoke.py`：专用安卓模拟器中的系统选图和导出测试。

本机已准备项目上级目录 `.tooling` 下的 Google 官方 SDK Platform 35、Build Tools 35.0.0 和 Platform Tools；下载后已核对官方仓库列出的 SHA-1。Java 使用本机 JDK 17。

在项目目录运行：

```powershell
.\test.ps1
.\build.ps1
```

`build.ps1` 使用官方 aapt2 / javac / D8 / zipalign / apksigner 编译并签名，产物位于 `dist`。开发签名位于 `.keys`，请保留，勿加入公开源码包。

也可以用 Android Studio 打开本目录，安装 Platform 35 后由 Gradle 构建。项目提供 Gradle 配置；没有将 Gradle Wrapper 二进制文件打包进源码。

## 后续修改流程

1. 确定本次只改哪些功能及其通过标准。
2. 修改后跑排版测试、重新构建并验证 APK 签名。
3. 涉及选图、导出或界面的改动，在模拟器中走完整流程。
4. 关键版本再通过 USB 或无线调试更新到真机，体验拖动、真实相册和大图处理。
5. 记录版本、测试结果和已知限制，再进入下一次修改。

模拟器测试不能代替真机上的厂商相册兼容性、实际内存表现和触控体验验收。

## 官方构建工具资料

- [Android SDK 工具](https://developer.android.com/tools)
- [Android Emulator](https://developer.android.com/studio/run/emulator)
- [真机 USB / Wi-Fi 调试](https://developer.android.com/studio/run/device)
