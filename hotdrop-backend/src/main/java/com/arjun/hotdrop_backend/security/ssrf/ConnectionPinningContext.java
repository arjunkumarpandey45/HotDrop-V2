package com.arjun.hotdrop_backend.security.ssrf;

import java.net.InetAddress;
import java.net.http.HttpRequest;
import java.util.*;
import java.util.function.Supplier;

/**
 * Thread-safe and request-scoped context for pinning validated destination IP addresses to outbound HTTP requests.
 * Prevents Time-of-Check to Time-of-Use (TOCTOU) DNS rebinding attacks by ensuring that the connection
 * layer establishes sockets only to IP addresses that were explicitly validated for the target host.
 *
 * Supports both ThreadLocal context and explicit HttpRequest-scoped propagation so that asynchronous execution
 * (e.g. sendAsync on ForkJoinPool or worker threads) never loses pinned security constraints.
 */
public final class ConnectionPinningContext {

    private static final ThreadLocal<Map<String, List<InetAddress>>> PINNED_BY_HOST = ThreadLocal.withInitial(HashMap::new);

    // Request-scoped map using WeakHashMap to prevent memory leaks while guaranteeing cross-thread request propagation
    private static final Map<HttpRequest, List<InetAddress>> PINNED_BY_REQUEST =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ConnectionPinningContext() {
    }

    /**
     * Pins the allowed IP addresses for a given hostname in the current thread context.
     *
     * @param host      the hostname to pin (case-insensitive)
     * @param addresses the list of validated, safe InetAddresses allowed for connection
     * @return an AutoCloseable scope that automatically unpins upon exit
     */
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

    /**
     * Pins the allowed IP addresses for an explicit HttpRequest.
     * This pins the addresses both to the HttpRequest object itself (surviving thread hops in sendAsync)
     * and in the current ThreadLocal context for the target URI host.
     *
     * @param request   the HttpRequest to pin
     * @param addresses the list of validated, safe InetAddresses allowed for connection
     * @return an AutoCloseable scope that automatically unpins upon exit
     */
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

    /**
     * Retrieves the pinned IP addresses for an explicit HttpRequest.
     * Checks the request-scoped map first, then falls back to the current thread's host pinning.
     *
     * @param request the target HttpRequest
     * @return the list of pinned InetAddresses, or null if not pinned
     */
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

    /**
     * Retrieves the pinned IP addresses for the given host in the current thread, or null if unpinned.
     *
     * @param host the target hostname
     * @return the list of pinned InetAddresses, or null if not pinned
     */
    public static List<InetAddress> getPinnedAddresses(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        return PINNED_BY_HOST.get().get(host.toLowerCase(Locale.ROOT).trim());
    }

    /**
     * Checks if pinning is active for the given host in the current thread.
     */
    public static boolean isPinned(String host) {
        return getPinnedAddresses(host) != null;
    }

    /**
     * Checks if pinning is active for the given request.
     */
    public static boolean isPinned(HttpRequest request) {
        return getPinnedAddresses(request) != null;
    }

    /**
     * Wraps a Runnable so that all currently pinned host addresses in the calling thread
     * are faithfully propagated to the execution thread.
     *
     * @param task the Runnable task to wrap
     * @return a wrapped Runnable that activates the pinned addresses on the worker thread
     */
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

    /**
     * Wraps a Supplier so that all currently pinned host addresses in the calling thread
     * are faithfully propagated to the execution thread.
     *
     * @param supplier the Supplier to wrap
     * @return a wrapped Supplier that activates the pinned addresses on the worker thread
     */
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
