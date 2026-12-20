# 构建与验证

用 Android Studio 打开源码根目录，JDK 17、Android SDK 35、Gradle 8.11.1，运行 `gradle :app:assembleDebug` 可生成调试 APK。调试签名不能覆盖社区发布签名版；随附的社区 APK 与已发布的 0.1.38 社区版同签名。源码中不包含签名密钥或任何用户配置。

`tests/*Smoke.java` 是独立 JVM 回归：先用 Gradle 构建对应变体，再用 JDK 17 的 javac 编译 JVM 测试源码。类路径使用该变体的已编译 App classes、R.jar、Android SDK 35、OkHttp 3.14.9、Okio 1.17.5 和 JSON-java 20240303；为 JVM 测试，请将 JSON-java 放在 Android SDK 之前。Kotlin 版本还需把该变体的 Kotlin classes 和 Kotlin 标准库 2.1.21 加入类路径。逐个运行 `app.douvoice.ime.<文件名去掉 .java>`。接口测试使用模拟传输，不需要 API Key，也不访问服务商。

## 手机复验

1. 先在备忘录里分别使用悬浮球和备用键盘输入。结束录音后只应出现一份草稿；切换应用时不能填到新窗口。
2. 展开两个服务分别测速，读到各自的模型名和毫秒数。测速不改变已保存的配置，不接触当前草稿。
3. 选择短句、正常长句和无须润色的一段话，核对状态。临时断网时确认出现诊断而非重复填字。到「权限管理 → 故障记录和导出」核对同一任务编号下的分段记录。阶段耗时可重叠。
