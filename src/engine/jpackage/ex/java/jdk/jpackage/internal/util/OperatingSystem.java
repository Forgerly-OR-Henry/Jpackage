package jdk.jpackage.internal.util;

import java.util.Locale;

/** Public-property equivalent of the OS checks in the upstream layout code. */
public enum OperatingSystem {
    WINDOWS, LINUX, MACOS;

    private static final OperatingSystem CURRENT = detect();

    private static OperatingSystem detect() {
        String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (name.startsWith("windows")) return WINDOWS;
        if (name.startsWith("linux")) return LINUX;
        if (name.startsWith("mac")) return MACOS;
        throw new UnsupportedOperationException(name);
    }

    public static OperatingSystem current() { return CURRENT; }
    public static boolean isWindows() { return CURRENT == WINDOWS; }
    public static boolean isLinux() { return CURRENT == LINUX; }
    public static boolean isMacOS() { return CURRENT == MACOS; }
}
