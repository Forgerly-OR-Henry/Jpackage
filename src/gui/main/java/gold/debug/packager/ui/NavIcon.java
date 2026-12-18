package gold.debug.packager.ui;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.Path2D;

/** Small monochrome icons that follow the current button foreground. */
enum NavIcon implements Icon {
    JAVA, FOLDER, ENTRY, INFO, ENVIRONMENT, LAYOUT, OPTIONS, PREVIEW, LOG, PROFILE, SETTINGS;

    @Override public int getIconWidth() { return 18; }
    @Override public int getIconHeight() { return 18; }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g=(Graphics2D)graphics.create();
        try {
            g.translate(x,y);
            g.scale(0.75,0.75);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(c.getForeground());
            g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch (this) {
                case JAVA -> {
                    g.drawRoundRect(3,9,14,11,6,6);
                    g.drawArc(14,10,7,7,-90,180);
                    for (int i=6;i<=14;i+=4) g.drawLine(i,3,i,6);
                }
                case FOLDER -> {
                    var folder=new Path2D.Double();
                    folder.moveTo(2,7); folder.quadTo(2,5,4,5);
                    folder.lineTo(9,5); folder.lineTo(12,8); folder.lineTo(20,8);
                    folder.quadTo(22,8,22,10); folder.lineTo(22,18);
                    folder.quadTo(22,20,20,20); folder.lineTo(4,20);
                    folder.quadTo(2,20,2,18); folder.closePath();
                    g.draw(folder);
                }
                case ENTRY -> {
                    g.drawRoundRect(3,4,7,6,2,2);
                    g.drawRoundRect(14,14,7,6,2,2);
                    g.drawPolyline(new int[]{6,6,14},new int[]{10,17,17},3);
                }
                case INFO -> {
                    g.drawRoundRect(3,3,18,18,4,4);
                    g.drawRoundRect(7,7,3,3,1,1); g.drawLine(14,8,17,8);
                    g.drawLine(7,14,17,14); g.drawLine(7,17,12,17);
                }
                case ENVIRONMENT -> {
                    g.drawRoundRect(3,4,18,13,3,3);
                    g.drawLine(12,17,12,20);g.drawLine(8,20,16,20);
                    g.drawPolyline(new int[]{7,10,7},new int[]{8,11,14},3);
                    g.drawLine(12,14,16,14);
                }
                case LAYOUT -> {
                    g.drawRoundRect(9,3,6,5,2,2);
                    g.drawLine(12,8,12,12);
                    g.drawPolyline(new int[]{5,5,19,19},new int[]{16,12,12,16},4);
                    g.drawRoundRect(2,16,6,5,2,2);g.drawRoundRect(16,16,6,5,2,2);
                }
                case OPTIONS -> {
                    for (int i=0;i<3;i++) {
                        int cy=6+i*6,cx=i==1 ? 15 : 9;
                        g.drawLine(3,cy,cx-2,cy);g.drawLine(cx+2,cy,21,cy);g.drawOval(cx-2,cy-2,4,4);
                    }
                }
                case PREVIEW -> {
                    g.drawPolyline(new int[]{4,10,4},new int[]{6,12,18},3);
                    g.drawLine(13,18,20,18);
                }
                case LOG -> {
                    g.drawRoundRect(5,3,14,18,3,3);
                    for (int i=8;i<=16;i+=4) g.drawLine(9,i,i==16 ? 12 : 15,i);
                }
                case PROFILE -> {
                    g.drawRoundRect(7,3,14,15,3,3);
                    g.drawPolyline(new int[]{3,3,16},new int[]{7,21,21},3);
                    g.drawLine(10,8,18,8);g.drawLine(10,12,15,12);
                }
                case SETTINGS -> {
                    var gear=new Path2D.Double();
                    for (int i=0;i<32;i++) {
                        double a=i*Math.PI/16+Math.PI/32,r=(i%4<2) ? 10 : 7.8;
                        double px=12+r*Math.cos(a),py=12+r*Math.sin(a);
                        if (i==0) gear.moveTo(px,py); else gear.lineTo(px,py);
                    }
                    gear.closePath();g.draw(gear);g.drawOval(9,9,6,6);
                }
            }
        } finally {g.dispose();}
    }
}
