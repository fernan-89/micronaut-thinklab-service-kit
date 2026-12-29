package com.thinklab.kit.web;

import com.mongodb.MongoCommandException;
import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import com.mongodb.ServerAddress;
import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MediaType;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.PathVariable;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.QueryValue;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.http.exceptions.HttpStatusException;
import io.micronaut.serde.annotation.Serdeable;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.bson.BsonDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.SocketException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The errors that never reach a use case, and a dependency that is down, as a caller receives them over HTTP. */
@MicronautTest(transactional = false)
@Property(name = "spec.name", value = "FrameworkErrorsHttpTest")
class FrameworkErrorsHttpTest {

    @Serdeable
    record Amount(int value) {}

    @Controller("/raw")
    @Requires(property = "spec.name", value = "FrameworkErrorsHttpTest")
    static class RawController {
        @Get("/{id}/retrieve")
        String retrieve(@PathVariable UUID id, @Header("X-Tenant-Id") String tenantId) {
            return id + tenantId;
        }

        @Get("/search")
        String search(@QueryValue int limit) {
            return "" + limit;
        }

        @Post("/amount")
        int amount(@Body Amount amount) {
            return amount.value();
        }

        @Get("/dependency")
        String dependency() {
            throw new DependencyUnavailableException("The Hash Token Registry", new SocketException("10.0.0.7 refused"));
        }

        @Get("/database/{failure}")
        String database(@PathVariable String failure) {
            throw switch (failure) {
                case "timeout" -> new MongoTimeoutException("Timed out connecting to 10.0.0.5:27017");
                case "socket" -> new MongoSocketException("reset", new ServerAddress("10.0.0.5"));
                default -> new MongoCommandException(new BsonDocument(), new ServerAddress("10.0.0.5"));
            };
        }

        @Get("/status/{code}")
        String status(@PathVariable int code) {
            throw new HttpStatusException(HttpStatus.valueOf(code), "words of whoever threw it: 10.0.0.9");
        }
    }

    @Inject
    @Client("/")
    HttpClient client;

    @SuppressWarnings("unchecked")
    private HttpResponse<Map<String, Object>> refused(HttpRequest<?> request, HttpStatus status, String code) {
        HttpClientResponseException failure = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(request, Argument.STRING, Argument.of(Map.class)));
        assertEquals(status, failure.getStatus());
        HttpResponse<Map<String, Object>> response = (HttpResponse<Map<String, Object>>) failure.getResponse();
        Map<String, Object> body = bodyOf(response);
        assertEquals(List.of("type", "title", "status", "error_code", "detail", "instance", "timestamp", "trace_id"), List.copyOf(body.keySet()));
        assertEquals(code, body.get("error_code"));
        assertEquals(status.getCode(), body.get("status"));
        assertEquals(request.getPath(), body.get("instance"));
        assertFalse(body.toString().contains("10.0.0."), body::toString);
        assertFalse(body.get("detail").toString().contains("hunter2"), body::toString);
        return response;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> bodyOf(HttpResponse<?> response) {
        return response.getBody(Map.class).orElseThrow();
    }

    private static Object detail(HttpResponse<?> response) {
        return bodyOf(response).get("detail");
    }

    @Test
    @DisplayName("an address, a method or a media type the service does not have")
    void routing() {
        assertEquals("There is nothing at this address.", detail(refused(HttpRequest.GET("/nowhere"), HttpStatus.NOT_FOUND, "ERR-HTTP-00404")));

        HttpResponse<?> method = refused(HttpRequest.DELETE("/raw/search"), HttpStatus.METHOD_NOT_ALLOWED, "ERR-HTTP-00405");
        assertEquals("This address does not take this method.", detail(method));
        assertEquals("GET", method.getHeaders().get("Allow").replace("HEAD", "").replace(",", ""));

        assertEquals("This address does not take a body in this media type.",
                detail(refused(HttpRequest.POST("/raw/amount", "value=1").contentType(MediaType.TEXT_PLAIN_TYPE),
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE, "ERR-HTTP-00415")));
        assertEquals("This address cannot answer in a media type the request accepts.",
                detail(refused(HttpRequest.GET("/raw/status/406"), HttpStatus.NOT_ACCEPTABLE, "ERR-HTTP-00406")));
    }

    @Test
    @DisplayName("what is missing is named, what cannot be read is named and never repeated")
    void unreadableInput() {
        String prefix = "The request failed structural validation constraints: ";
        String id = UUID.randomUUID().toString();

        assertEquals(prefix + "Required Header [X-Tenant-Id] not specified",
                detail(refused(HttpRequest.GET("/raw/" + id + "/retrieve"), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400")));
        assertEquals(prefix + "The value of 'id' is not in the format it must have.",
                detail(refused(HttpRequest.GET("/raw/hunter2/retrieve").header("X-Tenant-Id", id), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400")));
        assertEquals(prefix + "The value of 'limit' is not in the format it must have.",
                detail(refused(HttpRequest.GET("/raw/search?limit=hunter2"), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400")));
        assertEquals(prefix + "The body is not in the format it must have.",
                detail(refused(HttpRequest.POST("/raw/amount", "{\"value\":\"hunter2\"}"), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400")));
        assertEquals(prefix + "The request could not be read.",
                detail(refused(HttpRequest.GET("/raw/status/400"), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400")));
        refused(HttpRequest.POST("/raw/amount", "{\"value\": hunter2"), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400");
    }

    @Test
    @DisplayName("a status thrown by hand has the shape too, without the words it was thrown with")
    void otherStatuses() {
        assertEquals("The request is larger than this service takes.",
                detail(refused(HttpRequest.GET("/raw/status/413"), HttpStatus.REQUEST_ENTITY_TOO_LARGE, "ERR-HTTP-00413")));
        assertEquals("An unexpected technical failure occurred within the processing pipeline.",
                detail(refused(HttpRequest.GET("/raw/status/500"), HttpStatus.INTERNAL_SERVER_ERROR, "ERR-INTERNAL-00500")));
        assertEquals("Gateway Timeout.",
                detail(refused(HttpRequest.GET("/raw/status/504"), HttpStatus.GATEWAY_TIMEOUT, "ERR-HTTP-00504")));
    }

    @Test
    @DisplayName("a HEAD has the status and no body")
    void head() {
        // Micronaut answers the first by itself; the second reaches the exception handlers, and through them our class.
        for (String path : List.of("/nowhere", "/raw/status/404")) {
            HttpClientResponseException failure = assertThrows(HttpClientResponseException.class,
                    () -> client.toBlocking().exchange(HttpRequest.HEAD(path), Argument.STRING, Argument.STRING));

            assertEquals(HttpStatus.NOT_FOUND, failure.getStatus());
            assertNull(failure.getResponse().getBody(String.class).filter(body -> !body.isEmpty()).orElse(null));
        }
    }

    @Test
    @DisplayName("the answer carries the trace of the request")
    void trace() {
        HttpResponse<?> response = refused(HttpRequest.GET("/nowhere")
                .header("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"), HttpStatus.NOT_FOUND, "ERR-HTTP-00404");

        assertEquals("4bf92f3577b34da6a3ce929d0e0e4736", bodyOf(response).get("trace_id"));
    }

    @Test
    @DisplayName("a dependency or a database that is down is a 503 that says when to try again; any other database failure is a 500")
    void dependencies() {
        HttpResponse<?> dependency = refused(HttpRequest.GET("/raw/dependency"), HttpStatus.SERVICE_UNAVAILABLE, "ERR-DEPENDENCY-00503");
        assertEquals("The Hash Token Registry is not answering right now. Try again in a moment.", detail(dependency));
        assertEquals("5", dependency.getHeaders().get("Retry-After"));

        for (String failure : List.of("timeout", "socket")) {
            HttpResponse<?> database = refused(HttpRequest.GET("/raw/database/" + failure), HttpStatus.SERVICE_UNAVAILABLE, "ERR-DEPENDENCY-00503");
            assertEquals("The database is not answering right now. Try again in a moment.", detail(database));
            assertEquals("5", database.getHeaders().get("Retry-After"));
        }
        assertNull(refused(HttpRequest.GET("/raw/database/command"), HttpStatus.INTERNAL_SERVER_ERROR, "ERR-INTERNAL-00500")
                .getHeaders().get("Retry-After"));
    }
}
