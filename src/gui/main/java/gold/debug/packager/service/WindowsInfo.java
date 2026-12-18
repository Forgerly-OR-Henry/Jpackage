package gold.debug.packager.service;

import com.google.gson.Gson;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileSystemView;

import static gold.debug.packager.language.MessageCatalog.text;

public final class WindowsInfo {
    public record Product(String name, String version, String vendor) {}

    // A path is passed as data. No part of the selected file name becomes PowerShell code.
    public static Product product(Path exe) throws Exception {
        String script = """
                $ErrorActionPreference='Stop'
                [Console]::OutputEncoding=[Text.Encoding]::UTF8
                $info=[Diagnostics.FileVersionInfo]::GetVersionInfo($env:JP_SELECTED_EXE)
                @{name=$info.ProductName; version=$info.ProductVersion; vendor=$info.CompanyName} | ConvertTo-Json -Compress
                """;
        var pb = new ProcessBuilder(Path.of(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")
                .toString(), "-NoProfile", "-NonInteractive", "-Command", script);
        pb.environment().put("JP_SELECTED_EXE", exe.toAbsolutePath().toString());
        var process = pb.start();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new IOException(text("metadata.manual"));
            return new Gson().fromJson(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8), Product.class);
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    public static BufferedImage image(Path file) throws IOException {
        String name = file.toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".exe") || name.endsWith(".ico")) {
            Icon icon = FileSystemView.getFileSystemView().getSystemIcon(file.toFile(), 256, 256);
            if (icon == null) throw new IOException(text("metadata.noIcon","file",file));
            var image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            try { icon.paintIcon(null, g, 0, 0); } finally { g.dispose(); }
            return image;
        }
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) throw new IOException(text("metadata.noImage","file",file));
        return image;
    }

    public static void icon(Path input, Path dest) throws IOException {
        if (input.toString().toLowerCase(Locale.ROOT).endsWith(".ico")) {
            Files.copy(input, dest);
            return;
        }
        var src = image(input);
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        int offset = 6 + 16 * sizes.length;
        var header = ByteBuffer.allocate(offset).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
        var chunks = new ArrayList<byte[]>();
        for (int s : sizes) {
            var square = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = square.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                double k = (double)s / Math.max(src.getWidth(), src.getHeight());
                int w = Math.max(1, (int)Math.round(k * src.getWidth()));
                int h = Math.max(1, (int)Math.round(k * src.getHeight()));
                g.drawImage(src, (s-w)/2, (s-h)/2, w, h, null);
            } finally { g.dispose(); }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(square, "png", bytes);
            chunks.add(bytes.toByteArray());
            header.put((byte)s).put((byte)s).putShort((short)0).putShort((short)1).putShort((short)32)
                    .putInt(bytes.size()).putInt(offset);
            offset += bytes.size();
        }
        try (var out = Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW)) {
            out.write(header.array());
            for (byte[] chunk : chunks) out.write(chunk);
        }
    }
}
