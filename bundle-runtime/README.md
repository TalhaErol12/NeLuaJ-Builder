# NeLua Bundle 实验打包

本模块可以生成手机打包用的 Runtime 模板，也可以直接消费电脑端的 Bundle。请只处理自有可信项目。普通 Builder 与已有底包的打包入口保持独立。

## 手机打包

在 Builder 根目录执行以下命令。两仓相邻，host.jar 使用本体 tests/runtime/art/build.ps1 的 -HostBundle 产物。先生成模板，再将同一版宿主和模板打入实验 Builder，避免把桌面 JVM 包带入 Android。

```powershell
$hostJar = "D:/NeLuaJ-Test/runtimeFramework/host.jar"
$template = "$PWD/bundle-runtime/build/outputs/apk/debug/bundle-runtime-debug.apk"
../NeLuaJ+/tools/with-test-temp.ps1 ./gradlew.bat --no-daemon --no-parallel "-PneluaHostJar=$hostJar" -PneluaBuildTemplate=true :bundle-runtime:assembleDebug
../NeLuaJ+/tools/with-test-temp.ps1 ./gradlew.bat --no-daemon --no-parallel "-PneluaHostJar=$hostJar" "-PneluaTemplate=$template" :app:assembleDebug
```

安装同一测试密钥签署的 IDE 和实验 Builder。在 IDE 内发起 NeLua 打包，确认生成的应用名、包名和版本后点“安装 APK”或“另存为”。首次安装可能需要在系统设置中允许此来源。另存为使用 Android 文件选择器。打包会话被系统终止后需由 IDE 重新发起。

- [手机入口](../app/src/nelua/java/com/nekolaska/apk/NeLuaPackActivity.kt) 仅在显式传入 neluaTemplate 的 debug 构建中启用。它要求签名权限并读取单次授权的 IDE 文件，不扫描共享存储目录。清单和资源由工程根的 nelua.json、assets/ 与模块快照提供。
- [打包实现](../app/src/nelua/java/com/nekolaska/apk/PhonePack.kt) 使用本体 PhoneBundle 编译模块，保留模板 DEX，修改二进制清单和资源包名，支持 appName、packageName、versionName、versionCode 以及可选的 icon（如 assets/icon.png，PNG 最大 2048 × 2048）。assets 资源按文件路径打包，不会编译新的 Android res 资源表。
- 输出使用 Builder 私有的 NeLua 实验签名身份，与正式签名配置隔离。清除 Builder 数据或卸载可能丢失实验密钥。签名后校验应用身份、签名证书、标签与模块资源内容。临时 APK 在缓存目录中，后续打包清理超过一天的临时产物。需要保留时请另存为。

## 电脑端打包

从本体仓库根目录执行，要求 JDK 21、本体与 Builder 相邻，以及由本体 tests/runtime/art/build.ps1 -HostBundle 生成的 Android 适配宿主。输出目录必须不存在。

```powershell
./tools/with-test-temp.ps1 pwsh -NoProfile -File ../NeLuaJ+Builder/bundle-runtime/package.ps1 -Source tests/runtime/pipeline/project -HostJar D:/NeLuaJ-Test/runtimeFramework/host.jar -Output D:/NeLuaJ-Test/standalone-01 -Offline
```

[package.ps1](package.ps1) 先用本体包装器构建 CLI，编译带 main 的 APPLICATION 根目录。再用本仓库包装器运行 :bundle-runtime:assembleDebug。Builder 阶段使用单次守护进程，避免复用上一轮的临时目录。导出目录包含 bundle 和 NeLua-standalone-debug.apk。

已有 Bundle 可直接从 Builder 根目录打包。

```powershell
../NeLuaJ+/tools/with-test-temp.ps1 ./gradlew.bat --no-daemon --no-parallel "-PneluaBundle=D:/NeLuaJ-Test/standalone-01/bundle" "-PneluaHostJar=D:/NeLuaJ-Test/runtimeFramework/host.jar" :bundle-runtime:assembleDebug
```

- [验证任务](build.gradle.kts) 只编译本体的纯 Java BundleReader 与 [StageBundle](tools/StageBundle.java)，每次检查版本、摘要、目录、ABI 和模块集合。只将已验证的内存字节写入本模块生成目录，旧文件不会混入下一包。
- 只接受自有可信代码、私有稳定目录和对应内核的宿主 JAR。摘要不证明来源。APK 使用固定实验包名 com.nekolaska.nelua.standalone、调试密钥和通用单页宿主。main.lua 返回页面入口函数。可调用 ui 和通用存储，未登记业务路由、HTTP 地址或任意 Java 权限。
- 本电脑端入口保留原来的固定应用标识与权限设置。它无需手机 Builder，不修改正式发行签名或旧工程模板。
