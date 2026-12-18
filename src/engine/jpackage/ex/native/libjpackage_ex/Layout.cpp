#include <windows.h>
#include <jni.h>
#include <string>

static bool writeResource(JNIEnv* env, HANDLE editor, WORD id, jbyteArray data) {
    const auto size = env->GetArrayLength(data);
    if (size == 0) return false;
    auto bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return false;
    const bool ok = UpdateResourceW(editor, RT_RCDATA, MAKEINTRESOURCEW(id), 0, bytes, size);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return ok;
}

// Called only for the launcher inside this job's private image.
extern "C" JNIEXPORT jboolean JNICALL Java_jdk_jpackage_internal_LayoutEngine_bindConfig(
        JNIEnv* env, jclass, jstring exe, jbyteArray relativePath, jbyteArray embeddedConfig, jboolean oldJli) {
    const auto file = env->GetStringChars(exe, nullptr);
    if (!file) return JNI_FALSE;
    const std::wstring path(reinterpret_cast<LPCWSTR>(file), env->GetStringLength(exe));
    const auto editor = BeginUpdateResourceW(path.c_str(), FALSE);
    env->ReleaseStringChars(exe, file);
    if (!editor) return JNI_FALSE;
    bool ok = writeResource(env, editor, 101, relativePath);
    if (ok && embeddedConfig) ok = writeResource(env, editor, 102, embeddedConfig);
    // Old JLI uses the locale ANSI encoding even on Windows set to UTF-8.
    // Limit the compatibility setting to this generated process.
    if (ok && oldJli) {
        char manifest[] = R"(<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
  <trustInfo xmlns="urn:schemas-microsoft-com:asm.v3">
    <security><requestedPrivileges><requestedExecutionLevel level="asInvoker" uiAccess="false"/></requestedPrivileges></security>
  </trustInfo>
  <application xmlns="urn:schemas-microsoft-com:asm.v3">
    <windowsSettings>
      <activeCodePage xmlns="http://schemas.microsoft.com/SMI/2019/WindowsSettings">Legacy</activeCodePage>
    </windowsSettings>
  </application>
</assembly>)";
        ok = UpdateResourceW(editor, RT_MANIFEST, MAKEINTRESOURCEW(1), 1033,
                              manifest, sizeof(manifest) - 1);
    }
    return EndUpdateResourceW(editor, !ok) && ok;
}
