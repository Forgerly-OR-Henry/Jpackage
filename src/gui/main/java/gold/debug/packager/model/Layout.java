package gold.debug.packager.model;

import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.model.Profile.Role;
import gold.debug.packager.util.WindowsPath;

import java.nio.file.Path;
import java.util.*;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Role.*;

public final class Layout {
    private static final Set<Role> REQUIRED = EnumSet.of(LAUNCHER, CONFIG, RUNTIME, MAIN);
    // Transfers belong to the current plan. A cut changes the layout only when pasted.
    private record Clipboard(String source, List<Item> items, boolean cut) {}
    private Clipboard clipboard;
    private final Profile profile;
    private record State(List<Item> items, boolean embedConfig) {}
    private final Deque<State> past = new ArrayDeque<>(), future = new ArrayDeque<>();

    public Layout(Profile profile) { this.profile = profile; }

    public static String path(String input) {
        return WindowsPath.relative(input);
    }

    public static String name(String value) {
        if (path(value).contains("/")) throw new IllegalArgumentException(text("layout.separator"));
        return value;
    }

    public static String parent(String value) {
        return value.substring(0, Math.max(0, value.lastIndexOf('/')));
    }

    public static String leaf(String value) { return value.substring(value.lastIndexOf('/') + 1); }
    public static String join(String dir, String name) { return dir.isEmpty() ? name : dir + "/" + name; }
    public static String reference(String exe, String path) {
        return Path.of(parent(exe)).relativize(Path.of(path)).toString().replace('\\', '/');
    }

    public static void validate(List<Item> items) {
        validate(items,false);
    }

    public static void validate(List<Item> items, boolean embedConfig) {
        Map<String, Role> paths = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> ids = new HashSet<>();
        Set<Role> required = EnumSet.copyOf(REQUIRED);
        for (Item i : items) {
            Objects.requireNonNull(i.role());
            if (i.id().isBlank() || !ids.add(i.id()) || i.source() == null)
                throw new IllegalArgumentException(text("layout.identifier","id",i.id()));
            if (!path(i.path()).equals(i.path()) || (i.isOutput(embedConfig) && paths.put(i.path(), i.role()) != null))
                throw new IllegalArgumentException(text("layout.duplicate","path",i.path()));
            if (REQUIRED.contains(i.role()) && !required.remove(i.role()))
                throw new IllegalArgumentException(text("layout.duplicateRole","role",i.role().title()));
            String suffix = switch (i.role()) {
                case CONFIG -> ".cfg";
                case LAUNCHER -> ".exe";
                case MAIN, MODULE, DEPENDENCY -> ".jar";
                default -> "";
            };
            if (!i.path().toLowerCase(Locale.ROOT).endsWith(suffix))
                throw new IllegalArgumentException(text("layout.extension",Map.of("role",i.role().title(),"suffix",suffix)));
        }
        if (!required.isEmpty()) throw new IllegalArgumentException(text("layout.required","items",required.stream().map(Role::title).toList()));
        for (Item i : items) {
            if (!i.isOutput(embedConfig)) continue;
            for (String p = parent(i.path()); !p.isEmpty(); p = parent(p)) {
                Role role = paths.get(p);
                if (role == RUNTIME) throw new IllegalArgumentException(text("layout.protected","path",i.path()));
                if (role != null && role != DIRECTORY) throw new IllegalArgumentException(text("layout.notDirectory","path",p));
            }
        }
    }

    public static boolean inside(String path, String dir) {
        return path.equalsIgnoreCase(dir) || (path.length() > dir.length()
                && path.regionMatches(true, 0, dir + "/", 0, dir.length() + 1));
    }

    private List<Item> branch(String root) {
        if (root.isEmpty()) return List.of();
        return profile.outputItems().stream().filter(i -> inside(i.path(),root)).toList();
    }

    public boolean canRemove(String root) {
        var items=branch(root);
        return !items.isEmpty() && items.stream().noneMatch(i -> REQUIRED.contains(i.role()));
    }

    public boolean canCopy(String root) {
        var items=branch(root);
        return !items.isEmpty() && items.stream().allMatch(i -> i.role()==DIRECTORY ||
                ((i.role()==RESOURCE || i.role().jar()) && !i.source().isBlank()));
    }

    public void copy(String root) {
        if (!canCopy(root)) throw new IllegalArgumentException(text("layout.copyDenied"));
        clipboard=new Clipboard(root,branch(root),false);
    }

    public void cut(String root) {
        var items=branch(root);
        if (items.isEmpty()) throw new IllegalArgumentException(text("layout.cutDenied"));
        clipboard=new Clipboard(root,items,true);
    }

    public void clearClipboard() { clipboard=null; }

    public boolean isCut(String path) {
        return clipboard!=null && clipboard.cut && inside(path,clipboard.source);
    }

    public boolean canPaste(String dir) {
        if (clipboard==null || inside(dir,clipboard.source) || inside(dir,profile.item(RUNTIME).path())) return false;
        if (!dir.isEmpty() && profile.outputItems().stream().noneMatch(i -> inside(i.path(),dir)
                && (i.role()==DIRECTORY || !i.path().equalsIgnoreCase(dir)))) return false;
        return !clipboard.cut || (!dir.equalsIgnoreCase(parent(clipboard.source))
                && clipboard.items.equals(branch(clipboard.source)));
    }

    public String paste(String directory) {
        String dir=directory.isEmpty() ? "" : path(directory);
        if (!canPaste(dir)) throw new IllegalArgumentException(text("layout.pasteDenied"));
        String src=clipboard.source;
        String dst=join(dir,leaf(src));
        if (clipboard.cut) {
            move(src,dst);
            clipboard=null;
        } else {
            dst=unusedName(dst);
            var copies=new ArrayList<Item>();
            for (Item item : clipboard.items) {
                // An extra copy of a JAR is a resource, never a second launcher classpath entry.
                boolean folder=item.role()==DIRECTORY;
                copies.add(new Item((folder ? "dir:" : "file:")+UUID.randomUUID(),folder ? DIRECTORY : RESOURCE,
                        item.source(),dst+item.path().substring(src.length())));
            }
            add(copies);
        }
        return dst;
    }

    private String unusedName(String target) {
        String file=leaf(target);
        boolean directory=clipboard.items.stream().noneMatch(i -> i.path().equalsIgnoreCase(clipboard.source)
                && i.role()!=DIRECTORY);
        int dot=directory ? -1 : file.lastIndexOf('.');
        String stem=dot>0 ? file.substring(0,dot) : file;
        String ext=dot>0 ? file.substring(dot) : "";
        String candidate=target;
        for (int n=1; occupied(candidate);n++) {
            String suffix=" - " + text("layout.copyName") + (n==1 ? "" : " ("+n+")");
            candidate=join(parent(target),stem+suffix+ext);
        }
        return candidate;
    }

    private boolean occupied(String target) {
        return profile.outputItems().stream().anyMatch(i -> inside(i.path(),target));
    }

    public boolean canUndo() { return !past.isEmpty(); }
    public boolean canRedo() { return !future.isEmpty(); }

    public void replace(List<Item> next) {
        replace(next,profile.embedConfig);
    }

    public void embedConfig(boolean embedded) {
        replace(profile.items,embedded);
    }

    private State snapshot() {
        return new State(List.copyOf(profile.items),profile.embedConfig);
    }

    private void replace(List<Item> next, boolean embedConfig) {
        validate(next,embedConfig);
        if (next.equals(profile.items) && embedConfig==profile.embedConfig) return;
        past.push(snapshot());
        if (past.size() > 100) past.removeLast();
        profile.items = new ArrayList<>(next);
        profile.embedConfig=embedConfig;
        if (clipboard!=null && clipboard.cut && !clipboard.items.equals(branch(clipboard.source))) clipboard=null;
        future.clear();
    }

    public void add(Collection<Item> items) {
        var next = new ArrayList<>(profile.items);
        next.addAll(items);
        replace(next);
    }

    public void move(String from, String to) {
        String src = path(from), dst = path(to);
        if (inside(dst, src) && !dst.equalsIgnoreCase(src))
            throw new IllegalArgumentException(text("layout.descendant"));
        if (branch(src).isEmpty())
            throw new IllegalArgumentException(text("layout.missingTarget"));
        if (profile.outputItems().stream().anyMatch(i -> !inside(i.path(), src) && inside(i.path(), dst)))
            throw new IllegalArgumentException(text("layout.exists","path",dst));
        replace(profile.items.stream().map(i -> i.isOutput(profile.embedConfig) && inside(i.path(), src)
                ? i.at(dst + i.path().substring(src.length())) : i).toList());
    }

    public void remove(String path) {
        var next = profile.items.stream().filter(i -> !i.isOutput(profile.embedConfig) || !inside(i.path(), path)).toList();
        if (next.size() == profile.items.size()) throw new IllegalArgumentException(text("layout.deleteDenied"));
        replace(next);
    }

    public void undo() { transfer(past, future); }
    public void redo() { transfer(future, past); }
    private void transfer(Deque<State> from, Deque<State> to) {
        if (!from.isEmpty()) {
            to.push(snapshot());
            var state=from.pop();
            profile.items = new ArrayList<>(state.items);
            profile.embedConfig=state.embedConfig;
            if (clipboard!=null && clipboard.cut) clipboard=null;
        }
    }

    public void defaults() {
        List<Item> next = new ArrayList<>();
        for (Item i : profile.items) {
            String file = i.source().isBlank() ? leaf(i.path()) : Path.of(i.source()).getFileName().toString();
            next.add(i.at(switch (i.role()) {
                case LAUNCHER -> profile.name + ".exe";
                case CONFIG -> "app/" + profile.name + ".cfg";
                case RUNTIME -> "runtime";
                case MAIN -> "app/" + file;
                case DEPENDENCY, MODULE -> "app/lib/" + file;
                default -> i.path();
            }));
        }
        replace(next,false);
    }

    // A colon cannot occur in a layout path. Unprefixed paths are legacy external CFGs.
    private static final String EMBEDDED = "embedded:";

    public Map<String,String> template() {
        var result = new LinkedHashMap<String,String>();
        for (Item i : profile.items)
            result.put(i.id(), profile.embedConfig && i.role()==CONFIG ? EMBEDDED+i.path() : i.path());
        return result;
    }

    public List<String> apply(Map<String,String> saved) {
        var remaining = new LinkedHashMap<>(saved);
        var next = new ArrayList<Item>();
        boolean embedConfig=profile.embedConfig;
        for (Item i : profile.items) {
            String target = remaining.remove(i.id());
            if (i.role()==CONFIG && target!=null) {
                embedConfig=target.startsWith(EMBEDDED);
                if (embedConfig) target=target.substring(EMBEDDED.length());
            }
            next.add(target == null ? i : i.at(target));
        }
        remaining.forEach((id, path) -> {
            if (id.startsWith("dir:")) next.add(new Item(id, DIRECTORY, "", path));
        });
        replace(next,embedConfig);
        return remaining.keySet().stream().filter(id -> !id.startsWith("dir:")).toList();
    }
}
