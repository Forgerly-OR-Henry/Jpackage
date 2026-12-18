# Windows 打包引擎来源

上游为 [OpenJDK jdk25u](https://github.com/openjdk/jdk25u/tree/405a5699ebd097464ed3fc9345414b0774a2edc9/src/jdk.jpackage)，选用正式标签 `jdk-25.0.2+10`，提交 `405a5699ebd097464ed3fc9345414b0774a2edc9`。本机开发 JDK 为 25.0.2+10。引擎源码适用随附的 LICENSE、ASSEMBLY_EXCEPTION、ADDITIONAL_LICENSE_INFO，保留上游文件头。

## 源码归属与核对

以下路径均相对于 `src/engine/jpackage/`。按文件来源划分目录，即使扩展功能需要修改上游文件，改动也留在该文件原来的相对路径。

| 目录 | 来源与维护方式 |
| --- | --- |
| `main/share/` | 对应官方 `src/jdk.jpackage/share/`，含 144 个文件 |
| `main/windows/` | 对应官方 `src/jdk.jpackage/windows/`，含 94 个文件 |
| `ex/java/` | 自研 Java 源码，包括引擎入口、平台适配和仅在发行时运行的 `Defaults.java` |
| `ex/native/` | 自研 JNI 实现和桌面、命令行入口 |
| `ex/resources/` | 独立 JAR 的清单及服务注册文件 |

本次拆分按固定提交的 Git 树逐项核对。238 个上游路径全部保留，207 个文件与官方字节一致，31 个文件有本地修改（26 个 Java 文件、5 个 C++ 源文件或头文件）。三份许可文件与官方仓库根目录一致。未引入上游 Git 历史、其他操作系统实现或其余 JDK 模块。Windows 集成测试位于 `src/engine/test/`。

从项目根目录按需运行 `./src/engine/jpackage/verify-upstream.ps1`。脚本只读访问 GitHub 的官方 Git 树，在本地计算 Git blob SHA-1，逐项列出有差异的文件。行尾变化也会被列出。`main/` 缺少或多出文件、许可文件不一致时检查失败。普通构建不调用此脚本。升级上游版本时同步更新脚本中的提交号和本记录，再逐项审查差异。

## main 中的本地改动

以下路径相对于 `main/`。独立构建参考同一提交的 `make/modules/jdk.jpackage/Lib.gmk` 和 `Launcher.gmk`。

- `share/native/applauncher/AppLauncher.{h,cpp}` 与 `CfgFile.{h,cpp}` 共用一套解析和变量展开逻辑，可从文件或内存流读取启动配置。
- `windows/native/applauncher/WinLauncher.cpp` 从启动器的 RCDATA 101 读取 UTF-16LE 相对路径，配置所在目录用于解析 `$APPDIR`。选择嵌入时直接读取 RCDATA 102 中的 UTF-8 配置，跳过外部 CFG，不释放临时文件。两种方式的 `$ROOTDIR` 都指启动 EXE 所在目录。
- `share/classes/jdk/jpackage/internal/IOUtils.java` 在受限 Windows 令牌下若静态权限检测失败，使用创建和删除一次性文件确认输出目录能否写入。
- `windows/classes/jdk/jpackage/internal/WixTool.java` 去掉全局 WiX 搜索。实际安装包由布局引擎调用私有 WiX 生成。
- `Main.java` 直接处理布局引擎传入的独立参数，禁用参数文件展开。`JLinkRuntimeBuilder` 通过公开的 `ModuleFinder` 读取模块路径。操作系统判断改用自研的 `OperatingSystem`，Windows 版本和架构判断使用系统属性。
- `ExecutableRebrander`、`ShortPathUtils`、`WindowsRegistry` 和 `WinExeBundler` 的原生库加载统一交由引擎入口处理，避免加载 JDK 内的同名库。

## ex 中的自研功能

- `ex/java/jdk/jpackage/internal/LayoutEngine.java` 通过 OpenJDK Main 和 Windows 应用流水线生成基础镜像，按布局重排文件，生成显式的主类、类路径和运行时配置。`ex/java/jdk/jpackage/internal/util/OperatingSystem.java` 提供平台判断。
- `ex/native/libjpackage_ex/Layout.cpp` 将配置相对路径写入应用启动器。默认输出独立 CFG，指定 `--embed-config` 时同时写入配置内容。更新 JNI 接口时应一起重建 `jpackage_engine.jar` 和 `jpackage_ex.dll`。Java 9、10 启动器带有 Windows Legacy 代码页清单，兼容旧 JLI 在 UTF-8 系统环境读取本地语言路径的行为。仅影响该进程。
- `--language` 指定引擎提示语言，`--wix-home` 指定 WiX 的绝对目录。安装包分支与文件夹模式共用 `gold.debug.packager.engine.Wix`，按最终目录生成 MSI，EXE 再由 Burn 嵌入 MSI。
- 安装包支持 `--win-startup`（在 Windows 启动文件夹创建快捷方式）、`--install-dir`（预设相对或绝对安装目录）和 `--win-run-after`（仅 EXE 提供安装后启动按钮）。`build.ps1` 将 GUI 共用的 `WindowsPath` 编入引擎，两种打包模式使用相同的路径检查规则。

## 独立引擎

- `build.ps1` 用 MSVC x64 将 `main/windows/native/libjpackage/` 与公共 C++ 代码编译为 `jpackage_main.dll`，将 `ex/native/libjpackage_ex/` 编译为 `jpackage_ex.dll`。应用的控制台和窗口启动器从 `main/` 单独编译，作为资源打入引擎 JAR。
- `main/` 和 `ex/java/jdk/` 的引擎类合编为 `lib/jpackage_engine.jar`，保留上游 Java 包名和 JNI 符号。`ex/resources/jpackage_engine.mf` 声明入口类和原生访问权限，`ex/resources/META-INF/services/` 注册 `BasicBundlers` 和 `WinAppBundler`。上游模块描述符只供对照。编译和启动时限制可用系统模块为 `java.base,java.xml`，避免完整 JDK 中的同名类介入。
- `ex/native/launcher/Entry.cpp` 分别编译为桌面入口和引擎命令行入口。桌面入口从中英文资源表提取 JVM 启动失败提示。命令行入口接受 `--java-home` 指定的 Java 25 目录，兼容旧参数名 `--jdk-home`。调试时使用 IDE 启动进程的 `java.home`，发布时使用发行根目录的 `jre/`。引擎按 JAR 所在目录加载两个 DLL。
- 引擎和 GUI 共用 `MessageCatalog` 和两份 UTF-8 消息资源。应用运行时由 GUI 使用目标 JDK 工具预先生成或由用户直接提供，引擎始终通过 `--runtime-image` 接收它。
- `release.ps1` 用标准模块生成发行版 JRE 25，检查不含 JDK 打包和编译工具，再用该 JRE 运行已装配的引擎并加载 JNI 库。运行期间无需系统安装 `jpackage.exe` 或 `jdk.jpackage`。

## 工具版本

WiX CLI、WixToolset.UI.wixext、WixToolset.Util.wixext、WixToolset.Bal.wixext 固定为[官方 7.0.1 预编译版](https://github.com/wixtoolset/wix/releases/tag/v7.0.1)。`src/engine/wix/build.ps1` 校验四个 NuGet 原包的 SHA-256，从 `tools/net8.0/any/` 和 `wixext7/` 提取工具与扩展。Bal 包提供 WixToolset.BootstrapperApplications.wixext.dll。运行时使用私有 .NET 8 x64，当前构建为 8.0.21。程序按绝对路径调用工具和扩展，不注册系统工具，也不修改系统 PATH。

发行版保留 WiX 的 Microsoft Reciprocal License 和 NuGet 内的 OSMFEULA.txt。按[官方说明](https://docs.firegiant.com/wix/osmf/)，只有使用者明确接受 WiX 7 协议后，安装包构建和对应集成验证才会给相关 WiX 命令传入 `-acceptEula wix7`。不执行用户级 `wix eula accept`，也不把确认结果写入配置或发行包。

升级 JDK 时需重新对照上述修改并验证模块与原生接口。升级 WiX 时同时更新四个 NuGet 存档及运行时文件校验值，再执行集成测试。
