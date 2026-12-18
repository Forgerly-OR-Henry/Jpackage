package gold.debug.packager.util;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;

import static gold.debug.packager.language.MessageCatalog.text;

public final class FilesEx {
    private FilesEx() {}

    public static Path absolute(String value, String field) {
        if (value == null || value.isBlank() || !Path.of(value).isAbsolute())
            throw new IllegalArgumentException(text("path.absolute","field",field));
        return Path.of(value).normalize();
    }

    public static Path file(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException(text("path.missing","path",path));
        return path;
    }

    public static void rejectLink(Path path) throws IOException {
        if (Files.isSymbolicLink(path) || (path.getFileSystem().supportedFileAttributeViews().contains("dos")
                && System.getProperty("os.name").startsWith("Windows")
                && ((int) Files.getAttribute(path, "dos:attributes", LinkOption.NOFOLLOW_LINKS) & 0x400) != 0))
            throw new IOException(text("path.link","path",path));
    }

    public static List<Path> tree(Path root) throws IOException {
        rejectLink(root);
        try (var walk = Files.walk(root)) {
            var iterator = walk.iterator();
            var paths = new java.util.ArrayList<Path>();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                rejectLink(path);
                paths.add(path);
            }
            return paths;
        }
    }

    public static void deleteWork(Path root) throws IOException {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                rejectLink(dir);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
