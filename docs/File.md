# JPackage Windows 版设计与发布规范

本文记录第一版的功能范围、设计决策和验收情况。Windows x64 首版使用版本号 `1.0.0`。启动、构建与复测步骤见[使用说明](../README.md)，本机验证范围和剩余事项见第 10 节。

第一版按本文范围开发和验收。新增建议单独收录在[后续功能清单](Roadmap.md)中。

## 1. 产品范围

首版面向 Windows x64，以免安装 ZIP 发布。用户解压后双击根目录的 `JPackage.exe`，程序使用随包提供的 JRE 25 直接打开主界面。顶部可切换两种打包模式。

| 模式 | 定位与输入 | 输出 |
| --- | --- | --- |
| Java 打包 | 主功能。导入 Maven 项目、JAR 或 IntelliJ IDEA 构建产物，也可手动配置。自动整理依赖、选择目标运行时（Java 9 及以上版本）、编辑应用目录布局 | App Image 应用目录、MSI 安装包或 EXE 安装程序 |
| 文件夹打包 | 附加功能。选择一个已可运行的 Windows 程序目录，保留原有文件结构，配置少量安装选项 | 单个可离线安装的 EXE 文件 |

WiX 在后台生成安装包。用户无需编写 XML，首版不提供通用 WiX 工程编辑器或安装向导设计器。

整个项目使用一个 Git 仓库。新版重新编写 Java 界面和打包流程，旧版只用于核对功能，不保留平行的旧版实现或 `legacy` 目录。需要回溯时使用 Git 历史。

第一版采用 Java 25、Maven、Swing、FlatLaf 和 Gson，配置文件使用 JSON。定制引擎以官方 OpenJDK 25U 的 `jdk.jpackage` 为基础，Windows 原生部分使用 C/C++，通过 MSVC x64 构建。

## 2. 开发目录

所有项目源码均位于 `src/` 下，分为 `gui` 和 `engine` 两部分。根目录使用一份 `pom.xml` 管理 Java 构建。

```text
Jpackage/
├── .gitignore                            统一管理 Git 忽略规则
├── pom.xml
├── README.md
├── config/                               本地调试配置、方案和布局模板
├── docs/
│   ├── File.md                           第一版设计与发布规范
│   └── Roadmap.md                        后续功能清单
├── src/
│   ├── gui/
│   │   ├── main/
│   │   │   ├── java/gold/debug/packager/
│   │   │   │   ├── AppMain.java          Java 应用入口
│   │   │   │   ├── ui/                   窗口、页面与通用组件
│   │   │   │   ├── config/               运行模式、组件定位、全局设置与方案读写
│   │   │   │   ├── language/             语言选择、资源查找与消息参数替换
│   │   │   │   ├── model/                应用信息、输出目录树、打包计划与结果
│   │   │   │   ├── service/              项目导入、依赖解析、运行时准备与任务管理
│   │   │   │   ├── engine/               调用引擎、传递参数与读取输出
│   │   │   │   └── util/                 通用工具
│   │   │   └── resources/
│   │   │       ├── gold/debug/packager/language/messages/
│   │   │       │   ├── Messages.properties         英文基础文本
│   │   │       │   └── Messages_zh_CN.properties   简体中文映射
│   │   │       ├── icons/
│   │   │       └── META-INF/              IDEA Artifact 清单
│   │   └── test/
│   │       ├── java/
│   │       └── resources/                独立的预期值与多语言文件名样例
│   └── engine/
│       ├── jpackage/
│       │   ├── main/                     OpenJDK 原版文件及其修改
│       │   │   ├── share/                公共 Java 类、原生代码和资源
│       │   │   └── windows/              Windows 平台实现
│       │   ├── ex/                       项目新增源码及资源
│       │   │   ├── java/                 引擎入口、平台适配、默认配置生成器
│       │   │   ├── native/               桌面与命令行入口、CFG 写入 JNI
│       │   │   └── resources/            JAR 清单和服务注册
│       │   ├── build.ps1                 构建原生入口、独立 JAR 和 DLL
│       │   ├── verify-upstream.ps1       按需联网核对 OpenJDK 文件
│       │   ├── LICENSE
│       │   ├── ADDITIONAL_LICENSE_INFO
│       │   ├── ASSEMBLY_EXCEPTION
│       │   └── UPSTREAM.md               官方源码版本和改动记录
│       ├── wix/                          WiX 源码预留目录
│       │   ├── build.ps1                 准备预编译工具、扩展及私有运行库
│       │   └── README.md                 版本、缓存和独立构建说明
│       ├── licenses/                     发行版第三方许可与声明
│       ├── test/                         两个引擎的集成测试
│       ├── build.ps1                     统一构建入口
│       ├── prepare-wix.ps1               兼容原有 WiX 准备命令
│       └── release.ps1                   生成便携目录和 ZIP
├── tools/
│   ├── jpackage/                         已构建的引擎及其运行依赖
│   └── wix/                              项目内置 WiX 及扩展
├── target/                               构建输出及缓存
│   ├── classes/
│   ├── test-classes/
│   ├── engine/
│   ├── wix-7.0.1/
│   └── JPackage.jar
└── dist/                                 正式发布目录
```

根目录的 `config/` 和 `dist/` 各用一个空的 `.gitkeep` 文件保留目录结构。根目录的 `.gitignore` 统一忽略这两个目录下的其他内容、`target/`、`logs/`、`tools/` 以及 IDEA 的本地工作区文件。发行脚本会单独生成发行包内的默认配置。

GUI 内的 `gold.debug.packager.engine` 包负责调用外部进程。两个引擎分别位于 `src/engine/jpackage/` 和 `src/engine/wix/`，通过命令行参数、标准输出、错误输出和退出码与 GUI 协作。共用的 WiX 调用代码 `Wix.java` 随 GUI 和独立引擎分别编译。

在 `pom.xml` 中指定 `src/gui/main/java`、`src/gui/main/resources`、`src/gui/test/java` 和 `src/gui/test/resources`。GUI 编译产物按 Maven 规则写入 `target/`，JPackage 的中间文件和桌面启动器写入 `target/engine/`。

[统一构建脚本](../src/engine/build.ps1)依次调用 [JPackage 独立脚本](../src/engine/jpackage/build.ps1)和 [WiX 独立脚本](../src/engine/wix/build.ps1)，分别装配到 `tools/jpackage/` 和 `tools/wix/`。两个脚本也可单独运行。完整发布由 [release.ps1](../src/engine/release.ps1) 执行，默认复用已有 WiX 并在装配发行包时校验组件。独立构建、离线模式和增量参数见[使用说明](../README.md)。

## 3. 启动与打包流程

默认发行包中有两个同名的 EXE，分别承担不同职责。

| 相对发行包根目录的路径 | 职责 |
| --- | --- |
| `JPackage.exe` | 启动桌面程序，定位内置 JRE 和应用 JAR，启动失败时显示图形化错误提示 |
| `tools/jpackage/JPackage.exe` | 接收 Java 应用的打包参数和目录布局，生成应用目录，按输出格式调用 WiX |

主启动器根据自身所在目录定位 `jre/` 和 `lib/`，启动 Java 界面并加载 `config/`。即使没有安装外部 JDK，用户也应能启动软件、编辑并保存方案。按所选任务检查需要的工具。

桌面程序在读写配置和日志前自动识别运行模式，独立于界面中的「Java 打包」和「文件夹打包」选择。

| 运行模式 | 识别方式 | 软件根目录 |
| --- | --- | --- |
| 调试模式 | IDE 或命令行直接加载编译后的类目录 | 从类目录向上查找同时包含根 `pom.xml` 和 GUI 入口 `AppMain.java` 的项目。外部编译输出可从工作目录查找项目，或用 `-Djpackage.home` 显式指定绝对目录 |
| 发布模式 | 定制 EXE 为内置 JVM 传入 `jpackage.home`，GUI 加载自该目录下的程序包。使用 jpackage 启动器二次发布时优先读取 `jpackage.app-path` | 主 EXE 所在目录，不受当前工作目录、进程名或上级源码目录影响 |

独立运行 GUI 的 JAR 不受支持。缺少启动器信息时，直接运行 JAR 会提示使用 IDE 或 EXE，并在创建配置和日志前退出。GUI 的内部 JAR 仍随启动器分发。打包输入中的 JAR 不受此限制。

### 3.1 Java 打包

1. 导入项目，识别启动模块、主 JAR、主类和运行时依赖，生成可编辑的初始目录树。
2. 选择目标 Java 版本及运行时来源，调整布局，设置应用信息、图标、输出位置和安装选项。
3. 检查依赖、版本与路径，生成打包计划。命令预览和实际执行共用这份计划，包括暂存目录、主 JAR、依赖相对路径及图标路径。
4. 通过 `ProcessBuilder` 调用当前设置指定的定制引擎。引擎按目录树生成应用并配置启动路径，禁止回退到系统自带的 `jpackage.exe`。
5. App Image 模式直接交付应用目录，跳过 WiX 和安装器选项。MSI 模式调用内置 WiX。EXE 模式先生成 MSI，再由定制引擎封装成安装程序。

### 3.2 文件夹打包

「文件夹配置」只包含源文件夹、主 EXE 和应用信息。程序尝试从主 EXE 的文件属性读取软件名称、版本、发布者及图标，允许手动补充或覆盖。输出目录在右侧设置，安装行为在左侧独立的「安装选项」页设置。

程序递归收集文件及子目录，保留原有相对路径，自动生成 WiX 配置，直接调用内置 WiX 生成包含安装文件的 MSI，再通过 [WiX Burn](https://docs.firegiant.com/wix/schema/wxs/bundle/) 将其嵌入单个安装 EXE。只向用户交付该 EXE，无需另发 MSI 或源文件夹。安装时释放文件并提供卸载入口。

该模式适用于已编译且依赖齐备的程序，不执行 Java 项目解析、JRE 裁剪或定制 JPackage。软件本身仍使用随包附带的 JRE 运行。

两种模式均将结果写入用户指定的输出目录，显示执行进度、日志和退出结果。任务结束后只清理本次任务创建的临时文件。

## 4. Java 项目导入与依赖解析

所有导入方式都生成同一份应用文件清单，记录启动入口、文件角色、原始路径和计划输出路径。用户可以核对、补充和移除依赖，无需手动把每个 JAR 复制到同一个目录。

### 4.1 Maven 项目

优先支持从项目根目录的 `pom.xml` 导入单模块和多模块项目。

1. 利用 Maven 的[多模块构建机制](https://maven.apache.org/guides/mini/guide-multiple-modules.html)收集模块，结合 [effective POM](https://maven.apache.org/plugins/maven-help-plugin/effective-pom-mojo.html) 解析父项目继承、属性、激活的 Profile、依赖版本和实际构建输出配置。
2. 识别可执行模块。存在多个入口时，由用户指定本次打包的启动模块和主类。
3. 从启动模块出发解析依赖关系。根据实际构建配置定位所需模块的产物，避免按模块名猜测 JAR 路径或打入无关模块。第三方 JAR 从 Maven 配置的本地仓库定位。
4. 通过 `dependency:tree` 核对直接及传递依赖，结合 [dependency:build-classpath](https://maven.apache.org/plugins/maven-dependency-plugin/build-classpath-mojo.html) 的运行时范围获取文件路径。默认收集 `compile` 和 `runtime` 依赖，排除 `test` 和 `provided`，并允许手动补充。
5. 未找到模块产物或依赖时，列出缺失项及来源，提供按需执行 Maven `package` 或重新解析的入口。已有产物可直接导入。

例如，聚合项目含 `desktop`、`common`、`service` 和 `database` 四个模块。选定 `desktop` 后，只收集它的主 JAR、实际依赖的模块 JAR 和外部运行时依赖。重新构建时刷新文件来源及版本，尽量复用用户保存的目录布局，提示需要重新匹配的项目。

### 4.2 JAR 清单与 IntelliJ IDEA

| 导入方式 | 解析规则 |
| --- | --- |
| 主 JAR 或清单文件 | 直接读取 JAR 内的 `META-INF/MANIFEST.MF`。通过 `Main-Class` 获取启动类，按 [JAR 文件规范](https://docs.oracle.com/en/java/javase/25/docs/specs/jar/jar.html)处理 `Class-Path` 的续行和相对路径。以包含清单的 JAR 所在位置为基准，单独导入清单时需确定主 JAR 的位置 |
| IntelliJ IDEA 构建产物 | 优先识别已生成的主 JAR 和相邻依赖目录。可进一步读取 `.idea/artifacts/*.xml`，解析输出目录、归档文件名、模块输出、库引用和目录结构。Artifact 配置用于补充清单信息，实际文件仍需核对 |
| 手动配置 | 直接选择主 JAR、填写主类并添加依赖。清单未声明 `Class-Path` 时，不能据此认定项目没有外部依赖 |

例如，`target/jar/Jpackage.jar` 的清单声明 `lib/gson-2.13.2.jar` 时，源文件应从 `target/jar/lib/gson-2.13.2.jar` 读取。用户可以在目录树中为它选择其他输出位置。

## 5. Java 版本与运行时

### 5.1 工具环境和目标环境

| 环境 | 用途 | 来源 |
| --- | --- | --- |
| 开发 JDK | 编译 Java 源码、构建引擎、制作发行版 JRE | 开发机安装的 JDK 25 |
| 软件内置 JRE | 运行 GUI 和打包引擎，负责配置、依赖分析及任务调度 | 发布时用 JDK 25 的 [jlink](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jlink.html) 生成，放在 `dist/JPackage/jre/` |
| 引擎执行环境 | 运行基于 OpenJDK 25U 定制的打包引擎 | 调试时直接使用 IDEA 或命令行启动 GUI 的 `java.home`，发布时固定使用软件根目录下的 `jre/`。无需配置 JDK 路径，也不受旧设置 `engineJdk` 影响 |
| Maven 编译环境 | 解析及构建 Maven 项目 | 依次检查方案中的目标 Java 目录、`JAVA_HOME`、当前进程的 Java 目录，使用首个包含 `java.exe` 和 `javac.exe` 的 JDK |
| 目标应用运行时 | 随用户打包的应用分发，决定该应用使用哪个 Java 版本 | 在每个打包方案中单独选择目标 JDK 或已有 JRE |

### 5.2 目标版本选择与兼容性检查

**首版仅支持 Java 9 及以上版本作为目标应用运行时。** 该下限适用于生成运行时和直接选用已有运行时两种方式。工具自身仍使用 Java 25。例如，用户可以为兼容 Java 17 的应用准备 Java 17 运行时。

用户在运行环境页面选择目标 Java 版本、对应 JDK 或 JRE 路径、运行时生成方式和输出目录名称。生成运行时时使用对应版本 JDK 的 `jlink`，支持自动分析所需模块和手动选择模块。若所选 JDK 或已有运行时低于 Java 9，应提示版本要求并停止本次打包。

完整运行环境与裁剪运行环境都在生成输出目录之前准备。定制引擎可通过 [`--runtime-image`](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html) 接收预先准备好的运行时。选择较低版本不会自动降低已编译 JAR 的字节码版本。

打包前检查主程序及所需依赖在目标版本下使用的类文件，遇到不兼容项时指出具体 JAR、所需版本和当前选择，提示更换运行时或重新编译。例如，主类字节码版本 65 对应 Java 21，不能使用 Java 17 启动。通过字节码检查后仍需验证实际启动和运行时依赖。

## 6. 可视化输出目录编辑器

定制 JPackage 的重点是调整**目标应用内部的目录布局**。用户选择的输出位置决定安装包或应用目录存放在哪里，目录树决定生成的应用内部如何组织文件。编辑器不改变本工具在 `dist/` 下的发行结构。

### 6.1 编辑操作

- 从官方默认布局或已保存的布局模板开始。树中展示启动 EXE、主 JAR、依赖、独立 CFG、运行时和附加资源。
- 标题右侧的「CFG」提供「独立文件」与「嵌入启动 EXE」两种方式。默认选择独立文件，可在目录树中改名、移动，发布后仍可编辑。嵌入时隐藏该节点及因此空出的隐式目录，详情和命令预览标明目标启动器。切换可撤销、重做。切回独立模式会恢复原路径，遇到冲突时保留当前布局并提示用户。
- 目录树用缩进、连接线和文件夹图标标明层级。根目录不画横线，连接线在展开和折叠箭头周围留白。节点名称靠左，启动程序、主 JAR、运行环境等用途说明在每行最右侧对齐。长名称按可用空间省略，悬停显示完整相对路径。选中节点时下方展示输出路径及启动器引用。
- 单行工具栏只显示图标。左端的加号和下拉箭头打开「新建」菜单，可创建多级目录或添加外部文件和目录。省略号打开「更多」菜单，可移动到指定目录、展开运行时、保存和载入布局模板、恢复默认布局。悬停时显示功能名称和快捷键。目录树的右键菜单与工具栏共用操作，按所选节点启用或禁用。
- 支持拖动、双击或 F2 重命名、Delete 移除、Ctrl+Z 撤销和 Ctrl+Y 重做。在树中使用 Ctrl+X 剪切、Ctrl+C 复制、Ctrl+V 粘贴，Esc 取消。剪贴内容仅在当前布局中有效。剪切在成功粘贴后生效，遇到同名节点保留原布局。复制同名项自动追加「副本」后缀。
- 启动器、启动配置和运行时各保留一份。普通资源和有来源的 JAR 可以复制，复制的 JAR 作为附加文件，不重复加入类路径。
- 校验 Windows 名称、同级重名、目录循环和越出应用根目录的路径。所有编辑只改变输出计划，不移动或改写原项目、Maven 本地仓库、原始 JAR 或所选 JRE 中的文件。

### 6.2 JRE 保护规则

**JRE 根目录可以改名并整体移动到应用内任意合法层级，内部内容严格只读。** 允许展开查看，禁止添加、删除、替换、移动或重命名内部文件及子目录，也禁止把其他节点拖入 JRE。切换 Java 版本或调整模块选择时，重新生成或选择整个运行时，保持其生成时的结构和文件内容。

例如，使用独立 CFG 时可将默认的 `runtime/` 改为 `core/java/jre21/`，将主 JAR、依赖和启动配置调整为以下布局。

```text
MyApplication/
├── MyApplication.exe
├── core/
│   ├── java/
│   │   └── jre21/                     整体移动，内部只读
│   └── lib/
│       ├── desktop.jar
│       ├── modules/
│       │   └── common.jar
│       └── dependencies/
│           └── gson.jar
├── config/
│   └── MyApplication.cfg
└── resources/
```

### 6.3 路径联动

用稳定的节点标识记录文件角色，将来源和输出相对路径分开保存。运行时即使改名或移动，仍然按原标识定位。每次修改布局后，按最终位置重新计算启动器到 JRE、启动配置、主 JAR 和类路径依赖的相对路径，并同步更新 WiX 安装文件布局和快捷方式目标。

独立模式按相对路径读取 `.cfg`。嵌入模式将配置写入应用启动 EXE，启动时直接从内存读取，不生成临时 CFG，也不接受同名外部文件覆盖。两种方式都使用 [AppLauncher.cpp](../src/engine/jpackage/main/share/native/applauncher/AppLauncher.cpp) 和 [CfgFile.cpp](../src/engine/jpackage/main/share/native/applauncher/CfgFile.cpp) 解析 `app.runtime`、主类、类路径和 JVM 参数。`$ROOTDIR` 指向启动器所在目录，`$APPDIR` 按保留的 CFG 相对路径计算。整个应用目录可一起迁移。

此选择适用于 Java App Image、MSI 和 EXE。嵌入后若要修改启动配置，需重新生成应用。JAR、运行时和附加资源仍然独立分发，JRE 内部的 `lib/jvm.cfg` 不受影响。文件夹打包按原样保留输入目录。

## 7. 定制引擎与 WiX

### 7.1 官方源码范围

JPackage 引擎上游源码取自 [OpenJDK 官方 jdk25u 仓库](https://github.com/openjdk/jdk25u) 的 `jdk-25.0.2+10` 标签。提交号、提取路径、许可证和本地修改见[上游记录](../src/engine/jpackage/UPSTREAM.md)。

| 官方仓库路径 | 处理方式 |
| --- | --- |
| `src/jdk.jpackage/share/` | 提取到 `src/engine/jpackage/main/share/`，保留公共 Java 代码、原生代码和资源 |
| `src/jdk.jpackage/windows/` | 提取到 `src/engine/jpackage/main/windows/`，保留 Windows 打包逻辑、模板、启动器及原生组件 |
| `test/jdk/tools/jpackage/` | 本版未复制上游测试。`src/engine/test/` 存放针对定制布局、Maven 导入和 Windows 安装包编写的集成测试 |
| `make/modules/jdk.jpackage/` | 参考模块构建规则，为独立引擎编写构建脚本 |

文件归属取决于来源。修改上游已有的 `.java`、`.cpp` 或 `.h` 时，保留在 `main/` 的原相对路径。新增的引擎文件放入 `ex/`。例如 `ex/native/libjpackage_ex/Layout.cpp` 负责把 CFG 路径和可选内容写入 EXE，`main/windows/native/applauncher/WinLauncher.cpp` 负责在应用启动时读取。两部分的 Java 引擎类合编为一个 JAR，JNI 库和各个 EXE 分别编译。

从项目根目录运行 [verify-upstream.ps1](../src/engine/jpackage/verify-upstream.ps1) 可核对固定版本的 238 个上游路径和三份许可文件，并列出有改动的文件。该检查需要联网，普通构建和离线发行均不依赖它。

保留官方包名、版权声明和必要的许可证文件。对 OpenJDK 的修改限定在 JPackage 范围内。仓库不引入完整 JDK 源码树、上游 Git 历史、HotSpot、编译器、其他 JDK 模块或 Linux、macOS、Unix 平台实现。发行时生成的 JRE 包含运行软件必需的 JVM，与源码仓库的裁剪范围分开管理。

定制引擎采用 EXE 命令行入口。`src/engine/jpackage/build.ps1` 参考官方的[启动器规则](https://github.com/openjdk/jdk25u/blob/405a5699ebd097464ed3fc9345414b0774a2edc9/make/modules/jdk.jpackage/Launcher.gmk)和[原生组件规则](https://github.com/openjdk/jdk25u/blob/405a5699ebd097464ed3fc9345414b0774a2edc9/make/modules/jdk.jpackage/Lib.gmk)，分别构建控制台和窗口启动器。引擎用 `--java-home` 指定的 Java 25 启动独立的 `jpackage_engine.jar`。引擎仅依赖 `java.base` 与 `java.xml`，通过服务注册加载 Windows 应用镜像生成器，从自身目录加载两个 JNI 库。主流程接收 `--runtime-image` 指定的目标运行时，再按 `--layout` 生成目标目录。启动器资源记录配置相对位置，传入 `--embed-config` 时还会写入 UTF-8 配置内容。安装包分支与文件夹打包共用 WiX 实现。

### 7.2 WiX 查找规则

第一版使用 [WiX 7.0.1 官方预编译包](https://github.com/wixtoolset/wix/releases/tag/v7.0.1)。`src/engine/wix/` 预留给后续源码开发，目前只包含[构建说明](../src/engine/wix/README.md)和独立构建脚本，不拉取或编译 WiX 源码。CLI、Burn、UI、Util、Bal 扩展保持同一版本，运行时使用私有 .NET 8 x64。完整下载包留在 `target/wix-7.0.1/`，发行目录仅装配工具实际所需的文件、运行库和许可信息。

根据[官方要求](https://docs.firegiant.com/wix/osmf/)，首次在本次运行中构建安装包时显示 WiX 7 协议。使用者明确同意后，相关命令才传入 `-acceptEula wix7`。取消即停止本次安装包构建。程序不会在本机登记同意，不会把同意状态存入方案或发行版，也不会办理缴费。生成 App Image 和编辑方案不需要接受该协议。

两种打包模式共用设置中指定的 WiX 目录，默认为 `tools/wix/`。生成 Java 安装包时，GUI 以 `--wix-home` 将解析后的绝对路径传给引擎。直接调用引擎且省略此参数时，沿用引擎同级的 `wix/`。文件夹打包直接使用设置中的 WiX，生成 App Image 无需 WiX。以绝对路径调用工具，检查可执行文件、版本、运行依赖及当前任务所需的扩展和模板，包括 Java 安装包使用的 Util、UI 扩展，以及文件夹打包所需的 Burn 组件。缺失或不兼容时明确报告路径和原因，不搜索全局 WiX，不修改系统 `PATH`。

对应的官方实现包括 [WixTool.java](https://github.com/openjdk/jdk25u/blob/405a5699ebd097464ed3fc9345414b0774a2edc9/src/jdk.jpackage/windows/classes/jdk/jpackage/internal/WixTool.java)、[WixPipeline.java](https://github.com/openjdk/jdk25u/blob/405a5699ebd097464ed3fc9345414b0774a2edc9/src/jdk.jpackage/windows/classes/jdk/jpackage/internal/WixPipeline.java) 和 [WixUiFragmentBuilder.java](https://github.com/openjdk/jdk25u/blob/405a5699ebd097464ed3fc9345414b0774a2edc9/src/jdk.jpackage/windows/classes/jdk/jpackage/internal/WixUiFragmentBuilder.java)。

## 8. 新版界面

启动后直接显示「Java 打包」的「入口与依赖」页，无需经过引导页或文件选择对话框。用户在页内选择 Maven 项目、JAR 文件或清单、IntelliJ IDEA 构建产物或手动配置。在顶部切换到「文件夹打包」后，左侧导航依次显示「文件夹配置」「安装选项」「打包日志」。

两种模式在本次运行中分别保留当前页面、输入、输出路径、布局编辑历史和日志。顶栏左侧显示当前方案名称，有修改时显示圆点，最右侧固定显示「Java 打包」和「文件夹打包」。

两种模式都采用左侧导航、中间编辑、右侧固定输出设置的布局。底部显示任务状态。右侧显示输出格式、输出目录、预计生成的文件或目录、构建环境检查结果和打包按钮。

| Java 打包页面 | 功能 |
| --- | --- |
| 入口与依赖 | 导入或刷新项目，选择启动模块和主 JAR，核对主类、模块依赖、第三方依赖及缺失文件 |
| 应用信息 | 编辑应用名称、版本号和发布者，选择并预览图标，按需转换为 ICO |
| 运行环境 | 选择目标 Java 版本和运行时来源，配置模块裁剪与 JVM 参数，查看兼容性检查结果 |
| 输出目录布局 | 编辑目标应用目录树，查看只读 JRE 和启动器引用，管理布局模板 |
| 安装选项 | 配置启动时是否显示控制台，以及快捷方式、启动行为、安装范围和安装目录。App Image 下仅控制台开关可用 |
| 命令预览 | 实时展示打包命令，支持参数检查和复制 |
| 打包日志 | 实时显示执行输出、错误原因、任务结果和生成位置 |

两种打包模式各有独立的「安装选项」页，使用圆形滑块开关。App Image 的提示显示在「安装选项」标题右侧，切换输出格式时各行位置保持不变。不适用的开关保持可见、置灰并保留原值。悬停显示原因，构建时忽略这些选项。控制台开关只用于 Java 打包。

- MSI 和 EXE 分别控制桌面、开始菜单和 Windows 启动文件夹的快捷方式。登录后自启动默认关闭。快捷方式指向实际主 EXE，工作目录为所在文件夹。仅 EXE 可在安装完成页提供启动按钮。
- 安装范围默认为所有用户，也可仅为当前用户安装。默认安装目录分别为 `%ProgramFiles%\应用名称` 和 `%LOCALAPPDATA%\应用名称`。预设目录可以是相应根目录下的相对路径，也可以是目标电脑上的盘符绝对路径。界面实时预览结果。能否在安装时更改目录由单独的开关控制。

左侧导航栏底部固定显示「方案设置」和「设置」，前者在上。两个页面都隐藏右侧的输出和打包操作，「返回打包」恢复原编辑页。Ctrl+S 在「设置」页保存全局设置，在「方案设置」和打包页保存当前方案。

「方案设置」显示当前方案名称、保存状态、打包模式和文件位置，提供新建、打开方案、另存为和保存方案。新建只重置当前模式，打开方案会定位到对应模式。替换或关闭有修改的方案前，程序逐一询问是否保存。

「设置」的外观部分可切换界面语言和颜色主题。主题支持跟随系统、浅色和深色。工具环境只需设置 Maven 路径。「组件位置与检查」显示只读的运行模式和根目录，可分别指定打包引擎与 WiX 目录，检查引擎、WiX 及扩展，查看当前 WiX 协议。

打包任务在后台执行，运行期间锁定编辑和模式切换，支持取消。打包前检查路径、依赖、版本和工具环境。全局设置和各个项目的打包方案分开保存，避免 Maven 清理构建产物时丢失配置。

### 8.1 语言与文本映射

- 调试模式和发布模式使用同一套简体中文与英文资源。首次启动或旧配置缺少语言时，系统显示语言为中文则选简体中文，其他情况选英文。界面语言选项始终显示「简体中文」和「English」。切换时立即刷新当前界面和标准对话框，保存选择，保留打包草稿、路径、撤销记录与已有日志。
- Java 源码以英文键引用文本。两份 UTF-8 资源按键映射，英文作为基础语言。完整消息使用具名参数，例如 `profile.saved` 引用 `{path}`。参数只替换一次，不再解析路径或文件名中的占位符。角色、导航和命令标题在显示时读取当前语言。
- GUI 将 `--language` 传给独立打包引擎。两端共用消息资源。切换语言只改变 JPackage 提供的提示，不翻译用户输入、第三方命令输出、许可原文或已有日志，不指定目标应用与安装器的界面语言。JVM 无法启动时，原生启动器使用编译进 EXE 的提示，按 Windows 显示语言选择。
- `config/application.json` 以 `language` 保存 `zh-CN` 或 `en`，以 `theme` 保存 `system`、`light` 或 `dark`。读取旧配置时兼容中文主题名称。发行包默认设置省略语言字段，以便在用户机器上首次选择。

## 9. 正式发布结构

`dist/JPackage/` 存放本打包工具的可运行发行版，内置 JRE 固定为 Java 25。切换目标应用的 Java 版本时，此目录不变。ZIP 与该目录并列，解压后保留一层 `JPackage/`。以下用 `1.0.0` 举例。

```text
dist/
├── JPackage/
│   ├── JPackage.exe                  GUI 主启动程序
│   ├── jre/                          从 JDK 25 提取的运行时
│   │   ├── bin/
│   │   ├── conf/
│   │   ├── legal/
│   │   ├── lib/
│   │   └── release
│   ├── lib/                          主程序及 Java 依赖
│   │   ├── JPackage.jar
│   │   ├── flatlaf-3.7.jar
│   │   ├── gson-2.13.2.jar
│   │   └── error_prone_annotations-2.41.0.jar
│   ├── config/
│   │   ├── application.json          全局设置
│   │   ├── templates/                布局模板
│   │   └── profiles/
│   │       └── default.json          默认打包方案
│   ├── tools/
│   │   ├── jpackage/
│   │   │   ├── JPackage.exe          定制打包引擎
│   │   │   └── lib/
│   │   │       ├── jpackage_engine.jar    Java 引擎和启动器资源
│   │   │       ├── jpackage_main.dll      OpenJDK 资源编辑及注册表访问
│   │   │       └── jpackage_ex.dll        自研 CFG 路径和内容写入
│   │   └── wix/
│   │       ├── wix.exe                WiX 7.0.1
│   │       ├── LICENSE.TXT
│   │       ├── OSMFEULA.txt           WiX 7 预编译版协议
│   │       ├── extensions/
│   │       ├── dotnet/                WiX 私有 .NET 8 运行库
│   │       └── ...                   WiX 运行依赖
│   ├── logs/
│   │   ├── application/              软件运行日志
│   │   └── packaging/                打包任务日志
│   └── licenses/                     第三方协议、版权与源码来源说明
└── JPackage-1.0.0-Windows-x64.zip
```

发布时从 `target/` 取主程序和依赖，从开发目录的 `tools/` 取引擎与 WiX，生成内置 JRE 并装配默认配置和许可证。发行包不包含完整 JDK、Maven、编译工具、项目源码、测试文件、IDE 配置、Git 历史、个人配置或历史日志。

二次发布可通过 `release.ps1` 的 `-EngineDirectory` 和 `-WixDirectory` 指定相对于发行包根目录的两个独立子目录。脚本从开发目录装配完整组件，并将自定义相对路径写入默认配置。

发行包内部的相对路径从对应 EXE 所在目录解析，不依赖启动时的工作目录。便携版将配置和日志保存在软件目录内，因此解压位置需要可写。缺少的配置和日志目录可在首次运行时创建。移动整个发行目录后，内部组件应仍能正常定位。

## 10. 首版验收

### 10.1 验收清单

- 选定 OpenJDK 25U 的 GA 标签、WiX 版本、扩展版本和分发所需文件。
- 验证主启动器加载内置 JRE 的方式、JRE 模块清单，以及定制引擎加载 Java 代码和原生组件的方式。
- 确定配置字段、日志保留策略及升级时保留用户配置的规则。
- 用多模块 Maven 项目、带外部依赖的 IDEA 产物和手动导入的 JAR，核对启动模块、主类和依赖清单。重新构建后检查保存的布局能否复用。
- 以 Java 9 验证最低支持版本，并选用 Java 17、21、25 作为代表版本，分别验证 App Image、MSI 和 EXE。检查低于 Java 9 的运行时能否被拦截、字节码不兼容提示、JRE 内部只读、深层目录改名和整目录迁移后的启动。
- 在没有全局 Java 和 WiX 的 Windows 环境验证 GUI 启动和文件夹打包。仅携带生成的单个 EXE，在离线环境检查安装、目录结构、快捷方式和卸载。

### 10.2 1.0.0 本地验证记录

以下结果来自 Windows x64 开发机。测试方法和命令见[使用说明](../README.md)。

| 检查项 | 本次结果 |
| --- | --- |
| 构建环境 | JDK 25.0.2、Maven 3.9.12、MSVC x64。IDEA 项目 SDK、语言级别和编译目标均为 25。已核对本机 SDK 注册，未在 IDEA 窗口内触发构建 |
| 构建与发布 | 84 项 Maven 测试分别在中英文 JVM 环境通过。在仅复制源码和 POM 的目录中使用已缓存的依赖重建成功。主程序及引擎 JAR 中的类文件均为版本 69 |
| 独立引擎 | 使用独立编译的 JAR 和两个 DLL。调试进程使用 JDK 25，发布进程使用随包 JRE 25。清空测试进程的 JAVA_HOME 并将 PATH 缩至 System32，使用已有 Java 17 运行时生成 App Image、MSI 和 EXE，另验证 Java 25 窗口启动器及文件夹 EXE。检查 DLL 加载路径、应用迁移启动及安装包解包启动。另用 JDK 17 和 Maven 验证发布模式下的多模块编译 |
| 安装选项 | 验证文件夹配置与安装选项分开显示、保存和恢复方案、跨格式保留开关值。用中英文分别检查 App Image 下 7 个禁用开关及 MSI 下安装后启动开关的悬停提示。核对 Java 25 与文件夹样例的安装路径和快捷方式。另为当前用户和所有用户分别生成关闭全部快捷方式的 EXE，解包确认均无快捷方式、无启动按钮，默认目录符合安装范围 |
| CFG 存放方式 | 在 Java 11、17、21、25 上分别验证独立与嵌入两种模式的 App Image 迁移启动、MSI 解包启动和 EXE 内嵌 MSI 解包启动。修改独立文件后参数生效，嵌入模式忽略同名外部文件。另验证窗口启动器和文件夹打包 |
| 引擎分目录构建 | 两个独立脚本、统一入口和原 WiX 准备命令均通过。使用源码、POM、四个 WiX 预编译包和本机 Maven 缓存，在没有预置 `tools/` 的目录中离线生成发行包。默认布局和自定义组件布局的 ZIP 均通过逐文件校验 |
| 运行模式与组件定位 | 用 IDEA 的运行参数和编译目录结构验证调试模式，从其他工作目录启动 EXE 验证发布模式。直接运行 JAR 返回退出码 2，未创建配置或日志。引擎和 WiX 分放在含中文、空格的不同层级，整体迁移后通过 Java 25 App Image、MSI、EXE 和文件夹 EXE 构建与解包启动检查 |
| 多语言 | 比对中英文资源表的 382 个键和具名参数，验证文件名按原文插入、旧主题读取、切换后文件对话框和布局工具提示更新、保留双模式草稿与历史日志、重启后沿用所选语言。最小窗口中依赖表和 JVM 参数编辑区保留可用高度。使用两种语言各构建一次 Java 25 App Image、MSI、EXE 以及文件夹 EXE，均通过迁移或解包启动验证 |
| 主界面 | 验证启动和新建直接显示编辑页，切换模式保留各自草稿、日志及布局撤销记录，保存方案与全局设置互不干扰。默认和最小窗口下模式切换均在顶栏最右侧，左下角的「方案设置」位于「设置」正上方 |
| 输出目录布局 | 单行图标栏在最小窗口内完整显示。中英文测试覆盖树形缩进、多级折叠和展开、长文件名、右侧用途对齐及路径提示。在 100%、125%、150% 和 200% 的 FlatLaf 界面缩放下检查箭头留白和文件连接线。验证快捷键、右键菜单、只读保护、重复文件名和撤销重做。实际打包后，资源副本和空目录存在，移动启动器和运行时后样例可运行 |
| 便携性 | ZIP 逐文件校验通过。移动到包含空格和中文的路径，从其他工作目录启动，实际使用包内 JRE 25。测试进程清空外部 Java、Maven 和 .NET 环境变量并将 PATH 缩到 System32。WiX 主机跟踪显示加载包内 .NET 8.0.21 |
| 项目导入 | 验证单模块和多模块 Maven、JAR 清单、手动入口与带三个依赖的 IDEA Artifact。多模块样例确认能提示缺失模块、按需构建、保留布局、收集传递依赖，并排除 provided 和无关模块 |
| 兼容性 | 拒绝 Java 8 运行时，能指出不兼容的 JAR、类和版本。Java 25 自动分析、手选模块及完整运行时均已启动验证。另测了无控制台启动、含中文和空格的路径、JVM 参数、应用参数及 PNG 图标转换 |
| WiX 授权 | 工具、三个扩展及协议与 7.0.1 官方原包逐文件一致。实测取消不会创建输出，确认后能构建，重读打包方案和全局设置均无同意记录 |

Java 应用以主 JAR、独立依赖 JAR 和 JVM 属性作为启动样例。构建时将 EXE、配置、运行时与依赖分放到不同层级，整体移动 App Image 后再启动。安装包通过 Windows Installer 校验，并解开 MSI 或 EXE 中的内嵌 MSI，按安装目录表重建应用并执行。

| 目标 Java | 运行时来源 | App Image 迁移启动 | MSI 解包启动 | EXE 内嵌 MSI 解包启动 |
| --- | --- | --- | --- | --- |
| 9 | 已有 Windows x64 JRE | 通过 | 通过 | 通过 |
| 17 | 对应 JDK 的 jlink，手选 java.base | 通过 | 通过 | 通过 |
| 21 | 对应 JDK 的 jlink，手选 java.base | 通过 | 通过 | 通过 |
| 25 | 对应 JDK 的 jlink，手选 java.base | 通过 | 通过 | 通过 |

Java 9 样例的 226 个运行时文件在三种输出中均与原始文件的 SHA-256 一致。文件夹打包另用一个带运行时和外部依赖的程序，主 EXE 位于子目录。输出仅含一个 EXE，解开后核对了 96 个文件、空目录、桌面、开始菜单及启动文件夹中的三条快捷方式记录、预设目录、安装位置选择和安装后运行的目标与工作目录。重建程序可以启动并接收参数。

**验证边界**　本机没有可用的 Windows 沙箱或虚拟机。上述安装包校验和解包检查未执行真实安装。仍需在没有全局 Java、WiX 和 .NET 的干净 Windows x64 环境中断网启动便携版，并只携带文件夹模式生成的单个 EXE 安装到自选目录，检查快捷方式实际创建、重新登录后自动启动和卸载清理。测试过程中未更改本机的已安装应用。

### 10.3 升级与数据保留

首版方案版本为 `schema = 1`。全局设置存放界面语言、主题、JDK、Maven、组件目录和最近方案路径。`engineDirectory` 和 `wixDirectory` 可使用相对软件根目录的路径或绝对路径。旧配置缺少这些字段或字段留空时分别使用 `tools/jpackage` 和 `tools/wix`。

方案保存导入来源、输出布局、版本、工具选项及输入文件路径。`embedConfig` 缺省为 `false`，旧方案继续生成独立 CFG。布局模板按节点标识保存目标路径。嵌入时 CFG 节点的值加上 `embedded:` 前缀，旧模板中的普通路径仍表示独立文件。

配置采用临时文件替换写入，发行构建拒绝覆盖旧目录。方案与模板应单独备份，升级时迁移 `config/` 并核对绝对路径。日志由用户自行归档或删除。
