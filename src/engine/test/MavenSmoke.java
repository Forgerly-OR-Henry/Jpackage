import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.RunModeResolver;
import gold.debug.packager.config.Settings;
import gold.debug.packager.engine.Plan;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.Imports;
import gold.debug.packager.service.MavenProjects;
import gold.debug.packager.service.RuntimeService;
import gold.debug.packager.service.Task;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Opt-in test using a new local Maven reactor. No install or deploy goal. */
public class MavenSmoke {
    private static void verify(boolean condition, Object detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static void module(Path root, String id, String dependencies, String source) throws Exception {
        var module = Files.createDirectory(root.resolve(id));
        Files.writeString(module.resolve("pom.xml"), """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>gold.debug.sample</groupId><artifactId>parent</artifactId><version>1.0</version></parent>
                  <artifactId>%s</artifactId>
                  <build><directory>artifacts</directory><finalName>custom-%s</finalName></build>
                  <dependencies>%s</dependencies>
                </project>
                """.formatted(id,id,dependencies));
        var java = Files.createDirectories(module.resolve("src/main/java"));
        Files.writeString(java.resolve("Entry.java"),source);
    }

    public static void main(String[] args) throws Exception {
        var runtime = RunModeResolver.resolve();
        Path home = runtime.home();
        Path config = home.resolve("config/application.json");
        var settings = Files.exists(config) ? ConfigStore.read(config,Settings.class) : new Settings();
        Path root = Files.createDirectory(Path.of(args[0]).toAbsolutePath());
        MessageCatalog.language(settings.language);
        String target = Path.of(args[1]).toAbsolutePath().toString();
        settings.maven = Path.of(args[2]).toAbsolutePath().toString();
        Files.writeString(root.resolve("pom.xml"), """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>gold.debug.sample</groupId><artifactId>parent</artifactId><version>1.0</version>
                  <packaging>pom</packaging>
                  <modules><module>desktop</module><module>common</module><module>other</module></modules>
                  <properties><maven.compiler.release>17</maven.compiler.release></properties>
                  <profiles><profile><id>desktop-libs</id><activation><activeByDefault>true</activeByDefault></activation>
                    <properties><gson.version>2.13.2</gson.version></properties>
                  </profile></profiles>
                  <build><plugins>
                    <plugin><artifactId>maven-compiler-plugin</artifactId><version>3.14.1</version></plugin>
                    <plugin><artifactId>maven-surefire-plugin</artifactId><version>3.5.4</version></plugin>
                    <plugin><artifactId>maven-jar-plugin</artifactId><version>3.4.1</version></plugin>
                  </plugins></build>
                </project>
                """);
        module(root,"common","""
                <dependency><groupId>com.google.code.gson</groupId><artifactId>gson</artifactId>
                <version>${gson.version}</version><scope>runtime</scope></dependency>
                """, "package common; public class Entry { public static String text(){ return \"from common\"; } }");
        module(root,"other","","package other; public class Entry {}");
        module(root,"desktop","""
                <dependency><groupId>gold.debug.sample</groupId><artifactId>common</artifactId><version>1.0</version></dependency>
                <dependency><groupId>com.formdev</groupId><artifactId>flatlaf</artifactId><version>3.7</version><scope>provided</scope></dependency>
                """, """
                package desktop;
                public class Entry {
                    public static void main(String[] args) throws Exception {
                        Class.forName("com.google.gson.Gson");
                        Class.forName("com.google.errorprone.annotations.CheckReturnValue");
                        System.out.println(common.Entry.text());
                    }
                }
                """);
        var task = new Task(System.out::println);
        var resolver = new MavenProjects(settings,target,root,task);
        var entry = resolver.scan().stream().filter(c -> c.module().endsWith(":desktop")).findFirst().orElseThrow();
        var initial = resolver.resolve(entry);
        verify(initial.notes().stream().anyMatch(n -> n.contains("custom-common.jar")),initial);
        entry = resolver.build(entry);
        var p = new Profile();
        p.source = Profile.Source.MAVEN;
        p.project = root.toString();
        p.name = "Reactor";
        p.console = true;
        p.output = root.resolve("out").toString();
        p.javaHome = target;
        p.javaVersion = RuntimeService.version(Path.of(target));
        p.runtimeMode = Profile.RuntimeMode.MODULES;
        p.modules = "java.base,java.sql,jdk.unsupported";
        var notes = Imports.merge(p,resolver.resolve(entry));
        verify(notes.isEmpty(),notes);
        verify(p.mainClass.equals("desktop.Entry"),p.mainClass);
        new Layout(p).move("app/lib","custom/deps");
        Path file = root.resolve("profile.json");
        ConfigStore.save(file,p);
        p = ConfigStore.read(file,Profile.class);
        entry = resolver.build(entry);
        notes = Imports.merge(p,resolver.resolve(entry));
        verify(notes.isEmpty(),notes);
        var jars = p.items.stream().filter(i -> i.role().jar()).map(Profile.Item::path).sorted().toList();
        verify(jars.equals(List.of("app/custom-desktop.jar","custom/deps/custom-common.jar",
                "custom/deps/error_prone_annotations-2.41.0.jar","custom/deps/gson-2.13.2.jar")),jars);
        verify(Files.notExists(root.resolve("other/artifacts/custom-other.jar")),"unrelated module built");
        var plan = new Plan(runtime,settings,p,UUID.randomUUID());
        var image = plan.execute(task);
        var log = task.run(List.of(image.resolve(p.item(Profile.Role.LAUNCHER).path()).toString()),root);
        verify(log.contains("from common"),log);
        verify(Files.notExists(plan.work()),plan.work());
        System.out.println("PASS Maven reactor, refresh, classpath and launcher");
    }
}
