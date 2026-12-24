package com.reajason.javaweb.memshell.shelltool.godzilla;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GodzillaRawWebSocketTest {

    @AfterEach
    void clearHeaderMatcher() {
        GodzillaRawWebSocket.headerName = null;
        GodzillaRawWebSocket.headerValue = null;
    }

    @Test
    void mismatchedHeaderFallsThroughBeforeWebSocketNegotiation() throws Exception {
        GodzillaRawWebSocket shell = configuredShell();
        Map<String, String> headers = websocketHeaders();
        headers.put("User-Agent", "business-client");
        headers.put("Sec-WebSocket-Version", "12");
        AtomicInteger chained = new AtomicInteger();
        AtomicInteger status = new AtomicInteger();

        shell.doFilter(request("GET", headers), response(status), chain(chained));

        assertEquals(1, chained.get());
        assertEquals(0, status.get(), "unrelated websocket traffic must not get a shell 426 response");
    }

    @Test
    void matchingHeaderOnlyHandlesWebSocketHandshake() throws Exception {
        GodzillaRawWebSocket shell = configuredShell();
        AtomicInteger chained = new AtomicInteger();
        AtomicInteger status = new AtomicInteger();

        shell.doFilter(request("POST", websocketHeaders()), response(status), chain(chained));
        assertEquals(1, chained.get());

        shell.doFilter(request("GET", websocketHeaders()), response(status), chain(chained));
        assertEquals(1, chained.get(), "matching websocket handshake must be handed to the helper");
    }

    private static GodzillaRawWebSocket configuredShell() {
        GodzillaRawWebSocket.headerName = "User-Agent";
        GodzillaRawWebSocket.headerValue = "shell-token";
        return new GodzillaRawWebSocket(AcceptingHelper.class);
    }

    private static Map<String, String> websocketHeaders() {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", "curl shell-token/1.0");
        headers.put("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
        headers.put("Sec-WebSocket-Version", "13");
        return headers;
    }

    private static FilterChain chain(AtomicInteger calls) {
        return (request, response) -> calls.incrementAndGet();
    }

    private static HttpServletRequest request(String method, Map<String, String> headers) {
        return (HttpServletRequest) Proxy.newProxyInstance(
                GodzillaRawWebSocketTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, target, args) -> {
                    if ("getMethod".equals(target.getName())) {
                        return method;
                    }
                    if ("getHeader".equals(target.getName())) {
                        return headers.get(args[0]);
                    }
                    return defaultValue(target.getReturnType());
                });
    }

    private static HttpServletResponse response(AtomicInteger status) {
        return (HttpServletResponse) Proxy.newProxyInstance(
                GodzillaRawWebSocketTest.class.getClassLoader(),
                new Class<?>[]{HttpServletResponse.class},
                (proxy, target, args) -> {
                    if ("setStatus".equals(target.getName())) {
                        status.set((Integer) args[0]);
                    }
                    return defaultValue(target.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        return 0;
    }

    public static class AcceptingHelper {
        @Override
        public boolean equals(Object other) {
            return true;
        }
    }
}
