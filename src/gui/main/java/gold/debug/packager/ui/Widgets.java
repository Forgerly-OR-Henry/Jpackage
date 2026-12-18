package gold.debug.packager.ui;

import com.formdev.flatlaf.FlatLaf;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

import static gold.debug.packager.language.MessageCatalog.text;

final class Widgets {
    private Widgets() {}

    static Color tone(int light, int dark) { return new Color(FlatLaf.isLafDark() ? dark : light); }
    static Color text2() { return tone(0x606D80,0xA9B5C8); }
    static Color accent() { return tone(0x195ACA,0x8DB4FF); }
    static Color card() { return tone(0xFFFFFF,0x242932); }
    static Color line() { return tone(0xDFE4ED,0x39414D); }
    static Color surface() { return tone(0xF3F6FA,0x191E26); }

    static BufferedImage logo(int size) {
        var out = new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(size/64.0,size/64.0);
            g.setPaint(new GradientPaint(0,0,new Color(0x3783ED),52,62,new Color(0x1646B7)));
            g.fillRoundRect(0,0,64,64,16,16);
            g.setColor(Color.WHITE);
            g.fillPolygon(new int[]{11,32,53,32},new int[]{20,9,20,31},4);
            g.setColor(new Color(0x94DAFF));
            g.fillPolygon(new int[]{11,30,30,11},new int[]{24,34,55,45},4);
            g.setColor(new Color(0xD8F2FF));
            g.fillPolygon(new int[]{34,53,53,34},new int[]{34,24,45,55},4);
            g.setColor(new Color(0x2771D6));
            g.fillPolygon(new int[]{20,24,45,45,41,41},new int[]{15,13,24,35,37,26},6);
        } finally { g.dispose(); }
        return out;
    }

    static JPanel panel(LayoutManager layout) {
        var p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    static <C extends JComponent> C pad(C c, int v, int h) {
        c.setBorder(new EmptyBorder(v,h,v,h));
        return c;
    }

    static JPanel bar(Component... components) {
        var row = panel(new FlowLayout(FlowLayout.LEFT,6,3));
        for (var c : components) row.add(c);
        return row;
    }

    static JPanel beside(Component center, Component right) {
        var p = panel(new BorderLayout(8,0));
        p.add(center);
        p.add(right,BorderLayout.EAST);
        return p;
    }

    static JLabel label(String text, int size, boolean bold) {
        var l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN,(float)size));
        return l;
    }

    static JLabel hint(String text) {
        var l = label(text,13,false);
        l.setForeground(text2());
        return l;
    }

    static JButton button(String label, Runnable action) {
        var b = new JButton(label);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }

    static JToggleButton choice(String title,NavIcon icon,boolean mode) {
        var b=new JToggleButton(title,icon) {
            @Override protected void paintComponent(Graphics graphics) {
                var g=(Graphics2D)graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    Color fill=isSelected() ? (mode ? new Color(0x205DCD) : tone(0xE8F0FF,0x2E4160))
                            : getModel().isRollover() ? tone(0xEDF2FA,0x353E4C) : (mode ? surface() : card());
                    g.setColor(fill);
                    g.fillRoundRect(1,1,getWidth()-2,getHeight()-2,10,10);
                    if (isFocusOwner()) {
                        g.setColor(isSelected() && mode ? Color.WHITE : accent());
                        g.drawRoundRect(3,3,getWidth()-7,getHeight()-7,8,8);
                    }
                } finally { g.dispose(); }
                super.paintComponent(graphics);
            }
        };
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setOpaque(false);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setRolloverEnabled(true);
        b.setPreferredSize(new Dimension(mode ? 122 : 146,mode ? 38 : 40));
        b.setHorizontalAlignment(mode ? SwingConstants.CENTER : SwingConstants.LEFT);
        b.setBorder(new EmptyBorder(0,mode ? 5 : 12,0,5));
        b.setIconTextGap(mode ? 6 : 10);
        Runnable style=() -> {
            b.setFont(b.getFont().deriveFont(b.isSelected() ? Font.BOLD : Font.PLAIN));
            b.setForeground(b.isSelected() ? (mode ? Color.WHITE : accent()) : UIManager.getColor("Label.foreground"));
        };
        b.addItemListener(e -> style.run());
        style.run();
        return b;
    }

    static JButton primary(String label, Runnable action) {
        JButton b = button(label,action);
        b.setBackground(new Color(0x205DCD));
        b.setForeground(Color.WHITE);
        b.setFont(b.getFont().deriveFont(Font.BOLD));
        b.setPreferredSize(new Dimension(Math.max(92,b.getPreferredSize().width+12),38));
        return b;
    }

    static void watch(javax.swing.text.JTextComponent input, Consumer<String> action) {
        input.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { action.accept(input.getText()); }
            public void removeUpdate(DocumentEvent e) { action.accept(input.getText()); }
            public void changedUpdate(DocumentEvent e) { action.accept(input.getText()); }
        });
    }

    static JTextField field(String value, String placeholder, Consumer<String> change) {
        var input = new JTextField(value,10);
        input.putClientProperty("JTextField.placeholderText",placeholder);
        input.setCaretPosition(0);
        watch(input,change);
        return input;
    }

    static JTextArea area(String text, int rows) {
        var a = new JTextArea(text,rows,20);
        a.setEditable(false);
        a.setFont(UIManager.getFont("Label.font"));
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBorder(new EmptyBorder(8,10,8,10));
        a.setCaretPosition(0);
        return a;
    }

    static JScrollPane scroll(Component view) {
        var s = new JScrollPane(view);
        s.getVerticalScrollBar().setUnitIncrement(18);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setBackground(card());
        return s;
    }

    static Path choose(Component owner,String title, Path start,int mode, boolean save, String... extensions) {
        var picker = new JFileChooser();
        picker.setDialogTitle(title);
        picker.setFileSelectionMode(mode);
        if (start != null && Files.isDirectory(start)) picker.setCurrentDirectory(start.toFile());
        else if (start != null) picker.setSelectedFile(start.toFile());
        if (extensions.length > 0)
            picker.setFileFilter(new FileNameExtensionFilter(String.join(" / ",extensions),extensions));
        int result = save ? picker.showSaveDialog(owner) : picker.showOpenDialog(owner);
        if (result != JFileChooser.APPROVE_OPTION) return null;
        Path selected = picker.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (save && !selected.getFileName().toString().toLowerCase().endsWith(".json"))
            selected = selected.resolveSibling(selected.getFileName() + ".json");
        if (save && Files.exists(selected) && !confirm(owner,text("common.overwrite","path",selected))) return null;
        return selected;
    }

    static boolean confirm(Component owner, String message) {
        return JOptionPane.showConfirmDialog(owner,message,"JPackage",JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }

    static class Form extends JPanel implements Scrollable {
        private int row;
        private int switchRows;
        private final int gap;
        Form(int gap) {
            super(new GridBagLayout());
            this.gap=gap;
            setOpaque(false);
        }
        private void put(Component c,int x, int width, double weight,int vertical) {
            var g = new GridBagConstraints();
            g.gridx=x; g.gridy=row; g.gridwidth=width; g.weightx=weight;
            if (c instanceof OptionSwitch) {
                g.weighty=1;
                switchRows++;
            }
            g.fill=GridBagConstraints.HORIZONTAL; g.anchor=GridBagConstraints.WEST;
            g.insets=new Insets(vertical,0,vertical,x == 0 && width == 1 ? 16 : 0);
            add(c,g);
        }
        void full(Component c) {
            // A narrow viewport makes GridBagLayout use minimum sizes on both
            // axes. Keep tables and editors readable and scroll the form instead.
            if (c instanceof JScrollPane) {
                c.setMinimumSize(new Dimension(0,c.getPreferredSize().height));
            }
            put(c,0,2,1,gap);
            ++row;
        }
        void row(String title, Component c) {
            var label = new JLabel(title);
            label.setLabelFor(c);
            put(label,0,1,0,gap+2);
            put(c,1,1,1,gap+2);
            ++row;
        }
        void section(String title) {
            if (row>0) full(new JSeparator());
            full(label(title,15,true));
        }
        @Override public Dimension getPreferredSize() {
            var size=super.getPreferredSize();
            // Let switch rows breathe on tall screens and stay compact in a small window.
            if (switchRows>0 && getParent() instanceof JViewport port) {
                size.height+=Math.clamp(port.getHeight()-size.height,0,12*switchRows);
            }
            return size;
        }
        @Override public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        @Override public int getScrollableUnitIncrement(Rectangle r,int orientation,int direction){return 18;}
        @Override public int getScrollableBlockIncrement(Rectangle r,int orientation,int direction){return 200;}
        @Override public boolean getScrollableTracksViewportWidth(){return true;}
        @Override public boolean getScrollableTracksViewportHeight(){return false;}
    }
}
