package org.adham.drivdeck;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class CarConnectionState {
    private static final String ANDROID_AUTO_SUBNET_PREFIX = "192.168.49.";
    private static final String ANDROID_AUTO_GATEWAY = "192.168.49.1";
    private static final int[] ANDROID_AUTO_PORTS = {5288, 5299};
    private static final long PROBE_CACHE_MS = TimeUnit.SECONDS.toMillis(5);
    private static final int PROBE_TIMEOUT_MS = 350;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Map<Long, ProbeResult> probeResults = new ConcurrentHashMap<>();
    private static final Set<Long> probing = ConcurrentHashMap.newKeySet();

    private CarConnectionState() {
    }

    public static boolean isConnected(Context context) {
        if (CarSessionState.serviceBound) {
            return true;
        }
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            if (capabilities == null
                    || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                continue;
            }
            LinkProperties properties = manager.getLinkProperties(network);
            if (properties == null) {
                continue;
            }
            if (isAndroidAutoSubnet(properties)) {
                return true;
            }
            ProbeResult result = probeResults.get(network.getNetworkHandle());
            if (result != null && now - result.checkedAt <= PROBE_CACHE_MS) {
                if (result.reachable) {
                    return true;
                }
                continue;
            }
            scheduleProbe(network, properties);
        }
        return false;
    }

    private static boolean isAndroidAutoSubnet(LinkProperties properties) {
        for (LinkAddress address : properties.getLinkAddresses()) {
            InetAddress host = address.getAddress();
            if (host instanceof Inet4Address
                    && host.getHostAddress().startsWith(ANDROID_AUTO_SUBNET_PREFIX)) {
                return true;
            }
        }
        for (RouteInfo route : properties.getRoutes()) {
            if (route.getGateway() != null
                    && ANDROID_AUTO_GATEWAY.equals(route.getGateway().getHostAddress())) {
                return true;
            }
        }
        return false;
    }

    private static void scheduleProbe(Network network, LinkProperties properties) {
        long networkHandle = network.getNetworkHandle();
        if (!probing.add(networkHandle)) {
            return;
        }
        InetAddress gateway = findGateway(properties);
        if (gateway == null) {
            probing.remove(networkHandle);
            recordProbe(networkHandle, false);
            return;
        }
        executor.execute(() -> {
            try {
                boolean reachable = probeGateway(network, gateway);
                recordProbe(networkHandle, reachable);
            } finally {
                probing.remove(networkHandle);
            }
        });
    }

    private static void recordProbe(long networkHandle, boolean reachable) {
        long now = System.currentTimeMillis();
        probeResults.entrySet().removeIf(
                entry -> now - entry.getValue().checkedAt > PROBE_CACHE_MS);
        probeResults.put(networkHandle, new ProbeResult(reachable, now));
    }

    private static InetAddress findGateway(LinkProperties properties) {
        for (RouteInfo route : properties.getRoutes()) {
            if (route.isDefaultRoute() && route.getGateway() instanceof Inet4Address) {
                return route.getGateway();
            }
        }
        return null;
    }

    private static boolean probeGateway(Network network, InetAddress gateway) {
        for (int port : ANDROID_AUTO_PORTS) {
            try (Socket socket = network.getSocketFactory().createSocket()) {
                socket.connect(new InetSocketAddress(gateway, port), PROBE_TIMEOUT_MS);
                return true;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static final class ProbeResult {
        final boolean reachable;
        final long checkedAt;

        ProbeResult(boolean reachable, long checkedAt) {
            this.reachable = reachable;
            this.checkedAt = checkedAt;
        }
    }
}
