# 网站、组件与数据流向

## 安装后会调用什么网站？

Android 1.3.0、Windows 和 macOS 1.4.0 的扫描、文字识别、字体匹配、手写排版和文件生成均在本机执行。应用代码没有配置云端 OCR、登录、广告、统计或自动更新接口。[Android 清单](../android/AndroidManifest.xml) 没有申请 INTERNET 权限。Windows 与 Mac 版随包提供模型和字体，核心处理无需联网。此处依据源码、清单及打包内容说明，未对所有操作系统和外部应用抓包。

| 场景 | 处理位置和数据去向 |
| --- | --- |
| Android 相机、选图与导入 | 系统应用提供相片或所选文件。文档库会在应用本地保存页面、原图和识别文字。 |
| Android 分享、打印、另存 | 由用户选择的应用、打印服务或文件提供方接收文件。云盘、聊天应用、联网打印服务可自行联网。 |
| Android 加密备份 | 备份可能含未遮挡的原图。分享脱敏结果前请检查最终导出的图像和 PDF 文字层。 |
| Windows 和 macOS | 读取选定文件，在内存中整理页面。导出过程会使用系统临时目录并在正常结束时清理。用户选择的网络盘、同步文件夹和系统安全检查可能涉及网络。 |
| 桌面导入文件 | 使用本地字体、用户选择的字体和随包字体。Word 正文按文件内容重新排版，不执行宏，不读取远程图片关系。改图前后请核对识别文字层。 |
| iPhone 网页版 | [GitHub Pages](https://hua-star.github.io/QingyeScan/iphone/) 提供 HTML、脚本、图标、WASM 与识别模型。打开网站和首次识别时向 `hua-star.github.io` 发起静态资源请求，托管方可能收到 IP 地址、浏览器类型等访问数据。页面脚本不把选中的照片或识别文本上传到服务器。浏览器可缓存程序和模型，用户页面保留在内存里。清除站点数据会移除缓存。 |
| iPhone Xcode 试验版 | 使用 Apple 的 VisionKit 拍摄、PhotosUI 选图和 Vision 文字识别。系统照片库可能从 iCloud 取回原图。分享时由用户所选的 App 接收文件或文字。安装签名需要在 Xcode 中使用个人 Apple 账户，项目不收集账号或签名密钥。 |

## 发布、构建和测试

下列网址用于获取软件、依赖和测试资源。桌面版和安卓版的核心功能可在安装后离线使用。网页版加载资源的网络行为见上表。

| 来源 | 用途 |
| --- | --- |
| [GitHub](https://github.com/) · [GitHub CLI](https://github.com/cli/cli) | 发布源码、版本和安装包。GitHub Actions 用于构建和测试苹果平台项目，GitHub Pages 托管 docs 目录。早期使用 [rea](https://github.com/morluto/rea) 辅助了解已有应用的功能，未将商业安装包或其代码作为本项目的运行依赖。 |
| [Microsoft OpenJDK](https://learn.microsoft.com/java/openjdk/download) · [Android SDK](https://developer.android.com/studio) · [WiX 3](https://github.com/wixtoolset/wix3/releases) | Java 编译和运行环境、Android 工具链、Windows MSI 打包。Windows 包包含 Microsoft OpenJDK 17 的裁剪运行时及其 legal 目录。 |
| [Maven Central](https://repo.maven.apache.org/maven2/) | 桌面版 [构建脚本](../windows/build.py) 首次下载并校验 ONNX Runtime 1.22.0、PDFBox App 3.0.7 和 [FlatLaf 3.6.2](https://github.com/JFormDesigner/FlatLaf)（桌面界面，Apache 2.0）。Android [依赖目录](../android/deps) 已附构建所需 AAR 和 JAR。 |
| [Eclipse Adoptium](https://github.com/adoptium/temurin17-binaries/releases) · [Go](https://go.dev/dl/) | [跨平台打包脚本](../windows/mac/pack.py) 在 Windows 上用 Go 构建两个 Mac 启动器，校验并打入对应架构的 Temurin 17 JRE 和相关许可。Mac 上的原生构建通过 [setup-java](https://github.com/actions/setup-java) 配置 JDK。 |
| [npm 注册表](https://registry.npmjs.org/onnxruntime-web) | 网页使用 [ONNX Runtime Web 1.22.0](https://www.npmjs.com/package/onnxruntime-web/v/1.22.0) 的 WebAssembly 运行库。运行时组件、字典、模型及声明均在 [本站的 ocr 目录](iphone/ocr)，无需向 npm 或第三方识别服务传图。 |
| [Apple Xcode](https://developer.apple.com/xcode/) · [Apple Developer](https://developer.apple.com/) | 原生 iPhone 工程的 SDK、设备配对与签名。仅使用网页版无需安装 Xcode。 |
| [Google Maven](https://dl.google.com/dl/android/maven2/) 和 Maven Central | Android [测试依赖](../android/tests/pom.xml)，包括 Robolectric、JUnit 和宿主机识别库。Maven 的镜像地址由本机环境决定。 |
| [PaddleOCR 示例图](https://github.com/PaddlePaddle/PaddleOCR/tree/release/2.7/doc/imgs) · [RapidOCR 测试文件](https://github.com/RapidAI/RapidOCR/tree/main/python/tests/test_files) | 开发阶段用于图片文字编辑的额外测试。网络样图不随安装包或源码分发。 |

## 模型、软件库和字体

- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) PP-OCRv4 检测、识别模型由 [PyPI 上的 RapidOCR 1.4.4](https://pypi.org/project/rapidocr-onnxruntime/1.4.4/) 提供。字典来自识别模型元数据。安卓端、桌面端和网页端使用 [ONNX Runtime](https://github.com/microsoft/onnxruntime) 在 CPU 上推理，见 [MIT 许可](../android/assets/LICENSE.onnx) 及 [第三方声明](../android/assets/NOTICE.onnx)。
- [Hugging Face 的 PaddlePaddle UVDoc](https://huggingface.co/PaddlePaddle/UVDoc_onnx) 用于纸面展平。本项目仅保留输出校正网格的计算图，见 [变更说明](../android/assets/NOTICE.UVDoc) 和 [准备脚本](../android/tests/prepare_grid.py)。自行转换才需要 Python 的 onnx 包。
- Android 使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing) 识别条码，[Zip4j 2.11.5](https://github.com/srikanth-lingala/zip4j) 处理加密备份，[PdfBox-Android 2.0.27.0](https://github.com/TomRoush/PdfBox-Android) 处理 PDF。桌面端使用 [Apache PDFBox](https://pdfbox.apache.org/) 读取 PDF。参见 [Apache 2.0](../android/assets/LICENSE.Apache) 和 [PDFBox 声明](../android/assets/NOTICE.pdfbox)。
- 安卓与桌面端的六款笔迹来自 [悠哉字体](https://github.com/lxgw/yozai-font/releases/tag/v0.868)、[龙藏体](https://github.com/google/fonts/tree/main/ofl/longcang)、[小赖字体](https://github.com/lxgw/kose-font/releases/tag/v3.126)、[马善政楷书](https://github.com/google/fonts/tree/main/ofl/mashanzheng)、[志莽行书](https://github.com/google/fonts/tree/main/ofl/zhimangxing)、[刘建毛草](https://github.com/google/fonts/tree/main/ofl/liujianmaocao)。Android 图片改字还使用 [Noto Serif SC](https://github.com/google/fonts/tree/main/ofl/notoserifsc)。原始字体与 OFL 许可见 [手写字体声明](../android/assets/NOTICE.ink) 和 [印刷字体声明](../android/assets/NOTICE.print)。
