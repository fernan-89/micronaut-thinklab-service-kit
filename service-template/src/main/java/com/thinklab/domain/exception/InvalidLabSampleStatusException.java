package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

/** The status does not allow the change, or someone else changed it first. HTTP 409. */
public class InvalidLabSampleStatusException extends BusinessException {

    public InvalidLabSampleStatusException(String message) {
        super("ERR-LSM-00409", message);
    }
}
