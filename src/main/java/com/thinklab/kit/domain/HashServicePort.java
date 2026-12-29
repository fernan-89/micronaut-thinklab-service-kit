package com.thinklab.kit.domain;

import reactor.core.publisher.Mono;

import java.util.UUID;

/** Outbound port to the Hash Token Registry: where a service gets its sovereign ids and hashes from. */
public interface HashServicePort {

    /** A new id issued by the registry. The context only says what it is for; it never has to be unique. */
    Mono<UUID> generateSovereignId(String context);

    /** The registry's hash of a value that must not be stored as it is. */
    Mono<String> hashSensitiveData(String rawData);
}
