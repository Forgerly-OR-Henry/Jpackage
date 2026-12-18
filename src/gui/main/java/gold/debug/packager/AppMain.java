package gold.debug.packager;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.FlatSystemProperties;
import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.RunModeResolver;
import gold.debug.packager.config.Settings;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.ui.Studio;

import java.awt.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

import static gold.debug.packager.language.MessageCatalog.text;

public final class AppMain {
    public static void main(String[] args) {
        final RunModeResolver.RuntimeLayout runtime;
        try { runtime=RunModeResolver.resolve(); }
        catch (IllegalArgumentException | IllegalStateException ex) {
            System.err.println(text("startup.commandFailed","reason",ex.getMessage()));
            System.exit(2);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                ConfigStore store = new ConfigStore(runtime);
                Settings settings = ConfigStore.read(store.settings,Settings.class);
                language(settings.language);
                theme(settings.theme);
                JFrame window = new JFrame("JPackage");
                var studio = new Studio(store,settings);
                window.setIconImage(Studio.icon());
                window.setContentPane(studio);
                window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
                window.addWindowListener(new java.awt.event.WindowAdapter() {
                    @Override public void windowClosing(java.awt.event.WindowEvent e) {
                        studio.close(window::dispose);
                    }
                    @Override public void windowActivated(java.awt.event.WindowEvent e) {
                        studio.followSystem();
                    }
                });
                var screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
                window.setMinimumSize(new Dimension(Math.min(1000,screen.width),Math.min(650,screen.height)));
                window.setSize(Math.min(1260,screen.width),Math.min(820,screen.height));
                window.setLocationRelativeTo(null);
                window.setVisible(true);
                Files.writeString(store.logs.resolve("application/startup.log"),LocalDateTime.now() + "  JPackage 1.0.0 · Java "
                        + Runtime.version()+" · "+store.runtime.mode().title()+" · "+store.home+"\n",
                        StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(null,text("startup.failed","reason",ex.getMessage()),
                        "JPackage",JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    public static void language(String tag) {
        MessageCatalog.language(tag);
        var locale=MessageCatalog.locale();
        // Swing's English strings live in its base bundle. The JVM fallback must
        // agree with the UI locale, even on a Chinese installation of Windows.
        Locale format=Locale.getDefault(Locale.Category.FORMAT);
        Locale.setDefault(locale);
        Locale.setDefault(Locale.Category.FORMAT,format);
        JComponent.setDefaultLocale(locale);
        UIManager.getDefaults().setDefaultLocale(locale);
        UIManager.getLookAndFeelDefaults().setDefaultLocale(locale);
    }

    public static void theme(String choice) {
        // An ad hoc classpath launch may omit the project's VM options.
        if (!FlatLaf.class.getModule().isNativeAccessEnabled())
            System.getProperties().putIfAbsent(FlatSystemProperties.USE_NATIVE_LIBRARY,"false");
        boolean dark = choice.equals("dark") || (choice.equals("system") && systemDark());
        FlatLaf.setup(dark ? new FlatDarkLaf() : new FlatLightLaf());
        UIManager.getLookAndFeelDefaults().setDefaultLocale(MessageCatalog.locale());
        UIManager.put("defaultFont",new javax.swing.plaf.FontUIResource("Microsoft YaHei UI",Font.PLAIN,14));
        for (var key : new String[]{"Button.arc","Component.arc","TextComponent.arc","CheckBox.arc","ProgressBar.arc"})
            UIManager.put(key,10);
        UIManager.put("Component.minimumHeight",32);
        UIManager.put("Button.minimumWidth",60);
        UIManager.put("ScrollBar.width",10);
        UIManager.put("ScrollBar.thumbArc",6);
        UIManager.put("Table.rowHeight",32);
        UIManager.put("Tree.rowHeight",28);
        UIManager.put("Component.focusWidth",1);
        UIManager.put("TabbedPane.tabHeight",40);
    }

    public static boolean systemDark() {
        try {
            var process = new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32/reg.exe").toString(),
                    "query","HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v","AppsUseLightTheme").redirectErrorStream(true).start();
            try {
                return process.waitFor(2,TimeUnit.SECONDS) && process.exitValue()==0
                        && process.inputReader().lines().anyMatch(s -> s.strip().endsWith("0x0"));
            } finally { if(process.isAlive())process.destroyForcibly().waitFor(); }
        } catch (Exception ignored) { return false; }
    }
}
