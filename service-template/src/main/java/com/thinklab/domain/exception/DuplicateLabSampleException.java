package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

/** The name is already used in the organisation. HTTP 409. */
public class DuplicateLabSampleException extends BusinessException {

    public DuplicateLabSampleException(String name) {
        super("ERR-LSM-00409", "There is already one named '" + name + "' in this organisation.");
    }
}
