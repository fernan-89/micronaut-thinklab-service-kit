package com.thinklab.kit.security;

import io.micronaut.http.HttpMethod;

/**
 * Platform roles. Authorisation is deliberately coarse and method based (RBAC scopes, USR-03): a VIEWER can only
 * read, an OPERATOR can read and write but not delete, an ADMIN can do everything for its tenant, and SERVICE
 * identifies another ThinkLab service acting on behalf of any tenant. REQUESTER (Journey 6) files and follows their own
 * tickets: it has the methods of an OPERATOR, but only on the routes each service lists for it (ADR-011). Which tickets are
 * their own is not this enum's job: the service that owns the resource compares the token-derived {@code X-Executor}
 * against the resource's own requester id, the same "derived from the token, never trusted from the client" posture
 * {@link SecurityFilter} applies platform-wide.
 */
public enum Role {
    VIEWER, OPERATOR, ADMIN, SERVICE, REQUESTER;

    /** Whether the role may invoke the given HTTP method. */
    public boolean allows(HttpMethod method) {
        return switch (this) {
            case VIEWER -> method == HttpMethod.GET || method == HttpMethod.HEAD || method == HttpMethod.OPTIONS;
            case OPERATOR, REQUESTER -> method != HttpMethod.DELETE;
            case ADMIN, SERVICE -> true;
        };
    }
}
