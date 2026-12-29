package com.thinklab.kit.domain;

/**
 * Something this service depends on (the database, another service) does not answer right now. Trying again later may work,
 * so the answer is a 503 that says when, never a 500: the service itself did not fail (ADR-007).
 */
public class DependencyUnavailableException extends BusinessException {

    private static final String ERROR_CODE = "ERR-DEPENDENCY-00503";

    /** @param dependency its name as the platform's people know it, never an address; the cause goes only to the log */
    public DependencyUnavailableException(String dependency, Throwable cause) {
        super(ERROR_CODE, dependency + " is not answering right now. Try again in a moment.", cause);
    }
}
