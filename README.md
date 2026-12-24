# 景华纪事

景华纪事是一款架空现代社会模拟的安卓游戏原型。玩家生活在虚构的津兰共和国，可以求职、参加公职选拔、经营个人与家庭财务，或在取得相应岗位后参与地方治理。世界随日历推进，其他人物、组织和经济系统也会自行运转。

**项目已停止开发，最后发布版本为 V0.12.1。** 仓库保留源码、设计记录和可安装的预览包。

## 试玩

在 [V0.12.1 Release](https://github.com/BoyuQiu/jinghua-chronicles/releases/tag/v0.12.1) 下载 `Jinghua-0.12.1-preview.apk`。最低系统为 Android 8（API 26）。APK 使用调试签名，覆盖安装要求新旧版本签名一致。已有旧档时，请先备份再卸载旧版。

## 原型做到了什么

- 模拟了人物成长、家庭关系、收入支出、求职与公职任用。
- 接入了区域经济、公共财政、地方治理和组织关系。经济模型使用地区和产业汇总统计。
- 支持自动推进、关键事件暂停、手动存档和历史存档迁移。
- V0.12.1 通过 266 项核心回归，以及 Android API 26 和 35 模拟器的安装和存档验收。 [构建与验收记录](https://github.com/BoyuQiu/jinghua-chronicles/actions/runs/51567321215)

## 为什么留档

原型跑通了多套社会模拟，但开局缺少能明显改变人物处境的选择。长时间试玩容易变成推进日历、查看结算和处理提示。这个版本保留作一次模拟系统与玩法设计的实验记录。

## 阅读源码和设计文档

| 入口 | 内容 |
| --- | --- |
| [`app/`](app/) | 原生 Android 界面 |
| [`core/`](core/) | Java 17 模拟核心、回归测试与历史存档夹具 |
| [`docs/`](docs/) | 模块 01–12 的设计记录与试玩样本 |
| [安卓验收清单](docs/ANDROID-SMOKE-TEST.md) | 安装、操作、存档与长时间运行的验收项目 |
| [`tools/`](tools/) | 构建、APK 校验和设备测试工具 |

## 构建与回归

需要 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。仓库附带 Gradle 8.9 Wrapper。

- **Windows PowerShell** 运行 `./build-apk.ps1`，核心回归用 `.\\gradlew.bat :core:verifyWorld`。
- **Linux 或 macOS** 运行 `bash build-apk.sh`，核心回归用 `bash verify.sh`。
- 构建输出位于 `dist/`。加 `--with-smoke` 可一并构建隔离验收包，加 `--device` 可在已授权的安卓设备上执行验收。
