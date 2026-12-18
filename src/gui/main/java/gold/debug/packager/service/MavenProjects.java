package gold.debug.packager.service;

import gold.debug.packager.config.Settings;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.service.Imports.Candidate;
import gold.debug.packager.service.Imports.Result;
import gold.debug.packager.util.FilesEx;
import org.w3c.dom.Element;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Role.*;

/** Maven performs inheritance, profile activation and dependency mediation. */
public final class MavenProjects {
    private static final String DEP = "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:";
    private final Settings settings;
    private final Path jdk;
    private final Path pom;
    private final Task task;
    private final Map<String,Artifact> modules = new LinkedHashMap<>();

    record Artifact(String ga, String version, Path jar, String entry, List<String> requires) {
        Path repositoryFile() {
            String[] parts = ga.split(":");
            return Path.of(Layout.path(parts[0].replace('.','/') + "/" + parts[1] + "/" + version
                    + "/" + parts[1] + "-" + version + ".jar"));
        }
    }

    public static Optional<Path> findJdk(String target) {
        for (String candidate : new String[]{target,System.getenv("JAVA_HOME"),System.getProperty("java.home")}) {
            if (candidate==null || candidate.isBlank()) continue;
            try {
                Path path=Path.of(candidate).normalize();
                if (path.isAbsolute() && Files.isRegularFile(path.resolve("bin/javac.exe"))
                        && Files.isRegularFile(path.resolve("bin/java.exe"))) return Optional.of(path);
            } catch (InvalidPathException ignored) {}
        }
        return Optional.empty();
    }

    public MavenProjects(Settings settings, String target, Path project, Task task) {
        this.settings = settings;
        jdk = findJdk(target).orElseThrow(() -> new IllegalArgumentException(text("maven.jdk")));
        this.pom = (Files.isDirectory(project) ? project.resolve("pom.xml") : project).toAbsolutePath().normalize();
        this.task = task;
    }

    private void run(List<String> goals) throws Exception {
        Path home = FilesEx.file(FilesEx.absolute(settings.maven, text("settings.mavenCommand"))).getParent().getParent();
        Path java = FilesEx.file(jdk.resolve("bin/java.exe"));
        Path dir = pom.getParent();
        // Like mvn.cmd, but pass paths directly as argv without invoking a shell.
        var cmd = new ArrayList<>(List.of(java.toString(),"-Dstdout.encoding=UTF-8","-Dstderr.encoding=UTF-8",
                "-classpath",home.resolve("boot") + File.separator + "*","-Dclassworlds.conf=" + home.resolve("bin/m2.conf"),
                "-Dmaven.home=" + home,"-Dmaven.multiModuleProjectDirectory=" + dir,
                "org.codehaus.plexus.classworlds.launcher.Launcher","-B","-ntp","-f",FilesEx.file(pom).toString()));
        cmd.addAll(goals);
        var pb = new ProcessBuilder(cmd).directory(dir.toFile());
        pb.environment().put("JAVA_HOME",jdk.toString());
        task.run(pb);
    }

    private static List<Element> children(Element parent, String tag) {
        var children = new ArrayList<Element>();
        if (parent != null) for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element e && tag.equals(e.getTagName())) children.add(e);
        }
        return children;
    }
    private static Element child(Element parent, String tag) { return children(parent,tag).stream().findFirst().orElse(null); }
    private static String get(Element parent, String tag) {
        var el = child(parent,tag);
        return el == null ? "" : el.getTextContent().strip();
    }
    private static String ga(Element el) { return get(el,"groupId") + ":" + get(el,"artifactId"); }

    private Artifact artifact(Element project) {
        var build = child(project,"build");
        Path dir = Path.of(get(build,"directory"));
        String basename = get(build,"finalName"), main = "";
        for (var plugin : children(child(build,"plugins"),"plugin")) {
            if (!get(plugin,"artifactId").equals("maven-jar-plugin")) continue;
            var configs = new ArrayList<>(children(plugin,"configuration"));
            for (var exec : children(child(plugin,"executions"),"execution"))
                if (get(exec,"id").equals("default-jar")) configs.addAll(children(exec,"configuration"));
            for (var config : configs) {
                String output = get(config,"outputDirectory");
                if (!output.isEmpty()) dir = dir.getParent().resolve(output);
                if (!get(config,"finalName").isEmpty()) basename = get(config,"finalName");
                String candidate = get(child(child(config,"archive"),"manifest"),"mainClass");
                if (!candidate.isBlank()) main = candidate;
            }
        }
        var requires = new ArrayList<String>();
        for (var dep : children(child(project,"dependencies"),"dependency")) {
            if (Set.of("","compile","runtime").contains(get(dep,"scope"))) requires.add(ga(dep));
        }
        return new Artifact(ga(project),get(project,"version"),dir.resolve(basename + ".jar").normalize(),main,requires);
    }

    public List<Candidate> scan() throws Exception {
        modules.clear();
        Path dir = Files.createTempDirectory("jpackage-pom-");
        try {
            Path effective = dir.resolve("effective.xml");
            run(List.of("org.apache.maven.plugins:maven-help-plugin:3.4.1:effective-pom","-Doutput=" + effective));
            var root = Imports.xml(effective);
            var candidates = new ArrayList<Candidate>();
            for (var project : root.getTagName().equals("project") ? List.of(root) : children(root,"project")) {
                task.check();
                if (!Set.of("","jar","bundle").contains(get(project,"packaging"))) continue;
                Artifact item = artifact(project);
                modules.put(item.ga,item);
                var entries = new LinkedHashSet<String>();
                if (!item.entry.isBlank()) entries.add(item.entry);
                entries.addAll(Imports.classes(item.jar));
                if (!Files.isRegularFile(item.jar)) task.log(text("maven.noArtifact",Map.of("module",item.ga,"path",item.jar)));
                candidates.add(new Candidate(item.ga,item.jar,List.copyOf(entries)));
            }
            if (candidates.isEmpty()) throw new IOException(text("maven.noJar"));
            candidates.sort(Comparator.comparing(c -> c.classes().isEmpty()));
            return candidates;
        } finally { FilesEx.deleteWork(dir); }
    }

    private List<String> select(Candidate c) {
        if (!modules.containsKey(c.module())) throw new IllegalArgumentException(text("maven.refresh"));
        return List.of("-pl",c.module(),"-am");
    }

    public Candidate build(Candidate c) throws Exception {
        var cmd = new ArrayList<>(select(c));
        cmd.add("package");
        run(cmd);
        return scan().stream().filter(x -> x.module().equals(c.module())).findFirst().orElseThrow();
    }

    private void collect(Artifact current, Set<Artifact> visited) {
        if (!visited.add(current)) return;
        for (String ga : current.requires) if (modules.containsKey(ga)) collect(modules.get(ga),visited);
    }

    public Result resolve(Candidate c) throws Exception {
        var cmd = new ArrayList<>(select(c));
        var notes = new ArrayList<String>();
        var upstream = new LinkedHashSet<Artifact>();
        var entry = modules.get(c.module());
        collect(entry,upstream);
        upstream.remove(entry);
        var missing = new ArrayList<Item>();
        if (!Files.isRegularFile(c.jar())) notes.add(text("maven.entryMissing",Map.of("module",c.module(),"path",c.jar())));
        Path dir = Files.createTempDirectory("jpackage-deps-");
        try {
            // An uninstalled sibling is not normally visible to dependency:build-classpath.
            // Expose existing reactor outputs via Maven's tail repository, without installing them.
            Path repo = Files.createDirectories(dir.resolve("reactor"));
            for (var artifact : upstream) {
                task.check();
                if (Files.isRegularFile(artifact.jar)) {
                    Path to = repo.resolve(artifact.repositoryFile());
                    Files.createDirectories(to.getParent());
                    Files.copy(artifact.jar,to);
                } else {
                    notes.add(text("maven.moduleMissing",Map.of("module",artifact.ga,"path",artifact.jar)));
                    missing.add(dependency(artifact.ga,artifact.jar,true));
                }
            }
            if (!missing.isEmpty()) {
                notes.add(text("maven.buildRequired"));
                return new Result(c,missing,notes);
            }
            Path tree = dir.resolve("tree.tgf"), cp = dir.resolve("runtime.txt");
            cmd.addAll(List.of("-Dmaven.repo.local.tail=" + repo, DEP + "tree", "-Dscope=runtime","-DoutputType=tgf",
                    "-DoutputFile=" + tree,DEP + "build-classpath","-DincludeScope=runtime","-Dmdep.outputFile=" + cp));
            run(cmd);
            List<String> lines = Files.readAllLines(tree);
            if (lines.isEmpty() || !lines.getFirst().contains(" " + c.module() + ":"))
                throw new IOException(text("maven.treeMismatch"));
            var dependencies = new LinkedHashMap<Path,Item>();
            for (String line : lines.subList(1,lines.size())) {
                if (line.equals("#")) break;
                String[] parts = line.substring(line.indexOf(' ') + 1).split(":");
                if (parts.length < 5 || !Set.of("compile","runtime").contains(parts[parts.length-1])) continue;
                String ga = parts[0]+":"+parts[1];
                String classifier = parts.length == 6 ? "-" + parts[3] : "";
                String version = parts[parts.length-2];
                String filename = parts[1] + "-" + version + classifier + ".jar";
                Path suffix = Path.of(parts[0].replace('.','/'),parts[1],version,filename);
                Artifact sibling = modules.get(ga);
                boolean local = sibling != null && classifier.isEmpty() && sibling.version.equals(version);
                dependencies.put(suffix,dependency(ga + classifier,local ? sibling.jar : suffix,local));
            }
            var actual = new ArrayList<Item>();
            String classPath = Files.exists(cp) ? Files.readString(cp).strip() : "";
            for (String token : classPath.split(Pattern.quote(File.pathSeparator))) {
                if (token.isBlank()) continue;
                Path file = Path.of(token).normalize();
                Path match = dependencies.keySet().stream().filter(file::endsWith).findFirst().orElse(null);
                Item expected = dependencies.remove(match);
                if (expected == null) {
                    notes.add(text("maven.classpathMismatch","path",file));
                    if (!file.toString().endsWith(".jar") || file.startsWith(dir)) continue;
                    actual.add(dependency(file.getFileName().toString(),file,false));
                } else if (expected.role() == MODULE) actual.add(expected);
                else actual.add(new Item(expected.id(),DEPENDENCY,file.toString(),expected.path()));
            }
            for (var missingDep : dependencies.values()) {
                notes.add(text("maven.missingDependency",Map.of("id",missingDep.id(),"path",missingDep.source())));
                actual.add(missingDep);
            }
            return new Result(c,actual,notes);
        } finally { FilesEx.deleteWork(dir); }
    }

    private static Item dependency(String ga, Path jar, boolean local) {
        return new Item("maven:" + ga,local ? MODULE : DEPENDENCY,jar.toString(),"app/lib/" + jar.getFileName());
    }
}
