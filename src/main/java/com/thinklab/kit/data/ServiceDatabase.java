package com.thinklab.kit.data;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;
import org.bson.Document;
import org.bson.codecs.configuration.CodecRegistries;
import org.bson.codecs.configuration.CodecRegistry;
import org.bson.codecs.pojo.PojoCodecProvider;

/**
 * The database of the service, for the adapters that use the driver itself (ADR-012): the one {@code mongodb.uri} names, with
 * collections that already read and write plain classes. The class of a document has to be public, its getters alone are not
 * enough (ADR-003, 0.4.1).
 */
@Singleton
@Requires(beans = MongoClient.class)
@Requires(property = "mongodb.uri")
public class ServiceDatabase {

    /** The driver's default registry has no codec for a plain class; without this every read and write of one fails. */
    private static final CodecRegistry CODECS = CodecRegistries.fromRegistries(
            MongoClientSettings.getDefaultCodecRegistry(),
            CodecRegistries.fromProviders(PojoCodecProvider.builder().automatic(true).build()));

    private final MongoClient client;
    private final String name;

    public ServiceDatabase(MongoClient client, @Property(name = "mongodb.uri") String mongoUri) {
        this.client = client;
        this.name = new ConnectionString(mongoUri).getDatabase();
        if (name == null) {
            // The driver would accept it, and the service would write to a database nobody chose.
            throw new IllegalStateException("mongodb.uri has to name the database of the service, as in mongodb://host:27017/thinklab_x_db.");
        }
    }

    public String name() {
        return name;
    }

    public <T> MongoCollection<T> collection(String collection, Class<T> type) {
        return collection(client, collection, type);
    }

    /** The same collection through another client: a session only works with the client that started it. */
    public <T> MongoCollection<T> collection(MongoClient sessionClient, String collection, Class<T> type) {
        return sessionClient.getDatabase(name).getCollection(collection, type).withCodecRegistry(CODECS);
    }

    /** For what needs no class: an index, a count, a document read as it is. */
    public MongoCollection<Document> collection(String collection) {
        return collection(collection, Document.class);
    }
}
