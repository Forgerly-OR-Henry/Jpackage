package gold.debug.packager.ui;

import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.ToolPaths;
import gold.debug.packager.engine.Wix;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.*;
import gold.debug.packager.ui.Studio.Page;
import gold.debug.packager.util.FilesEx;

import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Mode.*;
import static gold.debug.packager.model.Profile.Role.*;
import static gold.debug.packager.model.Profile.RuntimeMode.*;
import static gold.debug.packager.model.Profile.Source.*;
import static gold.debug.packager.ui.Widgets.*;
import static javax.swing.JFileChooser.*;

final class Pages {
    private final Studio ui;
    private final Profile p;
    private Form form;
    private String lastName;

    Pages(Studio owner) { ui=owner;p=owner.draft.profile;lastName=p.name; }
    Form form(Page page) {
        form=new Form(page==Page.OPTIONS ? 1 : 4);
        switch (page) {
            case INFO -> basic();
            case ENTRY -> entry();
            case ENVIRONMENT -> runtime();
            case OPTIONS -> options();
            case FILES -> folder();
            case SETTINGS -> settings();
            default -> throw new IllegalArgumentException();
        }
        return form;
    }

    private JTextField input(String value,String hint,Consumer<String> write) {
        return field(value,hint,v -> {write.accept(v);ui.changed();});
    }

    private static Path initial(String value) {
        if (value.isBlank()) return null;
        try {return Path.of(value);} catch (InvalidPathException ex) {return null;}
    }

    JPanel path(String value,String hint,Consumer<String> update,int mode,String... extensions) {
        var text=input(value,hint,update);
        return browse(text,hint,mode,extensions);
    }

    private JPanel setting(String value,String hint,Consumer<String> update,int mode,String... extensions) {
        var text=field(value,hint,v -> {update.accept(v);ui.refreshPlan();});
        return browse(text,hint,mode,extensions);
    }

    private JPanel browse(JTextField text,String hint,int mode,String... extensions) {
        return beside(text,button(text("common.browse"),() -> {
            var selected=choose(ui,hint,initial(text.getText()),mode,false,extensions);
            if (selected!=null) {text.setText(selected.toString());text.setCaretPosition(0);}
        }));
    }

    private void name(String v) {
        if (p.mode==JAVA && !v.isBlank()) {
            try {
                Layout.name(v);
                var next=new ArrayList<Item>();
                for (var i : p.items) {
                    if (i.role()==LAUNCHER || i.role()==CONFIG) {
                        String ext=i.role()==LAUNCHER ? ".exe" : ".cfg";
                        if (Layout.leaf(i.path()).equals(lastName+ext))
                            i=i.at(Layout.join(Layout.parent(i.path()),v+ext));
                    }
                    next.add(i);
                }
                Layout.validate(next,p.embedConfig);
                p.items=next;
                lastName=v;
            } catch (IllegalArgumentException ignored) {}
        }
        p.name=v;
    }

    private void basic() {
        form.row(text("app.name"),input(p.name,text("app.nameHint"),this::name));
        form.row(text("app.version"),input(p.version,"1.0.0",v -> p.version=v));
        form.row(text("app.vendor"),input(p.vendor,text("app.vendorHint"),v -> p.vendor=v));
        form.row(text("app.icon"),path(p.icon,p.mode==JAVA ? text("app.iconHint"):text("app.defaultIcon"),v -> p.icon=v,FILES_ONLY,"ico","png","jpg","jpeg"));
        var preview=new JLabel();
        preview.setPreferredSize(new Dimension(52,52));
        Runnable refresh=() -> {
            String file=p.icon.isBlank() && p.mode==FOLDER ? p.executable : p.icon;
            preview.setIcon(null);
            if (file.isBlank()) return;
            try {
                var image=WindowsInfo.image(FilesEx.file(Path.of(file)));
                preview.setIcon(new ImageIcon(image.getScaledInstance(46,46,Image.SCALE_SMOOTH)));
            } catch (Exception e) {preview.setToolTipText(e.getMessage());}
        };
        refresh.run();
        form.full(bar(preview,button(text("app.iconPreview"),refresh),hint(text("app.icoHint"))));
        if (p.mode==JAVA) {
            form.section(text("app.launch"));
            form.full(hint(p.mainClass.isEmpty() ? text("app.noClass") : p.mainClass));
            form.full(bar(button(text("app.editEntry"),() -> ui.showPage(Page.ENTRY)),button(text("app.editLayout"),() -> ui.showPage(Page.LAYOUT))));
        }
    }

    private void folder() {
        form.row(text("folder.source"),path(p.folder,text("folder.prompt"),v -> p.folder=v,DIRECTORIES_ONLY));
        var main=input(p.executable,text("folder.exePath"),v -> p.executable=v);
        form.row(text("folder.exe"),beside(main,button(text("common.browse"),() -> {
            Path file=choose(ui,text("folder.selectExe"),initial(p.folder),FILES_ONLY,false,"exe");
            if (file==null) return;
            main.setText(file.toString());
            if (p.folder.isEmpty()) p.folder=file.getParent().toString();
            metadata();
        })));
        form.full(bar(button(text("folder.metadata"),this::metadata),hint(text("folder.editable"))));
        basic();
    }

    private void metadata() {
        ui.safe(() -> {
            Path exe=FilesEx.file(FilesEx.absolute(p.executable,text("folder.exe")));
            if (p.name.isBlank()) p.name=exe.getFileName().toString().replaceFirst("(?i)\\.exe$","");
            ui.submit(text("folder.reading"),task -> {
                try { return WindowsInfo.product(exe); }
                catch (Exception error) { task.log(error.getMessage()); return null; }
            },info -> {
                if (info==null) {
                    ui.changed();ui.showPage(Page.FILES);
                    ui.status.setText(text("folder.noProperties"));
                    return;
                }
                if (info.name()!=null && !info.name().isBlank()) p.name=info.name();
                if (info.version()!=null) {
                    var ver=java.util.regex.Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(info.version());
                    if (ver.find()) p.version=ver.group(1)+"."+ver.group(2)+"."+Objects.toString(ver.group(3),"0");
                }
                if (info.vendor()!=null) p.vendor=info.vendor();
                ui.changed();ui.showPage(Page.FILES);
            });
        });
    }

    private void entry() {
        var source=new JComboBox<>(new String[]{text("entry.maven"),text("entry.jar"),text("entry.idea"),text("entry.manual")});
        source.setSelectedIndex(p.source.ordinal());
        source.addActionListener(e -> {
            p.source=Profile.Source.values()[source.getSelectedIndex()];
            p.project="";p.module="";p.manifest="";
            ui.changed();ui.showPage(Page.ENTRY);
        });
        form.row(text("entry.import"),beside(source,button(text("entry.choose"),this::chooseSource)));
        if (p.source!=MANUAL) {
            form.row(text("entry.source"),input(p.project,text("entry.sourceHint"),v -> p.project=v));
            if (!p.manifest.isBlank()) form.row(text("entry.manifest"),input(p.manifest,"MANIFEST.MF",v -> p.manifest=v));
            var ops=bar(button(text("entry.refresh"),() -> resolve(false)));
            if (p.source==IDEA && !p.module.isBlank()) ops.add(hint(p.module));
            if (p.source==MAVEN) {
                ops.add(button(text("entry.mavenBuild"),() -> resolve(true)));
                if (!p.module.isBlank()) ops.add(hint(p.module));
            }
            form.full(ops);
        }
        var main=input(p.item(MAIN).source(),text("entry.jarPath"),v -> {
            var i=p.item(MAIN);
            var next=new ArrayList<>(p.items);
            int index=next.indexOf(i);
            Item updated=new Item(i.id(),MAIN,v,i.path());
            try {
                if (v.toLowerCase(Locale.ROOT).endsWith(".jar") && (i.source().isBlank()
                        || Layout.leaf(i.path()).equals(Path.of(i.source()).getFileName().toString())
                        || i.path().equals("app/main.jar"))) {
                    next.set(index,updated.at(Layout.join(Layout.parent(i.path()),Path.of(v).getFileName().toString())));
                    Layout.validate(next,p.embedConfig);
                    updated=next.get(index);
                }
            } catch (IllegalArgumentException ignored) { /* Keep incomplete source paths editable. */ }
            p.items.set(index,updated);
            ui.draft.layout=new Layout(p);
        });
        form.row(text("role.main"),beside(main,button(text("common.browse"),() -> {
            Path file=choose(ui,text("entry.chooseJar"),initial(p.item(MAIN).source()),FILES_ONLY,false,"jar");
            if (file!=null) {
                main.setText(file.toString());
                if(p.source==JAR || p.source==MANUAL) {
                    p.project=file.toString();
                    resolve(false);
                }
            }
        })));
        form.row(text("entry.mainClass"),input(p.mainClass,text("entry.classHint"),v -> p.mainClass=v));
        var jars=p.items.stream().filter(i -> i.role().jar() && i.role()!=MAIN).toList();
        form.section(text("entry.dependencies","count",jars.size()));
        if (jars.isEmpty()) {
            var empty=hint(text("entry.noDeps"));
            empty.setHorizontalAlignment(SwingConstants.CENTER);
            empty.setOpaque(true);
            empty.setBackground(surface());
            form.full(pad(empty,16,10));
            form.full(bar(button(text("entry.add"),this::addJars),button(text("entry.layout"),() -> ui.showPage(Page.LAYOUT))));
            return;
        }
        var table=new JTable(new AbstractTableModel() {
            final String[] columns={text("entry.status"),text("entry.type"),text("entry.output"),text("entry.origin")};
            public int getRowCount(){return jars.size();}
            public int getColumnCount(){return columns.length;}
            public String getColumnName(int col){return columns[col];}
            public Object getValueAt(int row,int col) {
                Item i=jars.get(row);
                return switch (col) {
                    case 0 -> Files.isRegularFile(Path.of(i.source())) ? text("entry.ok") : text("entry.missing");
                    case 1 -> i.role().title();
                    case 2 -> i.path();
                    default -> i.source();
                };
            }
        }) {
            @Override public String getToolTipText(java.awt.event.MouseEvent event) {
                int row=rowAtPoint(event.getPoint());
                return row<0 ? null : jars.get(row).source();
            }
        };
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] widths={80,130,225,520};
        for (int i=0;i<widths.length;i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var pane=new JScrollPane(table);
        pane.setPreferredSize(new Dimension(260,155));
        form.full(pane);
        form.full(bar(button(text("entry.add"),this::addJars),button(text("entry.remove"),() -> ui.safe(() -> {
            var next=new ArrayList<>(p.items);
            for (int i:table.getSelectedRows()) next.remove(jars.get(i));
            ui.draft.layout.replace(next);ui.changed();ui.showPage(Page.ENTRY);
        })),button(text("entry.layout"),() -> ui.showPage(Page.LAYOUT))));
    }

    private void addJars() {
        var picker = new JFileChooser();
        picker.setMultiSelectionEnabled(true);
        picker.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("JAR","jar"));
        if (picker.showOpenDialog(ui)!=APPROVE_OPTION) return;
        ui.safe(() -> {
            var extra=new ArrayList<Item>();
            for (var file : picker.getSelectedFiles()) {
                String src=file.toPath().toAbsolutePath().normalize().toString();
                if (p.items.stream().noneMatch(i -> i.source().equalsIgnoreCase(src)))
                    extra.add(new Item("manual:" + UUID.randomUUID(),DEPENDENCY,src,"app/lib/" + file.getName()));
            }
            ui.draft.layout.add(extra);ui.changed();ui.showPage(Page.ENTRY);
        });
    }

    void chooseSource() {
        boolean jar=p.source==JAR || p.source==MANUAL;
        String[] filter=switch (p.source) {
            case MAVEN -> new String[]{"xml"};
            case JAR -> new String[]{"jar","mf"};
            case IDEA -> new String[]{"jar","xml"};
            case MANUAL -> new String[]{"jar"};
        };
        Path source=choose(ui,text("entry.chooseSource"),initial(p.project),jar ? FILES_ONLY : FILES_AND_DIRECTORIES,false,filter);
        if (source==null) return;
        p.manifest="";
        if (p.source==JAR && source.toString().toLowerCase(Locale.ROOT).endsWith(".mf")) {
            var main=choose(ui,text("entry.jarForManifest"),source.getParent(),FILES_ONLY,false,"jar");
            if (main==null) return;
            p.manifest=source.toString();
            source=main;
        }
        p.project=source.toString();p.module="";
        ui.changed();ui.showPage(Page.ENTRY);resolve(false);
    }

    private <T> T pick(List<T> choices,String title,T selected) throws Exception {
        if (choices.isEmpty()) throw new IllegalArgumentException(text("entry.noLaunch"));
        if (choices.size()==1) return choices.getFirst();
        var ask=new FutureTask<T>(() -> {
            Object answer=JOptionPane.showInputDialog(ui,title,text("entry.importProject"),JOptionPane.QUESTION_MESSAGE,
                    null,choices.toArray(),selected);
            return choices.stream().filter(c -> c.equals(answer)).findFirst().orElse(null);
        });
        SwingUtilities.invokeAndWait(ask);
        T result=ask.get();
        if (result==null) throw new CancellationException();
        return result;
    }

    private void resolve(boolean build) {
        if (p.source==MAVEN && !ui.mavenReady()) return;
        if (p.source==MAVEN && !confirm(ui,build ? text("entry.confirmBuild") :
                text("entry.confirmImport"))) return;
        ui.submit(build ? text("entry.building") : text("entry.resolving"),task -> {
            Path path=FilesEx.absolute(p.project,text("entry.source"));
            Imports.Result result;
            if (p.source==MAVEN) {
                var maven=new MavenProjects(ui.settings,p.javaHome,path,task);
                var list=maven.scan();
                var module=pick(list,text("entry.module"),list.stream().filter(c -> c.module().equals(p.module)).findFirst().orElse(list.getFirst()));
                if (build) module=maven.build(module);
                result=maven.resolve(module);
            } else if (p.source==IDEA) {
                var list=Imports.idea(path);
                var selected=pick(list,text("entry.chooseJar"),list.getFirst());
                result=Imports.ideaResult(path,selected);
            } else {
                result=Imports.jar(path,p.manifest.isBlank() ? null : Path.of(p.manifest),false);
            }
            var entries=result.entry().classes();
            if (entries.size()>1) {
                String selected=pick(entries,text("entry.chooseClass"),entries.contains(p.mainClass) ? p.mainClass : entries.getFirst());
                return new Imports.Result(new Imports.Candidate(result.entry().module(),result.entry().jar(),List.of(selected)),
                        result.dependencies(),result.notes());
            }
            return result;
        },result -> {
            var notes=Imports.merge(p,result);
            if (p.name.equals("MyApplication")) name(result.entry().jar().getFileName().toString().replaceFirst("(?i)\\.jar$",""));
            ui.draft.layout=new Layout(p);
            ui.changed();ui.showPage(Page.ENTRY);
            ui.status.setText(text("entry.imported","count",result.dependencies().size()));
            if(!notes.isEmpty()) {
                ui.log.append(String.join("\n",notes) + "\n");
                JOptionPane.showMessageDialog(ui,scroll(area(String.join("\n",notes),6)),text("entry.review"),JOptionPane.INFORMATION_MESSAGE);
            }
        });
    }

    private void runtime() {
        var version=new JSpinner(new SpinnerNumberModel(p.javaVersion,9,999,1));
        version.addChangeListener(e -> {p.javaVersion=(int)version.getValue();ui.changed();});
        form.row(text("runtime.target"),version);
        var type=new JComboBox<>(new String[]{text("runtime.existing"),text("runtime.full"),text("runtime.auto"),text("runtime.manual")});
        type.setSelectedIndex(p.runtimeMode.ordinal());
        type.addActionListener(e -> {
            p.runtimeMode=Profile.RuntimeMode.values()[type.getSelectedIndex()];
            ui.changed();ui.showPage(Page.ENVIRONMENT);
        });
        form.row(text("runtime.source"),type);
        form.row("JDK / JRE",path(p.javaHome,text("runtime.choose"),v -> p.javaHome=v,DIRECTORIES_ONLY));
        form.row(text("runtime.path"),beside(hint(p.item(RUNTIME).path()),button(text("runtime.move"),() -> ui.showPage(Page.LAYOUT))));
        if (p.runtimeMode==MODULES) {
            form.row(text("runtime.include"),beside(input(p.modules,text("runtime.separator"),v -> p.modules=v),button(text("runtime.select"),this::modules)));
        }
        if (p.runtimeMode==AUTO) form.full(bar(button(text("runtime.analyze"),() ->
                ui.submit(text("runtime.analyzing"),task -> {
                    RuntimeService.validate(p);RuntimeService.checkClasses(p,task);
                    return RuntimeService.analyze(p,ui.store.home,task);
                },names -> JOptionPane.showMessageDialog(ui,scroll(area(names,6)),text("runtime.result"),JOptionPane.INFORMATION_MESSAGE))),
                hint(text("runtime.reflection"))));
        form.section(text("runtime.jvm"));
        var vm=area(p.vmOptions,5);
        vm.setEditable(true);
        vm.putClientProperty("JTextArea.placeholderText",text("runtime.jvmHint"));
        watch(vm,v -> {p.vmOptions=v;ui.changed();});
        form.full(new JScrollPane(vm));
        var result=area(text("runtime.compatibilityHint"),3);
        result.setOpaque(false);
        form.full(bar(button(text("runtime.check"),() -> ui.submit(text("runtime.check"),task -> {
            RuntimeService.validate(p);RuntimeService.checkClasses(p,task);
            return text("runtime.compatible","version",p.javaVersion);
        },result::setText)),button(text("runtime.detect"),() -> ui.safe(() -> version.setValue(
                RuntimeService.version(FilesEx.absolute(p.javaHome,text("runtime.home"))))))));
        form.full(result);
    }

    private void modules() {
        ui.safe(() -> {
            String[] names;
            try (var files=Files.list(FilesEx.absolute(p.javaHome,text("runtime.jdk")).resolve("jmods"))) {
                names=files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".jmod"))
                        .map(n -> n.substring(0,n.length()-5)).sorted().toArray(String[]::new);
            }
            var selected=Arrays.asList(p.modules.split("\\s*,\\s*"));
            var list=new JList<>(names);
            list.setVisibleRowCount(15);
            for (int i=0;i<names.length;i++) if (selected.contains(names[i]))list.addSelectionInterval(i,i);
            if (JOptionPane.showConfirmDialog(ui,new JScrollPane(list),text("runtime.moduleTitle"),JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION) {
                p.modules=String.join(",",list.getSelectedValuesList());ui.changed();ui.showPage(Page.ENVIRONMENT);
            }
        });
    }

    private void option(String key, boolean state, String unavailable, Consumer<Boolean> set) {
        form.full(new OptionSwitch(text(key),state,unavailable,value -> {
            set.accept(value);
            ui.changed();
        }));
    }

    private void options() {
        String reason=p.installer() ? null : text("options.image");
        boolean bundle=p.mode==FOLDER || p.format.equals("exe");
        if (p.mode==JAVA) option("options.console",p.console,null,v -> p.console=v);
        form.section(text("options.shortcuts"));
        option("options.desktop",p.shortcut,reason,v -> p.shortcut=v);
        option("options.menu",p.menu,reason,v -> p.menu=v);
        option("options.startup",p.startup,reason,v -> p.startup=v);
        option("options.runAfter",p.runAfter,bundle ? null : text("options.exeOnly"),v -> p.runAfter=v);
        form.section(text("options.location"));
        var destination=hint("");
        option("options.perUser",p.perUser,reason,v -> {p.perUser=v; updateDestination(destination);});
        option("options.folder",p.chooser,reason,v -> p.chooser=v);
        var directory=input(p.installDir,text("options.pathHint"),v -> {p.installDir=v;updateDestination(destination);});
        directory.getAccessibleContext().setAccessibleName(text("options.preset"));
        var browse=button(text("common.browse"),() -> {
            Path selected=choose(ui,text("options.preset"),initial(directory.getText()),DIRECTORIES_ONLY,false);
            if (selected!=null) directory.setText(selected.toString());
        });
        var editor=beside(directory,browse);
        editor.setVisible(p.presetInstallDir);
        directory.setEnabled(p.installer());
        browse.setEnabled(p.installer());
        directory.setToolTipText(reason);
        browse.setToolTipText(reason);
        option("options.preset",p.presetInstallDir,reason,v -> {
            p.presetInstallDir=v;
            editor.setVisible(v);
            if (v && directory.getText().isBlank()) directory.setText(p.name);
            updateDestination(destination);
            if (v) {
                directory.requestFocusInWindow();
                directory.selectAll();
            }
        });
        form.full(editor);
        form.full(destination);
        destination.setEnabled(p.installer());
        updateDestination(destination);
    }

    private void updateDestination(JLabel destination) {
        try {
            String name=p.name.isBlank() ? text("app.nameHint") : p.name;
            var location=Wix.Location.of(p.perUser,name,p.presetInstallDir ? p.installDir : null);
            destination.setText(text("options.destination","path",location.display()));
            destination.setForeground(text2());
        } catch (IllegalArgumentException e) {
            destination.setText(text("options.invalidPath"));
            destination.setForeground(tone(0xB13428,0xFFADA4));
        }
        destination.setToolTipText(p.installer() ? destination.getText() : text("options.image"));
    }

    private JPanel componentDirectory(String value,String fallback,Consumer<String> change) {
        var input=field(value,fallback,change);
        return beside(input,button(text("common.browse"),() -> {
            var path=initial(input.getText());
            var dir=path==null ? ui.store.home : ui.store.home.resolve(path).normalize();
            if (!Files.isDirectory(dir)) dir=ui.store.home;
            var chosen=choose(ui,text("settings.chooseComponent"),dir,DIRECTORIES_ONLY,false);
            if (chosen!=null) {
                input.setText(ui.tools().portable(chosen));
                input.setCaretPosition(0);
            }
        }));
    }

    private void componentList(JTextArea list) {
        var report=new StringBuilder();
        var tools=ui.tools();
        var paths=new ArrayList<Path>();
        try { paths.addAll(tools.engineFiles()); }
        catch (IllegalArgumentException e) { report.append(e.getMessage()).append("\n"); }
        if (initial(ui.settings.maven)!=null) paths.add(Path.of(ui.settings.maven));
        try { paths.addAll(new Wix(tools.wix()).required(true)); }
        catch (IllegalArgumentException e) { report.append(e.getMessage()).append("\n"); }
        for (Path path : paths)
            report.append(text(Files.exists(path) ? "common.found" : "common.missing","item",path)).append("\n");
        list.setText(report.toString());
        list.setCaretPosition(0);
    }

    private void settings() {
        form.section(text("settings.appearance"));
        var tags=List.of(MessageCatalog.CHINESE,MessageCatalog.ENGLISH);
        // Always show each language in its own script.
        var language=new JComboBox<>(new String[]{
                MessageCatalog.lookup(Locale.SIMPLIFIED_CHINESE,"language.chinese"),
                MessageCatalog.lookup(Locale.ENGLISH,"language.english")});
        language.setSelectedIndex(tags.indexOf(ui.settings.language));
        language.addActionListener(e -> ui.applyLanguage(tags.get(language.getSelectedIndex())));
        form.row(text("language.label"),language);
        var themes=List.of("system","light","dark");
        var theme=new JComboBox<>(new String[]{text("theme.system"),text("theme.light"),text("theme.dark")});
        theme.setSelectedIndex(themes.indexOf(ui.settings.theme));
        theme.addActionListener(e -> ui.applyTheme(themes.get(theme.getSelectedIndex())));
        form.row(text("settings.theme"),theme);
        form.section(text("settings.tools"));
        form.row(text("settings.maven"),setting(ui.settings.maven,text("settings.selectMaven"),v -> ui.settings.maven=v,FILES_ONLY,"cmd"));
        form.full(hint(text("settings.requirements")));
        if (ui.pendingMaven && p.mode==JAVA) form.full(bar(primary(text("settings.resumeMaven"),() -> ui.safe(() -> {
            if (!ui.mavenReady()) return;
            ConfigStore.save(ui.store.settings,ui.settings);
            ui.showPage(Page.ENTRY);
            if (p.project.isBlank()) chooseSource();
            else resolve(false);
        }))));
        form.section(text("settings.components"));
        var root=field(ui.store.home.toString(),text("settings.root"),v -> {});
        root.setEditable(false);
        root.setToolTipText(ui.store.home.toString());
        form.row(ui.store.runtime.mode().title(),root);
        var list=area("",7);
        form.row(text("settings.engine"),componentDirectory(ui.settings.engineDirectory,ToolPaths.DEFAULT_ENGINE,
                value -> { ui.settings.engineDirectory=value;componentList(list); }));
        form.row(text("settings.wix"),componentDirectory(ui.settings.wixDirectory,ToolPaths.DEFAULT_WIX,
                value -> { ui.settings.wixDirectory=value;componentList(list); }));
        form.full(hint(text("settings.paths")));
        form.full(bar(button(text("settings.verify"),() -> ui.submit(text("settings.checking"),task -> {
            Path javaHome=ui.store.runtime.engineJavaHome();
            RuntimeService.validateEngine(javaHome);
            var tools=ui.tools();
            for (Path file:tools.engineFiles()) FilesEx.file(file);
            var version=task.run(List.of(tools.executable().toString(),"--java-home",javaHome.toString(),"--version"),tools.engine());
            new Wix(tools.wix()).check(true,task::run);
            return String.join(" ",version);
        },version -> ui.status.setText(version + "  ·  WiX " + Wix.VERSION))),
                button(text("settings.agreement"),() -> ui.safe(() -> ui.showWixAgreement(false)))));
        componentList(list);
        form.full(scroll(list));
    }
}
