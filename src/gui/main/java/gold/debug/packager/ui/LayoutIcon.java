package gold.debug.packager.ui;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.Path2D;

import static gold.debug.packager.ui.Widgets.*;

/** Vector glyphs for the output tree. Paint disabled icons explicitly in both themes. */
enum LayoutIcon implements Icon {
    NEW, CUT, COPY, PASTE, RENAME, REMOVE, UNDO, REDO, MORE;

    @Override public int getIconWidth() { return this==NEW ? 32 : 20; }
    @Override public int getIconHeight() { return 20; }

    @Override public void paintIcon(Component c,Graphics graphics,int x,int y) {
        var g=(Graphics2D)graphics.create();
        try {
            g.translate(x,y);
            g.scale(20.0/24,20.0/24);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            g.setStroke(new BasicStroke(1.65f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            var ink=c.isEnabled() ? tone(0x35445A,0xDFE7F4) : tone(0xACB6C5,0x677386);
            var mark=c.isEnabled() ? accent() : ink;
            g.setColor(ink);
            switch (this) {
                case NEW -> {
                    g.drawOval(3,3,18,18);
                    g.drawPolyline(new int[]{28,32,36},new int[]{10,14,10},3);
                    g.setColor(mark);
                    g.drawLine(8,12,16,12);g.drawLine(12,8,12,16);
                }
                case CUT -> {
                    g.drawLine(5,3,15,16);
                    g.drawLine(19,3,9,16);
                    g.setColor(mark);
                    g.drawOval(4,15,6,6);g.drawOval(14,15,6,6);
                }
                case COPY -> {
                    var back=new Path2D.Double();
                    back.moveTo(5,7);back.quadTo(3,7,3,9);back.lineTo(3,18);
                    back.quadTo(3,21,6,21);back.lineTo(14,21);back.quadTo(16,21,16,19);
                    g.draw(back);
                    g.setColor(mark);
                    g.drawRoundRect(8,3,12,13,4,4);
                }
                case PASTE -> {
                    g.drawRoundRect(5,5,14,16,4,4);
                    g.setColor(card());
                    g.fillRoundRect(8,3,8,5,3,3);
                    g.setColor(mark);
                    g.drawRoundRect(8,3,8,5,3,3);
                    g.drawLine(9,12,15,12);g.drawLine(9,16,13,16);
                }
                case RENAME -> {
                    g.drawRoundRect(2,6,20,12,4,4);
                    g.drawPolyline(new int[]{5,7,9},new int[]{15,9,15},3);
                    g.drawLine(6,13,8,13);
                    g.setColor(mark);
                    g.drawLine(14,3,14,21);
                    g.drawLine(12,3,16,3);g.drawLine(12,21,16,21);
                }
                case REMOVE -> {
                    g.drawLine(3,6,21,6);g.drawLine(9,3,15,3);
                    g.drawPolyline(new int[]{5,6,7,17,18,19},new int[]{6,20,21,21,20,6},6);
                    g.drawLine(10,10,10,17);g.drawLine(14,10,14,17);
                }
                case UNDO,REDO -> {
                    if (this==REDO) { g.translate(24,0);g.scale(-1,1); }
                    g.drawPolyline(new int[]{9,4,9},new int[]{4,9,14},3);
                    var path=new Path2D.Double();
                    path.moveTo(4,9);path.lineTo(13,9);
                    path.curveTo(23,9,23,20,14,20);
                    path.lineTo(10,20);g.draw(path);
                }
                case MORE -> {
                    for (int dx=4;dx<=18;dx+=7) g.fillOval(dx-1,10,4,4);
                }
            }
        } finally { g.dispose(); }
    }
}
