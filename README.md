# JPackage 1.0.0 · Windows x64

JPackage 可以把 Java 应用制作成可移动的应用目录、MSI 或 EXE，也能把已有 Windows 程序目录封装成单个离线安装 EXE。

## 运行便携版

解压 `JPackage-1.0.0-Windows-x64.zip` 到有写入权限的目录，双击 `JPackage/JPackage.exe`。请保留整套目录，`tools/jpackage/JPackage.exe` 是内部引擎。

仓库根目录的 `.gitignore` 统一管理忽略规则。`dist/` 和 `config/` 各只跟踪一个空的 `.gitkeep` 文件。按默认路径在本地构建发行版后，可直接打开 `dist/JPackage/JPackage.exe`。从源码首次运行时，程序会在根目录的 `config/` 下创建默认配置和方案。

启动后直接进入「Java 打包」的「入口与依赖」页。顶栏左侧显示当前方案名称，最右侧可切换「Java 打包」和「文件夹打包」。两种模式在本次运行中各自保留未保存的输入、输出设置、当前页面、布局编辑记录和打包日志。退出时会分别询问是否保存修改。

**管理方案**　在左下角「设置」上方点击「方案设置」，可查看当前方案、打包模式、文件位置和保存状态，也可新建、打开、另存为或保存方案。「新建」只重置当前模式，「打开方案」会自动切换到方案所属模式。点「返回打包」可回到之前的编辑页。

**切换语言**　在左下角「设置 → 外观 → 界面语言」选择「简体中文」或「English」。英文界面中对应 **Settings → Appearance → Language**。首次启动时，系统显示语言为中文的用户默认使用简体中文，其他用户默认使用英文。切换后立即生效并记住选择，无需重启。

语言设置同时适用于 Java 打包和文件夹打包。切换时保留当前草稿、布局撤销记录和已有日志。文件名、用户输入、外部工具的原始输出和 WiX 协议原文保持不变。该设置控制 JPackage 自身的界面与提示，生成的应用和安装器使用各自的语言设置。

「设置」也可以修改颜色主题、Maven 和组件位置。主题可选「跟随系统」「浅色」或「深色」，切换后立即生效。修改工具路径后点「保存设置」，点「返回打包」回到原页面。

| 操作 | 需要另行准备 |
| --- | --- |
| 打开界面、编辑方案、打包 Windows 文件夹 | 无需安装其他工具。内置 JRE 25、WiX 7.0.1、扩展和私有 .NET 运行库 |
| 打包 Java 应用 | 引擎使用随包 JRE 25。选择已有的目标 JRE 即可打包已编译的 JAR。需要生成或裁剪目标运行时时，再选择对应版本的 JDK |
| 导入或构建 Maven 项目 | 在「设置」选择 Maven 的 `bin/mvn.cmd`。编译 JDK 依次从「运行环境」选中的 JDK、`JAVA_HOME` 和当前进程的 Java 目录中查找，跳过缺少 `javac.exe` 的目录。本版验证使用 Maven 3.9.12。首次解析可能需要联网获取插件和项目依赖 |

**WiX 7 协议**　生成 MSI 或 EXE 会调用 WiX 7.0.1 官方预编译包。每次启动软件后首次构建安装包时会显示所选 WiX 目录中的 `OSMFEULA.txt`，请选择是否同意。确认仅在本次运行中有效，不会写入打包方案或系统。取消后仍可编辑、保存方案和生成 App Image。请根据实际用途阅读[官方协议](https://github.com/wixtoolset/wix/blob/v7.0.1/OSMFEULA.txt)和[维护费说明](https://docs.firegiant.com/wix/osmf/)。程序不会自动购买或付款。

### Java 应用

1. 在「Java 打包」的「入口与依赖」页选择导入方式。导入 Maven 项目时，点「选择来源」选择项目根目录或 `pom.xml`。缺少工具时，在设置中配置路径，再点「继续导入 Maven 项目」。也可选择 JAR、清单、IDEA 构建产物或手动配置。
2. 在「入口与依赖」确认启动模块、主 JAR、主类与运行时依赖。Maven 构建产物缺失时可点「Maven package」构建选定模块及其依赖，随后刷新清单。Maven 解析和构建会执行项目配置，请只导入可信项目。
3. 在「应用信息」填写名称、三段版本号和发布者。可直接使用 ICO，也可选择 PNG 或 JPG。版本号上限为 `255.255.65535`。
4. 在「运行环境」选择 Java 9 或以上的 Windows x64 目标环境。选择已有 JRE 时直接使用原目录。生成运行时时，选择带 `jmods` 的对应版本 JDK，使用完整模块、`jdeps` 自动分析或手选模块。JVM 参数每行一项。点「检查兼容性」核对主 JAR 与依赖的字节码版本。
5. 在「输出目录布局」中调整文件或目录。树形连接线表示层级，文件用途显示在每行最右侧。悬停在节点上可查看完整的输出相对路径。点击工具栏左侧的加号下拉菜单可新建多级目录或添加外部文件和文件夹。悬停在图标上可查看功能和快捷键，右键单击节点也能打开常用操作。点击省略号可移动到指定目录、查看运行时、管理模板和恢复默认布局。
6. 右侧选择输出格式和目录。建议先用 App Image 启动实际程序，再生成安装包。MSI 和 EXE 可以设置安装范围、目录选择和快捷方式。需要控制台时在「安装选项」启用。
7. 在「命令预览」核对命令和路径，点击「检查打包条件」后开始打包。预览中的布局文件、模块参数文件和暂存目录由任务运行时创建，结束后清理。复制的命令用于核对参数，重新打包时直接打开保存的方案。

自动模块分析可能遗漏反射、动态加载或服务发现需要的模块。遇到缺失模块可切换到手动选择或完整运行环境。改变目标版本不会降低 JAR 的字节码版本。

### 启动配置（CFG）

在「Java 打包 → 输出目录布局」右上角选择 CFG 的存放方式。此选项适用于 App Image、MSI 和 EXE，随当前方案及布局模板保存。

- **独立文件**（默认）生成可编辑的 `.cfg`。可在目录树中改名或移动，发布后也能调整 JVM 参数。启动时须保留该文件。
- **嵌入启动 EXE** 将配置直接写入应用启动器。目录树不再显示该 CFG，启动时不会读取同名外部文件。修改配置需要重新打包。切回独立文件时恢复原路径，如有重名请先移动冲突的文件。

嵌入范围仅限启动配置。JAR、依赖和 Java 运行时仍按目录树分发，运行时自带的 `lib/jvm.cfg` 保持原样。嵌入不提供加密，请勿在 JVM 参数中保存密钥。

### 输出目录布局快捷键

在目录树中选中节点后，可以使用以下快捷键。也可直接拖动节点，双击重命名。

| 快捷键 | 操作 |
| --- | --- |
| Ctrl+Shift+N | 在选定位置新建目录 |
| Ctrl+X、Ctrl+C、Ctrl+V | 在当前方案内剪切、复制、粘贴。选中文件时粘贴到它所在的目录 |
| Esc | 取消待粘贴的操作 |
| F2、Delete | 重命名、从布局中移除 |
| Ctrl+Z、Ctrl+Y | 撤销、重做 |

剪切在粘贴成功后生效。复制到已有同名文件的位置会自动添加「副本」后缀，复制的 JAR 作为附加文件打包。布局操作不会更改源文件或系统剪贴板。JRE 只能整体移动和改名，在「更多」中点「展开运行时」可查看只读内容。

### 文件夹打包

在顶部切换到「文件夹打包」，在「文件夹配置」页指定可独立运行的源文件夹和其中的主 EXE，核对自动读取的名称、版本、发布者和图标。在右侧将输出位置设在源文件夹之外。需要调整安装行为时，点击左侧独立的「安装选项」。

程序保留相对路径和空目录，将 MSI 嵌入安装 EXE。分发时只需该 EXE。此模式不会为源程序补装 Java、DLL 或其他依赖。请先确保源程序已备齐运行文件。

### 安装选项

两种打包模式分别保存自己的开关和目录。点击开关或同一行的文字即可切换。鼠标停在灰色开关上会显示禁用原因。

- **App Image** 只生成应用目录，可选择启动时显示控制台。其余开关置灰，保留原值，生成目录时会忽略这些设置。
- **MSI 与 EXE** 可分别设置桌面快捷方式、开始菜单快捷方式、登录 Windows 后自动启动、仅为当前用户安装、允许更改安装目录和预设安装目录。自启动默认关闭，开启后安装程序会在 Windows [启动文件夹](https://learn.microsoft.com/en-us/windows/win32/msi/startupfolder)创建快捷方式。
- **EXE** 还可在安装完成页提供启动按钮，由用户决定是否立即运行。文件夹打包固定生成 EXE，沿用源程序的控制台行为。

默认安装目录为 `%ProgramFiles%\应用名称`，仅为当前用户安装时为 `%LOCALAPPDATA%\应用名称`。开启「预设安装目录」后，输入 `Gold\MyApp` 可在相应根目录下安装，也可指定目标电脑的完整路径，如 `D:\Apps\MyApp`。下方会预览默认目录。若允许用户在安装时更改目录，用户的选择优先。

### 结果和配置

- App Image 写入 `输出目录/应用名称/`，安装包按 `应用名称-版本号.msi` 或 `应用名称-版本号.exe` 命名。若同名结果已存在，请更换版本号、名称或输出位置。任务只清理自己的暂存区。
- 点击左下角「方案设置 → 保存方案」，或在打包页和方案设置页按 Ctrl+S 保存当前方案。在「设置」页按 Ctrl+S 则保存全局设置。默认的 `config/profiles/` 存放项目方案，`config/templates/` 存放布局模板。`config/application.json` 记录语言、主题、工具路径和最近方案。用源码运行时这些文件位于项目根目录下。
- `logs/application/` 保存启动日志，`logs/packaging/` 按任务保存日志。清空界面显示会保留日志文件。第一版不自动删除历史日志，可在关闭程序后自行归档或清理。
- 升级时请将新版解压到新目录，备份并迁移原 `config/`，再核对工具、源文件与输出的绝对路径。不要把含本机路径和日志的已使用目录作为干净的发行包分发。

### 运行模式与组件位置

程序自动识别运行模式。在「设置 → 组件位置与检查」可以查看当前模式和根目录。

| 启动方式 | 运行模式 | 配置、日志和相对组件路径的根目录 |
| --- | --- | --- |
| 在 IDEA 运行或调试 `AppMain` | 调试模式 | 源码项目根目录。若将编译输出放在项目之外，请将工作目录设为项目根目录 |
| 双击发行版的 `JPackage.exe` | 发布模式 | 主 EXE 所在目录。更改快捷方式的起始位置或将发行包放在源码目录内都不会改变它 |

`lib/JPackage.jar` 供主启动器内部使用。直接运行 GUI 的 JAR 会提示使用 IDE 或 EXE 并退出。仍可正常导入和打包其他应用的 JAR。

打包引擎和 WiX 默认位于 `tools/jpackage` 和 `tools/wix`。调整布局时可分别填写目录，或点「浏览」选择，然后点「保存设置」。点击「验证引擎与 WiX」即可检查版本。引擎目录应直接包含 `JPackage.exe` 与 `lib/`，后者包含 `jpackage_engine.jar`、`jpackage_main.dll` 和 `jpackage_ex.dll`。WiX 目录应直接包含 `wix.exe`、`extensions/`、`dotnet/` 和协议等文件。只选择可信组件。

调试时引擎直接使用 IDEA 或命令行启动 `AppMain` 的 `java.home`。发布时引擎固定使用软件根目录下的 `jre/`，移动引擎文件夹不会改变运行时位置。旧配置里的 `engineJdk` 会被忽略，并在下次保存设置时移除。右侧「构建环境」保留打包引擎和目标 Java 的检查。

引擎和 WiX 的目录分别保存在 `config/application.json` 的 `engineDirectory` 和 `wixDirectory` 中，旧配置缺少对应字段或留空时使用默认值。浏览根目录内的文件夹会保存相对路径，便于整包移动。外部目录可用绝对路径，换机器后请重新核对。组件位置由当前软件管理，切换打包方案不会覆盖它们。

## 开发与构建

以 Windows x64、PowerShell 7、JDK 25 和 Maven 3.9.12 为例。下列命令从仓库根目录运行，JDK 路径按本机安装位置填写。

```powershell
$env:JAVA_HOME = 'E:\Program\Java\JDK25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn.cmd -version
mvn.cmd -B -ntp package
& "$env:JAVA_HOME\bin\java.exe" --enable-native-access=ALL-UNNAMED -cp "target/classes;target/*" gold.debug.packager.AppMain
```

`package` 会执行测试，将 GUI 和依赖放到 `target/`。命令行调试时请保持 `target/classes` 在类路径首位。只运行测试可用 `mvn.cmd test`。配置不依赖 `target/`，但 `mvn clean` 会清理该目录内的其他产物，包括本地 IDEA Artifact 样例和 WiX 原始下载包。

在 IntelliJ IDEA 中打开根 `pom.xml`，重新加载 Maven 项目。项目 SDK、语言级别、编译目标均为 25，Maven 导入和运行使用项目 JDK。其他机器上需注册名为 `25` 的本机 JDK。运行时选择项目自带的 [AppMain 配置](.run/AppMain.run.xml)，入口为 `gold.debug.packager.AppMain`。IDEA 的 JAR Artifact 使用 `lib/` 子目录，Maven 生成的 JAR 使用同级依赖。

项目运行配置和便携版启动器使用 `--enable-native-access=ALL-UNNAMED` 允许 FlatLaf 加载原生库。Maven 和 IDEA 生成的内部 JAR 在 [JAR 清单](https://docs.oracle.com/en/java/javase/25/docs/specs/jar/jar.html#main-attributes)中声明同一选项。用其他配置直接运行主类时，如果未提供原生访问权限，程序默认使用 [FlatLaf 的纯 Java 模式](https://www.formdev.com/flatlaf/system-properties/)，依赖原生库的特性会停用。

### 维护中英文文本

Java 代码使用英文键，例如 `text("nav.settings")`。在 [英文基础表](src/gui/main/resources/gold/debug/packager/language/messages/Messages.properties) 和 [简体中文表](src/gui/main/resources/gold/debug/packager/language/messages/Messages_zh_CN.properties) 中维护相同的键。两份文件都用 UTF-8 保存。

- 动态消息按完整句子翻译，例如 `text("profile.saved", "path", file)`。两种语言可以调整 `{path}` 等具名占位符的顺序。[MessageCatalog](src/gui/main/java/gold/debug/packager/language/MessageCatalog.java) 只替换原始模板中的占位符，路径和参数按字面值插入。
- 全局设置使用 `language`（`zh-CN`、`en`）和 `theme`（`system`、`light`、`dark`）。程序兼容旧配置中的中文主题名。发行脚本不写入构建机器的语言偏好。
- GUI 与 JPackage 引擎共用资源表。修改文本后运行 `mvn.cmd -B -ntp package` 和 `./src/engine/jpackage/build.ps1`，也可以通过下方完整发行命令一次重建。测试会检查缺失或重复的键、占位符是否一致、切换与保存语言以及旧配置的读取。

### 打包工具与发行版

GUI 位于 `src/gui/`。两个引擎分别提供独立的构建脚本，[统一入口](src/engine/build.ps1)默认先构建 JPackage，再准备 WiX。已有可用的 `tools/` 时可直接调试 GUI。改动共享的 `Wix.java` 后要同时重建 GUI 和 JPackage 引擎。

JPackage 按源码来源分目录。[main](src/engine/jpackage/main) 保留 OpenJDK 的 `share/`、`windows/` 及对原文件的修改。[ex](src/engine/jpackage/ex) 存放新增的 Java、C++、头文件和资源。两部分的 Java 引擎类编入同一个 JAR。原生 JNI 实现分别生成 `jpackage_main.dll` 和 `jpackage_ex.dll`，启动器单独编译。需要核对上游文件时，可联网运行 [verify-upstream.ps1](src/engine/jpackage/verify-upstream.ps1)，普通构建无需执行。

| 入口 | 工作内容 | 输出 |
| --- | --- | --- |
| [jpackage/build.ps1](src/engine/jpackage/build.ps1) | 编译独立的 `jpackage_engine.jar`、两个原生 DLL 和 Windows 启动器 | `tools/jpackage/`、`target/engine/` |
| [wix/build.ps1](src/engine/wix/build.ps1) | 校验并装配 WiX 7.0.1 官方预编译包和私有运行库 | `tools/wix/` |

- 原生构建需要 Visual Studio Build Tools 的 MSVC x64 和 Windows SDK。脚本自动查找 `vcvars64.bat`，也可传入 `-VcVars`。
- `src/engine/wix/` 预留给 WiX 源码，当前不拉取源码。准备工具需要 Windows 自带的 `tar.exe` 和本机 .NET 8 x64 运行库。统一入口和 WiX 独立入口均支持 `-PackageDir`、`-Dotnet`、`-Runtime`、`-Offline`。四个缓存文件和默认版本见 [WiX 构建说明](src/engine/wix/README.md)。原命令 `./src/engine/prepare-wix.ps1` 仍可使用。
- 引擎通过 `--java-home` 接收 Java 25 的绝对路径，独立运行 `jpackage_engine.jar`，从自身 `lib/` 加载两个 DLL。Java 部分只使用 `java.base` 和 `java.xml`。发布脚本用标准 JDK 模块生成 GUI 和引擎共用的 JRE 25，检查其中不含 `jdk.jpackage`、`jdk.jlink` 等工具模块，再用它验证引擎。

```powershell
# 统一构建两个引擎。已有 WiX 缓存时可追加 -Offline
./src/engine/build.ps1

# 也可按需单独构建其中一个
./src/engine/jpackage/build.ps1
./src/engine/wix/build.ps1

# 检查 JPackage 引擎
./tools/jpackage/JPackage.exe --java-home $env:JAVA_HOME --version

# 完整构建会执行 Maven 测试、重建引擎、裁剪 JRE、写入默认配置并生成 ZIP
./src/engine/release.ps1 -Output dist-next
```

统一入口可加 `-SkipWix` 仅构建 JPackage。统一入口和 JPackage 独立入口也支持 `-JavaOnly` 或 `-NativeOnly`，两者互斥，均跳过 WiX。仅编译 Java 前需已有原生启动器。仅编译原生部分后，再运行 `-JavaOnly` 将新启动器写入引擎 JAR。

升级旧版时请完整重建 GUI 和引擎，同步更新引擎 EXE 及其 `lib/` 下的三个文件。独立使用引擎时请将 `jpackage_engine.jar`、`jpackage_main.dll` 和 `jpackage_ex.dll` 放在同一目录。可直接用随包 JRE 验证 `./dist/JPackage/jre/bin/java.exe -jar ./tools/jpackage/lib/jpackage_engine.jar --version`。用完整 JDK 时建议通过引擎 EXE 启动，它会限制系统模块，避免加载 JDK 自带的同名类。生成 MSI 或 EXE 时仍需 WiX。

发行脚本默认复用并检查 `tools/wix/`，缺少 `wix.exe` 时调用统一入口准备 WiX。追加 `-Offline` 时，Maven 和 WiX 均只使用本地文件。只有 GUI、依赖和两个引擎均已准备好时才使用 `-AssembleOnly`。未指定 `-Output` 时使用 `dist/`。为保护已保存的设置和方案，若目标发行目录或 ZIP 已存在，脚本会停止。

### 二次发布时调整组件目录

从仓库的 `tools/` 读取原始组件，使用以下参数指定它们在发行包内的位置。两个目录可以位于不同层级，需使用互不包含的相对路径。脚本会将路径写入发行包的默认设置。省略参数可沿用原有结构。

```powershell
./src/engine/release.ps1 -Output dist-custom `
    -EngineDirectory 'components/Java 引擎' -WixDirectory '安装组件/构建工具/WiX 7'
```

已有发行包也可整体移动这两个组件目录，再从主 EXE 进入设置修改位置。迁移旧版配置时，请保留新版发行包的组件路径。

### Windows 集成验证

先完成一次完整构建，将示例路径换为本机对应版本的运行时和 JDK，使用未占用的验证目录。Java 9 参数指向已有 JRE，其他示例参数指向完整 JDK。

验证 EXE 时优先选择较短的输出目录。WiX Burn 会在中间目录下追加 WiX 扩展的标识符和资源路径。若出现 `0x80070003`，且日志中的 `HyperlinkTheme.xml` 路径过长，可缩短输出目录后重试。

Maven 测试生成一个带父 POM、默认 Profile、模块依赖和外部运行时依赖的临时项目，验证缺失提示、按需构建、重新解析、布局复用与应用启动。此项仅生成 App Image。

```powershell
& "$env:JAVA_HOME\bin\java.exe" --enable-native-access=ALL-UNNAMED -cp "target/classes;target/*" `
    src/engine/test/MavenSmoke.java target/acceptance-maven-1 $env:JAVA_HOME (Get-Command mvn.cmd).Source
```

下列安装包测试需要运行 WiX 7。**只有在阅读并接受随包协议后才执行这组命令**。`--accept-wix-eula=wix7` 和 `-AcceptWix7Eula` 分别只授权本次构建和检查命令。

```powershell
& "$env:JAVA_HOME\bin\java.exe" --enable-native-access=ALL-UNNAMED -cp "target/classes;target/*" `
    src/engine/test/Smoke.java target/acceptance-1 --accept-wix-eula=wix7 `
    "9=C:/Java/jre9" "17=C:/Java/jdk17" "21=C:/Java/jdk21" "25=$env:JAVA_HOME"
if ($LASTEXITCODE) { throw 'Smoke failed' }
./src/engine/test/Inspect.ps1 -Samples target/acceptance-1 -Output target/inspection-1 -AcceptWix7Eula
```

上面的命令验证独立 CFG。验证嵌入模式时，在 `--accept-wix-eula=wix7` 和第一个 Java 版本参数之间加上 `--embed-config`，为构建及解包检查换用新的目录。`Smoke.java` 还会在应用迁移后修改或补放同名 CFG，检查仅独立模式读取改动。

可用 `--portable` 单独验证发布模式。先在开发机用 JDK 25 编译测试入口，复用上一次测试生成的样例 JAR 和 Java 17、25 运行时。以下命令从仓库根目录运行，要求上面的开发测试包含 Java 17。编译测试入口后，打包过程仅调用发行版自带的工具和 JRE。

```powershell
$pkg = (Resolve-Path 'dist/JPackage').Path
$samples = (Resolve-Path 'target/acceptance-1').Path
$runtime = (Resolve-Path "$samples/Java 17/迁移后 Demo17/core/java/runtime").Path
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp "$pkg/lib/*" -d target/portable-test src/engine/test/Smoke.java
if ($LASTEXITCODE) { throw 'Test compilation failed' }
& "$pkg/jre/bin/java.exe" --enable-native-access=ALL-UNNAMED "-Djpackage.home=$pkg" `
    -cp "target/portable-test;$pkg/lib/*" Smoke target/portable-1 --accept-wix-eula=wix7 `
    --portable $samples "17=$runtime"
if ($LASTEXITCODE) { throw 'Portable test failed' }
./src/engine/test/Inspect.ps1 -Samples target/portable-1 -Output target/inspection-portable-1 `
    -WixDirectory "$pkg/tools/wix" -AcceptWix7Eula
```

`MavenSmoke.java` 和 `Smoke.java` 读取当前根目录下的组件设置。测试自定义发行包时，可将上面相应命令中的 `-cp "target/classes;target/*"` 换为 `"-Djpackage.home=$pkg" -cp "$pkg/lib/*"`，其中 `$pkg` 为发行包根目录的绝对路径。运行 `Inspect.ps1` 时配套传入 `-WixDirectory "$pkg/安装组件/构建工具/WiX 7"`。

`Smoke.java` 构建示例与外部依赖，移动应用目录后执行启动器，并检查安装包生成和暂存清理。`Inspect.ps1` 解出 Burn 载荷和 MSI 文件，核对快捷方式、目录和文件内容，再运行重建的 Java 应用。两者均不执行系统安装或卸载。完整验收范围见[设计与验收记录](docs/File.md)，引擎上游及改动见[来源说明](src/engine/jpackage/UPSTREAM.md)，后续功能见[路线图](docs/Roadmap.md)。
