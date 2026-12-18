# WiX 引擎

`src/engine/wix/` 为后续引入 [WiX 上游源码](https://github.com/wixtoolset/wix) 预留。目前仅使用 [7.0.1 官方预编译包](https://github.com/wixtoolset/wix/releases/tag/v7.0.1)，构建脚本不会拉取或编译 WiX 源码。

## 独立构建

从仓库根目录运行以下命令。此步骤只需要 PowerShell、`tar.exe` 和本机 .NET 8 x64 运行库，可以独立于 JDK、Maven 和 MSVC 执行。

```powershell
./src/engine/wix/build.ps1

# 使用已缓存的四个 NuGet 包，禁止下载
./src/engine/wix/build.ps1 -Offline -PackageDir ./target/wix-7.0.1
```

[构建脚本](build.ps1) 默认使用 `target/wix-7.0.1/`，仅在缺包且允许联网时下载。离线构建需要以下文件，脚本会在解包前核对每个文件的 SHA-256。

- `wix.zip`
- `wixtoolset.ui.wixext.zip`
- `wixtoolset.util.wixext.zip`
- `wixtoolset.bal.wixext.zip`

脚本将 CLI、Burn、扩展、许可文件和私有运行库装配到 `tools/wix/`，最后执行 `wix.exe --version`。默认从 `$env:ProgramFiles\dotnet` 复制 8.0.21，可用 `-Dotnet` 指定安装根目录，用 `-Runtime` 指定已安装的 8.0.x 版本。完整发行存档 `artifacts.zip` 不参与装配。

准备工具不会代替用户接受协议。实际生成安装包前的确认和测试步骤见[项目说明](../../../README.md)。
