package com.thinklab.kit.web;

import com.thinklab.kit.page.Page;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.MutableHttpResponse;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The answer to a list that is read in parts (ADR-018): the items, as the array the list always was, and the address of the next part
 * in the {@code Link} header (RFC 8288), {@code <...>; rel="next"}. Without that header, there is no more.
 */
public final class PageResponse {

    private static final String LINK = "Link";
    private static final String CURSOR = "cursor=";

    private PageResponse() {
    }

    public static <T> HttpResponse<List<T>> of(HttpRequest<?> request, Page<T> page) {
        MutableHttpResponse<List<T>> response = HttpResponse.ok(page.items());
        return page.next() == null ? response : response.header(LINK, "<" + next(request.getUri(), page.next()) + ">; rel=\"next\"");
    }

    /** The same address, with every filter it had, only further on. It has no host: the caller knows the one it used. */
    private static String next(URI asked, String cursor) {
        Stream<String> kept = asked.getRawQuery() == null ? Stream.empty()
                : Arrays.stream(asked.getRawQuery().split("&")).filter(parameter -> !parameter.startsWith(CURSOR));
        return asked.getRawPath() + "?" + Stream.concat(kept, Stream.of(CURSOR + cursor)).collect(Collectors.joining("&"));
    }
}
