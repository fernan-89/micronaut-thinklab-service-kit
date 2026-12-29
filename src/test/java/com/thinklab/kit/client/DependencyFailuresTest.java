package com.thinklab.kit.client;

import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

class DependencyFailuresTest {

    private static Throwable answered(HttpStatus status) {
        return new HttpClientResponseException(status.getReason(), HttpResponse.status(status));
    }

    @Test
    @DisplayName("no connection and no answer in time are a dependency that is down, with the cause kept")
    void notReached() {
        for (Throwable failure : List.of(new HttpClientException("refused"), new TimeoutException("5s"))) {
            Throwable translated = DependencyFailures.translate("The asset registry", failure);

            assertInstanceOf(DependencyUnavailableException.class, translated);
            assertEquals("The asset registry is not answering right now. Try again in a moment.", translated.getMessage());
            assertSame(failure, translated.getCause());
        }
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"INTERNAL_SERVER_ERROR", "BAD_GATEWAY", "SERVICE_UNAVAILABLE", "GATEWAY_TIMEOUT", "TOO_MANY_REQUESTS"})
    @DisplayName("so are a failure on its side and a request for fewer calls")
    void failedOnItsSide(HttpStatus status) {
        assertInstanceOf(DependencyUnavailableException.class, DependencyFailures.translate("x", answered(status)));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "CONFLICT"})
    @DisplayName("an answer that refuses the call is left for the service to read")
    void refused(HttpStatus status) {
        Throwable refusal = answered(status);

        assertSame(refusal, DependencyFailures.translate("x", refusal));
    }

    @Test
    @DisplayName("anything else is not about the dependency")
    void other() {
        Throwable defect = new IllegalStateException("ours");

        assertSame(defect, DependencyFailures.translate("x", defect));
    }
}
