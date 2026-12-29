package com.thinklab.kit.data;

import com.mongodb.client.model.IndexModel;

import java.util.List;

/**
 * The indexes of one collection. A service declares a bean of this type for each collection it reads with the driver, and
 * {@link DeclaredIndexInitializer} creates them at startup (ADR-012). For a {@code @MappedEntity}, {@code @Index} is enough.
 */
public interface DeclaredIndexes {

    String collection();

    /** Give each index a name: it is how {@link MongoFailures#isDuplicateKey(Throwable, String)} tells them apart. */
    List<IndexModel> indexes();
}
