package io.unitmesh.platform.shared.web;

import org.slf4j.MDC;

import java.util.UUID;

public final class RequestIdHolder {

    public static final String HEADER_NAME = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private RequestIdHolder() {
    }

    public static void set(String requestId) {
        CURRENT.set(requestId);
        MDC.put(MDC_KEY, requestId);
    }

    public static String getOrGenerate() {
        String id = CURRENT.get();
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
            set(id);
        }
        return id;
    }

    public static void clear() {
        CURRENT.remove();
        MDC.remove(MDC_KEY);
    }
}
