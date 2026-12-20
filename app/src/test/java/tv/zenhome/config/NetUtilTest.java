package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;

public class NetUtilTest {

    private static InetAddress ip(int... b) throws Exception {
        byte[] bytes = new byte[b.length];
        for (int i = 0; i < b.length; i++) bytes[i] = (byte) b[i];
        return InetAddress.getByAddress(bytes);
    }

    private static NetUtil.Nic nic(final boolean up, final boolean loopback, final InetAddress... addrs) {
        return new NetUtil.Nic() {
            @Override public boolean isUp() { return up; }
            @Override public boolean isLoopback() { return loopback; }
            @Override public List<InetAddress> addresses() { return Arrays.asList(addrs); }
        };
    }

    private static NetUtil.Source source(final NetUtil.Nic... nics) {
        return new NetUtil.Source() {
            @Override public List<NetUtil.Nic> list() { return Arrays.asList(nics); }
        };
    }

    @Test
    public void prefersAPrivateAddressAndSkipsDownLoopbackAndIpv6() throws Exception {
        NetUtil.Source s = source(
                nic(false, false, ip(192, 168, 9, 9)),                       // interface down
                nic(true, true, ip(10, 9, 9, 9)),                            // loopback
                nic(true, false, ip(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 5), ip(127, 0, 0, 1), ip(8, 8, 8, 8)),
                nic(true, false, ip(192, 168, 1, 25)));
        assertEquals("192.168.1.25", NetUtil.localIpv4(s));
    }

    @Test
    public void acceptsTheTenAndSeventeenTwoRanges() throws Exception {
        assertEquals("10.0.0.7", NetUtil.localIpv4(source(nic(true, false, ip(8, 8, 8, 8), ip(10, 0, 0, 7)))));
        assertEquals("172.20.0.3", NetUtil.localIpv4(source(nic(true, false, ip(8, 8, 8, 8), ip(172, 20, 0, 3)))));
    }

    @Test
    public void aPublic172AddressIsNotPreferred() throws Exception {
        assertEquals("10.0.0.7", NetUtil.localIpv4(source(nic(true, false, ip(172, 217, 0, 1), ip(10, 0, 0, 7)))));
    }

    @Test
    public void fallsBackToTheFirstPublicAddress() throws Exception {
        assertEquals("8.8.8.8", NetUtil.localIpv4(source(nic(true, false, ip(8, 8, 8, 8), ip(1, 1, 1, 1)))));
    }

    @Test
    public void emptyWhenNothingUsable() throws Exception {
        assertEquals("", NetUtil.localIpv4(source()));
        assertEquals("", NetUtil.localIpv4(source(nic(true, true, ip(127, 0, 0, 1)))));
    }

    @Test
    public void emptyWhenTheSystemFails() {
        assertEquals("", NetUtil.localIpv4(new NetUtil.Source() {
            @Override public List<NetUtil.Nic> list() throws Exception { throw new Exception("boom"); }
        }));
    }

    @Test
    public void theSystemSourceReadsTheRealInterfaces() throws Exception {
        List<NetUtil.Nic> nics = NetUtil.SYSTEM.list();
        assertFalse(nics.isEmpty());                    // at least the loopback
        for (NetUtil.Nic n : nics) {
            n.isUp();
            n.isLoopback();
            assertNotNull(n.addresses());
        }
        assertNotNull(NetUtil.localIpv4());
    }

    @Test
    public void privateAddresses() {
        for (String ok : new String[] {"127.0.0.1", "::1", "LocalHost", "192.168.1.2", "10.1.2.3", "172.16.0.1",
                "172.31.255.1", "::ffff:192.168.1.2", "::ffff:10.0.0.1"}) {
            assertTrue(ok, NetUtil.isPrivateIp(ok));
        }
        for (String bad : new String[] {null, "", "8.8.8.8", "172.15.0.1", "172.32.0.1", "172.", "172.x.1.1",
                "2001:db8::1", "::ffff:8.8.8.8"}) {
            assertFalse(String.valueOf(bad), NetUtil.isPrivateIp(bad));
        }
    }
}
