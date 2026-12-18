package gold.debug.packager.ui;

import com.formdev.flatlaf.FlatLaf;
import gold.debug.packager.AppMain;
import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.Settings;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.ui.Studio.Page;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.swing.*;
import javax.swing.plaf.basic.BasicTreeUI;

import static gold.debug.packager.Fixtures.sample;
import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class StudioTest {
    @TempDir Path dir;

    private void withStudio(Consumer<Studio> test) throws Exception {
        var store=new ConfigStore(dir);
        SwingUtilities.invokeAndWait(() -> {
            String previousLanguage=MessageCatalog.locale().toLanguageTag();
            var settings=new Settings();
            AppMain.language(settings.language);
            AppMain.theme("light");
            settings.theme="light";
            settings.maven="";
            var studio=new Studio(store,settings);
            try { test.accept(studio); }
            finally {
                // Discard edits in both temporary profiles without opening a modal dialog.
                studio.draft.dirty=false;
                studio.switchMode(studio.draft.profile.mode==JAVA ? FOLDER : JAVA);
                studio.draft.dirty=false;
                studio.close(() -> {});
                AppMain.language(previousLanguage);
                AppMain.theme("light");
            }
        });
    }

    private static Stream<Component> children(Container root) {
        return Arrays.stream(root.getComponents()).flatMap(c -> c instanceof Container container
                ? Stream.concat(Stream.of(c),children(container)) : Stream.of(c));
    }

    private static List<String> buttons(Container parent) {
        return children(parent).filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast)
                .map(AbstractButton::getText).filter(Objects::nonNull).toList();
    }

    private static AbstractButton button(Studio studio,String title) {
        return children(studio).filter(c -> c instanceof AbstractButton b &&
                        (title.equals(b.getText()) || title.equals(b.getAccessibleContext().getAccessibleName())))
                .map(AbstractButton.class::cast).findFirst().orElseThrow(() -> new AssertionError(title));
    }

    private static JTextField input(Studio studio,String hint) {
        return children(studio).filter(c -> c instanceof JTextField field
                        && hint.equals(field.getClientProperty("JTextField.placeholderText")))
                .map(JTextField.class::cast).findFirst().orElseThrow(() -> new AssertionError(hint));
    }

    private static JComboBox<?> choices(Studio studio,String first) {
        return children(studio).filter(c -> c instanceof JComboBox<?> box
                        && box.getItemCount()>0 && first.equals(box.getItemAt(0)))
                .map(JComboBox.class::cast).findFirst().orElse(null);
    }

    private static void layout(Container c) {
        c.doLayout();
        for (Component child:c.getComponents()) if (child instanceof Container panel) layout(panel);
    }

    private static Rectangle bounds(Studio studio,String name) {
        var button=button(studio,name);
        return SwingUtilities.convertRectangle(button.getParent(),button.getBounds(),studio);
    }

    private static void assertInViewport(Studio studio,String title) {
        var control=button(studio,title);
        var viewport=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,control);
        var rect=SwingUtilities.convertRectangle(control.getParent(),control.getBounds(),viewport);
        assertTrue(rect.width>0 && rect.height>0 && new Rectangle(viewport.getSize()).contains(rect),
                () -> title+" outside "+viewport.getSize()+": "+rect);
    }

    @Test void changingLanguagesRefreshesBothModesAndKeepsTheDraftAndLogs() throws Exception {
        withStudio(s -> {
            var format=java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
            String original=sample("chinese.name");
            input(s,text("entry.classHint")).setText("sample.Entry");
            s.log.append("old log");
            s.draft.layout.move("runtime","jdk/runtime");
            var javaDraft=s.draft;
            s.showPage(Page.LAYOUT);
            s.switchMode(FOLDER);
            input(s,text("folder.prompt")).setText(dir.toString());
            var folderDraft=s.draft;
            s.showPage(Page.SETTINGS);
            choices(s,original).setSelectedItem("English");
            assertEquals("en",s.settings.language);
            assertEquals("en",assertDoesNotThrow(() -> ConfigStore.read(s.store.settings,Settings.class)).language);
            assertTrue(button(s,"Settings").isSelected());
            assertEquals("Light",choices(s,"System").getSelectedItem());
            assertEquals("Debug mode",s.store.runtime.mode().title());
            assertEquals("Runtime",Profile.Role.RUNTIME.title());
            assertEquals("Cancel",UIManager.getString("OptionPane.cancelButtonText",JComponent.getDefaultLocale()));
            var englishPicker=new JFileChooser();
            assertEquals("Open",englishPicker.getUI().getApproveButtonText(englishPicker));
            assertEquals(format,java.util.Locale.getDefault(java.util.Locale.Category.FORMAT));
            button(s,"Back").doClick(0);
            assertEquals(Page.FILES,s.page);
            assertSame(folderDraft,s.draft);
            assertEquals(dir.toString(),s.draft.profile.folder);
            button(s,"Java app").doClick(0);
            assertSame(javaDraft,s.draft);
            assertEquals(Page.LAYOUT,s.page);
            assertEquals("sample.Entry",s.draft.profile.mainClass);
            assertEquals("old log",s.log.getText());
            assertTrue(button(s,"Copy").getToolTipText().startsWith("Copy ("));
            assertTrue(button(s,"Undo").isEnabled());
            button(s,"Settings").doClick(0);
            choices(s,original).setSelectedItem(original);
            assertEquals("zh-CN",assertDoesNotThrow(() -> ConfigStore.read(s.store.settings,Settings.class)).language);
            assertTrue(button(s,sample("chinese.settings")).isSelected());
            assertEquals(sample("chinese.ready"),s.status.getText());
            assertEquals(sample("chinese.debug"),s.store.runtime.mode().title());
            assertEquals(sample("chinese.cancel"),UIManager.getString("OptionPane.cancelButtonText",JComponent.getDefaultLocale()));
            var picker=new JFileChooser();
            assertEquals(sample("chinese.open"),picker.getUI().getApproveButtonText(picker));
            assertEquals(format,java.util.Locale.getDefault(java.util.Locale.Category.FORMAT));
            button(s,text("settings.back")).doClick(0);
            assertEquals(Page.LAYOUT,s.page);
            assertTrue(button(s,sample("chinese.copy")).getToolTipText().startsWith(sample("chinese.copy")));
            assertTrue(button(s,sample("chinese.start")).isEnabled());
            assertEquals("old log",s.log.getText());
            button(s,text("action.undo")).doClick(0);
            assertEquals("runtime",s.draft.profile.item(Profile.Role.RUNTIME).path());
            s.switchMode(FOLDER);
            assertEquals(dir.toString(),s.draft.profile.folder);
        });
    }

    @Test void pendingMavenImportSurvivesAnImmediateLanguageChange() throws Exception {
        withStudio(s -> {
            assertFalse(s.mavenReady());
            var tag=s.settings.language.equals("en") ? "zh-CN" : "en";
            s.applyLanguage(tag);
            assertTrue(s.pendingMaven);
            assertEquals(text("settings.needed"),s.status.getText());
            assertTrue(button(s,text("settings.resumeMaven")).isEnabled());
            assertEquals(tag,s.settings.language);
            assertFalse(s.draft.dirty);
        });
    }

    @Test void launchAndNewOpenTheCurrentEditorDirectly() throws Exception {
        withStudio(s -> {
            assertEquals(Page.ENTRY,s.page);
            assertEquals(JAVA,s.draft.profile.mode);
            assertTrue(button(s,text("mode.java")).isSelected());
            assertTrue(button(s,text("nav.entry")).isSelected());
            var sources=choices(s,text("entry.maven"));
            assertNotNull(sources);
            assertEquals(List.of(text("entry.maven"),text("entry.jar"),text("entry.idea"),text("entry.manual")),
                    java.util.stream.IntStream.range(0,sources.getItemCount()).mapToObj(sources::getItemAt).toList());
            assertTrue(buttons(s).containsAll(List.of(text("entry.choose"),text("nav.profileSettings"),text("output.build"))));
            assertFalse(buttons(s).contains(text("profile.open")));
            s.setSize(984,603);
            for (int i=0;i<3;i++) layout(s);
            assertInViewport(s,text("entry.add"));
            assertInViewport(s,text("output.check"));
            assertNull(choices(s,text("theme.system")));
            button(s,text("nav.info")).doClick(0);
            button(s,text("nav.profileSettings")).doClick(0);
            button(s,text("common.new")).doClick(0);
            assertEquals(Page.ENTRY,s.page);
            button(s,text("mode.folder")).doClick(0);
            assertEquals(Page.FILES,s.page);
            assertTrue(button(s,text("mode.folder")).isSelected());
            assertTrue(buttons(s).containsAll(List.of(text("nav.folder"),text("nav.options"),text("nav.log"),text("nav.settings"))));
            assertTrue(children(s).noneMatch(OptionSwitch.class::isInstance));
            assertFalse(buttons(s).contains(text("options.console")));
            assertNull(choices(s,text("theme.system")));
            assertNull(choices(s,text("entry.maven")));
            button(s,text("nav.log")).doClick(0);
            button(s,text("nav.profileSettings")).doClick(0);
            button(s,text("common.new")).doClick(0);
            assertEquals(Page.FILES,s.page);
            assertEquals(FOLDER,s.draft.profile.mode);
        });
    }

    @Test void switchingModesPreservesEditsHistoryAndLog() throws Exception {
        withStudio(s -> {
            var java=s.draft;
            input(s,text("entry.classHint")).setText("example.App");
            input(s,text("output.choose")).setText(dir.resolve("java").toString());
            java.layout.move("runtime","core/java/jre");
            s.log.append("Java log");
            button(s,text("nav.layout")).doClick(0);
            button(s,text("mode.folder")).doClick(0);
            var folder=s.draft;
            assertFalse(folder.dirty);
            assertEquals("",s.log.getText());
            assertEquals("",input(s,text("output.choose")).getText());
            input(s,text("folder.prompt")).setText(dir.toString());
            input(s,text("output.choose")).setText(dir.resolve("installer").toString());
            s.log.append("folder log");
            button(s,text("mode.java")).doClick(0);
            assertSame(java,s.draft);
            assertEquals(Page.LAYOUT,s.page);
            assertTrue(java.dirty);
            assertEquals("Java log",s.log.getText());
            assertEquals("core/java/jre",java.profile.item(Profile.Role.RUNTIME).path());
            button(s,text("action.undo")).doClick(0);
            assertEquals("runtime",java.profile.item(Profile.Role.RUNTIME).path());
            button(s,text("nav.entry")).doClick(0);
            assertEquals("example.App",input(s,text("entry.classHint")).getText());
            assertEquals(dir.resolve("java").toString(),input(s,text("output.choose")).getText());
            button(s,text("mode.folder")).doClick(0);
            assertSame(folder,s.draft);
            assertTrue(folder.dirty);
            assertEquals("folder log",s.log.getText());
            assertEquals(dir.toString(),input(s,text("folder.prompt")).getText());
            assertEquals(dir.resolve("installer").toString(),input(s,text("output.choose")).getText());
        });
    }

    @Test void buildChecksShowTheEngineAndTargetWithoutAnEngineJdkField() throws Exception {
        withStudio(s -> {
            for (String lang:List.of("zh-CN","en")) {
                s.showPage(Page.OPTIONS);
                s.applyLanguage(lang);
                s.updatePlan();
                var checks=children(s).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                        .map(JTextArea::getText).filter(t -> t.contains(text("output.engine"))).findFirst().orElseThrow();
                assertEquals(2,checks.lines().count());
                assertTrue(checks.contains(text("output.java","version",25)));
                s.showPage(Page.SETTINGS);
                var inputs=children(s).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .filter(JTextField::isEditable).map(f -> f.getClientProperty("JTextField.placeholderText")).toList();
                assertEquals(List.of(text("settings.selectMaven"),"tools/jpackage","tools/wix"),inputs);
            }
        });
    }

    @Test void settingsAreGlobalAndReturnToThePreviousPage() throws Exception {
        withStudio(s -> {
            button(s,text("nav.info")).doClick(0);
            button(s,text("nav.settings")).doClick(0);
            assertEquals(Page.SETTINGS,s.page);
            assertTrue(button(s,text("nav.settings")).isSelected());
            assertFalse(buttons(s).contains(text("output.build")));
            assertTrue(buttons(s).containsAll(List.of(text("settings.verify"),text("settings.agreement"),text("settings.save"))));
            choices(s,text("theme.system")).setSelectedItem(text("theme.dark"));
            assertTrue(FlatLaf.isLafDark());
            assertEquals("dark",assertDoesNotThrow(() -> ConfigStore.read(s.store.settings,Settings.class)).theme);
            input(s,text("settings.selectMaven")).setText(dir.toString());
            s.getActionMap().get("save").actionPerformed(null);
            assertEquals(dir.toString(),assertDoesNotThrow(() -> ConfigStore.read(s.store.settings,Settings.class)).maven);
            button(s,text("settings.back")).doClick(0);
            assertEquals(Page.INFO,s.page);
            assertFalse(s.draft.dirty);
            assertNull(choices(s,text("theme.system")));
            button(s,text("mode.folder")).doClick(0);
            button(s,text("nav.settings")).doClick(0);
            assertEquals(text("theme.dark"),choices(s,text("theme.system")).getSelectedItem());
            assertEquals(dir.toString(),input(s,text("settings.selectMaven")).getText());
            button(s,text("mode.folder")).doClick(0);
            assertEquals(Page.FILES,s.page);
            assertFalse(s.draft.dirty);
        });
    }

    @Test void componentLocationsAreGlobalAndShownRelativeToTheRuntimeHome() throws Exception {
        withStudio(s -> {
            button(s,text("nav.settings")).doClick(0);
            assertTrue(children(s).anyMatch(c -> c instanceof JLabel l && text("mode.debug").equals(l.getText())));
            assertEquals(dir.toString(),input(s,text("settings.root")).getText());
            assertFalse(input(s,text("settings.root")).isEditable());
            input(s,"tools/jpackage").setText("custom/Java");
            input(s,"tools/wix").setText("setup/wix7");
            assertTrue(children(s).anyMatch(c -> c instanceof JTextArea t
                    && t.getText().contains(dir.resolve("custom/Java/JPackage.exe").toString())
                    && t.getText().contains(dir.resolve("setup/wix7/wix.exe").toString())));
            button(s,text("settings.save")).doClick(0);
            var saved=assertDoesNotThrow(() -> ConfigStore.read(s.store.settings,Settings.class));
            assertEquals("custom/Java",saved.engineDirectory);
            assertEquals("setup/wix7",saved.wixDirectory);
            assertFalse(s.draft.dirty);
            button(s,text("mode.folder")).doClick(0);
            assertEquals(dir.resolve("setup/wix7"),s.tools().wix());
            button(s,text("nav.settings")).doClick(0);
            input(s,"tools/wix").setText("");
            assertEquals(dir.resolve("tools/wix"),s.tools().wix());
        });
    }

    @Test void openAndSaveUseTheProfilesOwnMode() throws Exception {
        var folder=new Profile();
        folder.mode=FOLDER;
        folder.format="exe";
        var file=dir.resolve(sample("profile"));
        ConfigStore.save(file,folder);
        withStudio(s -> {
            input(s,text("entry.classHint")).setText("app.Main");
            s.open(file);
            assertEquals(FOLDER,s.draft.profile.mode);
            assertEquals(Page.FILES,s.page);
            input(s,text("app.nameHint")).setText("Tool");
            button(s,text("nav.profileSettings")).doClick(0);
            assertTrue(children(s).anyMatch(c -> c instanceof JLabel l && text("profile.modified").equals(l.getText())));
            button(s,text("profile.save")).doClick(0);
            assertFalse(s.draft.dirty);
            assertTrue(children(s).anyMatch(c -> c instanceof JLabel l && text("profile.onDisk").equals(l.getText())));
            assertEquals(file.toString(),input(s,text("profile.noPath")).getText());
            assertEquals("Tool",assertDoesNotThrow(() -> ConfigStore.read(file,Profile.class)).name);
            button(s,text("mode.java")).doClick(0);
            assertTrue(s.draft.dirty);
            assertEquals("app.Main",s.draft.profile.mainClass);
            assertNull(s.draft.file);
            button(s,text("mode.folder")).doClick(0);
            assertEquals(file,s.draft.file);
        });
    }

    @Test void profileSettingsAndGlobalSettingsKeepTheirOwnActionsAndReturnToTheEditor() throws Exception {
        withStudio(s -> {
            for (String lang:List.of("zh-CN","en")) {
                s.applyLanguage(lang);
                s.showPage(Page.INFO);
                var file=dir.resolve(lang+".json");
                s.draft.file=file;
                input(s,text("app.nameHint")).setText("Tool-"+lang);
                button(s,text("nav.profileSettings")).doClick(0);
                assertEquals(Page.PROFILE,s.page);
                assertTrue(button(s,text("nav.profileSettings")).isSelected());
                assertTrue(buttons(s).containsAll(List.of(text("profile.open"),text("common.new"),
                        text("profile.save"),text("profile.saveAs"),text("settings.back"))));
                assertFalse(buttons(s).contains(text("settings.save")));
                assertFalse(buttons(s).contains(text("output.build")));
                assertFalse(input(s,text("profile.noPath")).isEditable());
                s.setSize(984,603);
                for (int i=0;i<3;i++) layout(s);
                for (String key:List.of("profile.open","common.new","profile.saveAs"))
                    assertInViewport(s,text(key));
                s.getActionMap().get("save").actionPerformed(null);
                assertEquals("Tool-"+lang,assertDoesNotThrow(() -> ConfigStore.read(file,Profile.class)).name);
                assertFalse(s.draft.dirty);
                button(s,text("nav.settings")).doClick(0);
                assertFalse(buttons(s).contains(text("profile.save")));
                assertTrue(buttons(s).contains(text("settings.save")));
                button(s,text("nav.profileSettings")).doClick(0);
                button(s,text("settings.back")).doClick(0);
                assertEquals(Page.INFO,s.page);
                assertEquals(file,s.draft.file);
                button(s,text("nav.profileSettings")).doClick(0);
                button(s,text("mode.java")).doClick(0);
                assertEquals(Page.INFO,s.page);
            }
        });
    }

    @Test void missingMavenToolsOnlyOpenSettingsOnRequest() throws Exception {
        withStudio(s -> {
            assertEquals(Page.ENTRY,s.page);
            assertFalse(s.mavenReady());
            assertEquals(Page.SETTINGS,s.page);
            assertTrue(buttons(s).contains(text("settings.resumeMaven")));
            input(s,text("settings.selectMaven")).setText(dir.toString());
            assertEquals(dir.toString(),s.settings.maven);
            assertEquals(System.getProperty("java.home"),s.draft.profile.javaHome);
            assertFalse(s.mavenReady());
            assertEquals(text("settings.needed"),s.status.getText());
            button(s,text("settings.back")).doClick(0);
            button(s,text("nav.settings")).doClick(0);
            assertFalse(buttons(s).contains(text("settings.resumeMaven")));
        });
    }

    private static void select(JTree tree,String entry) {
        for (int row=0;row<tree.getRowCount();row++) {
            var name=tree.getPathForRow(row).getLastPathComponent().toString();
            if (name.equals(entry)) { tree.setSelectionRow(row);return; }
        }
        fail("Missing item "+entry);
    }

    private static void key(JTree tree,String name) {
        var id=tree.getInputMap().get(KeyStroke.getKeyStroke(name));
        var action=tree.getActionMap().get(id);
        assertNotNull(action,name);
        assertTrue(action.isEnabled(),name);
        action.actionPerformed(new java.awt.event.ActionEvent(tree,0,name));
    }

    @Test void layoutToolbarUsesOneRowOfAccessibleIconsAndContextSensitiveActions() throws Exception {
        withStudio(s -> {
            button(s,text("nav.layout")).doClick(0);
            s.setSize(984,603);
            for (int i=0;i<3;i++) layout(s);
            var toolbar=children(s).filter(LayoutToolbar.class::isInstance).map(LayoutToolbar.class::cast)
                    .findFirst().orElseThrow();
            var buttons=Arrays.stream(toolbar.getComponents()).filter(JButton.class::isInstance)
                    .map(JButton.class::cast).toList();
            assertEquals(List.of(text("common.new"),text("action.cut"),text("action.copy"),text("action.paste"),text("action.rename"),text("action.remove"),text("action.undo"),text("action.redo"),text("layout.more")),
                    buttons.stream().map(b -> b.getAccessibleContext().getAccessibleName()).toList());
            int last=0;
            for (var b:buttons) {
                assertEquals(buttons.getFirst().getY(),b.getY());
                assertTrue(b.getWidth()>=32 && b.getX()>=last);
                last=b.getX()+b.getWidth();
                assertTrue(last<=toolbar.getWidth());
                assertNotNull(b.getIcon());
                assertTrue(b.getToolTipText().contains(b.getAccessibleContext().getAccessibleName()));
                assertTrue(b.getText()==null || b.getText().isEmpty());
            }
            assertSame(LayoutIcon.NEW,buttons.getFirst().getIcon());
            assertTrue(buttons.getFirst().getWidth()<=50);
            assertTrue(buttons.getFirst().isEnabled());
            for (var name:List.of(text("action.cut"),text("action.copy"),text("action.paste"),text("action.rename"),text("action.remove"),text("action.undo"),text("action.redo"))) assertFalse(button(s,name).isEnabled());
            var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
            select(tree,"runtime");
            assertTrue(button(s,text("action.cut")).isEnabled());
            assertTrue(button(s,text("action.rename")).isEnabled());
            assertFalse(button(s,text("action.copy")).isEnabled());
            assertFalse(button(s,text("action.remove")).isEnabled());
            assertFalse(buttons.getFirst().isEnabled());
            key(tree,"ctrl X");
            assertTrue(s.draft.layout.isCut("runtime"));
            key(tree,"ESCAPE");
            assertFalse(s.draft.layout.isCut("runtime"));
            assertFalse(s.draft.dirty);
        });
    }

    @Test void outputTreeSeparatesNamesAndRightAlignedRolesAcrossLanguagesAndWidths() throws Exception {
        withStudio(s -> {
            String file="long-dependency-name-".repeat(4)+"1.0.jar";
            String path="app/lib/data/"+file;
            s.draft.layout.add(List.of(new Profile.Item("jar:long",Profile.Role.DEPENDENCY,file,path)));
            s.showPage(Page.LAYOUT);
            for (String language:List.of("zh-CN","en")) {
                s.applyLanguage(language);
                s.applyTheme(language.equals("en") ? "dark" : "light");
                var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
                for (int width:List.of(984,1244)) {
                    s.setSize(width,603);
                    for (int i=0;i<3;i++) layout(s);
                    assertEquals(tree.getParent().getWidth(),tree.getWidth());
                    int right=-1;
                    for (var item:s.draft.profile.items) {
                        String filename=Layout.leaf(item.path());
                        select(tree,filename);
                        var selected=tree.getSelectionPath();
                        int row=tree.getRowForPath(selected);
                        var bounds=tree.getRowBounds(row);
                        var parent=tree.getPathBounds(selected.getParentPath());
                        assertTrue(bounds.x-parent.x>=24);
                        var cell=(Container)tree.getCellRenderer().getTreeCellRendererComponent(tree,
                                selected.getLastPathComponent(),true,false,true,row,false);
                        cell.setSize(tree.getWidth()-bounds.x-tree.getInsets().right,bounds.height);
                        cell.doLayout();
                        var name=(JLabel)cell.getComponent(0);
                        var role=(JLabel)cell.getComponent(1);
                        assertEquals(filename,name.getText());
                        assertNotNull(name.getIcon());
                        assertEquals(item.role().title(),role.getText());
                        assertTrue(name.getWidth()>0 && name.getX()+name.getWidth()<role.getX());
                        int edge=bounds.x+role.getX()+role.getWidth();
                        assertTrue(tree.getWidth()-edge<=16);
                        if (right!=-1) assertEquals(right,edge);
                        right=edge;
                        int y=bounds.y+bounds.height/2;
                        assertEquals(selected,tree.getPathForLocation(edge-2,y));
                        var hover=new MouseEvent(tree,MouseEvent.MOUSE_MOVED,0,0,edge-2,y,0,false);
                        assertEquals(item.path(),tree.getToolTipText(hover));
                    }
                }
                select(tree,"app");
                var branch=tree.getSelectionPath();
                tree.collapsePath(branch);
                assertFalse(tree.isExpanded(branch));
                tree.expandPath(branch);
                select(tree,file);
            }
        });
    }

    @Test void cfgSelectorUpdatesTreeReferencesAndUndoInBothLanguages() throws Exception {
        withStudio(s -> {
            s.setSize(984,603);
            s.draft.layout.move("app/MyApplication.cfg","settings/custom.cfg");
            s.showPage(Page.LAYOUT);
            for (String lang:List.of("zh-CN","en")) {
                s.applyLanguage(lang);
                for (int i=0;i<3;i++) layout(s);
                var mode=choices(s,text("layout.external"));
                assertNotNull(mode);
                assertEquals(0,mode.getSelectedIndex());
                assertTrue(mode.getWidth()>=mode.getPreferredSize().width);
                assertEquals(text("layout.embedded"),mode.getItemAt(1));
                var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
                select(tree,"custom.cfg");
                int count=tree.getRowCount();
                mode.setSelectedIndex(1);
                assertTrue(s.draft.dirty && s.draft.profile.embedConfig);
                assertEquals(count-2,tree.getRowCount());
                assertEquals(text("layout.embeddedHint"),mode.getToolTipText());
                var panel=(LayoutPanel)SwingUtilities.getAncestorOfClass(LayoutPanel.class,tree);
                var info=children(panel).filter(JTextArea.class::isInstance)
                        .map(JTextArea.class::cast).findFirst().orElseThrow();
                assertTrue(info.getText().contains(text("layout.embeddedIn","path","MyApplication.exe")));
                assertFalse(info.getText().contains("custom.cfg"));
                key(tree,"ctrl Z");
                assertEquals(0,mode.getSelectedIndex());
                select(tree,"custom.cfg");
                key(tree,"ctrl Y");
                assertEquals(1,mode.getSelectedIndex());
                mode.setSelectedIndex(0);
                select(tree,"custom.cfg");
                assertTrue(info.getText().contains("settings/custom.cfg"));
            }
            s.draft.layout.defaults();
            s.showPage(Page.LAYOUT);
            var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
            select(tree,"app");
            int row=tree.getLeadSelectionRow();
            choices(s,text("layout.external")).setSelectedIndex(1);
            select(tree,"app");
            assertEquals(row,tree.getLeadSelectionRow());
            s.switchMode(FOLDER);
            assertNull(choices(s,text("layout.external")));
        });
    }

    @Test void treeGuidesLeaveSpaceAroundExpandedAndCollapsedArrows() throws Exception {
        withStudio(s -> {
            s.showPage(Page.LAYOUT);
            s.setSize(984,603);
            for (int i=0;i<3;i++) layout(s);
            var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
            select(tree,"app");
            var app=tree.getSelectionPath();
            var folder=tree.getPathBounds(app);
            var root=tree.getRowBounds(0);
            var file=tree.getRowBounds(1);
            int x=folder.x-((BasicTreeUI)tree.getUI()).getRightChildIndent();
            int mid=folder.y+folder.height/2;
            int padding=folder.height/5;
            for (boolean expanded:List.of(true,false)) {
                if (expanded) tree.expandPath(app);
                else tree.collapsePath(app);
                var image=new BufferedImage(tree.getWidth(),tree.getHeight(),BufferedImage.TYPE_INT_RGB);
                var g=image.createGraphics();
                try { tree.paint(g); } finally { g.dispose(); }

                // Sample the actual selection background so that the test is independent of the palette.
                int background=image.getRGB(folder.x-padding,mid+padding);
                assertEquals(background,image.getRGB(x,mid-padding));
                assertEquals(background,image.getRGB(x,mid+padding));
                assertEquals(background,image.getRGB(folder.x-padding,mid));
                assertNotEquals(background,image.getRGB(x,folder.y+1));
                int rootMid=root.y+root.height/2, fileMid=file.y+file.height/2;
                assertEquals(image.getRGB(root.x-padding,rootMid+padding),image.getRGB(root.x-padding,rootMid));
                assertNotEquals(image.getRGB(file.x-padding,fileMid+padding),image.getRGB(file.x-padding,fileMid));
            }
        });
    }

    @Test void clipboardUsesTheSameCommandsForButtonsKeyboardAndContextMenu() throws Exception {
        withStudio(s -> {
            s.draft.layout.add(List.of(new Profile.Item("file:test",Profile.Role.RESOURCE,"one.txt","data/one.txt")));
            button(s,text("nav.layout")).doClick(0);
            var tree=children(s).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
            select(tree,"one.txt");
            var copy=button(s,text("action.copy"));
            assertTrue(copy.getToolTipText().contains("Ctrl+C"));
            assertTrue(children(tree.getComponentPopupMenu()).anyMatch(c -> c instanceof JMenuItem item
                    && item.getAction()==copy.getAction()));
            copy.doClick(0);
            assertFalse(s.draft.dirty);
            key(tree,"ctrl V");
            assertTrue(s.draft.dirty);
            assertTrue(tree.getSelectionPath().getLastPathComponent().toString().startsWith("one - "+text("layout.copyName")+".txt"));
            key(tree,"ctrl X");
            select(tree,"runtime");
            assertFalse(button(s,text("action.paste")).isEnabled());
            select(tree,"app");
            button(s,text("action.paste")).doClick(0);
            assertTrue(s.draft.profile.items.stream().anyMatch(i -> i.path().equals("app/one - "+text("layout.copyName")+".txt")));
            assertFalse(button(s,text("action.paste")).isEnabled());
            key(tree,"ctrl Z");
            assertTrue(s.draft.profile.items.stream().anyMatch(i -> i.path().equals("data/one - "+text("layout.copyName")+".txt")));
            key(tree,"ctrl Y");
            select(tree,"one - "+text("layout.copyName")+".txt");
            key(tree,"DELETE");
            assertTrue(s.draft.profile.items.stream().noneMatch(i -> i.path().contains(text("layout.copyName"))));
            assertTrue(s.draft.profile.items.stream().anyMatch(i -> i.path().equals("data/one.txt")));
        });
    }

    @Test void narrowFormsKeepTheDependencyTableAndVmEditorUsable() throws Exception {
        withStudio(s -> {
            s.setSize(984,603);
            for (String tag:List.of("en","zh-CN")) {
                s.showPage(Page.SETTINGS);
                s.applyLanguage(tag);
                s.draft.profile.items.add(new Profile.Item("jar:test",Profile.Role.DEPENDENCY,
                        "library.jar","app/lib/library.jar"));
                s.showPage(Page.ENTRY);
                for (int i=0;i<3;i++) layout(s);
                var table=children(s).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                var viewport=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,table);
                assertTrue(viewport.getHeight()>=table.getRowHeight()*2);
                s.draft.profile.items.removeLast();
                s.draft.profile.runtimeMode=Profile.RuntimeMode.AUTO;
                s.showPage(Page.ENVIRONMENT);
                for (int i=0;i<3;i++) layout(s);
                var vm=children(s).filter(c -> c instanceof JTextArea a && a.isEditable())
                        .map(JTextArea.class::cast).findFirst().orElseThrow();
                assertTrue(vm.getHeight()>=75);
            }
        });
    }

    @Test void imageHintSharesTheTitleRowWithoutMovingSwitches() throws Exception {
        withStudio(s -> {
            s.showPage(Page.OPTIONS);
            for (String lang:List.of("zh-CN","en")) {
                s.applyLanguage(lang);
                var format=choices(s,text("output.image"));
                for (var size:List.of(new Dimension(984,603),new Dimension(1244,773))) {
                    s.setSize(size);
                    for (int n=0;n<3;n++) layout(s);
                    var title=children(s).filter(c -> c instanceof JLabel l && Page.OPTIONS.title().equals(l.getText()))
                            .findFirst().orElseThrow();
                    var hint=children(s).filter(c -> c instanceof JLabel l && text("options.image").equals(l.getText()))
                            .findFirst().orElseThrow();
                    assertSame(title.getParent(),hint.getParent());
                    assertEquals(title.getBounds().getCenterY(),hint.getBounds().getCenterY());
                    assertTrue(title.getX()+title.getPreferredSize().width<hint.getX());
                    assertTrue(hint.getX()+hint.getPreferredSize().width<=hint.getParent().getWidth());
                    var switches=children(s).filter(OptionSwitch.class::isInstance)
                            .map(c -> ((OptionSwitch)c).getText()).toList();
                    var positions=switches.stream().map(name -> bounds(s,name)).toList();
                    for (int index:List.of(1,2,0)) {
                        format.setSelectedIndex(index);
                        for (int n=0;n<3;n++) layout(s);
                        assertEquals(index==0,children(s).anyMatch(c -> c instanceof JLabel l && text("options.image").equals(l.getText())));
                        assertEquals(positions,switches.stream().map(name -> bounds(s,name)).toList());
                    }
                }
            }
        });
    }

    @Test void disabledSwitchesExplainWhyAndRememberTheirValuesAcrossFormats() throws Exception {
        withStudio(s -> {
            s.setSize(984,603);
            s.showPage(Page.OPTIONS);
            for (String lang:List.of("zh-CN","en")) {
                s.applyLanguage(lang);
                s.applyTheme(lang.equals("en") ? "dark" : "light");
                for (int n=0;n<3;n++) layout(s);
                var format=choices(s,text("output.image"));
                assertTrue(button(s,text("options.console")).isEnabled());
                assertTrue(children(s).noneMatch(JCheckBox.class::isInstance));
                for (String key:List.of("desktop","menu","startup","runAfter","perUser","folder","preset")) {
                    var control=button(s,text("options."+key));
                    assertInstanceOf(OptionSwitch.class,control);
                    assertFalse(control.isEnabled());
                    assertInViewport(s,control.getText());
                    var hover=new MouseEvent(control,MouseEvent.MOUSE_MOVED,0,0,
                            control.getWidth()-20,control.getHeight()/2,0,false);
                    String tip=text(key.equals("runAfter") ? "options.exeOnly" : "options.image");
                    assertEquals(tip,control.getToolTipText(hover));
                    assertEquals(tip,control.getAccessibleContext().getAccessibleDescription());
                    assertTrue(Arrays.asList(control.getMouseListeners()).contains(ToolTipManager.sharedInstance()));
                    boolean selected=control.isSelected();
                    control.doClick(0);
                    assertEquals(selected,control.isSelected());
                }
                format.setSelectedIndex(1);
                assertFalse(button(s,text("options.runAfter")).isEnabled());
                assertEquals(text("options.exeOnly"),button(s,text("options.runAfter")).getToolTipText());
                var startup=button(s,text("options.startup"));
                assertTrue(startup.isEnabled());
                startup.doClick(0);
                boolean selected=startup.isSelected();
                format.setSelectedIndex(2);
                assertTrue(button(s,text("options.runAfter")).isEnabled());
                assertEquals(selected,s.draft.profile.startup);
                format.setSelectedIndex(0);
                assertEquals(selected,button(s,text("options.startup")).isSelected());
            }
        });
    }

    @Test void folderOptionsHaveTheirOwnPageAndPersistWithTheFolderProfile() throws Exception {
        withStudio(s -> {
            s.switchMode(FOLDER);
            input(s,text("app.nameHint")).setText("Tool");
            assertTrue(children(s).noneMatch(OptionSwitch.class::isInstance));
            button(s,text("nav.options")).doClick(0);
            assertEquals(Page.OPTIONS,s.page);
            assertFalse(buttons(s).contains(text("options.console")));
            assertTrue(children(s).filter(OptionSwitch.class::isInstance).allMatch(Component::isEnabled));
            assertFalse(s.draft.profile.startup);
            for(String key:List.of("startup","runAfter","perUser","preset")) button(s,text("options."+key)).doClick(0);
            var field=input(s,text("options.pathHint"));
            assertEquals("Tool",field.getText());
            field.setText("Gold/Tool");
            assertTrue(children(s).anyMatch(c -> c instanceof JLabel l &&
                    text("options.destination","path","%LOCALAPPDATA%\\Gold\\Tool").equals(l.getText())));
            s.draft.file=dir.resolve("folder.json");
            s.getActionMap().get("save").actionPerformed(null);
            var saved=assertDoesNotThrow(() -> ConfigStore.read(s.draft.file,Profile.class));
            assertTrue(saved.startup && saved.runAfter && saved.perUser && saved.presetInstallDir);
            assertEquals("Gold/Tool",saved.installDir);
            button(s,text("nav.folder")).doClick(0);
            assertTrue(children(s).noneMatch(OptionSwitch.class::isInstance));
            s.switchMode(JAVA);
            assertFalse(s.draft.profile.startup || s.draft.profile.presetInstallDir);
        });
    }

    @Test void pagesRespectFormatAndSettingsStayAtBottomLeft() throws Exception {
        withStudio(s -> {
            for (var page:List.of(Page.ENTRY,Page.INFO,Page.ENVIRONMENT,Page.LAYOUT,Page.OPTIONS,Page.PREVIEW,Page.LOG)) {
                button(s,page.title()).doClick(0);
                assertEquals(page,s.page);
                assertTrue(buttons(s).contains(text("output.build")));
            }
            button(s,text("nav.options")).doClick(0);
            assertFalse(button(s,text("options.desktop")).isEnabled());
            assertTrue(buttons(s).contains(text("options.console")));
            choices(s,text("output.image")).setSelectedIndex(1);
            assertTrue(button(s,text("options.desktop")).isEnabled());
            button(s,text("nav.layout")).doClick(0);
            for (var mode:List.of(text("mode.java"),text("mode.folder"))) {
                button(s,mode).doClick(0);
                for (var size:List.of(new Dimension(984,603),new Dimension(1244,773))) {
                    s.setSize(size);
                    for (int i=0;i<3;i++) layout(s);
                    var settings=bounds(s,text("nav.settings"));
                    var profile=bounds(s,text("nav.profileSettings"));
                    assertTrue(settings.x<30 && settings.width>100);
                    assertEquals(settings.x,profile.x);
                    assertEquals(settings.width,profile.width);
                    assertTrue(profile.y>bounds(s,text("nav.log")).getMaxY());
                    assertTrue(settings.y>=profile.getMaxY() && settings.y-profile.getMaxY()<=8);
                    assertTrue(settings.y>size.height-110 && settings.getMaxY()<size.height);
                    assertTrue(bounds(s,text("mode.java")).getMaxX()<=bounds(s,text("mode.folder")).x);
                    assertEquals(size.width-16,bounds(s,text("mode.folder")).getMaxX());
                    assertTrue(bounds(s,text("mode.java")).y<30);
                    assertFalse(buttons(s).contains(text("profile.save")));
                    if (s.page==Page.FILES) assertInViewport(s,text("app.iconPreview"));
                    if (s.page==Page.LAYOUT) {
                        var end=button(s,text("layout.more"));
                        assertTrue(end.getWidth()>0 && end.getX()+end.getWidth()<=end.getParent().getWidth());
                    }
                }
            }
        });
    }
}
