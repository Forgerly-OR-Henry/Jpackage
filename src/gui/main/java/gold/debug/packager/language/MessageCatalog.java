package gold.debug.packager.language;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.PropertyResourceBundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared by the desktop application and the standalone packaging engine. */
public final class MessageCatalog {
    public static final String ENGLISH = "en";
    public static final String CHINESE = "zh-CN";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z][a-zA-Z0-9_.-]*)}");
    private static final PropertyResourceBundle BASE = load("Messages.properties");
    private static final PropertyResourceBundle ZH = load("Messages_zh_CN.properties");
    private static volatile Locale current = resolve(defaultLanguageTag(Locale.getDefault(Locale.Category.DISPLAY)));

    private MessageCatalog() {}

    // Load relative to this class, even when running from a named module.
    private static PropertyResourceBundle load(String name) {
        try (var stream=MessageCatalog.class.getResourceAsStream("messages/" + name)) {
            if (stream==null) throw new IllegalStateException("Missing message catalog " + name);
            return new PropertyResourceBundle(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String defaultLanguageTag(Locale locale) {
        return Locale.CHINESE.getLanguage().equals(locale.getLanguage()) ? CHINESE : ENGLISH;
    }

    private static Locale resolve(String tag) {
        return CHINESE.equalsIgnoreCase(tag) ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
    }

    public static String normalizeLanguageTag(String tag) { return resolve(tag).toLanguageTag(); }
    public static Locale locale() { return current; }
    public static void language(String tag) { current=resolve(tag); }

    public static String lookup(Locale locale,String key) {
        return Locale.SIMPLIFIED_CHINESE.equals(locale) && ZH.containsKey(key) ? ZH.getString(key) : BASE.getString(key);
    }

    public static String text(String key) { return text(key,Map.of()); }

    public static String text(String key,String name,Object value) {
        return text(key,Map.of(name,String.valueOf(value)));
    }

    /** Replace only placeholders from the original pattern. Arguments are always literal. */
    public static String text(String key,Map<String,?> arguments) {
        String pattern=lookup(current,key);
        if (pattern.indexOf('{')<0) return pattern;
        return PLACEHOLDER.matcher(pattern).replaceAll(match -> {
            String name=match.group(1);
            if (!arguments.containsKey(name))
                throw new IllegalArgumentException("Missing argument " + name + " for " + key);
            return Matcher.quoteReplacement(String.valueOf(arguments.get(name)));
        });
    }
}
