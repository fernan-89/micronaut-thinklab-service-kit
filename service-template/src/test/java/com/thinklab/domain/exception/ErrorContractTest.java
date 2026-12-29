package com.thinklab.domain.exception;

import com.thinklab.kit.test.ErrorContract;
import io.micronaut.http.HttpStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** The status and the code a caller receives for each error of this service. */
class ErrorContractTest {

    @Test
    @DisplayName("what does not exist in the organisation is a 404")
    void notFound() {
        ErrorContract.assertAnswered(new LabSampleNotFoundException(UUID.randomUUID()), HttpStatus.NOT_FOUND, "ERR-LSM-00404");
    }

    @Test
    @DisplayName("a repeated name and a status that does not allow the change are a 409")
    void conflicts() {
        ErrorContract.assertAnswered(new DuplicateLabSampleException("First"), HttpStatus.CONFLICT, "ERR-LSM-00409");
        ErrorContract.assertAnswered(new InvalidLabSampleStatusException("It is INACTIVE."), HttpStatus.CONFLICT, "ERR-LSM-00409");
    }
}
