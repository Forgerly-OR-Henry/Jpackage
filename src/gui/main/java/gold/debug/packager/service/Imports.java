package gold.debug.packager.service;

import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.model.Profile;
import gold.debug.packager.util.FilesEx;
import org.w3c.dom.Element;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.reflect.AccessFlag;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Role.*;

public final class Imports {
    private Imports() {}
    public record Candidate(String module, Path jar, List<String> classes) {
        @Override public String toString() {
            return (module.isEmpty() ? "" : module + "  ·  ") + jar.getFileName()
                    + (classes.isEmpty() ? "  ·  " + text("import.mainNeeded") : "  ·  " + classes.getFirst());
        }
    }
    public record Result(Candidate entry, List<Item> dependencies, List<String> notes) {}

    static Element xml(Path file) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
    }

    public static List<String> classes(Path jar) throws IOException {
        if (!Files.isRegularFile(jar)) return List.of();
        var classes = new LinkedHashSet<String>();
        try (var j = new JarFile(jar.toFile(), false)) {
            String main = attribute(j.getManifest(), "Main-Class");
            if (!main.isEmpty()) classes.add(main);
            var it = j.stream().filter(e -> e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/")).iterator();
            while (it.hasNext()) {
                var e = it.next();
                try (var in = j.getInputStream(e)) {
                    var model = ClassFile.of().parse(in.readAllBytes());
                    if (model.methods().stream().anyMatch(m -> m.methodName().equalsString("main")
                            && m.flags().has(AccessFlag.STATIC) && m.flags().has(AccessFlag.PUBLIC)
                            && m.methodType().equalsString("([Ljava/lang/String;)V"))) {
                        classes.add(model.thisClass().asInternalName().replace('/', '.'));
                    }
                } catch (IllegalArgumentException ignored) { /* Bytecode validation reports unsupported versions and formats. */ }
            }
        }
        return List.copyOf(classes);
    }

    private static String attribute(Manifest m, String key) {
        return m == null ? "" : Objects.toString(m.getMainAttributes().getValue(key), "").strip();
    }

    public static Result jar(Path file, Path manifest, boolean idea) throws IOException {
        Path jar = FilesEx.file(file.toAbsolutePath().normalize());
        Manifest m;
        if (manifest != null) {
            try (var in = Files.newInputStream(manifest)) { m = new Manifest(in); }
        } else {
            try (var j = new JarFile(jar.toFile(), false)) { m = j.getManifest(); }
        }
        var entries = new LinkedHashSet<String>();
        String main = attribute(m, "Main-Class");
        if (!main.isBlank()) entries.add(main);
        entries.addAll(classes(jar));
        var notes = new ArrayList<String>();
        var paths = new LinkedHashMap<Path,Item>();
        String cp = attribute(m, "Class-Path");
        if (cp.isEmpty()) notes.add(text("import.noClassPath"));
        else for (String token : cp.split("\\s+")) {
            URI uri = URI.create(token.replace('\\','/'));
            if (uri.isAbsolute() || uri.getAuthority() != null || uri.getPath().startsWith("/")
                    || uri.getQuery() != null || uri.getFragment() != null)
                throw new IOException(text("import.localOnly","entry",token));
            Path resolved = Path.of(jar.toUri().resolve(uri)).normalize();
            if (resolved.equals(jar)) continue;
            if (Files.isDirectory(resolved)) {
                notes.add(text("import.jarRequired","path",resolved));
                continue;
            }
            String relative = resolved.startsWith(jar.getParent()) ? jar.getParent().relativize(resolved).toString()
                    : "lib/" + resolved.getFileName();
            paths.putIfAbsent(resolved, new Item("manifest:" + token, DEPENDENCY, resolved.toString(),
                    "app/" + Layout.path(relative)));
        }
        if (idea) {
            try (var dirs = Files.list(jar.getParent())) {
                for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                    for (Path lib : FilesEx.tree(dir)) {
                        if (isJar(lib)) {
                            String rel = Layout.path(jar.getParent().relativize(lib).toString());
                            paths.putIfAbsent(lib, new Item("idea:" + rel, DEPENDENCY, lib.toString(), "app/" + rel));
                        }
                    }
                }
            }
        }
        paths.forEach((f,i) -> { if (!Files.isRegularFile(f)) notes.add(text("import.missingFile",Map.of("path",f,"id",i.id()))); });
        return new Result(new Candidate("", jar, List.copyOf(entries)), List.copyOf(paths.values()), notes);
    }

    private static boolean isJar(Path p) {
        return Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    private record Artifact(String module, Map<Path,String> libraries) {}

    private static Path artifactPath(Element entry, String leaf) {
        Path result = Path.of(leaf);
        for (var node=entry.getParentNode(); node instanceof Element parent; node=node.getParentNode()) {
            if (parent.getAttribute("id").equals("directory"))
                result=Path.of(parent.getAttribute("name")).resolve(result);
        }
        return Path.of(Layout.path(result.toString()));
    }

    private static Map<Path,Artifact> artifacts(Path source) throws Exception {
        var outputs = new LinkedHashMap<Path,Artifact>();
        List<Path> files;
        if (Files.isRegularFile(source)) files = List.of(source);
        else try (var paths = Files.list(source.resolve(".idea/artifacts"))) {
            files = paths.filter(p -> p.toString().endsWith(".xml")).sorted().toList();
        }
        for (Path file : files) {
            Path parent=file.toAbsolutePath().getParent();
            Path root=parent.endsWith(Path.of(".idea/artifacts")) ? parent.getParent().getParent() : parent;
            var artifacts = xml(file).getElementsByTagName("artifact");
            for (int i=0;i<artifacts.getLength();i++) {
                var a=(Element)artifacts.item(i);
                var output=a.getElementsByTagName("output-path").item(0);
                if (output==null) continue;
                Path dir=root.resolve(output.getTextContent().strip().replace("$PROJECT_DIR$",root.toString())).normalize();
                var elements=a.getElementsByTagName("element");
                var libraries=new LinkedHashMap<Path,String>();
                for (int n=0;n<elements.getLength();n++) {
                    var e=(Element)elements.item(n);
                    if (!e.getAttribute("id").equals("library") || !e.getAttribute("name").startsWith("Maven: ")) continue;
                    boolean embedded=false;
                    for (var node=e.getParentNode(); node instanceof Element parentNode; node=node.getParentNode())
                        if (parentNode.getAttribute("id").equals("archive")) embedded=true;
                    if (embedded) continue;
                    var parts=e.getAttribute("name").substring(7).split(":");
                    if (parts.length!=3) continue;
                    Path fileName=artifactPath(e,parts[1]+"-"+parts[2]+".jar");
                    libraries.put(dir.resolve(fileName),parts[0]+":"+parts[1]);
                }
                for (int n=0;n<elements.getLength();n++) {
                    var e=(Element)elements.item(n);
                    if (!e.getAttribute("id").equals("archive") || !e.getAttribute("name").endsWith(".jar")) continue;
                    var nested=e.getElementsByTagName("element");
                    String module="";
                    for (int k=0;k<nested.getLength();k++) {
                        var entry=(Element)nested.item(k);
                        if ("module-output".equals(entry.getAttribute("id"))) {module=entry.getAttribute("name");break;}
                    }
                    outputs.put(dir.resolve(artifactPath(e,e.getAttribute("name"))),new Artifact(module,libraries));
                }
            }
        }
        return outputs;
    }

    public static Result ideaResult(Path source, Candidate selected) throws Exception {
        var result=jar(selected.jar(),null,true);
        if (isJar(source) || (Files.isDirectory(source) && !Files.isDirectory(source.resolve(".idea/artifacts"))))
            return result;
        var artifact=artifacts(source).get(selected.jar());
        if (artifact==null) throw new IOException(text("import.changed"));
        var deps=new LinkedHashMap<Path,Item>();
        var notes=new ArrayList<>(result.notes());
        for (Item i:result.dependencies()) deps.put(Path.of(i.source()),i);
        for (var lib:artifact.libraries.entrySet()) {
            Path file=lib.getKey();
            Item old=deps.get(file);
            String target=old!=null ? old.path() : "app/lib/" + file.getFileName();
            deps.put(file,new Item("idea:"+lib.getValue(),DEPENDENCY,file.toString(),target));
            if (old==null && !Files.isRegularFile(file)) notes.add(text("import.library",Map.of("name",lib.getValue(),"path",file)));
        }
        return new Result(new Candidate(artifact.module,selected.jar(),result.entry.classes),List.copyOf(deps.values()),notes);
    }

    public static List<Candidate> idea(Path source) throws Exception {
        var jars = new LinkedHashSet<Path>();
        Map<Path,Artifact> projects = Map.of();
        if (isJar(source)) jars.add(source);
        else if (Files.isDirectory(source) && !Files.isDirectory(source.resolve(".idea/artifacts"))) {
            try (var files = Files.list(source)) { files.filter(Imports::isJar).sorted().forEach(jars::add); }
        } else {
            projects=artifacts(source);
            jars.addAll(projects.keySet());
        }
        var result = new ArrayList<Candidate>();
        for (Path jar : jars) result.add(new Candidate(projects.containsKey(jar) ? projects.get(jar).module : "", jar, classes(jar)));
        if (result.isEmpty()) throw new IOException(text("import.noArtifact"));
        return result;
    }

    public static List<String> merge(Profile p, Result result) {
        var notes = new ArrayList<>(result.notes());
        var next = new ArrayList<Item>();
        var previous = new LinkedHashMap<String,Item>();
        Path jar = result.entry.jar;
        for (Item i : p.items) {
            if (i.role() == MAIN) {
                String target = i.source().isBlank() || Layout.leaf(i.path()).equals(Path.of(i.source()).getFileName().toString())
                        ? Layout.join(Layout.parent(i.path()), jar.getFileName().toString()) : i.path();
                next.add(new Item(i.id(), MAIN, jar.toString(), target));
            } else if (i.role().jar() && !i.id().startsWith("manual:")) previous.put(i.id(), i);
            else next.add(i);
        }
        for (Item dep : result.dependencies) {
            var old = previous.remove(dep.id());
            if (old != null) {
                String target = Layout.leaf(old.path()).equals(Path.of(old.source()).getFileName().toString())
                        ? Layout.join(Layout.parent(old.path()), Layout.leaf(dep.path())) : old.path();
                dep = dep.at(target);
            }
            next.add(dep);
        }
        previous.values().forEach(i -> notes.add(text("import.unmatched","path",i.path())));
        Layout.validate(next,p.embedConfig);
        p.items = next;
        p.module = result.entry.module;
        if (!result.entry.classes.contains(p.mainClass)) p.mainClass = result.entry.classes.isEmpty() ? "" : result.entry.classes.getFirst();
        return notes;
    }
}
