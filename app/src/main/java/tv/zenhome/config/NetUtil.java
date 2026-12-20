package tv.zenhome.config;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The TV's network addresses and the "local network" test. */
public final class NetUtil {

    /** What is kept of a network interface (lets tests run without a real network card). */
    interface Nic {
        boolean isUp() throws Exception;
        boolean isLoopback() throws Exception;
        List<InetAddress> addresses() throws Exception;
    }

    /** Interface source: the system in production, a fake list in tests. */
    interface Source {
        List<Nic> list() throws Exception;
    }

    static final Source SYSTEM = new Source() {
        @Override public List<Nic> list() throws Exception {
            // getNetworkInterfaces() returns null without interfaces: the caller catches the NullPointerException
            List<Nic> out = new ArrayList<>();
            for (final NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                out.add(new Nic() {
                    @Override public boolean isUp() throws Exception { return ni.isUp(); }
                    @Override public boolean isLoopback() throws Exception { return ni.isLoopback(); }
                    @Override public List<InetAddress> addresses() { return Collections.list(ni.getInetAddresses()); }
                });
            }
            return out;
        }
    };

    private NetUtil() {}

    /** First private-network IPv4 address, else the first one found, else an empty string. */
    public static String localIpv4() {
        return localIpv4(SYSTEM);
    }

    static String localIpv4(Source source) {
        try {
            List<String> found = new ArrayList<>();
            for (Nic nic : source.list()) {
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InetAddress a : nic.addresses()) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) found.add(a.getHostAddress());
                }
            }
            for (String ip : found) {
                if (isPrivateIp(ip)) return ip;
            }
            return found.isEmpty() ? "" : found.get(0);
        } catch (Exception e) {
            return "";
        }
    }

    /** True for loopback and private networks (10/8, 172.16/12, 192.168/16), including IPv4 written as IPv6. */
    public static boolean isPrivateIp(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        if ("127.0.0.1".equals(ip) || "::1".equals(ip) || "localhost".equalsIgnoreCase(ip)) return true;
        if (ip.startsWith("192.168.") || ip.startsWith("10.")) return true;
        if (ip.startsWith("172.")) {
            try {
                int second = Integer.parseInt(ip.split("\\.")[1]);
                return second >= 16 && second <= 31;
            } catch (RuntimeException e) {
                return false;
            }
        }
        // IPv4 written as IPv6: ::ffff:192.168.x.x
        int idx = ip.lastIndexOf(':');
        if (idx >= 0 && ip.contains(".")) return isPrivateIp(ip.substring(idx + 1));
        return false;
    }
}
