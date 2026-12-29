package com.thinklab.kit.data;

import com.mongodb.MongoTimeoutException;
import com.mongodb.client.model.IndexModel;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.context.event.StartupEvent;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Creates the indexes of every {@link DeclaredIndexes} at startup. It behaves as {@link MongoIndexInitializer} does: an index
 * that exists is left alone, one that cannot be created is logged and the others go on, and a server that does not answer
 * ends the attempt without stopping the service.
 */
@Singleton
@Requires(beans = ServiceDatabase.class)
@Requires(property = "thinklab.mongo.create-indexes", notEquals = "false")
public class DeclaredIndexInitializer implements ApplicationEventListener<StartupEvent> {

    private static final Logger log = LoggerFactory.getLogger(DeclaredIndexInitializer.class);

    private final ServiceDatabase database;
    private final List<DeclaredIndexes> declared;

    public DeclaredIndexInitializer(ServiceDatabase database, List<DeclaredIndexes> declared) {
        this.database = database;
        this.declared = declared;
    }

    @Override
    public void onApplicationEvent(StartupEvent event) {
        try {
            declared.forEach(of -> of.indexes().forEach(index -> create(of.collection(), index)));
        } catch (MongoTimeoutException e) {
            log.error("[MONGO_INDEXES] MongoDB unreachable; declared indexes were not created. Reason: {}", e.getMessage());
        }
    }

    private void create(String collection, IndexModel index) {
        try {
            String created = Mono.from(database.collection(collection).createIndex(index.getKeys(), index.getOptions()))
                    .block(MongoIndexInitializer.TIMEOUT);
            log.info("[MONGO_INDEXES] Ensured index [{}] on [{}.{}]", created, database.name(), collection);
        } catch (MongoTimeoutException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("[MONGO_INDEXES] Could not create index {} on [{}.{}]: {}", index, database.name(), collection, e.getMessage());
        }
    }
}
