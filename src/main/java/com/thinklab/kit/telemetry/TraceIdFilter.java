package com.thinklab.kit.telemetry;

import io.micronaut.core.annotation.NonNull;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpResponse;
import io.micronaut.http.annotation.Filter;
import io.micronaut.http.filter.HttpServerFilter;
import io.micronaut.http.filter.ServerFilterChain;
import io.micronaut.http.filter.ServerFilterPhase;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import org.slf4j.MDC;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.context.Context;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Infrastructure Component: Reactive MDC Traceability & External Caller Forensics Filter.
 *
 * <p><b>Architectural Role:</b>
 * Intercepts all inbound HTTP traffic globally ("/**") at the Netty pipeline boundary.
 * Extracts native W3C trace identifiers, forensic origin metadata (IP, User-Agent, Virtual Host, Origin),
 * and executes asynchronous non-blocking reverse DNS lookups, injecting everything into SLF4J's MDC
 * and Project Reactor's execution context.
 *
 * <p><b>Resilience & Decoupling (Zero-Trust Fix):</b>
 * Decodes W3C traceparent headers and MDC states natively without hard-coupling to OpenTelemetry
 * SDK classes. This ensures the Netty pipeline never crashes with NoClassDefFoundError.
 *
 * <p><b>Privacy by Design (LGPD/GDPR):</b>
 * The client IP address is obfuscated at the last octet (IPv4) or block (IPv6) before logging, also when it stands in
 * for a host name that could not be resolved.
 *
 * @author Thinklab Systems Engineering Team
 * @version 3.5.2
 * @since 1.0
 */
@Singleton
@Filter("/**")
@Slf4j
public class TraceIdFilter implements HttpServerFilter {

    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
    private static final String W3C_TRACE_PARENT_HEADER = "traceparent";
    private static final String B3_TRACE_ID_HEADER = "X-B3-TraceId";
    /** version-traceId-parentId-flags; a later version may append more after another dash. */
    private static final Pattern W3C_TRACE_PARENT = Pattern.compile("\\p{XDigit}{2}-(\\p{XDigit}{32})-\\p{XDigit}{16}-\\p{XDigit}{2}");

    private static final String IPV4_OCTET = "(25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    /** An address and nothing else, so that looking it up can only be a reverse lookup. */
    private static final Pattern IP_LITERAL =
            Pattern.compile("(" + IPV4_OCTET + "\\.){3}" + IPV4_OCTET + "|(?=.*:.*:)[\\p{XDigit}:.]{2,45}");
    /** Loopback and the private ranges of RFC 1918, Docker's 172.16.0.0/12 included. */
    private static final Pattern LOCAL_ADDRESS =
            Pattern.compile("127\\.|0\\.0\\.0\\.0$|10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|(::1|0:0:0:0:0:0:0:1)$");
    private static final Duration LOOKUP_TIMEOUT = Duration.ofMillis(500);

    private static final String MDC_TRACE_KEY = "traceId";
    private static final String MDC_CLIENT_IP_KEY = "clientIp";
    private static final String MDC_USER_AGENT_KEY = "userAgent";
    private static final String MDC_VIRTUAL_HOST_KEY = "virtualHost";
    private static final String MDC_CLIENT_ORIGIN_KEY = "clientOrigin";
    private static final String MDC_EXTERNAL_HOST_KEY = "externalClientHost";

    private final Duration lookupTimeout;

    public TraceIdFilter() {
        this(LOOKUP_TIMEOUT);
    }

    /** Test seam: how long a request may wait for the name of its caller's host. */
    TraceIdFilter(Duration lookupTimeout) {
        this.lookupTimeout = lookupTimeout;
    }

    @Override
    public int getOrder() {
        return ServerFilterPhase.TRACING.order() + 1;
    }

    @Override
    @NonNull
    public Publisher<MutableHttpResponse<?>> doFilter(@NonNull HttpRequest<?> request, @NonNull ServerFilterChain chain) {
        String traceId = resolveTraceId(request);

        String virtualHost = request.getHeaders().get("Host");
        virtualHost = (virtualHost == null || virtualHost.isBlank()) ? "unknown-host" : virtualHost;

        String clientOrigin = request.getHeaders().get("Origin");
        if (clientOrigin == null || clientOrigin.isBlank()) {
            clientOrigin = request.getHeaders().get("Referer");
        }
        clientOrigin = (clientOrigin == null || clientOrigin.isBlank()) ? "direct-client" : clientOrigin;

        String userAgent = request.getHeaders().get(HttpHeaders.USER_AGENT);
        userAgent = (userAgent == null || userAgent.isBlank()) ? "UNKNOWN" : userAgent;
        if (userAgent.length() > 40) {
            userAgent = userAgent.substring(0, 37) + "...";
        }

        String forwardedFor = request.getHeaders().get(FORWARDED_FOR_HEADER);
        String rawIp = (forwardedFor != null && !forwardedFor.isBlank())
                ? forwardedFor.split(",")[0].trim()
                : (request.getRemoteAddress() != null && request.getRemoteAddress().getAddress() != null)
                ? request.getRemoteAddress().getAddress().getHostAddress()
                : "127.0.0.1";

        final String finalTraceId = traceId;
        final String finalVirtualHost = virtualHost;
        final String finalClientOrigin = clientOrigin;
        final String finalClientIp = obfuscateIp(rawIp);
        final String finalUserAgent = userAgent;

        return Mono.fromCallable(() -> resolveExternalHost(rawIp))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(lookupTimeout, Mono.just(finalClientIp), Schedulers.boundedElastic())
                .flatMap(externalHost ->
                        Mono.defer(() -> {
                            MDC.put(MDC_TRACE_KEY, finalTraceId);
                            MDC.put(MDC_CLIENT_IP_KEY, finalClientIp);
                            MDC.put(MDC_USER_AGENT_KEY, finalUserAgent);
                            MDC.put(MDC_VIRTUAL_HOST_KEY, finalVirtualHost);
                            MDC.put(MDC_CLIENT_ORIGIN_KEY, finalClientOrigin);
                            MDC.put(MDC_EXTERNAL_HOST_KEY, externalHost);

                            request.setAttribute(MDC_TRACE_KEY, finalTraceId);
                            request.setAttribute(MDC_CLIENT_IP_KEY, finalClientIp);
                            request.setAttribute(MDC_USER_AGENT_KEY, finalUserAgent);
                            request.setAttribute(MDC_VIRTUAL_HOST_KEY, finalVirtualHost);
                            request.setAttribute(MDC_CLIENT_ORIGIN_KEY, finalClientOrigin);
                            request.setAttribute(MDC_EXTERNAL_HOST_KEY, externalHost);

                            return Mono.from(chain.proceed(request))
                                    .doFinally(signalType -> {
                                        MDC.remove(MDC_TRACE_KEY);
                                        MDC.remove(MDC_CLIENT_IP_KEY);
                                        MDC.remove(MDC_USER_AGENT_KEY);
                                        MDC.remove(MDC_VIRTUAL_HOST_KEY);
                                        MDC.remove(MDC_CLIENT_ORIGIN_KEY);
                                        MDC.remove(MDC_EXTERNAL_HOST_KEY);
                                    });
                        }).contextWrite(
                                Context.of(MDC_TRACE_KEY, finalTraceId)
                                        .put(MDC_CLIENT_IP_KEY, finalClientIp)
                                        .put(MDC_USER_AGENT_KEY, finalUserAgent)
                                        .put(MDC_VIRTUAL_HOST_KEY, finalVirtualHost)
                                        .put(MDC_CLIENT_ORIGIN_KEY, finalClientOrigin)
                                        .put(MDC_EXTERNAL_HOST_KEY, externalHost)
                        )
                );
    }

    private String resolveTraceId(HttpRequest<?> request) {
        String traceparent = request.getHeaders().get(W3C_TRACE_PARENT_HEADER);
        if (traceparent != null) {
            Matcher w3c = W3C_TRACE_PARENT.matcher(traceparent);
            if (w3c.lookingAt()) {
                return w3c.group(1);
            }
        }

        String b3TraceId = request.getHeaders().get(B3_TRACE_ID_HEADER);
        if (b3TraceId != null && !b3TraceId.isBlank()) {
            return b3TraceId;
        }

        String mdcTraceId = MDC.get(MDC_TRACE_KEY);
        if (mdcTraceId != null && !mdcTraceId.isBlank()) {
            return mdcTraceId;
        }

        return "UNTRACED-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * The name of the caller's host for the log, or its masked address: never the whole address, which is personal data.
     * The caller writes {@code X-Forwarded-For}, so anything in it that is not an address is not looked up either.
     */
    private String resolveExternalHost(String clientIp) {
        if (LOCAL_ADDRESS.matcher(clientIp).lookingAt()) {
            return "local-mesh-client";
        }
        if (!IP_LITERAL.matcher(clientIp).matches()) {
            return obfuscateIp(clientIp);
        }
        try {
            String host = reverseLookup(clientIp);
            return host.equals(clientIp) ? obfuscateIp(clientIp) : host;
        } catch (Exception e) {
            return obfuscateIp(clientIp);
        }
    }

    /** Test seam: the blocking reverse-DNS call. */
    String reverseLookup(String clientIp) throws UnknownHostException {
        return InetAddress.getByName(clientIp).getHostName();
    }

    private String obfuscateIp(String ip) {
        if (ip.isBlank()) return "UNKNOWN";

        if (ip.contains(".")) {
            int lastDotIndex = ip.lastIndexOf('.');
            if (lastDotIndex > 0) return ip.substring(0, lastDotIndex) + ".***";
        }

        if (ip.contains(":")) {
            int lastColonIndex = ip.lastIndexOf(':');
            if (lastColonIndex > 0) return ip.substring(0, lastColonIndex) + ":***";
        }

        return "***";
    }
}
