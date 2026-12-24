# 安卓设备验收清单

## 安装
1. Android Studio 打开工程，使用 JDK 17 / Gradle 8.9 / SDK Platform 35 / AGP 8.7.3。
2. 执行 `./build-apk.sh` 或 `gradle :app:assembleDebug`；确认 `app/build/outputs/apk/debug/app-debug.apk` 实际存在。
3. 在测试设备上使用 Android Studio Run 或 `adb install -r app/build/outputs/apk/debug/app-debug.apk`（更新保留游戏内部存档）。新装启动 `adb shell am start -n game.jinghua.app/.MainActivity`。
4. 最低系统 API 26（Android 8）、Android 16 分别确认能启动；不同屏幕、不同字体倍率（1.0、1.3、1.5及设备可选最高）、竖横屏测试。

## 核心交互
- 新建年龄24、普通职员、本科、家庭成员同住角色；创建、关闭APP、重新打开，正确恢复日期、姓名、存款；
- 点击所有5个一级导航、各二级页签，滑动页签和页面到底，横屏后可操作；不能出现遮挡、截断导致的不可用按钮；
- 日程偏好4种切换后读档验证；手动学习不受自动工作偏好覆盖；
- 到人事报名可选真实职位；30日等待、重要事件暂停、收到选拔结果后继续；未获录用不获得岗位权限；
- 财务储蓄投资/还款；新家庭、个人账户和共同欠费区分；
- 推进365日，点击暂停应在完整日结算后返回；快速点击不能产生两个并发推进任务；
- 推进中旋转、切到后台再回来；不会损坏有效存档；
- 长期世界（至少5、20、40年）测量自动保存、启动读取、页面刷新、内存及耗电；核心模型的宿主时长不代表设备时长；
- 读取实际 v10-legacy.jhw 迁移并保存确认历史完整（测试机可用 debuggable 专用手段导入，不覆盖用户真实存档）。

## 记录
记录测试设备、系统版本、屏幕和字体倍率、失败步骤、真实错误日志、截图与APK签名/版本。测试APK为debug，不是正式发布包；通过后再制作release签名与分发方案。

## V0.12.1 自动化入口
执行 `./build-apk.sh --with-smoke`（Windows: `./build-apk.ps1 --with-smoke`）构建三个真实APK并验收签名/元数据；执行 `--device` 可运行隔离测试。设备测试只会安装包名 game.jinghua.app.smoke 与 game.jinghua.app.smoke.test，使用独立测试世界，不清除正常游戏数据。自动结果文件 dist/ANDROID-SMOKE-RESULT.txt 仅在实际设备运行后产生。手动触摸、字体、横竖屏和性能项目仍需实际执行。

CI 在 API 26 和 35 模拟器上先安装并启动同一份预览 APK，再运行隔离验收包。两种环境的验收结果可在 Actions 下载。
