package gold.debug.packager.ui;

import gold.debug.packager.model.Layout;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.function.Consumer;
import javax.swing.*;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.ui.LayoutToolbar.Command.*;
import static gold.debug.packager.ui.Widgets.line;

/** Toolbar, keyboard bindings and the tree's context menu share the same actions. */
final class LayoutToolbar extends JToolBar {
    enum Command {
        MKDIR("action.mkdir",NavIcon.FOLDER,"ctrl shift N"),
        ADD("action.add",NavIcon.INFO,null),
        CUT("action.cut",LayoutIcon.CUT,"ctrl X"),
        COPY("action.copy",LayoutIcon.COPY,"ctrl C"),
        PASTE("action.paste",LayoutIcon.PASTE,"ctrl V"),
        RENAME("action.rename",LayoutIcon.RENAME,"F2"),
        REMOVE("action.remove",LayoutIcon.REMOVE,"DELETE"),
        UNDO("action.undo",LayoutIcon.UNDO,"ctrl Z"),
        REDO("action.redo",LayoutIcon.REDO,"ctrl Y"),
        MOVE("action.move",null,null),
        RUNTIME("action.runtime",NavIcon.ENVIRONMENT,null),
        SAVE("action.save",null,null),
        LOAD("action.load",null,null),
        DEFAULTS("action.defaults",null,null);

        private final String messageKey;
        final Icon icon;
        final KeyStroke key;
        Command(String messageKey,Icon icon,String shortcut) {
            this.messageKey=messageKey;
            this.icon=icon;
            key=shortcut==null ? null : KeyStroke.getKeyStroke(shortcut);
        }

        String title() { return text(messageKey); }

        String tooltip() {
            if (key==null) return title();
            String modifiers=InputEvent.getModifiersExText(key.getModifiers());
            return title()+" ("+(modifiers.isEmpty() ? "" : modifiers+"+")+KeyEvent.getKeyText(key.getKeyCode())+")";
        }
    }

    private final EnumMap<Command,Action> actions=new EnumMap<>(Command.class);
    private final JButton create;

    LayoutToolbar(JTree tree,Consumer<Command> run) {
        super(text("nav.layout"));
        setFloatable(false);
        setOpaque(false);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,line()),
                BorderFactory.createEmptyBorder(0,0,5,0)));
        for (var cmd:Command.values()) {
            Action action=new AbstractAction(cmd.title(),cmd.icon) {
                @Override public void actionPerformed(ActionEvent e) {
                    if (tree.isEnabled() && isEnabled()) run.accept(cmd);
                }
            };
            actions.put(cmd,action);
            if (cmd.key!=null) {
                action.putValue(Action.ACCELERATOR_KEY,cmd.key);
                tree.getInputMap().put(cmd.key,cmd);
                tree.getActionMap().put(cmd,action);
            }
        }
        create=dropdown(text("common.new"),LayoutIcon.NEW,text("layout.createHint"),popup(MKDIR,ADD));
        divider();
        for (var cmd:new Command[]{CUT,COPY,PASTE,RENAME,REMOVE}) iconButton(cmd);
        divider();
        iconButton(UNDO);
        iconButton(REDO);
        divider();
        dropdown(text("layout.more"),LayoutIcon.MORE,text("layout.moreHint"),popup(MOVE,RUNTIME,null,SAVE,LOAD,null,DEFAULTS));
        tree.setComponentPopupMenu(popup(MKDIR,ADD,null,CUT,COPY,PASTE,null,MOVE,RENAME,REMOVE,null,UNDO,REDO));
    }

    private JPopupMenu popup(Command... commands) {
        var menu=new JPopupMenu();
        for (var cmd:commands) {
            if (cmd==null) menu.addSeparator();
            else menu.add(actions.get(cmd));
        }
        return menu;
    }

    private void divider() { addSeparator(new Dimension(11,20)); }

    private void iconButton(Command cmd) {
        var b=new JButton(actions.get(cmd));
        b.setHideActionText(true);
        configure(b,cmd.title(),cmd.tooltip());
    }

    private JButton dropdown(String name,LayoutIcon icon,String tip,JPopupMenu menu) {
        var b=new JButton(icon);
        b.addActionListener(e -> menu.show(b,0,b.getHeight()+2));
        configure(b,name,tip);
        return b;
    }

    private void configure(JButton b,String name,String tip) {
        add(b);
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(name);
        b.setDisabledIcon(b.getIcon());
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        var size=new Dimension(b.getIcon().getIconWidth()+16,34);
        b.setMinimumSize(size);
        b.setPreferredSize(size);
        b.setMaximumSize(size);
    }

    void updateSelection(Layout layout,String path,String destination) {
        boolean movable=path!=null && !path.isEmpty();
        create.setEnabled(destination!=null);
        actions.get(MKDIR).setEnabled(destination!=null);
        actions.get(ADD).setEnabled(destination!=null);
        actions.get(CUT).setEnabled(movable);
        actions.get(COPY).setEnabled(movable && layout.canCopy(path));
        actions.get(PASTE).setEnabled(destination!=null && layout.canPaste(destination));
        actions.get(MOVE).setEnabled(movable);
        actions.get(RENAME).setEnabled(movable);
        actions.get(REMOVE).setEnabled(movable && layout.canRemove(path));
        actions.get(UNDO).setEnabled(layout.canUndo());
        actions.get(REDO).setEnabled(layout.canRedo());
    }
}
