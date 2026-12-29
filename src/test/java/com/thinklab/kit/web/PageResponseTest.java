package com.thinklab.kit.web;

import com.thinklab.kit.page.Page;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PageResponseTest {

    private static String link(String asked) {
        return PageResponse.of(HttpRequest.GET(asked), new Page<>(List.of("a"), "abc")).header("Link");
    }

    @Test
    @DisplayName("the address of the next part keeps every filter, and only the cursor changes")
    void next() {
        assertEquals("</it-lab/v1/retrieve?cursor=abc>; rel=\"next\"", link("/it-lab/v1/retrieve"));
        assertEquals("</it-lab/v1/retrieve?status=NEW&q=a%26b%3E&limit=20&cursor=abc>; rel=\"next\"",
                link("/it-lab/v1/retrieve?status=NEW&cursor=old&q=a%26b%3E&limit=20"));
    }

    @Test
    @DisplayName("the body is the list itself, and the last part has no address")
    void last() {
        HttpResponse<List<String>> answer = PageResponse.of(HttpRequest.GET("/it-lab/v1/retrieve"), new Page<>(List.of("a", "b"), null));

        assertEquals(List.of("a", "b"), answer.body());
        assertNull(answer.header("Link"));
    }
}
