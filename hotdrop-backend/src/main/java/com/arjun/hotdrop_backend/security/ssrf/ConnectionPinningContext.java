package com.arjun.hotdrop_backend.security.ssrf;

import java.net.InetAddress;
import java.net.http.HttpRequest;
import java.util.*;
import java.util.function.Supplier;

/**
 * Pins validated destination IPs per host and request across threads to prevent DNS rebinding.
 */
public final class ConnectionPinningContext {

    private static final ThreadLocal<Map<String, List<InetAddress>>> PINNED_BY_HOST = ThreadLocal.withInitial(HashMap::new);

    // Request-scoped map using WeakHashMap to prevent memory leaks while guaranteeing cross-thread request propagation
    private static final Map<HttpRequest, List<InetAddress>> PINNED_BY_REQUEST =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ConnectionPinningContext() {
    }

    public static PinScope pin(String host, List<InetAddress> addresses) {
        if (host == null || host.isBlank() || addresses == null || addresses.isEmpty()) {
            return () -> {};
        }

        String normalizedHost = host.toLowerCase(Locale.ROOT).trim();
        Map<String, List<InetAddress>> current = PINNED_BY_HOST.get();
        List<InetAddress> previous = current.put(normalizedHost, List.copyOf(addresses));

        return () -> {
            Map<String, List<InetAddress>> map = PINNED_BY_HOST.get();
            if (previous != null) {
                map.put(normalizedHost, previous);
            } else {
                map.remove(normalizedHost);
                if (map.isEmpty()) {
                    PINNED_BY_HOST.remove();
                }
            }
        };
    }

    public static PinScope pin(HttpRequest request, List<InetAddress> addresses) {
        if (request == null || addresses == null || addresses.isEmpty()) {
            return () -> {};
        }

        List<InetAddress> immutableAddresses = List.copyOf(addresses);
        PINNED_BY_REQUEST.put(request, immutableAddresses);

        String host = request.uri() != null ? request.uri().getHost() : null;
        PinScope hostScope = pin(host, immutableAddresses);

        return () -> {
            try {
                hostScope.close();
            } finally {
                PINNED_BY_REQUEST.remove(request);
            }
        };
    }

    public static List<InetAddress> getPinnedAddresses(HttpRequest request) {
        if (request == null) {
            return null;
        }
        List<InetAddress> pinned = PINNED_BY_REQUEST.get(request);
        if (pinned != null && !pinned.isEmpty()) {
            return pinned;
        }
        if (request.uri() != null && request.uri().getHost() != null) {
            return getPinnedAddresses(request.uri().getHost());
        }
        return null;
    }

    public static List<InetAddress> getPinnedAddresses(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        return PINNED_BY_HOST.get().get(host.toLowerCase(Locale.ROOT).trim());
    }

    public static boolean isPinned(String host) {
        return getPinnedAddresses(host) != null;
    }

    public static boolean isPinned(HttpRequest request) {
        return getPinnedAddresses(request) != null;
    }

    public static Runnable wrap(Runnable task) {
        if (task == null) {
            return null;
        }
        Map<String, List<InetAddress>> snapshot = new HashMap<>(PINNED_BY_HOST.get());
        return () -> {
            Map<String, List<InetAddress>> existing = PINNED_BY_HOST.get();
            PINNED_BY_HOST.set(new HashMap<>(snapshot));
            try {
                task.run();
            } finally {
                if (existing != null && !existing.isEmpty()) {
                    PINNED_BY_HOST.set(existing);
                } else {
                    PINNED_BY_HOST.remove();
                }
            }
        };
    }

    public static <T> Supplier<T> wrap(Supplier<T> supplier) {
        if (supplier == null) {
            return null;
        }
        Map<String, List<InetAddress>> snapshot = new HashMap<>(PINNED_BY_HOST.get());
        return () -> {
            Map<String, List<InetAddress>> existing = PINNED_BY_HOST.get();
            PINNED_BY_HOST.set(new HashMap<>(snapshot));
            try {
                return supplier.get();
            } finally {
                if (existing != null && !existing.isEmpty()) {
                    PINNED_BY_HOST.set(existing);
                } else {
                    PINNED_BY_HOST.remove();
                }
            }
        };
    }

    @FunctionalInterface
    public interface PinScope extends AutoCloseable {
        @Override
        void close();
    }
}
