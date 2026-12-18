package gold.debug.packager.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;

import java.io.IOException;
import java.nio.file.*;
import java.util.Map;

import static gold.debug.packager.language.MessageCatalog.text;

public final class ConfigStore {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public final Path home, settings, profiles, templates, logs;

    public final RunModeResolver.RuntimeLayout runtime;

    public static Path locate() { return RunModeResolver.resolve().home(); }

    public ConfigStore(Path home) throws IOException {
        this(new RunModeResolver.RuntimeLayout(RunModeResolver.RunMode.DEBUG,home));
    }

    public ConfigStore(RunModeResolver.RuntimeLayout runtime) throws IOException {
        this.runtime=runtime;
        home=runtime.home();
        settings = this.home.resolve("config/application.json");
        profiles = Files.createDirectories(settings.resolveSibling("profiles"));
        templates = Files.createDirectories(settings.resolveSibling("templates"));
        logs = this.home.resolve("logs");
        Files.createDirectories(logs.resolve("application"));
        Files.createDirectories(logs.resolve("packaging"));
        if (Files.notExists(settings)) save(settings, new Settings());
        if (Files.notExists(profiles.resolve("default.json"))) save(profiles.resolve("default.json"), new Profile());
    }

    public static void save(Path file, Object data) throws IOException {
        Path parent = Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = Files.createTempFile(parent, ".jpackage-", ".tmp");
        try {
            Files.writeString(tmp, JSON.toJson(data) + System.lineSeparator());
            try { Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }

    public static <T> T read(Path file, Class<T> type) throws IOException {
        try {
            var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (type == Profile.class && !(json.has("schema") && json.has("mode") && json.has("items")))
                throw new IllegalArgumentException(text("config.profile"));
            if (type == Settings.class && (!json.has("theme") || json.has("items")))
                throw new IllegalArgumentException(text("config.settings"));
            T data = JSON.fromJson(json, type);
            for (var field : type.getFields()) {
                if (field.get(data) == null) throw new IllegalArgumentException(text("config.field","name",field.getName()));
            }
            if (data instanceof Settings settings) settings.normalize();
            if (data instanceof Profile p) {
                if (p.schema != 1) throw new IllegalArgumentException(text("config.schema","schema",p.schema));
                if (p.mode == Profile.Mode.JAVA && (p.javaVersion < 9 || p.javaVersion > 999))
                    throw new IllegalArgumentException(text("config.java"));
                if (!java.util.Set.of("app-image", "msi", "exe").contains(p.format))
                    throw new IllegalArgumentException(text("config.format","format",p.format));
                Layout.validate(p.items,p.embedConfig);
                for (var item : p.items) if (!item.source().isBlank()) Path.of(item.source());
            }
            return data;
        } catch (RuntimeException | IllegalAccessException e) { throw new IOException(text("config.invalid",
                Map.of("file",file,"reason",String.valueOf(e.getMessage()))), e); }
    }

    public static Map<String,String> template(Path file) throws IOException {
        return JSON.fromJson(Files.readString(file), new TypeToken<Map<String,String>>() {});
    }

    public static Profile snapshot(Profile profile) { return JSON.fromJson(JSON.toJson(profile), Profile.class); }
    public static Settings snapshot(Settings settings) { return JSON.fromJson(JSON.toJson(settings), Settings.class); }
}
