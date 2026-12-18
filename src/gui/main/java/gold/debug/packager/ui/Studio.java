package gold.debug.packager.ui;

import com.formdev.flatlaf.FlatLaf;
import gold.debug.packager.AppMain;
import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.RunModeResolver.RunMode;
import gold.debug.packager.config.Settings;
import gold.debug.packager.config.ToolPaths;
import gold.debug.packager.engine.Plan;
import gold.debug.packager.engine.Wix;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.MavenProjects;
import gold.debug.packager.service.RuntimeService;
import gold.debug.packager.service.Task;
import gold.debug.packager.util.FilesEx;

import java.awt.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.PlainDocument;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Mode.*;
import static gold.debug.packager.model.Profile.Source.*;
import static gold.debug.packager.ui.Widgets.*;

public final class Studio extends JPanel {
    enum Page {
        ENTRY("nav.entry",NavIcon.ENTRY), INFO("nav.info",NavIcon.INFO),
        ENVIRONMENT("nav.runtime",NavIcon.ENVIRONMENT), LAYOUT("nav.layout",NavIcon.LAYOUT),
        OPTIONS("nav.options",NavIcon.OPTIONS), FILES("nav.folder",NavIcon.FOLDER),
        PREVIEW("nav.preview",NavIcon.PREVIEW), LOG("nav.log",NavIcon.LOG),
        PROFILE("nav.profileSettings",NavIcon.PROFILE), SETTINGS("nav.settings",NavIcon.SETTINGS);

        private final String key;
        final NavIcon icon;
        Page(String key,NavIcon icon) { this.key=key;this.icon=icon; }
        String title() { return text(key); }
        boolean isSettings() { return this==PROFILE || this==SETTINGS; }
    }

    private static final List<Page> JAVA_PAGES = List.of(Page.ENTRY, Page.INFO, Page.ENVIRONMENT,
            Page.LAYOUT, Page.OPTIONS, Page.PREVIEW, Page.LOG);
    private static final List<Page> FOLDER_PAGES = List.of(Page.FILES, Page.OPTIONS, Page.LOG);

    // Only the active draft is rendered. Switching modes keeps the other draft in memory.
    static final class Draft {
        final Profile profile;
        final PlainDocument log = new PlainDocument();
        Layout layout;
        Page page;
        Path file;
        boolean dirty;
        UUID id = UUID.randomUUID();
        String status;

        Draft(Profile profile, Path file) {
            this.profile=profile;
            this.file=file;
            layout=new Layout(profile);
            page=profile.mode==FOLDER ? Page.FILES : Page.ENTRY;
            status=file==null ? text("common.ready") : text("profile.loaded","path",file);
        }
    }

    final ConfigStore store;
    final Settings settings;
    private final Map<Profile.Mode,Draft> drafts = new EnumMap<>(Profile.Mode.class);
    Draft draft;
    Page page;
    boolean pendingMaven;
    final JTextArea log = area("",14);
    final JLabel status = hint(text("common.ready"));
    private final JLabel version = hint("Windows x64    ·    1.0.0");
    private final JProgressBar progress = new JProgressBar();
    private final JButton cancel = button(text("task.cancel"),this::cancel);
    private final JPanel content = panel(new BorderLayout());
    private final JPanel editor = panel(new BorderLayout());
    private final Map<Page,JToggleButton> nav = new EnumMap<>(Page.class);
    private final JLabel profileTitle = label("",15,true);
    private final JLabel result = label("",14,true);
    private final JTextArea checks = area("",3);
    private JTextArea preview;
    // Session only. A project file must never accept terms on a user's behalf.
    private boolean wixAccepted;
    private Task running;
    private Runnable onClosed;
    private final javax.swing.Timer update = new javax.swing.Timer(180,e -> updatePlan());

    public Studio(ConfigStore store,Settings settings) {
        super(new BorderLayout());
        this.store=store;
        this.settings=settings;
        update.setRepeats(false);
        progress.setIndeterminate(true);
        progress.setPreferredSize(new Dimension(100,6));
        cancel.setVisible(false);
        progress.setVisible(false);
        var footer = pad(panel(new BorderLayout(16,0)),6,20);
        footer.add(status);
        footer.add(bar(progress,cancel,version),BorderLayout.EAST);
        add(footer,BorderLayout.SOUTH);
        add(content);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("control S"),"save");
        getActionMap().put("save",new AbstractAction(){
            public void actionPerformed(java.awt.event.ActionEvent e){ saveCurrent(); }
        });
        switchMode(JAVA);
    }

    public static Image icon() { return logo(64); }

    public void followSystem() {
        if (!settings.theme.equals("system") || running!=null) return;
        Thread.startVirtualThread(() -> {
            boolean dark = AppMain.systemDark();
            SwingUtilities.invokeLater(() -> {
                if (dark!=FlatLaf.isLafDark() && settings.theme.equals("system") && running==null)
                    applyTheme(settings.theme);
            });
        });
    }
    void applyLanguage(String language) {
        if (running!=null || language.equals(settings.language)) return;
        settings.language=language;
        AppMain.language(language);
        setLocale(MessageCatalog.locale());
        var window=SwingUtilities.getWindowAncestor(this);
        if (window!=null) window.setLocale(getLocale());
        cancel.setText(text("task.cancel"));
        for (var item : drafts.values()) item.status=text("common.ready");
        status.setText(pendingMaven ? text("settings.needed") : text("common.ready"));
        // Recreate the LAF so cached file chooser and option pane labels change too.
        applyTheme(settings.theme);
    }

    void applyTheme(String theme) {
        settings.theme=theme;
        AppMain.theme(theme);
        SwingUtilities.updateComponentTreeUI(SwingUtilities.getRoot(this) == null ? this : SwingUtilities.getRoot(this));
        safe(() -> ConfigStore.save(store.settings,settings));
        draw();
    }

    private void draw() {
        content.removeAll();
        setBackground(surface());
        status.setForeground(text2());
        version.setForeground(text2());
        content.add(header(),BorderLayout.NORTH);
        content.add(navigation(),BorderLayout.WEST);
        var center=pad(panel(new BorderLayout(16,0)),18,18);
        center.add(editor);
        if (!page.isSettings()) center.add(output(),BorderLayout.EAST);
        content.add(center);
        renderPage();
        revalidate();
        repaint();
    }

    private JComponent header() {
        var top = new JPanel(new BorderLayout(18,0));
        top.setBackground(card());
        top.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,line()),
                new EmptyBorder(11,20,11,16)));
        var title = label("JPackage",20,true);
        title.setIcon(new ImageIcon(logo(34)));
        title.setIconTextGap(10);
        title.setPreferredSize(new Dimension(162,38));
        title.setBorder(BorderFactory.createCompoundBorder(new EmptyBorder(6,0,6,0),
                BorderFactory.createMatteBorder(0,0,0,1,line())));
        top.add(title,BorderLayout.WEST);
        top.add(profileTitle);
        var modes=panel(new GridLayout(1,2,4,0));
        var group=new ButtonGroup();
        for (var mode : Profile.Mode.values()) {
            var b=choice(modeName(mode),mode==JAVA ? NavIcon.JAVA : NavIcon.FOLDER,true);
            b.setSelected(draft.profile.mode==mode);
            b.addActionListener(e -> switchMode(mode));
            group.add(b);
            modes.add(b);
        }
        top.add(modes,BorderLayout.EAST);
        return top;
    }

    private JComponent settingsActions() {
        var actions=panel(new GridLayout(1,2,8,0));
        actions.add(button(text("settings.back"),() -> showPage(draft.page)));
        var save=primary(text(page==Page.SETTINGS ? "settings.save" : "profile.save"),this::saveCurrent);
        save.setToolTipText(save.getText()+" (Ctrl+S)");
        actions.add(save);
        return actions;
    }

    private Form profileSettings() {
        var form=new Form(6);
        form.section(text("profile.current"));
        var name=label(draft.file==null ? text("profile.untitled") : draft.file.getFileName().toString(),15,true);
        name.setMinimumSize(new Dimension(0,name.getPreferredSize().height));
        String state=draft.dirty ? "profile.modified" : draft.file==null ? "profile.unsaved" : "profile.onDisk";
        form.row(text("profile.name"),beside(name,hint(text(state))));
        form.row(text("profile.mode"),new JLabel(modeName(draft.profile.mode)));
        var path=field(draft.file==null ? "" : draft.file.toString(),text("profile.noPath"),v -> {});
        path.setEditable(false);
        path.setToolTipText(draft.file==null ? null : draft.file.toString());
        form.row(text("profile.path"),beside(path,button(text("profile.saveAs"),() -> save(draft,true))));
        form.section(text("profile.switch"));
        var open=button(text("profile.open"),() -> open(null));
        Path last=recent();
        if (last!=null) open.setToolTipText(text("profile.recent","path",last));
        var actions=panel(new GridLayout(1,2,8,0));
        actions.add(button(text("common.new"),this::newProfile));
        actions.add(open);
        var row=panel(new BorderLayout());
        row.add(actions,BorderLayout.WEST);
        form.full(row);
        form.full(hint(text("profile.switchHint")));
        return form;
    }

    private static String modeName(Profile.Mode mode) { return mode==JAVA ? text("mode.java") : text("mode.folder"); }

    private Path recent() {
        try {
            Path last = store.profiles.resolve(settings.lastProfile).normalize();
            if (Files.isRegularFile(last)) return last;
        } catch (InvalidPathException ignored) {}
        return null;
    }

    private Draft blank(Profile.Mode mode) {
        var profile=new Profile();
        profile.mode=mode;
        if (mode==FOLDER) {
            profile.name="";
            profile.format="exe";
        } else {
            profile.source=MAVEN;
            if (store.runtime.mode()==RunMode.DEBUG)
                profile.javaHome=store.runtime.engineJavaHome().toString();
        }
        return new Draft(profile,null);
    }

    private void activate(Draft next) {
        update.stop();
        if (draft!=null) draft.status=status.getText();
        draft=next;
        drafts.put(next.profile.mode,next);
        page=next.page;
        pendingMaven=false;
        log.setDocument(next.log);
        status.setText(next.status);
        draw();
    }

    void switchMode(Profile.Mode mode) {
        if (running!=null) return;
        if (draft!=null && draft.profile.mode==mode) {
            if (page.isSettings()) showPage(draft.page);
            return;
        }
        var next=drafts.get(mode);
        activate(next==null ? blank(mode) : next);
    }

    private void newProfile() {
        if (running==null && mayReplace(draft)) activate(blank(draft.profile.mode));
    }

    boolean mavenReady() {
        try {
            Path mvn=FilesEx.absolute(settings.maven,text("settings.mavenCommand"));
            if (Files.isRegularFile(mvn) && mvn.getFileName().toString().equalsIgnoreCase("mvn.cmd")) {
                if (MavenProjects.findJdk(draft.profile.javaHome).isPresent()) return true;
                showPage(Page.ENVIRONMENT);
                status.setText(text("maven.jdk"));
                return false;
            }
        } catch (IllegalArgumentException ignored) { }
        pendingMaven=true;
        showPage(Page.SETTINGS);
        status.setText(text("settings.needed"));
        return false;
    }

    void open(Path selected) {
        if (running!=null) return;
        Path path=selected!=null ? selected : choose(this,text("profile.open"),Objects.requireNonNullElse(recent(),store.profiles),
                JFileChooser.FILES_ONLY,false,"json");
        if (path==null) return;
        safe(() -> {
            Profile profile=ConfigStore.read(path,Profile.class);
            var target=drafts.get(profile.mode);
            if (target!=null && !mayReplace(target)) return;
            // A save in the confirmation dialog may have just updated the selected file.
            if (target!=null && path.equals(target.file)) profile=ConfigStore.read(path,Profile.class);
            activate(new Draft(profile,path));
            remember(path);
        });
    }

    private void remember(Path path) throws IOException {
        settings.lastProfile = path.startsWith(store.profiles) ? store.profiles.relativize(path).toString() : path.toString();
        ConfigStore.save(store.settings,settings);
    }

    void saveSettings() {
        safe(() -> {
            ConfigStore.save(store.settings,settings);
            status.setText(text("settings.saved"));
            if (page==Page.SETTINGS) renderPage();
        });
    }

    private void saveCurrent() {
        if (running!=null) return;
        if (page==Page.SETTINGS) saveSettings();
        else save(draft,false);
    }

    private boolean save(Draft target, boolean ask) {
        Path next=target.file;
        if (ask || next==null) next=choose(this,text("profile.saveTitle","mode",modeName(target.profile.mode)),
                store.profiles,JFileChooser.FILES_ONLY,true,"json");
        if (next==null) return false;
        try {
            if (next.equals(store.settings)) throw new IOException(text("profile.separate"));
            for (var other : drafts.values()) {
                if (other!=target && next.equals(other.file))
                    throw new IOException(text("profile.inUse","mode",modeName(other.profile.mode)));
            }
            Layout.validate(target.profile.items,target.profile.embedConfig);
            ConfigStore.save(next,target.profile);
            target.file=next;
            target.dirty=false;
            remember(next);
            if (page==Page.PROFILE && target==draft) renderPage();
            else updatePlan();
            status.setText(text("profile.saved","path",next));
            return true;
        } catch(Exception ex) { error(ex);return false; }
    }

    private boolean mayReplace(Draft target) {
        if (!target.dirty) return true;
        String name=target.file==null ? text("profile.untitled") : target.file.getFileName().toString();
        int answer=JOptionPane.showConfirmDialog(this,text("profile.saveChanges",
                Map.of("mode",modeName(target.profile.mode),"name",name)),text("profile.save"),JOptionPane.YES_NO_CANCEL_OPTION);
        return answer==JOptionPane.NO_OPTION || (answer==JOptionPane.YES_OPTION && save(target,false));
    }

    public void close(Runnable dispose) {
        if (running!=null) {
            if (confirm(this,text("profile.exit"))) {onClosed=() -> close(dispose);cancel();}
            return;
        }
        if (!mayReplace(draft)) return;
        for (var other : drafts.values()) if (other!=draft && !mayReplace(other)) return;
        safe(() -> ConfigStore.save(store.settings,settings));
        update.stop();
        progress.setIndeterminate(false);
        dispose.run();
    }

    void changed() {
        draft.dirty=true;
        refreshPlan();
    }

    void refreshPlan() { update.restart(); }

    private JComponent navigation() {
        nav.clear();
        var left=new JPanel(new BorderLayout());
        left.setBackground(card());
        left.setPreferredSize(new Dimension(182,100));
        var items=panel(new GridBagLayout());
        var g=new GridBagConstraints();
        g.gridx=0;
        g.fill=GridBagConstraints.HORIZONTAL;
        g.weightx=1;
        var group=new ButtonGroup();
        var pages=draft.profile.mode==JAVA ? JAVA_PAGES : FOLDER_PAGES;
        for (Page item : pages) {
            if (item==pages.getFirst() || item==(draft.profile.mode==JAVA ? Page.PREVIEW : Page.LOG)) {
                g.insets=new Insets(20,22,7,10);
                items.add(hint(item==pages.getFirst() ? text("nav.profile") : text("nav.build")),g);
            }
            g.insets=new Insets(2,10,2,10);
            items.add(navButton(item,group),g);
        }
        var list=panel(new BorderLayout());
        list.add(items,BorderLayout.NORTH);
        var pane=scroll(list);
        pane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        left.add(pane);
        var bottom=pad(panel(new GridLayout(2,1,0,4)),8,10);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1,0,0,0,line()),bottom.getBorder()));
        bottom.add(navButton(Page.PROFILE,group));
        bottom.add(navButton(Page.SETTINGS,group));
        left.add(bottom,BorderLayout.SOUTH);
        return left;
    }

    private JToggleButton navButton(Page item,ButtonGroup group) {
        var b=choice(item.title(),item.icon,false);
        b.addActionListener(e -> showPage(item));
        nav.put(item,b);
        group.add(b);
        return b;
    }

    void showPage(Page next) {
        if (running!=null) return;
        if (!next.isSettings()) {
            if (!(draft.profile.mode==JAVA ? JAVA_PAGES : FOLDER_PAGES).contains(next)) return;
            draft.page=next;
            pendingMaven=false;
        }
        boolean resized=page.isSettings()!=next.isSettings();
        page=next;
        if (resized) draw();
        else renderPage();
    }

    private void renderPage() {
        preview=null;
        nav.get(page).setSelected(true);
        editor.removeAll();
        editor.setOpaque(true);
        editor.setBackground(card());
        pad(editor,22,24);
        JComponent title=label(page.title(),21,true);
        if (page.isSettings()) {
            title=beside(title,settingsActions());
            editor.add(scroll(page==Page.PROFILE ? profileSettings() : new Pages(this).form(page)));
        } else if (page==Page.LAYOUT) {
            var layoutPanel=new LayoutPanel(this);
            title=beside(title,layoutPanel.configSelector());
            editor.add(layoutPanel);
        } else if (page==Page.LOG) {
            log.setFont(new Font("Microsoft YaHei UI",Font.PLAIN,13));
            editor.add(scroll(log));
            log.setCaretPosition(log.getDocument().getLength());
            editor.add(bar(button(text("log.openFolder"),() -> reveal(store.logs.resolve("packaging"))),
                    button(text("log.clear"),() -> log.setText(""))),BorderLayout.SOUTH);
        } else if (page==Page.PREVIEW) {
            preview=area("",18);
            editor.add(scroll(preview));
            editor.add(bar(button(text("preview.copy"),() -> {
                preview.selectAll();preview.copy();preview.setCaretPosition(0);status.setText(text("preview.copied"));
            }),button(text("preview.validate"),() -> start(false))),BorderLayout.SOUTH);
        } else {
            if (page==Page.OPTIONS && !draft.profile.installer())
                title=beside(title,hint(text("options.image")));
            editor.add(scroll(new Pages(this).form(page)));
        }
        title.setBorder(new EmptyBorder(0,0,16,0));
        editor.add(title,BorderLayout.NORTH);
        updatePlan();
        editor.revalidate();editor.repaint();
    }

    private JComponent output() {
        var p=draft.profile;
        var right=new JPanel(new BorderLayout(0,16));
        right.setBackground(card());
        pad(right,22,18);
        right.setPreferredSize(new Dimension(283,100));
        var f=new Form(3);
        f.full(label(text("output.title"),18,true));
        if (p.mode==JAVA) {
            var type = new JComboBox<>(new String[]{text("output.image"),text("output.msi"),text("output.exe")});
            var formats=List.of("app-image","msi","exe");
            type.setSelectedIndex(Math.max(0,formats.indexOf(p.format)));
            type.addActionListener(e -> {
                p.format=formats.get(type.getSelectedIndex());
                changed();showPage(page);
            });
            f.full(type);
        } else f.full(hint(text("output.offline")));
        f.full(hint(text("output.folder")));
        f.full(new Pages(this).path(p.output,text("output.choose"),v -> p.output=v,JFileChooser.DIRECTORIES_ONLY));
        f.full(hint(text("output.expected")));
        result.setForeground(accent());
        f.full(result);
        f.section(text("output.environment"));
        checks.setColumns(0);
        checks.setOpaque(false);
        checks.setForeground(text2());
        checks.setBorder(null);
        checks.setFont(checks.getFont().deriveFont(13f));
        f.full(checks);
        f.full(button(text("output.check"),() -> start(false)));
        right.add(scroll(f));
        var actions=panel(new GridLayout(0,1,0,8));
        actions.add(button(text("output.open"),() -> safe(() -> reveal(FilesEx.absolute(p.output,text("output.folder"))))));
        actions.add(primary(text("output.build"),() -> start(true)));
        right.add(actions,BorderLayout.SOUTH);
        return right;
    }

    private void reveal(Path path) { safe(() -> Desktop.getDesktop().open(path.toFile())); }
    private String tool(boolean exists,String name) { return text(exists ? "common.found" : "common.missing","item",name) + "\n"; }
    private String runtimeLabel(String path, String name, int expected) {
        if (path.isBlank()) return text("output.unset","item",name) + "\n";
        try {
            Path dir=Path.of(path);
            if (!dir.isAbsolute()) return tool(false,name);
            int actual=RuntimeService.version(dir);
            return actual==expected ? tool(true,name) : text("output.wrongVersion",Map.of("item",name,"actual",actual)) + "\n";
        } catch (Exception ex) { return text("output.checkItem","item",name) + "\n"; }
    }
    ToolPaths tools() { return settings.tools(store.home); }

    void updatePlan() {
        var p=draft.profile;
        var file=draft.file;
        profileTitle.setText((file==null ? text("profile.untitled") : file.getFileName().toString()) + (draft.dirty ? "  •" : ""));
        profileTitle.setToolTipText(file==null ? null : file.toString());
        if (page.isSettings()) return;
        result.setText(p.name.isBlank() ? text("output.missingName") : p.resultName());
        result.setToolTipText(p.name.isBlank() ? null : p.resultName());
        var s=new StringBuilder();
        try {
            var tools=tools();
            if (p.mode==JAVA) {
                s.append(tool(tools.engineFiles().stream().allMatch(Files::isRegularFile),text("output.engine")));
                s.append(runtimeLabel(p.javaHome,text("output.java","version",p.javaVersion),p.javaVersion));
            }
            if (p.installer()) {
                var wix=new Wix(tools.wix());
                s.append(tool(wix.required(p.mode==FOLDER || p.format.equals("exe")).stream().allMatch(Files::exists),text("output.wix")));
            }
            if (preview==null && (p.name.isBlank() || p.output.isBlank())) {
                checks.setText(s.toString().stripTrailing());
                return;
            }
            if (p.name.isBlank()) throw new IllegalArgumentException(text("output.enterName"));
            var plan = new Plan(store.runtime,settings,p,draft.id,wixAccepted);
            if (preview!=null) {preview.setText(plan.preview());preview.setCaretPosition(0);}
        } catch (Exception e) {
            s.append("\n").append(e.getMessage());
            if (preview!=null) preview.setText(e.getMessage());
        }
        checks.setText(s.toString().stripTrailing());
    }

    boolean showWixAgreement(boolean requestConsent) throws IOException {
        String terms = new Wix(tools().wix()).agreement();
        var details = area(terms,14);
        details.setColumns(53);
        var content = new Object[] {
            text("wix.official","version",Wix.VERSION),
            scroll(details),
            text("wix.review"),
            text("wix.session","id",Wix.EULA_ID)
        };
        String title = text("wix.termsTitle");
        if (!requestConsent) {
            JOptionPane.showMessageDialog(this,content,title,JOptionPane.PLAIN_MESSAGE);
            return false;
        }
        Object[] choices = {text("wix.accept"),text("common.cancel")};
        return JOptionPane.showOptionDialog(this,content,title,JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,null,choices,choices[1])==0;
    }

    private void start(boolean execute) {
        if (running!=null || page.isSettings()) return;
        var p=draft.profile;
        safe(() -> {
            if (execute && p.installer() && !wixAccepted) {
                if (!showWixAgreement(true)) {
                    status.setText(text("wix.declined"));
                    return;
                }
                wixAccepted=true;
            }
            var plan = new Plan(store.runtime,settings,p,draft.id,wixAccepted);
            if (execute) showPage(Page.LOG);
            submit(execute ? text("task.building") : text("output.check"), task -> {
                if (execute) return plan.execute(task);
                plan.validate(task);
                return null;
            },out -> {
                status.setText(out==null ? text("task.passed") : text("task.created","path",out));
                if (execute) draft.id=UUID.randomUUID();
                updatePlan();
            });
        });
    }

    interface Work<T> { T run(Task task) throws Exception; }
    interface Action { void run() throws Exception; }
    void safe(Action action) { try {action.run();} catch (Exception ex) {error(ex);} }
    void error(Throwable ex) {
        String message=Objects.toString(ex.getMessage(),ex.toString());
        status.setText(text("task.failed","detail",message.lines().findFirst().orElse("")));
        JOptionPane.showMessageDialog(this,message,"JPackage",JOptionPane.ERROR_MESSAGE);
    }
    private final Map<Component,Boolean> states = new IdentityHashMap<>();
    private void disable(Component c) {
        if (c instanceof AbstractButton || c instanceof javax.swing.text.JTextComponent && c!=log
                || c instanceof JComboBox<?> || c instanceof JTree || c instanceof JTable || c instanceof JSpinner) {
            states.put(c,c.isEnabled());c.setEnabled(false);
        } else if (c instanceof Container group) for (var child : group.getComponents()) disable(child);
    }

    private void cancel() {
        var task=running;
        if(task!=null) {
            status.setText(text("task.canceling"));
            cancel.setEnabled(false);
            Thread.startVirtualThread(task::cancel);
        }
    }

    <T> void submit(String title, Work<T> work, Consumer<T> done) {
        if (running!=null) return;
        var path = store.logs.resolve("packaging").resolve(LocalDateTime.now().format(
                DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")) + ".log");
        final PrintWriter writer;
        try { writer=new PrintWriter(Files.newBufferedWriter(path,StandardOpenOption.CREATE_NEW)); }
        catch (IOException ex) {error(ex);return;}
        Task task = new Task(line -> {
            writer.println(line);
            writer.flush();
            SwingUtilities.invokeLater(() -> {
                log.append(line + "\n");
                if (log.getDocument().getLength()>200000) log.replaceRange("",0,50000);
                log.setCaretPosition(log.getDocument().getLength());
            });
        });
        running=task;
        status.setText(title + "…");
        progress.setVisible(true);cancel.setVisible(true);cancel.setEnabled(true);
        disable(content);
        Thread.ofVirtual().name("jpackage-job").start(() -> {
            T result=null;
            Exception error=null;
            try (writer) {
                try { task.log(title);result=work.run(task); }
                catch (Exception ex) {error=ex;task.log(ex.toString());}
            }
            T value=result;
            Exception failure=error;
            SwingUtilities.invokeLater(() -> {
                running=null;
                states.forEach(Component::setEnabled);states.clear();
                cancel.setVisible(false);progress.setVisible(false);
                if (failure instanceof CancellationException) status.setText(text("task.canceled"));
                else if (failure!=null) { if (!page.isSettings()) showPage(Page.LOG);error(failure); }
                else {status.setText(text("task.done"));safe(() -> done.accept(value));}
                if (onClosed!=null) {var close=onClosed;onClosed=null;close.run();}
            });
        });
    }
}
