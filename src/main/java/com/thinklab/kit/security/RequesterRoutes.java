package com.thinklab.kit.security;

import io.micronaut.core.util.PathMatcher;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;

import java.util.List;
import java.util.Locale;

/**
 * The routes a {@link Role#REQUESTER} may use, from {@code thinklab.security.requester-routes}: a method (or {@code *}) and an
 * Ant pattern of the path, for example {@code GET /it-knowledge-base/v1/*&#47;retrieve}. Anything else is refused (kit ADR-011).
 */
final class RequesterRoutes {

    private record Route(String method, String path) {

        /** Fails the start of the service: a line that is not understood would silently refuse, or allow, the wrong thing. */
        static Route parse(String line) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length != 2 || !parts[1].startsWith("/")
                    || !(parts[0].equals("*") || HttpMethod.parse(parts[0].toUpperCase(Locale.ROOT)) != HttpMethod.CUSTOM)) {
                throw new IllegalStateException("thinklab.security.requester-routes has '" + line + "', which is not a method and a path.");
            }
            return new Route(parts[0].toUpperCase(Locale.ROOT), parts[1]);
        }

        boolean matches(HttpRequest<?> request) {
            return (method.equals("*") || method.equals(request.getMethodName())) && PathMatcher.ANT.matches(path, request.getPath());
        }
    }

    private final List<Route> routes;

    RequesterRoutes(List<String> lines) {
        this.routes = lines.stream().map(Route::parse).toList();
    }

    boolean allow(HttpRequest<?> request) {
        return routes.stream().anyMatch(route -> route.matches(request));
    }
}
