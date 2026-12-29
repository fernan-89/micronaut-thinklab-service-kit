package com.thinklab.kit.web;

import com.thinklab.kit.domain.BusinessException;

import java.util.Map;

/**
 * Lets a service add members of its own to the problem document of some of its exceptions, such as the list of
 * violations of a specification (RFC 7807, section 3.2). Declare it as a {@code @Singleton} in the service's web
 * adapter: the shape of an answer is not the domain's concern, so the exception itself carries only facts.
 */
@FunctionalInterface
public interface ProblemExtension {

    /** The extra members for this exception, or an empty map. A member the problem document already has is ignored. */
    Map<String, Object> membersFor(BusinessException exception);
}
