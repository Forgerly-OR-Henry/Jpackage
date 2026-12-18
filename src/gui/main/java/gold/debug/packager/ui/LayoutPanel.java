package gold.debug.packager.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.util.UIScale;
import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.RuntimeService;
import gold.debug.packager.util.FilesEx;

import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.*;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Layout.*;
import static gold.debug.packager.model.Profile.Role.*;
import static gold.debug.packager.ui.Widgets.*;

final class LayoutPanel extends JPanel {
    private record Node(String path, String title, Profile.Role role, boolean locked) {
        boolean dir() { return role==DIRECTORY || role==RUNTIME; }
        @Override public String toString(){return title;}
    }

    private static final class OutputTree extends JTree {
        OutputTree() {
            super((TreeNode)null);
            setRootVisible(true);
            setShowsRootHandles(true);
            setToggleClickCount(0);
            setBackground(card());
            var folder=tone(0xB27109,0xF2C364);
            putClientProperty(FlatClientProperties.STYLE,Map.of(
                    "icon.expandedColor",text2(),"icon.collapsedColor",text2(),
                    "icon.openColor",folder,"icon.closedColor",folder,
                    "icon.leafColor",tone(0x507198,0x9EBCE1)));
            ToolTipManager.sharedInstance().registerComponent(this);
        }

        @Override public void updateUI() {
            // Keep these defaults local to the layout editor, including after a theme change.
            FlatLaf.runWithUIDefaultsGetter(key -> switch (key.toString()) {
                case "Tree.paintLines" -> false;
                case "Tree.wideSelection", "Tree.wideCellRenderer" -> true;
                case "Tree.leftChildIndent" -> 12;
                case "Tree.rightChildIndent" -> 15;
                case "Tree.selectionBackground" -> tone(0xDCEBFF,0x334F75);
                case "Tree.selectionInactiveBackground" -> tone(0xEAF1FC,0x303F55);
                case "Tree.selectionArc" -> 8;
                default -> null;
            },super::updateUI);
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!(getUI() instanceof BasicTreeUI ui)) return;
            // Start below the root. Adjacent segments share a boundary at fractional display scales.
            Rectangle clip=g.getClipBounds();
            int step=ui.getLeftChildIndent()+ui.getRightChildIndent();
            g.setColor(tone(0xC5D0DF,0x506077));
            for (int row=Math.max(1,getClosestRowForLocation(0,clip.y));row<getRowCount();row++) {
                Rectangle bounds=getRowBounds(row);
                if (bounds.y>=clip.y+clip.height) break;
                var node=(DefaultMutableTreeNode)getPathForRow(row).getLastPathComponent();
                int x=bounds.x-ui.getRightChildIndent();
                int mid=bounds.y+bounds.height/2;
                int gap=node.isLeaf() ? 0 : UIScale.scale(8);
                g.drawLine(x,bounds.y,x,mid-gap);
                if (node.isLeaf()) g.drawLine(x,mid,bounds.x-UIScale.scale(3),mid);

                // Continue a branch past this row only if a sibling follows it.
                int from=mid+gap;
                while (!node.isRoot()) {
                    var parent=(DefaultMutableTreeNode)node.getParent();
                    if (parent.getLastChild()!=node) g.drawLine(x,from,x,bounds.y+bounds.height);
                    node=parent;
                    from=bounds.y;
                    x-=step;
                }
            }
        }

        // FlatLaf paints the entire row, while Swing normally hit-tests only its preferred width.
        @Override public TreePath getPathForLocation(int x,int y) {
            TreePath path=getClosestPathForLocation(x,y);
            Rectangle bounds=path==null ? null : getPathBounds(path);
            return bounds!=null && x>=bounds.x && x<getWidth() && y>=bounds.y && y<bounds.y+bounds.height ? path : null;
        }

        @Override public String getToolTipText(MouseEvent event) {
            TreePath path=getPathForLocation(event.getX(),event.getY());
            if (path==null) return null;
            Node n=node(path);
            return n.path.isEmpty() ? n.title : n.path;
        }
    }

    private final class TreeRow extends JPanel implements TreeCellRenderer {
        private final JLabel name=new JLabel();
        private final JLabel description=hint("");

        TreeRow() {
            super(new BorderLayout(16,0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0,2,0,12));
            name.setIconTextGap(8);
            add(name,BorderLayout.CENTER);
            add(description,BorderLayout.LINE_END);
        }

        @Override public Component getTreeCellRendererComponent(JTree tree,Object value,boolean selected,boolean expanded,
                                                                 boolean leaf,int row,boolean focus) {
            var n=(Node)((DefaultMutableTreeNode)value).getUserObject();
            boolean muted=n.locked || layout.isCut(n.path);
            Color ink=muted ? text2() : n.role==RUNTIME ? accent() : tree.getForeground();
            var drop=tree.getDropLocation();
            boolean target=drop!=null && drop.getPath()!=null && drop.getPath().getLastPathComponent()==value;
            name.setText(n.title);
            name.setFont(n.dir() && !n.locked ? tree.getFont().deriveFont(Font.BOLD) : tree.getFont());
            name.setIcon(UIManager.getIcon(n.dir() ? (expanded ? "Tree.openIcon" : "Tree.closedIcon") : "Tree.leafIcon"));
            name.setForeground(target ? UIManager.getColor("Tree.dropCellForeground") : ink);
            description.setText(n.locked || n.role==DIRECTORY ? "" : n.role.title());
            description.setVisible(!description.getText().isEmpty());
            description.setForeground(target || selected ? name.getForeground() : text2());
            getAccessibleContext().setAccessibleName(n.title);
            getAccessibleContext().setAccessibleDescription(description.getText());
            return this;
        }

        @Override public Dimension getPreferredSize() {
            // Let long names elide before they push the description out of the viewport.
            var size=super.getPreferredSize();
            size.width=Math.min(size.width,120+description.getPreferredSize().width);
            return size;
        }
    }

    private final Studio ui;
    private final Profile profile;
    private final Layout layout;
    private final JTree tree = new OutputTree();
    private final LayoutToolbar toolbar;
    private final JComboBox<String> configMode=new JComboBox<>(new String[]{text("layout.external"),text("layout.embedded")});
    private final JTextArea info = area("",4);
    private final Map<String,DefaultMutableTreeNode> nodes = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private List<String> runtimeFiles = List.of();

    LayoutPanel(Studio ui) {
        super(new BorderLayout(0,8));
        this.ui=ui;profile=ui.draft.profile;layout=ui.draft.layout;
        setOpaque(false);
        toolbar=new LayoutToolbar(tree,this::execute);
        add(toolbar,BorderLayout.NORTH);
        tree.setCellRenderer(new TreeRow());
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.addTreeSelectionListener(e -> details());
        tree.addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e) {
                if (!tree.isEnabled() || !SwingUtilities.isRightMouseButton(e)) return;
                var path=tree.getPathForLocation(e.getX(),e.getY());
                tree.setSelectionPath(path==null ? tree.getPathForRow(0) : path);
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (!tree.isEnabled() || !SwingUtilities.isLeftMouseButton(e) || e.getClickCount()!=2) return;
                var path=tree.getPathForLocation(e.getX(),e.getY());
                if (path!=null && !node(path).locked && !node(path).path.isEmpty()) editTarget(LayoutPanel.this::rename);
            }
        });
        tree.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"),"clearTransfer");
        tree.getActionMap().put("clearTransfer",new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                layout.clearClipboard();
                details();
                tree.repaint();
                ui.status.setText(text("common.ready"));
            }
        });
        if (!GraphicsEnvironment.isHeadless()) {
            tree.setDragEnabled(true);
            tree.setDropMode(DropMode.ON);
            tree.setTransferHandler(new DropHandler());
        }
        var split=new JSplitPane(JSplitPane.VERTICAL_SPLIT,scroll(tree),scroll(info));
        split.setBorder(null);
        split.setResizeWeight(0.76);
        split.setDividerLocation(0.76);
        split.setContinuousLayout(true);
        split.setDividerSize(8);
        add(split);
        add(hint(text("layout.runtimeHint")),BorderLayout.SOUTH);
        refresh("");
        configMode.addActionListener(e -> {
            boolean embed=configMode.getSelectedIndex()==1;
            if (embed==profile.embedConfig) return;
            edit(() -> layout.embedConfig(embed));
            // A resource may now occupy the former CFG path.
            syncConfigMode();
        });
    }

    JComponent configSelector() {
        var label=hint("CFG");
        label.setLabelFor(configMode);
        configMode.getAccessibleContext().setAccessibleName(text("role.config")+" (CFG)");
        return beside(label,configMode);
    }

    private void syncConfigMode() {
        configMode.setSelectedIndex(profile.embedConfig ? 1 : 0);
        configMode.setToolTipText(text(profile.embedConfig ? "layout.embeddedHint" : "layout.externalHint"));
    }

    private void execute(LayoutToolbar.Command command) {
        switch (command) {
            case MKDIR -> editTarget(this::mkdir);
            case ADD -> ui.safe(this::addFiles);
            case CUT,COPY -> ui.safe(() -> {
                String src=selected().path;
                if (command==LayoutToolbar.Command.CUT) layout.cut(src);
                else layout.copy(src);
                details();
                tree.repaint();
                ui.status.setText(text(command==LayoutToolbar.Command.CUT ? "layout.cut" : "layout.copied","file",leaf(src)));
            });
            case PASTE -> editTarget(() -> {
                String dst=layout.paste(containerPath());
                ui.status.setText(text("layout.pasted","path",dst));
                return dst;
            });
            case RENAME -> editTarget(this::rename);
            case REMOVE -> edit(() -> layout.remove(selected().path));
            case UNDO -> edit(layout::undo);
            case REDO -> edit(layout::redo);
            case MOVE -> editTarget(this::move);
            case RUNTIME -> runtime();
            case SAVE -> template(true);
            case LOAD -> template(false);
            case DEFAULTS -> edit(layout::defaults);
        }
        tree.requestFocusInWindow();
    }

    private DefaultMutableTreeNode insert(Node node) {
        if (nodes.containsKey(node.path)) return nodes.get(node.path);
        String parent=parent(node.path);
        DefaultMutableTreeNode container=insert(new Node(parent,leaf(parent),DIRECTORY,node.locked));
        var item=new DefaultMutableTreeNode(node);
        container.add(item);
        nodes.put(node.path,item);
        return item;
    }

    private void refresh(String select) {
        syncConfigMode();
        nodes.clear();
        var root=new DefaultMutableTreeNode(new Node("",profile.name,DIRECTORY,false));
        nodes.put("",root);
        for (Item item : profile.items) {
            if (item.isOutput(profile.embedConfig)) {
                insert(new Node(item.path(),leaf(item.path()),item.role(),false));
            } else {
                // Keep shared folders in place when the first child (the CFG) disappears.
                for (String dir=parent(item.path()); !dir.isEmpty(); dir=parent(dir)) {
                    String folder=dir;
                    if (profile.items.stream().anyMatch(i -> i!=item && Layout.inside(i.path(),folder)
                            && i.path().length()>folder.length())) {
                        insert(new Node(folder,leaf(folder),DIRECTORY,false));
                        break;
                    }
                }
            }
        }
        String runtime=profile.item(RUNTIME).path();
        for (String file : runtimeFiles) {
            boolean directory=file.endsWith("/");
            String path=join(runtime,directory ? file.substring(0,file.length()-1) : file);
            insert(new Node(path,leaf(path),directory ? DIRECTORY : RESOURCE,true));
        }
        tree.setModel(new DefaultTreeModel(root));
        for (int i=0;i<tree.getRowCount();i++) {
            Node n=node(tree.getPathForRow(i));
            if (!n.locked && !n.path.equals(runtime)) tree.expandRow(i);
        }
        while (!select.isEmpty() && !nodes.containsKey(select)) select=parent(select);
        TreePath target=new TreePath(nodes.getOrDefault(select,root).getPath());
        tree.setSelectionPath(target);
        tree.scrollPathToVisible(target);
        details();
    }

    private static Node node(TreePath path) { return (Node)((DefaultMutableTreeNode)path.getLastPathComponent()).getUserObject(); }
    private Node selected() {
        if (tree.getSelectionPath()==null) throw new IllegalArgumentException(text("layout.select"));
        Node n=node(tree.getSelectionPath());
        if (n.locked) throw new IllegalArgumentException(text("layout.readOnly"));
        return n;
    }
    private String containerPath() {
        Node n=selected();
        if (n.path.equals(profile.item(RUNTIME).path())) throw new IllegalArgumentException(text("layout.locked"));
        return n.dir() ? n.path : parent(n.path);
    }

    private void details() {
        if (tree.getSelectionPath()==null) {
            toolbar.updateSelection(layout,null,null);
            info.setText("");
            return;
        }
        var n=node(tree.getSelectionPath());
        boolean acceptsFiles=!n.locked && !n.path.equalsIgnoreCase(profile.item(RUNTIME).path());
        toolbar.updateSelection(layout,n.locked ? null : n.path,acceptsFiles ? containerPath() : null);
        String exe=profile.item(LAUNCHER).path();
        var text=new StringBuilder(text("entry.output")).append("    ").append(profile.name).append("/").append(n.path).append("\n");
        if (profile.embedConfig) text.append(text("layout.embeddedIn","path",exe)).append("\n");
        for(var i : profile.outputItems()) {
            if (i.path().equals(n.path) && !i.source().isEmpty()) text.append(text("layout.fileSource")).append("    ").append(i.source()).append("\n");
            if (i.role()==CONFIG || i.role()==RUNTIME || i.role().jar()) {
                text.append(i.role().title()).append("    ").append(reference(exe,i.path())).append("\n");
            }
        }
        info.setText(text.toString());
        info.setCaretPosition(0);
    }

    private interface LayoutEdit { String apply() throws Exception; }

    private void edit(Studio.Action change) {
        editTarget(() -> { change.run();return null; });
    }

    private void editTarget(LayoutEdit change) {
        ui.safe(() -> {
            String original=tree.getSelectionPath()==null ? "" : node(tree.getSelectionPath()).path;
            var before=List.copyOf(profile.items);
            boolean embedded=profile.embedConfig;
            String target=change.apply();
            if (embedded!=profile.embedConfig || !before.equals(profile.items)) {
                refresh(target==null ? original : target);
                ui.changed();
            }
        });
    }

    private String mkdir() {
        String dir=containerPath();
        String value=JOptionPane.showInputDialog(this,text("layout.mkdir"),"resources");
        if (value==null) return null;
        String dst=join(dir,path(value));
        layout.add(List.of(new Item("dir:"+UUID.randomUUID(),DIRECTORY,"",dst)));
        return dst;
    }

    private String rename() {
        String src=selected().path;
        if (src.isEmpty()) throw new IllegalArgumentException(text("layout.renameRoot"));
        String name=JOptionPane.showInputDialog(this,text("layout.rename"),leaf(src));
        if (name==null) return null;
        String dst=join(parent(src),Layout.name(name));
        layout.move(src,dst);
        return dst;
    }

    private String move() {
        String src=selected().path;
        if (src.isEmpty()) throw new IllegalArgumentException(text("layout.moveRoot"));
        String[] options=nodes.values().stream().map(n -> (Node)n.getUserObject())
                .filter(n -> n.dir() && !n.locked && !n.path.equals(profile.item(RUNTIME).path())
                        && !Layout.inside(n.path,src))
                .map(n -> "/" + n.path).toArray(String[]::new);
        String choice=(String)JOptionPane.showInputDialog(this,text("layout.destination"),text("layout.move"),JOptionPane.QUESTION_MESSAGE,null,options,options[0]);
        if (choice==null) return null;
        String dst=join(choice.substring(1),leaf(src));
        layout.move(src,dst);
        return dst;
    }

    private void addFiles() {
        String dst=containerPath();
        JFileChooser picker=new JFileChooser();
        picker.setDialogTitle(text("layout.add"));
        picker.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        picker.setMultiSelectionEnabled(true);
        if(picker.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION) return;
        var sources=picker.getSelectedFiles();
        ui.submit(text("layout.collect"),task -> {
            var items=new ArrayList<Item>();
            for (var f:sources) {
                Path root=f.toPath().toAbsolutePath();
                for (var file:FilesEx.tree(root)) {
                    task.check();
                    boolean dir=Files.isDirectory(file);
                    String relative=Layout.path(root.getParent().relativize(file).toString());
                    items.add(new Item((dir ? "dir:" : "file:")+UUID.randomUUID(),dir ? DIRECTORY : RESOURCE,
                            dir ? "" : file.toString(),join(dst,relative)));
                }
            }
            return items;
        },items -> edit(() -> layout.add(items)));
    }

    private void template(boolean save) {
        Path file=choose(ui,save ? text("layout.save") : text("layout.load"),ui.store.templates,JFileChooser.FILES_ONLY,save,"json");
        if (file==null)return;
        if (save) ui.safe(() -> ConfigStore.save(file,layout.template()));
        else edit(() -> {
            var lost=layout.apply(ConfigStore.template(file));
            if (!lost.isEmpty()) JOptionPane.showMessageDialog(this,text("layout.unmatched","items",String.join("\n",lost)));
        });
    }

    private void runtime() {
        ui.submit(text("layout.reading"),task -> {
            Path java=RuntimeService.validate(profile);
            Path temp=Files.createTempDirectory("jpackage-view-");
            try {
                if(profile.runtimeMode!=Profile.RuntimeMode.EXISTING) {
                    java=temp.resolve("runtime");
                    RuntimeService.link(profile,java,task);
                }
                var result=new ArrayList<String>();
                for(var f:FilesEx.tree(java)) {
                    task.check();
                    if (!java.equals(f)) result.add(java.relativize(f).toString().replace('\\','/')+(Files.isDirectory(f) ? "/" : ""));
                }
                return result;
            } finally {FilesEx.deleteWork(temp);}
        },files -> {
            runtimeFiles=files;
            String id=profile.item(RUNTIME).path();
            refresh(id);
            tree.expandPath(new TreePath(nodes.get(id).getPath()));
        });
    }

    private final class DropHandler extends TransferHandler {
        private String from;
        public int getSourceActions(JComponent c){return MOVE;}
        protected Transferable createTransferable(JComponent c) {
            if (tree.getSelectionPath()==null) return null;
            var n=node(tree.getSelectionPath());
            from=n.locked || n.path.isEmpty() ? null : n.path;
            return from==null ? null : new StringSelection(from);
        }
        public boolean canImport(TransferSupport support) {
            if(!support.isDrop() || from==null || !(support.getDropLocation() instanceof JTree.DropLocation drop)
                    || drop.getPath()==null) return false;
            Node dest=node(drop.getPath());
            return dest.dir() && !dest.locked && !dest.path.equals(profile.item(RUNTIME).path())
                    && !Layout.inside(dest.path,from);
        }
        public boolean importData(TransferSupport support) {
            if(!canImport(support)) return false;
            Node dest=node(((JTree.DropLocation)support.getDropLocation()).getPath());
            String dst=join(dest.path,leaf(from));
            editTarget(() -> { layout.move(from,dst);return dst; });
            return true;
        }
        protected void exportDone(JComponent c,Transferable data,int action){from=null;}
    }
}
