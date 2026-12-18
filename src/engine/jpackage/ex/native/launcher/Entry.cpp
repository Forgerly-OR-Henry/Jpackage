#include <windows.h>
#include <filesystem>
#include <string>
#include <vector>
#include <iostream>

namespace fs = std::filesystem;
using std::wstring;

// Inverse of the Windows CRT argv parser. Never pass a command through cmd.exe.
static wstring quote(const wstring& arg) {
    wstring result = L"\"";
    size_t slashes = 0;
    for (wchar_t c : arg) {
        if (c == L'\\') { ++slashes; continue; }
        result.append(c == L'"' ? 2 * slashes + 1 : slashes, L'\\');
        result += c;
        slashes = 0;
    }
    return result.append(2 * slashes, L'\\') + L'"';
}

static DWORD run(const fs::path& executable, const std::vector<wstring>& args, const fs::path& base) {
    wstring cmd = quote(executable.wstring());
    for (auto& arg : args) cmd += L" " + quote(arg);
    STARTUPINFOW startup{ sizeof(startup) };
    PROCESS_INFORMATION pi{};
    if (!CreateProcessW(executable.c_str(), cmd.data(), nullptr, nullptr, TRUE, 0, nullptr,
                        base.c_str(), &startup, &pi)) throw GetLastError();
    CloseHandle(pi.hThread);
    DWORD code = 1;
    WaitForSingleObject(pi.hProcess, INFINITE);
    GetExitCodeProcess(pi.hProcess, &code);
    CloseHandle(pi.hProcess);
    return code;
}

static fs::path location() {
    wchar_t path[32768];
    DWORD length = GetModuleFileNameW(nullptr, path, 32768);
    if (length == 0 || length == 32768) throw GetLastError();
    return fs::path(path).parent_path();
}

#ifdef DESKTOP
int WINAPI wWinMain(HINSTANCE instance, HINSTANCE, LPWSTR, int) {
    try {
        const auto home = location();
        const auto jar = home / L"lib/JPackage.jar";
        const auto java = home / L"jre/bin/javaw.exe";
        if (fs::is_regular_file(java) && fs::is_regular_file(jar)) {
            if (!run(java, {L"-Djpackage.home=" + home.wstring(),
                    L"--enable-native-access=ALL-UNNAMED", L"-jar", jar.wstring()}, home)) return 0;
        }
    } catch (...) {}
    // No JVM or settings are available here. Use the Windows display language.
    wchar_t message[1024]{};
    const UINT id = PRIMARYLANGID(GetUserDefaultUILanguage()) == LANG_CHINESE ? 102 : 101;
    LoadStringW(instance, id, message, 1024);
    MessageBoxW(nullptr, message, L"JPackage", MB_ICONERROR | MB_OK);
    return 1;
}
#else
int wmain(int argc, wchar_t** argv) {
    try {
        const auto home = location();
        if (argc < 3 || (wstring(argv[1]) != L"--java-home" && wstring(argv[1]) != L"--jdk-home")
                || !fs::path(argv[2]).is_absolute()) {
            std::cerr << "Usage: JPackage.exe --java-home <absolute Java 25 path> --layout <plan> ...\n";
            return 2;
        }
        const auto java = fs::path(argv[2]) / L"bin/java.exe";
        std::vector<wstring> args{
            L"-Dstdout.encoding=UTF-8", L"-Dstderr.encoding=UTF-8",
            // Keep the JDK's own jpackage classes out of the engine, including in IDEA.
            L"--limit-modules", L"java.base,java.xml",
            L"--disable-@files", L"-jar", (home / L"lib/jpackage_engine.jar").wstring()
        };
        for (int i = 3; i < argc; ++i) args.emplace_back(argv[i]);
        return static_cast<int>(run(java, args, home));
    } catch (DWORD error) {
        std::cerr << "Failed to start engine JVM, Windows error " << error << '\n';
    } catch (const std::exception& ex) { std::cerr << ex.what() << '\n'; }
    return 1;
}
#endif
