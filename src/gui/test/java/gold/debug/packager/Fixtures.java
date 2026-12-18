package gold.debug.packager;

import java.util.Locale;
import java.util.ResourceBundle;

/** Unicode file names and expected translations independent of the application bundles. */
public final class Fixtures {
    private static final ResourceBundle DATA=ResourceBundle.getBundle("fixtures",Locale.ROOT);
    private Fixtures() {}
    public static String sample(String key) { return DATA.getString(key); }
}
