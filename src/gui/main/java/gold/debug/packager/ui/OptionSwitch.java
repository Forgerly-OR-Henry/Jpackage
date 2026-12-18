package gold.debug.packager.ui;

import com.formdev.flatlaf.util.UIScale;

import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.ui.Widgets.*;

/** One keyboard-accessible control for the whole row, including the switch on the right. */
final class OptionSwitch extends JToggleButton {
    private final String unavailable;

    OptionSwitch(String label, boolean selected, String unavailable, Consumer<Boolean> change) {
        super(label,selected);
        this.unavailable=unavailable;
        setHorizontalAlignment(LEFT);
        setBorder(new EmptyBorder(4,6,4,UIScale.scale(52)));
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setEnabled(unavailable==null);
        addActionListener(e -> change.accept(isSelected()));
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        String tip=enabled ? null : unavailable!=null ? unavailable : text("options.busy");
        setToolTipText(tip);
        getAccessibleContext().setAccessibleDescription(tip);
    }

    @Override public Dimension getPreferredSize() {
        var size=super.getPreferredSize();
        size.height=Math.max(size.height,UIScale.scale(25));
        return size;
    }

    @Override protected void paintComponent(Graphics graphics) {
        var g=(Graphics2D)graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            boolean hover=isEnabled() && getModel().isRollover();
            if (hover) {
                g.setColor(surface());
                g.fillRoundRect(0,0,getWidth(),getHeight(),10,10);
            }
            super.paintComponent(graphics);
            int w=UIScale.scale(34), h=UIScale.scale(18);
            int x=getWidth()-w-UIScale.scale(6), y=(getHeight()-h)/2;
            boolean on=isSelected();
            Color ink=isEnabled() ? (on ? tone(0x205DCD,0x86B4FF) : text2()) : tone(0xAAB3C0,0x727D8F);
            if (isFocusOwner()) {
                g.setColor(accent());
                g.drawRoundRect(x-3,y-3,w+5,h+5,h+5,h+5);
            }
            g.setColor(ink);
            if (on) g.fillRoundRect(x,y,w,h,h,h);
            else g.drawRoundRect(x,y,w-1,h-1,h-1,h-1);
            int inset=UIScale.scale(hover ? 2 : 3);
            int diameter=h-2*inset;
            if (on) g.setColor(card());
            g.fillOval(on ? x+w-inset-diameter : x+inset,y+inset,diameter,diameter);
        } finally { g.dispose(); }
    }
}
