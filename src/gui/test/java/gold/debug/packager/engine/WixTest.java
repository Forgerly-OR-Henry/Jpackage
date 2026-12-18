package gold.debug.packager.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.InputSource;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;

import static gold.debug.packager.Fixtures.sample;
import static org.junit.jupiter.api.Assertions.*;

class WixTest {
    private static org.w3c.dom.Element bootstrapper(Path launcher, boolean run) throws Exception {
        var options = new Wix.Options("App & Co","1.0.0","Demo",null,new Wix.Shortcuts(true,true,false),
                Wix.Location.of(false,"App & Co",null),true,run,true);
        String source = Wix.bundle(launcher,options);
        var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(source)));
        return (org.w3c.dom.Element) doc.getElementsByTagName("bal:WixStandardBootstrapperApplication").item(0);
    }

    @Test void buildConsentIsExplicitForBothCommands() {
        var tools=Path.of("tools/wix");
        var work=Path.of("work");
        var pending=new Wix(tools);
        assertThrows(java.io.IOException.class,pending::requireConsent);
        assertTrue(pending.commands(work,true).stream().noneMatch(c -> c.contains("-acceptEula")));
        var confirmed=new Wix(tools,true);
        assertDoesNotThrow(confirmed::requireConsent);
        var commands=confirmed.commands(work,true);
        assertEquals(2,commands.size());
        for (var command:commands) assertEquals(java.util.List.of("build","-acceptEula","wix7"),command.subList(1,4));
        assertFalse(new Wix(tools).accepted());
    }

    @Test void burnHasRoomForItsNestedThemeResources() {
        Path work=Path.of("staging");
        var commands=new Wix(Path.of("tools/wix")).commands(work,true);
        var msi=commands.getFirst();
        var burn=commands.getLast();
        var folder=Path.of(burn.get(burn.indexOf("-intermediatefolder")+1));
        assertEquals(work,folder.getParent());
        assertNotEquals(msi.get(msi.indexOf("-intermediatefolder")+1),folder.toString());
        // Regression: a 148-character staging path pushed the WiX 7 theme to 260 characters.
        String theme="WixToolset.BootstrapperApplications.wixext_quw0eE-a2SZJ6yryHrhjCgswlm8/wix-ir/HyperlinkTheme.xml";
        assertTrue(148+1+folder.getFileName().resolve(theme).toString().length()<260);
    }

    @Test void startupShortcutIsIndependentOfDesktopAndStartMenu(@TempDir Path image) throws Exception {
        var launcher=Path.of("bin/App.exe");
        Files.createDirectories(image.resolve("bin"));
        Files.createFile(image.resolve(launcher));
        for (var startup : new boolean[]{false,true}) {
            var options=new Wix.Options("App","1.0.0","Demo",null,new Wix.Shortcuts(false,false,startup),
                    Wix.Location.of(true,"App","Gold & Co/Tools"),false,false,true);
            var msi=Wix.msi(image,launcher,options);
            assertEquals(startup,msi.contains("<Shortcut "));
            assertEquals(startup,msi.contains("Directory=\"StartupFolder\""));
            assertFalse(msi.contains("DesktopFolder"));
            assertFalse(msi.contains("ProgramMenuFolder"));
            assertTrue(msi.contains("<StandardDirectory Id=\"LocalAppDataFolder\">"));
            assertTrue(msi.contains("Name=\"Gold &amp; Co\""));
            var bundle=Wix.bundle(launcher,options);
            assertTrue(bundle.contains("[LocalAppDataFolder]Gold &amp; Co\\Tools"));
            assertTrue(bundle.contains("SuppressOptionsUI=\"yes\""));
        }
    }

    @Test void targetDirectoryUsesTheChosenScopeAndRejectsAmbiguousPaths() {
        assertEquals("%ProgramFiles%\\App",Wix.Location.of(false,"App",null).display());
        assertEquals("%LOCALAPPDATA%\\App",Wix.Location.of(true,"App",null).display());
        assertEquals("D:\\Apps\\Demo",Wix.Location.of(true,"App","D:/Apps/Demo/").display());
        for (String path : new String[]{"","D:\\","D:Apps","\\Apps","\\\\server\\share","..\\app",
                "x//y","NUL.txt","app.","app ","[InstallFolder]\\App","%TEMP%\\App"}) {
            assertThrows(IllegalArgumentException.class,()->Wix.Location.of(false,"App",path),path);
        }
    }

    @Test void launchFromTheDirectoryContainingTheExecutable() throws Exception {
        var nested=bootstrapper(Path.of("bin & resources/sub dir/"+sample("program")),true);
        assertEquals("[InstallFolder]\\bin & resources\\sub dir\\"+sample("program"),nested.getAttribute("LaunchTarget"));
        assertEquals("[InstallFolder]\\bin & resources\\sub dir",nested.getAttribute("LaunchWorkingFolder"));
        var flat=bootstrapper(Path.of("app.exe"),true);
        assertEquals("[InstallFolder]\\app.exe",flat.getAttribute("LaunchTarget"));
        assertEquals("[InstallFolder]",flat.getAttribute("LaunchWorkingFolder"));
        var disabled=bootstrapper(Path.of("app.exe"),false);
        assertFalse(disabled.hasAttribute("LaunchTarget"));
        assertFalse(disabled.hasAttribute("LaunchWorkingFolder"));
    }
}
