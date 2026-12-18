package gold.debug.packager.model;

import java.util.ArrayList;
import java.util.List;

import static gold.debug.packager.language.MessageCatalog.text;

public final class Profile {
    public enum Mode { JAVA, FOLDER }
    public enum Source { MAVEN, JAR, IDEA, MANUAL }
    public enum RuntimeMode { EXISTING, FULL, AUTO, MODULES }
    public enum Role {
        LAUNCHER("role.launcher"), CONFIG("role.config"), RUNTIME("role.runtime"), MAIN("role.main"),
        MODULE("role.module"), DEPENDENCY("role.dependency"), RESOURCE("role.resource"), DIRECTORY("role.directory");
        private final String key;
        Role(String key) { this.key = key; }
        public String title() { return text(key); }
        public boolean jar() { return this == MAIN || this == MODULE || this == DEPENDENCY; }
    }

    public record Item(String id, Role role, String source, String path) {
        public Item at(String target) { return new Item(id, role, source, target); }
        public boolean isOutput(boolean embedConfig) { return role!=Role.CONFIG || !embedConfig; }
    }

    public int schema = 1;
    public Mode mode = Mode.JAVA;
    public Source source = Source.MANUAL;
    public String project = "", module = "", manifest = "", mainClass = "";
    public String name = "MyApplication", version = "1.0.0", vendor = "", icon = "", output = "";
    public String format = "app-image", folder = "", executable = "";
    public boolean menu = true, shortcut, chooser = true, perUser, console, runAfter, embedConfig;
    public boolean startup, presetInstallDir;
    public String installDir = "";
    public int javaVersion = 25;
    public RuntimeMode runtimeMode = RuntimeMode.FULL;
    public String javaHome = "", modules = "java.base,java.desktop", vmOptions = "";
    public List<Item> items = new ArrayList<>(List.of(
            new Item("exe", Role.LAUNCHER, "", name + ".exe"),
            new Item("cfg", Role.CONFIG, "", "app/" + name + ".cfg"),
            new Item("runtime", Role.RUNTIME, "", "runtime"),
            new Item("main", Role.MAIN, "", "app/main.jar")));

    public Item item(Role role) {
        return items.stream().filter(i -> i.role == role).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(text("role.missing","role",role.title())));
    }

    // Keep the logical CFG path for $APPDIR and for switching back to a separate file.
    public List<Item> outputItems() {
        return embedConfig ? items.stream().filter(i -> i.isOutput(embedConfig)).toList() : items;
    }

    public boolean installer() { return mode == Mode.FOLDER || !"app-image".equals(format); }
    public String resultName() {
        return !installer() ? name : name + "-" + version + "." + (mode == Mode.FOLDER ? "exe" : format);
    }
}
