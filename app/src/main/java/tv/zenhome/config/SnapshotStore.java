package tv.zenhome.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import tv.zenhome.web.Json;

/** Layout snapshots (title, grid, dock, rotation): "factory" is the initial state. */
public final class SnapshotStore {

    /** Maximum number of user-created snapshots ("factory" is not counted). */
    static final int MAX_USER_SNAPSHOTS = 12;

    private static final String PREFIX = "snap_";
    private static final String MARKER = "_title_mode";

    private SnapshotStore() {}

    private static final class Row {
        final String id;
        final String label;
        final long at;
        final boolean locked;

        Row(String id, String label, long at, boolean locked) {
            this.id = id;
            this.label = label;
            this.at = at;
            this.locked = locked;
        }
    }

    /** Ids present in the preferences ("defaults" is never stored, so it is excluded). */
    private static List<String> storedIds(SharedPreferences p) {
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
            String k = en.getKey();
            if (!k.startsWith(PREFIX) || !k.endsWith(MARKER)) continue;
            String id = k.substring(PREFIX.length(), k.length() - MARKER.length());
            if (Validators.isValidSnapId(id) && !"defaults".equals(id)) ids.add(id);
        }
        return ids;
    }

    public static void ensureFactory(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (p.getBoolean("factory_saved", false)) return;
        save(c, "factory", null);
        p.edit().putBoolean("factory_saved", true).apply();
    }

    /** Saves the current state under the given id. A null label keeps the previous label. */
    public static void save(Context c, String which, String label) {
        if (!Validators.isValidSnapId(which) || "defaults".equals(which.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("invalid snapshot id");
        }
        which = which.trim().toLowerCase(Locale.ROOT);
        SharedPreferences p = Prefs.of(c);
        String prefix = PREFIX + which + "_";
        SharedPreferences.Editor e = p.edit()
                .putString(prefix + "title_mode", p.getString("title_mode", "device"))
                .putString(prefix + "title", p.getString("title", ""))
                .putString(prefix + "layout", p.getString("layout", "4"))
                .putString(prefix + "dock", p.getString("dock", ""))
                .putBoolean(prefix + "dock_user_set", p.getBoolean("dock_user_set", false))
                .putInt(prefix + "interval_sec", p.getInt("interval_sec", 60))
                .putLong(prefix + "at", System.currentTimeMillis());
        if (label != null) {
            label = Validators.sanitizeSnapLabel(label);
            if (label.length() > 0) e.putString(prefix + "label", label);
            else e.remove(prefix + "label");
        }
        e.apply();
    }

    /** Creates a new snapshot (automatic id) and returns the id. The oldest ones are pruned. */
    public static String saveNew(Context c, String label) {
        prune(c, MAX_USER_SNAPSHOTS);
        String id = "s" + Long.toString(System.currentTimeMillis() / 1000L, 36);
        save(c, id, label);
        return id;
    }

    private static void prune(Context c, int maxUser) {
        SharedPreferences p = Prefs.of(c);
        List<Row> rows = new ArrayList<>();
        for (String id : storedIds(p)) {
            if (!"factory".equals(id)) rows.add(new Row(id, "", p.getLong(PREFIX + id + "_at", 0L), false));
        }
        if (rows.size() < maxUser) return;
        Collections.sort(rows, new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                return Long.compare(a.at, b.at);
            }
        });
        int toRemove = rows.size() - maxUser + 1;
        for (int i = 0; i < toRemove; i++) remove(p, rows.get(i).id);
    }

    private static void remove(SharedPreferences p, String id) {
        String prefix = PREFIX + id + "_";
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) {
            if (k.startsWith(prefix)) e.remove(k);
        }
        e.apply();
    }

    public static void delete(Context c, String which) {
        if (!Validators.isValidSnapId(which) || "defaults".equals(which.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("invalid snapshot id");
        }
        which = which.trim().toLowerCase(Locale.ROOT);
        if ("factory".equals(which)) throw new IllegalArgumentException("cannot delete factory");
        remove(Prefs.of(c), which);
    }

    /** JSON list of snapshots: "factory" first, then newest to oldest. */
    public static String json(Context c) {
        SharedPreferences p = Prefs.of(c);
        List<Row> rows = new ArrayList<>();
        for (String id : storedIds(p)) {
            String prefix = PREFIX + id + "_";
            String label = p.getString(prefix + "label", "");
            if (label.length() == 0) {
                if ("factory".equals(id)) label = "Initial state";
                else if ("manual".equals(id)) label = "Manual point";
                else label = id;
            }
            rows.add(new Row(id, label, p.getLong(prefix + "at", 0L), "factory".equals(id)));
        }
        Collections.sort(rows, new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                int byLock = Boolean.compare(b.locked, a.locked);
                return byLock != 0 ? byLock : Long.compare(b.at, a.at);
            }
        });
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":").append(Json.quote(r.id))
                    .append(",\"label\":").append(Json.quote(r.label))
                    .append(",\"at\":").append(r.at)
                    .append(",\"locked\":").append(r.locked)
                    .append('}');
        }
        return sb.append(']').toString();
    }

    public static void restore(Context c) {
        restore(c, "factory");
    }

    /** Applies a snapshot. A missing "factory" resets to factory values; any other missing id throws. */
    public static void restore(Context c, String which) {
        SharedPreferences p = Prefs.of(c);
        which = which == null ? "" : which.trim().toLowerCase(Locale.ROOT);
        String prefix = PREFIX + which + "_";
        if (!p.contains(prefix + "title_mode")) {
            if (!"factory".equals(which)) throw new IllegalStateException("no snapshot: " + which);
            DockConfig.resetDefaults(c, false);
            return;
        }
        int layout = 4;
        try {
            layout = Integer.parseInt(p.getString(prefix + "layout", "4"));
        } catch (NumberFormatException ignored) {
            // unreadable value: the default grid stays
        }
        String dock = p.getBoolean(prefix + "dock_user_set", false) ? p.getString(prefix + "dock", "") : "auto";
        DockConfig.apply(c, p.getString(prefix + "title_mode", "device"), p.getString(prefix + "title", ""),
                layout, dock, p.getInt(prefix + "interval_sec", 60));
    }
}
