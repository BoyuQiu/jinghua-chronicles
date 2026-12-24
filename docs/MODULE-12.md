# 模块12 — 安卓试玩安装包构建与设备验收准备（V0.12.0）

## 完成范围与未完成事项

本版保留 V0.11 的所有游戏功能及 schema 11 存档格式，不修改津兰共和国的模拟规则。应用版本变更为0.12.0（versionCode 12），增加原创几何政务风格启动图标、跨平台构建器、APK验收和隔离的安卓设备自动验收程序。

**实际安装包尚未生成。** 本地未发现 Android SDK、Gradle、DEX 编译器、签名工具或已连接设备；对官方SDK仓库、Gradle分发及AGP Maven端点的连接测试均超时。构建预检真实返回2（未构建）。不能用Java语法解析、模拟核心测试或人工ZIP结构替代真实的Android构建、签名和设备测试。

## 1. 构建
- 需要实际 JDK17（含编译器，兼容的较新 JDK也可用）、Gradle 8.9、Android SDK Platform 35、Build Tools 35.0.0。
- Android Studio 的 SDK Location（local.properties / sdk.dir）、ANDROID_HOME 或 ANDROID_SDK_ROOT 均可用于预检；常见用户目录也可自动发现。Gradle可从PATH或本工程现有wrapper启动（当前工程未附无法验证的wrapper二进制）。
- Linux/macOS：`./build-apk.sh --check` 仅检查；`./build-apk.sh` 真正编译；`./build-apk.sh --with-smoke` 另编译验收版；`./build-apk.sh --device` 选择已授权设备做隔离验收。
- Windows PowerShell：`./build-apk.ps1 --check`、`./build-apk.ps1`、`./build-apk.ps1 --with-smoke`、`./build-apk.ps1 --device`。依赖同上；PC端代理可运行 `java tools/AndroidBuild.java` 使用相同逻辑。
- 成功后才复制真实 APK 至 `dist/景华纪事_V0.12_debug.apk`，生成 `SHA256SUMS.txt`。任何预检、Gradle、包结构、元数据或签名错误都会退出，不能把失败状态当作新安装包。
- 调试签名由真实构建环境产生。正式发布签名必须日后安全管理；来自不同电脑/CI的debug签名可能不同，不可无损直接覆盖升级；不要为了测试而卸载有重要进度的正式游戏。

## 2. APK验收
`tools/AndroidBuild.java`：
1. 检查 ZIP 中各条目长度、CRC、重复或路径异常。
2. 验证二进制 AndroidManifest.xml、主 DEX 与 DEX 文件头、可玩包的编译资源。
3. 调用官方 aapt2 dump badging，核对包名、版本、minSdk 26、targetSdk 35、启动Activity。
4. 调用官方 apksigner verify --verbose --print-certs 验证签名。
5. 计算SHA-256，复制实际构建的安装包。本地工具自检只用合成结构测试ZIP（不是APK，不签名，不提供给玩家）。

## 3. 设备自动验收
- 正常试玩包 applicationId=`game.jinghua.app`。验收包=`game.jinghua.app.smoke`，测试Runner=`game.jinghua.app.smoke.test/game.jinghua.app.SmokeRunner`。
- 验收包有独立应用UID，Runner又在验收包的 files/smoke-runs/随机32位令牌中创建独立测试存档，不写正常游戏 worlds 文件夹，不清除或卸载任何应用。
- 通过真实Activity及原生控件（对话框经Android无障碍树）验证：建立默认角色、导航到所有页面、暂停偏好、选择自动日程、手动学习、手动存档槽、后台7日准确推进、Activity重启后存档保持、通过UI恢复旧槽、新独立会话加载真实V10夹具并于Android UI推进后迁移到schema 11。
- 测试版使用专用的applicationIdSuffix及manifest label，与正常游戏图标显示可区分。没有任何测试开关可以重定向正常包的存档路径。
- `--device` 只安装验收版和测试APK到明确的设备（仅一个在线设备，或设ANDROID_SERIAL），不安装/卸载正常游戏；必须出现正式Runner成功标志和正常Instrumentation返回码方为通过。
- 大字体、横竖屏、实际触摸操作、电池及40年长期存档手机实测仍按 ANDROID-SMOKE-TEST.md 完成。程序化控件点击不是实际触摸覆盖率，也不宣称当前已通过设备测试。

## 4. 可选CI
`.github/workflows/android.yml` 是已随源码附带、尚未远程运行的手动工作流（GitHub Actions）。在用户自行获授权的仓库中才可使用，默认构建真实debug APK并可选 Android 35 模拟器验收；不自动发布。当前没有上传源码至外部仓库，也没有运行该工作流。

## 5. 实际验证结果
- 核心回归测试 262 项通过。
- Android主源码和测试源码 Java 语法解析通过；Android manifest、vector图标 XML 解析通过。
- 工作流 YAML 语法解析通过。
- APK结构审计器合成ZIP自检通过，拒绝缺DEX、坏DEX、非二进制manifest。
- Android 构建预检失败：缺实际SDK、Gradle；真实APK编译、签名、安装和设备测试未执行。

## 6. 剩余阻塞与可交接
在一个具备上述安卓工具链并允许访问SDK和Gradle Maven依赖的机器（例如PC端Codex工作区）中打开完整工程，运行真实构建及验收。若修订构建错误，应维持应用包名、schema 11 兼容性和原有模块不变。最终以实际APK路径、签名验收输出和设备Runner日志为依据。
