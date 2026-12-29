package com.thinklab.kit.security;

import io.micronaut.http.HttpRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequesterRoutesTest {

    @Test
    @DisplayName("nothing listed, nothing allowed")
    void deniedByDefault() {
        assertFalse(new RequesterRoutes(new SecurityProperties().getRequesterRoutes()).allow(HttpRequest.GET("/x")));
    }

    @Test
    @DisplayName("one star is one part of the path, two are any number, and the method counts")
    void patterns() {
        RequesterRoutes routes = new RequesterRoutes(List.of("GET /kb/v1/*/retrieve", " post  /sr/v1/** ", "* /catalog"));

        assertTrue(routes.allow(HttpRequest.GET("/kb/v1/7/retrieve")));
        assertFalse(routes.allow(HttpRequest.GET("/kb/v1/7/comments/retrieve")));
        assertFalse(routes.allow(HttpRequest.PUT("/kb/v1/7/retrieve", "")));
        assertTrue(routes.allow(HttpRequest.POST("/sr/v1/7/comments/initiate", "")));
        assertTrue(routes.allow(HttpRequest.DELETE("/catalog")));
        assertFalse(routes.allow(HttpRequest.GET("/catalog/7")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/kb/v1", "FETCH /kb/v1", "GET kb/v1", "GET /kb /v1", ""})
    @DisplayName("a line that is not a method and a path stops the service instead of being ignored")
    void malformed(String line) {
        assertThrows(IllegalStateException.class, () -> new RequesterRoutes(List.of(line)));
    }
}
