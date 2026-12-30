# 青页扫描 · Qingye Scan

把手机拍下的纸页整理成 PDF，识别中英文文字，或把校对过的正文排成手写稿。Android 和 Windows x64 版均可免费在本机处理文档，无需注册或购买识别次数。

## 下载 1.3.0

打开本仓库 **Releases → v1.3.0 → Assets**，按设备选择文件。

| 设备 | 下载文件 | 使用方法 |
| --- | --- | --- |
| Android 8.0 或更高 | `Qingye-1.3.0.apk` | 下载并安装，文档库中可拍照或导入文件。已有文档建议先做加密备份。 |
| Windows x64 | `Qingye-1.3.0-windows-x64.msi` | 双击安装到当前用户，从开始菜单启动 Qingye。已附带 Java 运行环境。安装包未做 Authenticode 签名，Windows 可能提示未知发布者。 |
| 源代码 | `Qingye-1.3.0-source.zip` | 包含双端源码、字体、模型、Android 依赖和测试脚本。 |

可在 PowerShell 中运行 `Get-FileHash .\Qingye-1.3.0-windows-x64.msi -Algorithm SHA256`，与同一版本的 `SHA256SUMS.txt` 对照。安卓包和源码包可替换文件名后核对。

## 两端功能

| 操作 | Android | Windows x64 |
| --- | --- | --- |
| 导入 | 系统相机、相册、PDF、证件复印 | 批量图片、多页 PDF，可读已有文字层 |
| 整理 | 文档库、搜索、分页、旋转、裁剪、批注、原图重扫 | 调整顺序、旋转、移除、恢复原图 |
| 扫描 | 自动裁边、透视校正、纸面展平、去阴影和滤镜 | 选择单页扫描增强、灰度、黑白 |
| 离线 OCR | 中英文识别和校对、条码识别 | 本页或全部页面识别和文字校对 |
| 转手写 | PDF、Word、图片或输入文字，六种笔迹，多种纸张与排版 | 当前页文字或粘贴正文，六种笔迹，横线纸，追加为新页 |
| 图片改字 | 自动识别文字框、手动框选、近似匹配字形和颜色、撤销、另存 PNG | 暂未提供。校对区修改文字层，原图像素保留 |
| 导出 | 可检索 PDF、Word、Excel、TXT、图片、ZIP、打印、分享、加密备份 | PDF、DOCX、XLSX、TXT、图片 ZIP，当前页另存 PNG 或 JPG |

<img src="docs/library.png" width="260" alt="Android 文档库，展示合成测试文档">

### 快速上手

- 安卓端可以先拍照，检查四角和页序，再识别文字、校对并导出。图片改字建议单独从首页进入，避免自动扫描改变原图。详见 [Android 使用与构建说明](android/README.md)。
- 电脑端打开图片或 PDF，选中左侧页面按需增强，再点“识别全部”。导出可检索 PDF 前先确认各页已有正确文字。DOCX、XLSX、TXT 会尝试识别空白文字层。转手写后如只想导出手写稿，可选中手写页保存为图片，或移除其他页面再导出 PDF。
- Windows 工作区只在本次运行内保留，退出前请导出。图片长边最多 3000 像素，PDF 渲染长边最多 2800 像素。大文档请分批处理。
- 自动展平、OCR、表格分列和字体匹配都可能出错。手写效果由字体模拟。请保留原件，核对文字和页边，仅编辑有权处理的内容。

## 数据和源码

[网站、组件与数据流向](docs/DEPENDENCIES.md) 列出运行时行为、下载来源、构建和测试用到的网站。仓库不含用户扫描件、签名私钥或第三方商业应用安装包。

- [Android 代码](android/src/io/qingye/scan) 包含两端共用的识别、增强和导出实现。使用 JDK 17、Android SDK 35、Python 3.10+，在 android 目录运行 `python build.py`。
- [Windows 代码](windows/Desktop.java) 使用 Java Swing。在 Windows x64 的干净构建目录下配置 JDK 17、Python 3.10+ 和 WiX 3.14 的 PATH，进入 windows 目录。先运行 `python build.py --check` 检查识别、PDF、导出、字体和展平模型，再运行 `python build.py` 生成 `build/out/Qingye-1.3.0.msi`。仅制作应用目录可使用 `--portable`，无需 WiX。重新打包前请先移走上次的 build/out/Qingye 目录。
- [Android 测试](android/tests) 包含合成样张和 Robolectric 测试。框架测试不覆盖各手机厂商的相机和分享应用。

本项目公开源代码供查阅，项目自有代码暂未指定开源许可证。第三方组件、字体及模型沿用各自的许可证，详见 [随附声明](android/assets)。
