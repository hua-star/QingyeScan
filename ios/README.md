# 青页扫描 · iPhone

## 通过 Safari 安装

1. 在 iPhone 的 **Safari** 打开 [青页扫描网页版](https://hua-star.github.io/QingyeScan/iphone/)。如从微信进入，请用菜单转到 Safari。页面由 [GitHub Pages](https://github.com/hua-star/QingyeScan/actions) 部署，部署期间若未加载成功请稍后再试。
2. 点“共享” → “添加到主屏幕”。若出现“作为网页 App 打开”，将其开启，点“添加”。找不到入口时可在共享菜单底部编辑操作。参见 [Apple 的操作图示](https://support.apple.com/zh-cn/guide/iphone/iphea86e5236/ios)。
3. 从主屏幕打开，点“相册导入”或用相机拍照，可裁边、旋转、增强、调整页序。点“识别本页文字”可复制或保存 TXT。首次识别需要联网从本站下载模型和计算组件，缓存清除后需要重新下载。
4. 点“导出全部 PDF”，选“共享或存储到文件”。保存后请在“文件”中打开核对。PDF 由页面图片组成。退出或刷新前请先导出，应用不提供云备份。

## 通过 Mac 的 Xcode 安装原生试验版

适用于有 Mac、Xcode 和 iOS 16 或更高版本 iPhone 的用户。此方式无需等待网页部署。原生工程通过系统的 VisionKit、Vision 和照片选择器完成拍摄、识别和导入，支持旋转、调页、分享文字及导出多页图片 PDF。两种 iPhone 版本均未提供桌面版的图片改字、Word 导入和手写排版。

1. 在 Mac 下载 [iPhone 工程压缩包](https://github.com/hua-star/QingyeScan/releases/download/v1.4.0/Qingye-1.4.0-iPhone-Xcode.zip)，解压。用 Xcode 打开 `ios/Qingye.xcodeproj`。请使用支持你当前 iOS 版本的 Xcode。
2. 在 Xcode → Settings → Accounts 中添加自己的 Apple 账户。选中左侧项目和 Qingye 目标，在 Signing & Capabilities 中启用自动签名，Team 选自己的团队或 Personal Team，把 Bundle Identifier 改成自己的唯一值。
3. 连接并解锁 iPhone，按设备提示完成信任和配对。如果系统要求，请按 [Apple 的开发者模式说明](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device) 操作。
4. 选中设备后点运行 ▶。首次拍照请允许使用相机。只有你自己在 Xcode 中配置签名，项目没有附带证书、账号或可直接安装的 IPA。免费个人团队的描述文件通常 7 天到期，需要重新运行安装，详见 [Apple 账户与个人团队限制](https://developer.apple.com/help/account/basics/about-your-developer-account/) 和 [Xcode 真机运行指南](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices)。

## 验证

在 Mac 的工程根目录运行以下命令，只编译模拟器目标。相机、系统分享与设备签名仍需真机测试。

```sh
xcodebuild -project Qingye.xcodeproj -target Qingye -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
```

可查看 [Xcode 构建记录](https://github.com/hua-star/QingyeScan/actions/workflows/ios.yml)。目前没有通过 App Store 或 TestFlight 分发。
