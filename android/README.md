# 青页扫描 1.3.0

一款以本地文件为主的 Android 文档扫描工具。应用包名为 `io.qingye.scan`。最低 Android 8.0，目标 Android 15。使用系统相机和系统文件选择器，无账号、广告、购买项、强制水印或网络权限。

## 图片改字

首页点“图片改字”，或打开已有文档，从“工具 → 图片改字 · 当前页”进入。直接选取图片时按图像方向打开，跳过扫描模式的裁边、展平和增强。先双指放大再点击青绿色文字框。框不准或想改动个别字时，点“手动框选”，只框一行字，四周保留少量背景。输入框预填识别到的内容。识别有误时先点“校正原文”，按原图校正之后再改。

默认按同一行的笔画像素、字宽和间隔匹配字形、粗细与颜色。原行有目标字时优先使用该字的笔画轮廓。按住预览区对照原图。可以另选字体、导入本机 TTF 或 OTF（本次编辑有效）、改变字色、字号、字宽、粗细、位置和角度。清空输入框并点“应用”可以擦除文字。支持连续修改，撤销历史按上限 30 步和 310 万像素的修改区域管理。完成后可保存无损 PNG，或生成独立的单页 JPG 副本。文档库副本会清空旧的文字层，便于按新图重新识别。

### 实现与限制

- PhotoEdit.java 和 LetterBoard.java 负责识别、点选、拖动框选、对比、修改历史和保存。LetterPatch.java 根据边缘颜色、投影和光学间距估算文字掩膜，优先用较短方向的邻近干净像素修补笔画区域。PrintMatch.java 对比字形轮廓和覆盖率，按局部差异绘制文字。
- 适合水平单行、底色相对连续的印刷文字。位图不携带原字体文件，匹配为近似结果。照片纹理、透视、竖排、艺术字、阴影、描边、图文重叠或 OCR 错误都会影响效果。长度变化较大时会压缩或重新排整行。微调以选区为限，字间距用于整词排版。
- PNG 保存当前工作图，避免二次有损压缩。超大图片按可用内存限制长边，EXIF 方向会先应用。选择区域上限 180 万像素。PNG 文件不复制输入文件元数据。保存到文档库时透明区域合成白底并使用 JPG。
- 字体来自系统、已内置的手写字体及 [Noto Serif SC](https://github.com/google/fonts/tree/main/ofl/notoserifsc)，后者的原文件和许可见 assets/print-serif.ttf 与 assets/NOTICE.print。无需在线下载字体。
- Android 测试 photoText 检查选图、自动识别、点选、手动框选、局部替换、无损 PNG、撤销、原件完整性和保存副本。外部测试图片不随安装包或源码分发。

## 转手写

在首页点“转手写”，可以导入 PDF、Word（DOCX、常规 Word 97–2003 DOC）和图片，也可以输入或粘贴正文。打开已有文档后，可从“工具 → 转手写”选择当前页或全篇。直接导入的 PDF 会优先读取文字层，无文字层的页面和照片使用离线 OCR。Word 提取主文档正文、段落和显式分页，不执行宏，不解析嵌入对象。不支持加密文档、旧式非标准 DOC、复杂域或精确还原 Word 分页。纯图片 Word 可以先保存为 PDF。

先点“校对文字”，再挑选笔迹和纸张，双指缩放或点“看细节”。“换一版”会重新生成书写变化。支持素白、横线、方格三种纸张和四档字号。识别到可靠文字行坐标时，“纸张”里还可选择“按原行位置”。这个选项按原文的大致位置排字，改变原文行数后回到自动排版。只转换文字，不复制原图底色、表格线、印章等。签名、图形、竖排、公式及分栏的 OCR 结果需仔细检查。输入最多 300 页、26 万字符，排版后最多 300 页。

保存后会生成单独文档。选择“PDF → A4 高清”、JPG、图片 ZIP 或“Word · 保留笔迹（整页图片）”保留手写效果。“Word · 识别文字”用于编辑纯文字，不保留笔迹。每页按 1800 × 2546 像素生成，手写图像与基于校对内容的文字层一起保存。每次保存固定当前笔迹，若想再调整，可重新从原件或副本打开“转手写”。

### 字形与渲染

Ink.java 根据手写字体轮廓生成局部位移场，按行调整基线起伏、字形、压力与墨色。随机种子在预览和输出间保持不变。效果是模拟手写，字形骨架来自内置字体。少数字会自动切到覆盖范围较大的字库，字库以外的字符取决于系统支持。

六款原始 TTF 以 SIL OFL 1.1 随应用提供，版权和许可见 assets/NOTICE.ink。ink.map 是按字体编号排列的 BMP 字符覆盖位图，每种字体占 8192 字节，由字体 cmap 表生成。

- ink0 为[悠哉字体](https://github.com/lxgw/yozai-font/releases/tag/v0.868)，ink1 为[龙藏体](https://github.com/google/fonts/tree/main/ofl/longcang)，ink2 为[小赖字体](https://github.com/lxgw/kose-font/releases/tag/v3.126)。
- ink3 为[马善政楷书](https://github.com/google/fonts/tree/main/ofl/mashanzheng)，ink4 为[志莽行书](https://github.com/google/fonts/tree/main/ofl/zhimangxing)，ink5 为[刘建毛草](https://github.com/google/fonts/tree/main/ofl/liujianmaocao)。

## 使用新版扫描

默认开启自动处理。建议从相册导入原始照片，使用“导出 → PDF → A4 高清”保留细节。相册批量导入按系统返回的顺序处理，导出前可在页面管理中检查顺序。普通 PDF 导入保留栅格化后的页面。

打开旧文档后，使用“工具 → 高清重扫（使用原图）”，选择当前页或整份文档。应用会从本机保存的原图逐页生成新文档并保留原文档。副本不会继承遮挡、签名批注、裁剪、旋转和 OCR 结果。分享副本前请重新核对。旧版导入时丢失的分辨率需要通过重新导入相册原图来保留。

## 构建

源码包附带 Android 运行时依赖、离线中英文 OCR 模型和字典。构建应用本身无需联网，也无需从原 APK 提取文件。

1. 准备 JDK 17、Python 3.10 或以上、Android SDK Platform 35、Build Tools 35.0.0。
2. 令 `JAVA_HOME` 指向 JDK，`ANDROID_HOME` 指向 Android SDK。SDK 根目录应含 `platforms/android-35/android.jar` 及 `build-tools/35.0.0`。
3. 在本目录执行 `python build.py`。输出为 `build/Qingye.apk`。脚本执行编译、DEX 打包、对齐、签名、签名验证及归档完整性检查。

默认首次构建会生成独立的本地测试密钥及口令。请将 `build/local.p12` 和 `build/local-password` 保留在私密位置，不要加入版本库或发布包。需要使用自己的密钥时，可将 `SCAN_KEY` 设为独立的单别名 PKCS12 文件路径，运行时输入密码。不同签名的同包名应用不能直接覆盖安装。随附源码不包含交付 APK 的签名私钥，切换签名前请先备份文档。

## 代码结构

- `Main.java` 负责页面、后台任务、相机和存储选择器、分享与打印。
- `Library.java` 负责文档、页面、导入和本地存储，元数据写入成功后才清理旧图片。
- `Art.java` 包含界面图标、裁剪区域、缩放和批注画布。
- `Vision.java` 实现亮区检测、四边形透视校正、局部亮度补偿和滤镜。
- `PageGrid.java` 通过 UVDoc 推理 31 × 45 的采样网格，检查网格方向、局部面积及整体覆盖率。
- `DocumentTone.java` 估计纸张底色、墨色、边缘和局部对比度，对彩色印迹单独处理。
- `TextFlow.java` 比较相邻分区的文字投影，估计行的残余弯曲和内容范围。`ScanPage.java` 将修正合并后，从原始分辨率的像素缓冲区采样一次。扫描中的文字、印章和笔迹均来自原图。
- `Reader.java` 在 CPU 上运行 PP-OCRv4。检测与识别都使用双线性采样。较大图像在堆上限允许时使用长边 1504 的检测输入。
- `Exports.java` 生成可检索 PDF、DOCX、XLSX、TXT、JPEG 和 ZIP。
- `PdfTools.java` 负责 PDF 备用渲染及设置新导出文档的打开密码。
- `Backup.java` 负责单份文档的加密存档及恢复。

## 测试

测试用的示例页由 Java 程序生成。测试脚本会在项目根目录生成 sample.jpg 和 test.*，其他测试输出位于 build/testing。测试额外依赖由脚本下载，应用运行时不需要这些依赖。

- `python tests/run_tests.py` 运行合成页面裁边、透视、展平模型、阴影和印章、中文英文 OCR 及多格式导出。示例使用 Windows 微软雅黑字体。
- `python tests/run_tests.py --android` 继续运行 Robolectric 4.14.1 的 Android 13、15 测试。需先构建，并确保 Maven 3.9 在 PATH 中。首次下载 Android 测试框架和宿主机 ONNX Runtime 可能需要数百 MB 空间。
- 框架测试从已签名 APK 加载应用资源，执行项目的 Java 类。相机回传由合成图片模拟。另测带渐变底和红色圆圈的竖版样张，检查高清重扫生成副本并保留原件。OCR 使用同一模型和宿主机 ONNX Runtime。测试不代表对手机厂商相机、安卓原生库、打印服务或第三方分享目标的实机认证。

## 数据与限制

卸载或清空应用数据前，请先在文档菜单导出加密备份。加密备份里含有原图，即使当前页已加盖遮挡。向他人发送脱敏结果时，只分享核对过的最终 JPG 或 PDF。工作目录中的文档不会因为设置导出密码而加密。

PDF 导入会逐页栅格化。拍照和相册导入根据应用可用堆上限，将图片长边限制为 2240、2992、3552 或 4200 像素。纸面特征明显的竖拍文档会尝试展平为 A4 比例，处理后的尺寸包含页边留白。横图、证件模式和网格校验不通过的图像使用普通透视校正。对于强透视、极淡的笔迹、复杂边框和大面积图片，自动处理可能遗漏内容或扭曲比例，可在工具中恢复原图，或关闭首页自动处理后重新导入。

双层 PDF 会为未识别的页面运行 OCR。Word 可输出可编辑文字或整页图片，Excel 依据识别行列与间隔分列。表格单元格以文本保存，便于保留编号前导零。对复杂排版、竖排、手写、反光照片和精确表格请人工复核。手工改写 OCR 后，PDF 文本层定位为近似值。

本项目未复用原商业应用的程序、图标、模型或云端服务。产品不包含云协作、自动云同步、线上翻译、专业去手写、公式和发票结构化识别等能力。

## 开源依赖与声明

- [ONNX Runtime Android 1.22.0](https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.22.0/) 使用 MIT 许可，见 assets/LICENSE.onnx 与 assets/NOTICE.onnx。
- [PaddlePaddle UVDoc ONNX](https://huggingface.co/PaddlePaddle/UVDoc_onnx) 用于文档展平，许可与变更说明见 assets/LICENSE.Apache、assets/NOTICE.UVDoc。内置文件只保留输出校正网格的部分。可用安装了 onnx 的 Python 运行 `python tests/prepare_grid.py 原始模型路径` 重新生成。脚本先核对原文件摘要，常规构建无需此步骤。
- [RapidOCR 1.4.4](https://pypi.org/project/rapidocr-onnxruntime/1.4.4/) 提供 [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) 中文 PP-OCRv4 检测和识别 ONNX 模型。chars.txt 从识别模型的 character 元数据原样导出。
- [ZXing Core 3.5.3](https://github.com/zxing/zxing) 用于条码识别。[Zip4j 2.11.5](https://github.com/srikanth-lingala/zip4j) 用于加密备份。[PdfBox-Android 2.0.27.0](https://github.com/TomRoush/PdfBox-Android) 用于普通 PDF 的备用渲染与密码导出。仅打包所用模块，不含证书加密处理依赖。
- Apache 2.0 许可与 PDFBox 组件相关声明分别见 assets/LICENSE.Apache、assets/NOTICE.pdfbox。
