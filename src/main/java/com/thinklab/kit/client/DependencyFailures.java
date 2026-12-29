package com.thinklab.kit.client;

import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.http.client.exceptions.HttpClientResponseException;

import java.util.concurrent.TimeoutException;

/** Tells a dependency that is down from one that refused what this service sent. For {@code onErrorMap} in an adapter. */
public final class DependencyFailures {

    private DependencyFailures() {
    }

    /**
     * The failure as a {@link DependencyUnavailableException} when the dependency could not be reached, took too long,
     * failed on its side (5xx) or asked for fewer calls (429). Any other failure comes back as it is: a 4xx is an
     * answer, and what it means is for the calling service to say.
     */
    public static Throwable translate(String dependency, Throwable failure) {
        return unavailable(failure) ? new DependencyUnavailableException(dependency, failure) : failure;
    }

    private static boolean unavailable(Throwable failure) {
        if (failure instanceof HttpClientResponseException answered) {
            return answered.getStatus().getCode() >= HttpStatus.INTERNAL_SERVER_ERROR.getCode()
                    || answered.getStatus() == HttpStatus.TOO_MANY_REQUESTS;
        }
        return failure instanceof HttpClientException || failure instanceof TimeoutException;
    }
}
