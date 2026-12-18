package gold.debug.packager.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

import static gold.debug.packager.language.MessageCatalog.text;

public final class Task {
    private final Consumer<String> listener;
    private volatile boolean cancelled;
    private Process active;

    public Task(Consumer<String> listener) { this.listener = listener; }
    public void log(String line) { listener.accept(line); }
    public void check() {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new CancellationException(text("task.canceled"));
    }

    public synchronized void cancel() {
        cancelled = true;
        if (active != null) stop(active);
    }

    private static void stop(Process p) {
        var children = p.descendants().toList();
        p.destroyForcibly();
        for (var child : children.reversed()) if (child.isAlive()) child.destroyForcibly();
        for (var child : children) {
            try { child.onExit().get(5, java.util.concurrent.TimeUnit.SECONDS); }
            catch (Exception ignored) { if (child.isAlive()) child.destroyForcibly(); }
        }
    }

    public List<String> run(List<String> args, Path dir) throws IOException, InterruptedException {
        return run(new ProcessBuilder(args).directory(dir.toFile()));
    }

    public List<String> run(ProcessBuilder builder) throws IOException, InterruptedException {
        log(command(builder.command()));
        Process process;
        synchronized (this) {
            check();
            if (active != null) throw new IllegalStateException(text("task.busy"));
            active = process = builder.redirectErrorStream(true).start();
        }
        var lines = new ArrayList<String>();
        try {
            process.getOutputStream().close();
            try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                for (String line; (line = reader.readLine()) != null;) {
                    check();
                    log(line);
                    lines.add(line);
                }
            }
            int code = process.waitFor();
            check();
            log(text("task.exitCode","code",code));
            if (code != 0) throw new IOException(text("task.commandFailed",
                    Map.of("command",Path.of(builder.command().getFirst()).getFileName(),"code",code)));
            return lines;
        } finally {
            synchronized (this) {
                if (process.isAlive()) stop(process);
                active = null;
                check();
            }
        }
    }

    public static String command(List<String> args) {
        return "& " + String.join(" ", args.stream().map(s -> "'" + s.replace("'", "''") + "'").toList());
    }
}
