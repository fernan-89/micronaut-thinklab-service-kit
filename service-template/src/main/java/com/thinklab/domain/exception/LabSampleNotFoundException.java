package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

import java.util.UUID;

/** None with that id in the organisation; one of another organisation answers the same. HTTP 404. */
public class LabSampleNotFoundException extends BusinessException {

    public LabSampleNotFoundException(UUID id) {
        super("ERR-LSM-00404", "Lab sample " + id + " not found.");
    }
}
