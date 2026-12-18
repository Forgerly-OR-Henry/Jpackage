package gold.debug.packager.util;

import java.util.regex.Pattern;

import static gold.debug.packager.language.MessageCatalog.text;

/** Validate target paths without resolving them against the build machine. */
public final class WindowsPath {
    private static final Pattern DEVICE = Pattern.compile(
            "(?i)(CON|PRN|AUX|NUL|CLOCK\\$|CONIN\\$|CONOUT\\$|COM[1-9¹²³]|LPT[1-9¹²³]) *(\\..*)?");

    private WindowsPath() {}

    public static String relative(String input) {
        String path = input.replace('\\', '/');
        for (String part : path.split("/", -1)) {
            if (part.isBlank() || part.length() > 255 || part.endsWith(".") || part.endsWith(" ")
                    || part.matches("(?s).*[\\x00-\\x1f<>:\"|?*].*") || DEVICE.matcher(part).matches())
                throw new IllegalArgumentException(text("layout.invalid","path",input));
        }
        return path;
    }

    public static String installDirectory(String input) {
        String path=input.replace('\\','/');
        if (path.endsWith("/")) path=path.substring(0,path.length()-1);
        int offset=path.matches("[A-Za-z]:/.*") ? 3 : 0;
        // Burn interprets square brackets as variable references.
        if (path.isBlank() || path.startsWith("@") || path.contains("[") || path.contains("]") || path.contains("%"))
            throw new IllegalArgumentException(text("options.invalidPath"));
        try {
            relative(path.substring(offset));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(text("options.invalidPath"),invalid);
        }
        return path.replace('/','\\');
    }
}
