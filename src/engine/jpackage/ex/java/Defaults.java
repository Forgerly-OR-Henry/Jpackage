import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.ToolPaths;
import gold.debug.packager.engine.Wix;
import gold.debug.packager.service.Task;
import gold.debug.packager.model.Profile;
import java.nio.file.Path;
import java.util.LinkedHashMap;

/** Build-time writer. Never include paths discovered on the build machine. */
public class Defaults {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var tools=new ToolPaths(root,args[1],args[2]);
        for (Path component : tools.engineFiles()) {
            if (!java.nio.file.Files.isRegularFile(component)) throw new java.io.IOException("Missing "+component);
        }
        new Wix(tools.wix()).check(true, new Task(System.out::println)::run);
        var settings=new LinkedHashMap<String,String>();
        settings.put("theme","system");
        settings.put("lastProfile","");
        if (!args[1].equals(ToolPaths.DEFAULT_ENGINE)) settings.put("engineDirectory",args[1]);
        if (!args[2].equals(ToolPaths.DEFAULT_WIX)) settings.put("wixDirectory",args[2]);
        ConfigStore.save(root.resolve("config/application.json"),settings);
        ConfigStore.save(root.resolve("config/profiles/default.json"),new Profile());
    }
}
