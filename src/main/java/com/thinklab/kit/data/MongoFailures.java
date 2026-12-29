package com.thinklab.kit.data;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoException;

/** What a failure of MongoDB means to a use case. For {@code onErrorMap} in an adapter. */
public final class MongoFailures {

    private MongoFailures() {
    }

    /** Whether a unique index refused the write: the race that a check before writing cannot close. */
    public static boolean isDuplicateKey(Throwable failure) {
        return failure instanceof MongoException mongo && ErrorCategory.fromErrorCode(mongo.getCode()) == ErrorCategory.DUPLICATE_KEY;
    }

    /** The same, of one index: a collection with two unique ones has two different things to say to the caller. */
    public static boolean isDuplicateKey(Throwable failure, String indexName) {
        return isDuplicateKey(failure) && failure.getMessage().contains(indexName);
    }
}
