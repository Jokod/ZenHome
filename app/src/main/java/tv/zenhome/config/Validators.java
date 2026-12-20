package tv.zenhome.config;

import java.util.Locale;

/** Checks for values coming from the network (web panel, MQTT) before they touch the TV. */
public final class Validators {

    private Validators() {}

    public static boolean isValidPackageName(String pkg) {
        if (pkg == null) return false;
        pkg = pkg.trim();
        if (pkg.length() < 3 || pkg.length() > 200) return false;
        return pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    }

    /** Hostname, IPv4 or bracketed IPv6. Rejects spaces, paths, URLs and "host:port". */
    public static boolean isValidMqttHost(String host) {
        if (host == null) return false;
        host = host.trim();
        if (host.isEmpty() || host.length() > 253) return false;
        if (host.contains("/") || host.contains(" ") || host.contains("\\")) return false;
        if (host.startsWith("[") && host.endsWith("]")) {
            String inner = host.substring(1, host.length() - 1);
            return inner.length() > 1 && inner.matches("[0-9A-Fa-f:]+");
        }
        // bare IPv6 (ambiguous with host:port) and host:port are rejected
        if (host.contains(":")) return false;
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            for (String part : host.split("\\.")) {
                if (Integer.parseInt(part) > 255) return false;
            }
            return true;
        }
        return host.matches("[A-Za-z0-9]([A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?)*");
    }

    /** Snapshot id: a lowercase letter then up to 23 of a-z0-9_ (this also covers factory, manual and defaults). */
    public static boolean isValidSnapId(String which) {
        if (which == null) return false;
        which = which.trim().toLowerCase(Locale.ROOT);
        return which.matches("[a-z][a-z0-9_]{0,23}");
    }

    /** Snapshot label: no control characters, 40 characters at most. */
    public static String sanitizeSnapLabel(String label) {
        if (label == null) return "";
        StringBuilder sb = new StringBuilder(label.length());
        for (int i = 0; i < label.length() && sb.length() < 40; i++) {
            char ch = label.charAt(i);
            if (ch < 0x20 || ch == 0x7f) continue;
            sb.append(ch);
        }
        return sb.toString().trim();
    }

    /** True for an image extension accepted as a wallpaper. */
    public static boolean isImageName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp");
    }

    /** Safe wallpaper file name (no path), or null if rejected. */
    public static String safeWallName(String name) {
        if (name == null) return null;
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return null;
        if (!isImageName(name)) return null;
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (!(Character.isLetterOrDigit(ch) || ch == '.' || ch == '-' || ch == '_' || ch == ' ')) return null;
        }
        return name;
    }
}
