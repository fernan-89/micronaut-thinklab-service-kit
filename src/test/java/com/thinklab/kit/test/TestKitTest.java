package com.thinklab.kit.test;

import com.thinklab.kit.domain.BusinessException;
import io.micronaut.http.HttpStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The checks a service inherits pass where they should, and fail where they should: a check that never fails is worse than none. */
class TestKitTest {

    static class Refused extends BusinessException {
        Refused() {
            super("ERR-LAB-00409", "Already there.");
        }
    }

    /** Not a test class itself: the names end in what JUnit does not look for, and each check is called by hand. */
    private static ServiceSettingsContract settingsOf(String file) {
        return new ServiceSettingsContract(file) {
        };
    }

    @Test
    @DisplayName("the answer of an exception is compared whole")
    void errorContract() {
        assertDoesNotThrow(() -> ErrorContract.assertAnswered(new Refused(), HttpStatus.CONFLICT, "ERR-LAB-00409"));
        assertThrows(AssertionError.class, () -> ErrorContract.assertAnswered(new Refused(), HttpStatus.NOT_FOUND, "ERR-LAB-00409"));
        assertThrows(AssertionError.class, () -> ErrorContract.assertAnswered(new Refused(), HttpStatus.CONFLICT, "ERR-LAB-00404"));
    }

    @Test
    @DisplayName("the settings of a service are read from its file")
    void settings() {
        assertDoesNotThrow(settingsOf("settings-of-a-good-service")::dependenciesAreAskedForTheirLiveness);
        assertDoesNotThrow(settingsOf("settings-of-a-good-service")::oneName);
        assertThrows(AssertionError.class, settingsOf("settings-of-a-bad-service")::dependenciesAreAskedForTheirLiveness);
        assertThrows(AssertionError.class, settingsOf("settings-of-a-bad-service")::oneName);
        assertThrows(AssertionError.class, () -> settingsOf("no-such-file"));
    }
}
