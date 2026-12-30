# 青页扫描 · Qingye Scan

拍摄或导入文档，在本机识别中英文、整理页面并导出 PDF。电脑和安卓端还支持图片改字与手写排版。免费使用，无需注册青页账号。

## 下载与安装

[全部安装包和更新说明](https://github.com/hua-star/QingyeScan/releases/tag/v1.4.0) · [完整源码](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-source.zip) · [SHA-256 校验表](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/SHA256SUMS.txt) · [网站、组件与数据流向](docs/DEPENDENCIES.md)

| 设备 | 下载或打开 | 如何安装 |
| --- | --- | --- |
| Windows x64 | [1.4.0 安装包 MSI](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-windows-x64.msi) | 退出旧版，双击安装到当前账户。可选目录、桌面快捷方式，从开始菜单搜索 Qingye 启动。 |
| Mac（M 系列芯片） | [1.4.0 Apple 芯片版](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-macOS-arm64.zip) | 在访达中解压，将 Qingye.app 拖入“应用程序”。 |
| Mac（Intel 处理器） | [1.4.0 Intel 版](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-macOS-x64.zip) | 同上。可在苹果菜单 → 关于本机查看芯片或处理器。 |
| iPhone | [Safari 网页版](https://hua-star.github.io/QingyeScan/iphone/) · [两种安装方法](ios/README.md) | 用 Safari 打开后添加到主屏幕。若网页仍在部署，有 Mac 的用户也可使用 [Xcode 工程](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-iPhone-Xcode.zip) 自行签名安装原生试验版。 |
| Android 8.0 及以上 | [1.3.0 安卓 APK](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.3.0.apk) | 沿用上一版安卓安装包。安装或升级前建议备份文档库。 |

Windows 和 macOS 都已附带 Java 运行环境。Windows 安装包未做 Authenticode 签名。Mac 应用包最低系统版本设为 macOS 12，未经 Apple Developer ID 签名或公证。系统可能提示未知发布者或阻止打开。请先核对来源和文件校验值，参阅 [Apple 的安全提示](https://support.apple.com/zh-cn/102445)。可用 PowerShell 的 `Get-FileHash .\Qingye-1.4.0-windows-x64.msi` 或 macOS 终端的 `shasum -a 256 文件名` 核验。

**卸载前先导出当前工作区。** Windows 版在菜单“应用 → 卸载青页扫描…”确认后打开系统卸载向导，也可在 Windows“设置 → 应用 → 已安装的应用”中搜索 Qingye 卸载。Mac 版先退出，再将“应用程序”里的 Qingye 移到废纸篓。已另存的文档可继续保留。

## 电脑端使用

### 图片改字

1. 打开图片，点“图片改字”。选绿色识别框，或拖动鼠标框选一行。若识别有误，先在“原文”中校正。
2. 在“替换为”里输入新文字。自动匹配会估计字形和颜色，并尽量复用图片中的同字。可导入自己有权使用的 TTF/OTF 字体，微调字号、字宽、字距、粗细、角度和位置。按住“按住看原图”对照预览。
3. 点“应用此处”，可继续改其他位置，或在编辑窗口里撤销。点“完成编辑”，再点“导出”另存 PNG。修改只作用于工作区，不会自动覆盖原文件。

主界面的校对区用于修改识别文字。改图后该页的旧文字层会清空，如需导出可检索 PDF，请重新识别并核对。低清、复杂底纹和特殊字体会影响匹配效果，无法保证与原字完全相同。

<img src="docs/desktop-edit.png" width="790" alt="桌面图片改字示例，右侧可调整匹配参数，左侧预览合成测试图片">

### 直接导入 Word

- 点“导入 Word”，或把文件拖入窗口。支持普通 DOCX 和常见 Word 97–2003 DOC。正文会重新分页，DOCX 可读取显式分页符。只有内嵌图片的 DOCX 可按图导入，再做文字识别。
- 混合图文优先提取正文。复杂表格、浮动图片、页眉页脚和原版式可能丢失。加密文档、特殊旧格式等请先在 Word 中另存为常规 DOCX。要保留原版面可先导出 PDF。
- 直接生成手写稿可用“工具 → Word 转手写…”。图片和 PDF 也可在当前页点“转手写”。校对正文，选择 6 种笔迹、3 种纸张和 4 档字号之一，生成结果会追加为新页。手写外观由字体和排版模拟。

### 扫描和导出

打开图片或 PDF 后可调整页序、旋转、增强、转灰度或黑白。已有文字层的 PDF 可读取正文。对扫描件先识别并校对，再导出。PDF、DOCX、XLSX、TXT 和图片 ZIP 处理整个工作区，PNG、JPG 保存当前页。工作区仅在本次运行内保留。导入图片长边最多 3000 像素，PDF 渲染长边最多 2800 像素，大文档请分批处理。

## 手机端

- [安卓使用指南](android/README.md) 包含文档库、搜索、自动裁边、透视校正、纸面展平、证件复印、条码、批注、图片改字、转手写、打印与加密备份等操作。电脑端未完整覆盖手机端的拍照、文档库和备份功能。
- [iPhone 安装说明](ios/README.md) 包含 Safari 和 Xcode 两条途径。Safari 中打开网页版后点“共享 → 添加到主屏幕”，如果有“作为网页 App 打开”选项请开启，然后点“添加”。参见 [Apple 操作说明](https://support.apple.com/zh-cn/guide/iphone/iphea86e5236/ios)。网页版支持相册与拍照、裁边、增强、调页、识别文字和保存 PDF、JPG、TXT。首次打开与下载识别模型需要联网，请在退出前导出。
- iPhone 原生试验版使用系统扫描和文字识别能力，需用自己的 Apple 账户签名。本次没有 App Store、TestFlight 或签名 IPA。两种 iPhone 版本均不含图片改字、Word 导入和手写排版。

## 测试与构建

- **桌面版** 使用 JDK 17、Python 3.10+。在 [windows](windows) 目录运行 `python build.py --check` 自检，再运行 `python build.py` 打包。Windows x64 还需将 WiX 3.14 放入 PATH。Mac 在对应架构上生成 DMG。输出在 `build/release/1.4.0/`。仅生成应用目录可加 `--portable`。Windows 自检后也可用 Go 1.22+ 运行 `python mac/pack.py`，分别生成两种芯片的 Mac 应用 ZIP。
- **Windows 验证** 覆盖 DOC、DOCX、6 页纯图片 DOCX、手写分页、7 种导出及 PDF 回读。用 7 张公开样图做了 [8 组替换测试](windows/tests/Regression.java)，逐组核对重新识别的新文字、选区外像素、原文件、预览及撤销。安装与升级在独立测试项上验证，测试后调用应用使用的卸载命令移除。正式 MSI 另做了解包启动自检。
- **Apple 平台验证** 两个 Mac ZIP 均核对了启动器、运行时和识别库的架构、执行权限与压缩包完整性。iPhone 网页版在手机尺寸浏览器中验证了选图、处理、文字识别和两页 PDF 导出。原生工程检查了 Swift 语法与工程引用。请查看 [macOS 构建测试](https://github.com/hua-star/QingyeScan/actions/workflows/macos.yml) 和 [iOS 模拟器构建](https://github.com/hua-star/QingyeScan/actions/workflows/ios.yml) 的实际状态。尚未完成苹果设备真机测试。
- **Android** 在 [android](android) 目录配置 JDK 17、Android SDK 35、Python 3.10+，运行 `python build.py`。见 [安卓测试](android/tests) 和 [共享识别、增强及导出代码](android/src/io/qingye/scan)。自行签名的构建可能无法直接覆盖现有版本。
- **网页版** 在仓库根目录运行 `python -m http.server 8080 --bind 127.0.0.1 --directory docs`，在同一台电脑访问 `http://127.0.0.1:8080/iphone/`。对外部署使用 HTTPS，保留 [网页目录](docs/iphone) 下的模型、脚本与许可文件。

请保留原件，仅编辑有权处理的资料。识别、版面处理和字体匹配结果需要人工复核。仓库未附用户扫描件、个人签名密钥或第三方商业应用安装包。项目自有代码公开供查阅，暂未指定开源许可证。第三方组件、模型和字体沿用各自许可，详见 [组件清单](docs/DEPENDENCIES.md) 与 [随附声明](android/assets)。
