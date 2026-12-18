package gold.debug.packager.engine;

import gold.debug.packager.util.WindowsPath;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static gold.debug.packager.language.MessageCatalog.text;

/** Standalone WiX backend. Compiled into the GUI and the packaging engine. */
public final class Wix {
    public record Shortcuts(boolean menu, boolean desktop, boolean startup) {}

    public record Location(boolean perUser, String path) {
        public static Location of(boolean perUser, String name, String preset) {
            return new Location(perUser,preset==null ? name : WindowsPath.installDirectory(preset));
        }

        private boolean absolute() { return Path.of(path).isAbsolute(); }
        private String base() { return perUser ? "LocalAppDataFolder" : "ProgramFiles64Folder"; }
        private String burnPath() { return absolute() ? path : "["+base()+"]"+path; }
        public String display() {
            return absolute() ? path : (perUser ? "%LOCALAPPDATA%\\" : "%ProgramFiles%\\")+path;
        }
    }

    public record Options(String name, String version, String vendor, Path icon, Shortcuts shortcuts,
                          Location location, boolean chooser, boolean runAfter, boolean bundle) {}
    @FunctionalInterface
    public interface Runner {
        List<String> run(ProcessBuilder builder) throws IOException, InterruptedException;
    }
    private static final String NS = "http://wixtoolset.org/schemas/v4/wxs";
    public static final String VERSION = "7.0.1";
    public static final String EULA_ID = "wix7";
    private static final Map<String,String> HASHES = Map.ofEntries(
            Map.entry("OSMFEULA.txt","3358af585772039e45d1192213838f906a478463ac3bb4da208ec0d874c2219b"),
            Map.entry("wix.exe","2872c6348e81a31fe15c1e7daf3ab421df356950a98c01cb35bf2a033cfab5dd"),
            Map.entry("wix.dll","f7d98fc1c22f68a7c4644e30817a7f01f938073a7f778f366b92984823f6aa6a"),
            Map.entry("WixToolset.Core.dll","386718efb1db627942c1e7a7ea3b31ac51d419370a25e399db3c4568b6823114"),
            Map.entry("WixToolset.Core.WindowsInstaller.dll","36a7fd42fcd375e7e8efb8af2dbe341b22997e5d7b2981c7c211941b02445d1e"),
            Map.entry("wixnative.exe","d97a65b84cc1382d5738bb6ce501026313b6435e60496eb2dd51271daaa1d441"),
            Map.entry("WixToolset.UI.wixext.dll","df0f7f750cd0f7652160756250f2450f281f9b28631a8f9cf27bb16e0edd16e7"),
            Map.entry("WixToolset.Util.wixext.dll","df6e54f5f0e02136211b2a0c6dfe6b18822ed2df670d4e68f8de6ce520865994"),
            Map.entry("WixToolset.BootstrapperApplications.wixext.dll","2c8502dad790de43b4111c68addf09519385840f64958577e0b29d8195d2f87c"),
            Map.entry("WixToolset.Core.Burn.dll","e8bde2bfeb06b17cd76dabd9b8f46f10c0bc75623ca5638854def131d9a904b4"),
            Map.entry("burn.exe","34a65c5ce49e42b07574eab47c681d2c3fb4dd18c93392d1fedcfad24ab0f1f5"));
    private final Path tools;
    private final boolean accepted;
    public Wix(Path tools) { this(tools,false); }
    public Wix(Path tools, boolean accepted) {
        this.tools = tools.toAbsolutePath().normalize();
        this.accepted = accepted;
    }

    public boolean accepted() { return accepted; }

    public void requireConsent() throws IOException {
        if (!accepted) throw new IOException(text("wix.consent"));
    }

    public String agreement() throws IOException {
        Path file = tools.resolve("OSMFEULA.txt");
        verify(file);
        return Files.readString(file);
    }

    private Path extension(String name) { return tools.resolve("extensions/WixToolset." + name + ".wixext.dll"); }
    private Path exe() { return tools.resolve("wix.exe"); }
    public List<Path> required(boolean bundle) {
        var paths = new ArrayList<>(List.of(exe(), tools.resolve("OSMFEULA.txt"), tools.resolve("wix.dll"), tools.resolve("wix.runtimeconfig.json"),
                tools.resolve("WixToolset.Core.dll"), tools.resolve("WixToolset.Core.WindowsInstaller.dll"),
                tools.resolve("runtimes/win-x64/native/wixnative.exe"),
                tools.resolve("dotnet/host/fxr"), tools.resolve("dotnet/shared/Microsoft.NETCore.App"),
                extension("UI"), extension("Util")));
        if (bundle) paths.addAll(List.of(extension("BootstrapperApplications"), tools.resolve("x64/burn.exe"),
                tools.resolve("WixToolset.Core.Burn.dll")));
        return paths;
    }

    private ProcessBuilder process(List<String> args, Path dir) {
        ProcessBuilder pb = new ProcessBuilder(args).directory(dir.toFile());
        pb.environment().put("DOTNET_ROOT_X64", tools.resolve("dotnet").toString());
        pb.environment().put("DOTNET_ROOT", tools.resolve("dotnet").toString());
        pb.environment().put("DOTNET_CLI_UI_LANGUAGE", "en-US");
        return pb;
    }

    private static void verify(Path path) throws IOException {
        if (!Files.exists(path)) throw new IOException(text("wix.component","path",path));
        String expected = HASHES.get(path.getFileName().toString());
        if (expected!=null) {
            try {
                var sha=java.security.MessageDigest.getInstance("SHA-256");
                if (!HexFormat.of().formatHex(sha.digest(Files.readAllBytes(path))).equals(expected))
                    throw new IOException(text("wix.mismatch",Map.of("version",VERSION,"path",path)));
            } catch (java.security.NoSuchAlgorithmException ex) {throw new IOException(ex);}
        }
    }

    public void check(boolean bundle, Runner runner) throws IOException, InterruptedException {
        for (Path path : required(bundle)) verify(path);
        for (String part : List.of("host/fxr/*/hostfxr.dll","shared/Microsoft.NETCore.App/*/coreclr.dll")) {
            var base=tools.resolve("dotnet/" + part.substring(0,part.indexOf('*')));
            try (var versions=Files.list(base)) {
                if (versions.noneMatch(dir -> Files.isRegularFile(dir.resolve(part.substring(part.lastIndexOf('/')+1)))))
                    throw new IOException(text("wix.dotnet","path",base));
            }
        }
        var lines = runner.run(process(List.of(exe().toString(), "--version"), tools));
        if (lines.stream().noneMatch(s -> s.strip().matches(java.util.regex.Pattern.quote(VERSION) + "(\\+.*)?")))
            throw new IOException(text("wix.version",Map.of("version",VERSION,"exe",exe(),"output",lines)));
    }

    public List<List<String>> commands(Path dir, boolean bundle) {
        var result = new ArrayList<List<String>>();
        result.add(List.of(exe().toString(), "build", "-arch", "x64", "-pdbtype", "none",
                "-intermediatefolder", dir.resolve("objects").toString(), "-ext", extension("UI").toString(),
                "-ext", extension("Util").toString(), "-o", dir.resolve("package.msi").toString(),
                dir.resolve("package.wxs").toString()));
        if (bundle) result.add(List.of(exe().toString(), "build", "-arch", "x64", "-pdbtype", "none",
                // Burn appends a long extension ID and its own resource tree here.
                "-intermediatefolder", dir.resolve("burn").toString(), "-ext", extension("BootstrapperApplications").toString(),
                "-o", dir.resolve("product.exe").toString(), dir.resolve("bundle.wxs").toString()));
        if (accepted) result.replaceAll(args -> {
            var build = new ArrayList<>(args);
            build.addAll(2, List.of("-acceptEula", EULA_ID));
            return List.copyOf(build);
        });
        return List.copyOf(result);
    }

    public Path build(Path image, Path launcher, Path dir, Options opts, Runner runner) throws IOException, InterruptedException {
        requireConsent();
        check(opts.bundle, runner);
        Files.createDirectories(dir);
        Path main = image.relativize(launcher);
        if (main.startsWith("..") || !Files.isRegularFile(launcher)) throw new IOException(text("wix.launcher","path",launcher));
        Files.writeString(dir.resolve("package.wxs"), msi(image, main, opts));
        if (opts.bundle) Files.writeString(dir.resolve("bundle.wxs"), bundle(main, opts));
        for (var command : commands(dir, opts.bundle)) runner.run(process(command, dir));
        return dir.resolve(opts.bundle ? "product.exe" : "package.msi");
    }

    private static String xmlText(Object obj) {
        return obj.toString().replace("&","&amp;").replace("\"","&quot;").replace("<","&lt;")
                .replace(">","&gt;").replace("$(", "$$(");
    }

    private static String guid(String key) {
        return UUID.nameUUIDFromBytes(key.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String id(Path p) { return "x" + guid(p.toString()).replace("-", ""); }

    static String msi(Path image, Path launcher, Options o) throws IOException {
        String key = o.vendor + "|" + o.name + "|" + o.location.perUser;
        StringBuilder xml = new StringBuilder("""
                <Wix xmlns="%s" xmlns:ui="%s/ui">
                <Package Name="%s" Manufacturer="%s" Version="%s" UpgradeCode="%s" Scope="%s"
                         Language="2052" Codepage="65001" InstallerVersion="500">
                  <SummaryInformation Description="%s" Codepage="936"/>
                  <MajorUpgrade DowngradeErrorMessage="A newer version is already installed."/>
                  <MediaTemplate EmbedCab="yes" CompressionLevel="high"/>
                """.formatted(NS,NS,xmlText(o.name),xmlText(o.vendor),o.version,guid(key),o.location.perUser ? "perUser" : "perMachine",xmlText(o.name)));
        if (o.icon != null) xml.append("<Icon Id=\"app.ico\" SourceFile=\"").append(xmlText(o.icon))
                .append("\"/><Property Id=\"ARPPRODUCTICON\" Value=\"app.ico\"/>\n");
        if (o.chooser && !o.bundle) xml.append("""
                <ui:WixUI Id="WixUI_InstallDir" InstallDirectory="INSTALLFOLDER"/>
                <UI>
                  <Publish Dialog="WelcomeDlg" Control="Next" Event="NewDialog" Value="InstallDirDlg" Order="99" Condition="NOT Installed"/>
                  <Publish Dialog="InstallDirDlg" Control="Back" Event="NewDialog" Value="WelcomeDlg" Order="99"/>
                </UI>
                """);
        Path path = Path.of(o.location.path);
        if (o.location.absolute()) {
            // A choice made in the MSI UI or supplied by Burn takes precedence over the preset.
            xml.append("<SetProperty Id=\"INSTALLFOLDER\" Before=\"CostFinalize\" Condition=\"NOT INSTALLFOLDER AND NOT Installed\" Value=\"")
                    .append(xmlText(path)).append("\"/>\n");
        }
        xml.append("<StandardDirectory Id=\"").append(o.location.base()).append("\">");
        int parents = o.location.absolute() ? 0 : path.getNameCount()-1;
        for (int i=0;i<parents;i++) {
            xml.append("<Directory Id=\"InstallParent").append(i).append("\" Name=\"")
                    .append(xmlText(path.getName(i))).append("\">");
        }
        xml.append("<Directory Id=\"INSTALLFOLDER\" Name=\"").append(xmlText(path.getFileName())).append("\">\n");
        StringBuilder refs = new StringBuilder();
        appendDirectory(xml, refs, image, Path.of(""), launcher, o, key);
        return xml.append("</Directory>".repeat(parents+1)).append("</StandardDirectory><Feature Id=\"Complete\" Title=\"").append(xmlText(o.name))
                .append("\" Level=\"1\">").append(refs).append("</Feature></Package></Wix>\n").toString();
    }

    private static void appendDirectory(StringBuilder xml, StringBuilder refs, Path image, Path relative,
                                        Path launcher, Options o, String key) throws IOException {
        List<Path> entries;
        try (var files = Files.list(image.resolve(relative))) { entries = files.sorted().toList(); }
        if (entries.isEmpty()) {
            String id = id(relative);
            xml.append("<Component Id=\"").append(id).append("\" Guid=\"").append(guid(key + "|" + relative))
                    .append("\"><CreateFolder/></Component>\n");
            refs.append("<ComponentRef Id=\"").append(id).append("\"/>");
        }
        for (Path file : entries) {
            Path path = image.relativize(file);
            String name = xmlText(file.getFileName()), id = id(path);
            if (Files.isSymbolicLink(file)) throw new IOException(text("wix.link","path",file));
            if (Files.isDirectory(file)) {
                xml.append("<Directory Id=\"").append(id).append("\" Name=\"").append(name).append("\">\n");
                appendDirectory(xml, refs, image, path, launcher, o, key);
                xml.append("</Directory>\n");
            } else {
                xml.append("<Component Id=\"C").append(id).append("\" Guid=\"").append(guid(key + "|" + path))
                        .append("\"><File Id=\"").append(id).append("\" Name=\"").append(name)
                        .append("\" KeyPath=\"yes\" Source=\"").append(xmlText(file)).append("\">");
                if (path.equals(launcher)) {
                    String working = path.getParent() == null ? "INSTALLFOLDER" : id(path.getParent());
                    if (o.shortcuts.menu) xml.append(shortcut("ProgramMenuFolder", working, o.name));
                    if (o.shortcuts.desktop) xml.append(shortcut("DesktopFolder", working, o.name));
                    if (o.shortcuts.startup) xml.append(shortcut("StartupFolder", working, o.name));
                }
                xml.append("</File></Component>\n");
                refs.append("<ComponentRef Id=\"C").append(id).append("\"/>");
            }
        }
    }

    private static String shortcut(String directory, String working, String name) {
        return "<Shortcut Id=\"link" + directory + "\" Directory=\"" + directory + "\" Name=\"" + xmlText(name)
                + "\" WorkingDirectory=\"" + working + "\" Advertise=\"yes\"/>";
    }

    static String bundle(Path launcher, Options o) {
        String folder = xmlText(o.location.burnPath());
        String working = "[InstallFolder]" + (launcher.getParent()==null ? "" : "\\" + xmlText(launcher.getParent()));
        return """
                <Wix xmlns="%s" xmlns:bal="%s/bal">
                <Bundle Name="%s" Manufacturer="%s" Version="%s" UpgradeCode="%s" Compressed="yes" %s>
                  <Variable Name="InstallFolder" Type="formatted" Value="%s" Persisted="yes"/>
                  <BootstrapperApplication>
                    <bal:WixStandardBootstrapperApplication Theme="hyperlinkLicense" LicenseUrl=""
                      SuppressOptionsUI="%s" ShowVersion="yes" %s/>
                  </BootstrapperApplication>
                  <Chain>
                    <MsiPackage SourceFile="package.msi" Compressed="yes" Visible="no">
                      <MsiProperty Name="INSTALLFOLDER" Value="[InstallFolder]"/>
                    </MsiPackage>
                  </Chain>
                </Bundle></Wix>
                """.formatted(NS,NS,xmlText(o.name),xmlText(o.vendor),o.version,guid("bundle|" + o.vendor + "|" + o.name + "|" + o.location.perUser),
                o.icon == null ? "" : "IconSourceFile=\"" + xmlText(o.icon) + "\"", folder, o.chooser ? "no" : "yes",
                o.runAfter ? "LaunchTarget=\"[InstallFolder]\\" + xmlText(launcher) + "\" LaunchWorkingFolder=\"" + working + "\"" : "");
    }
}
