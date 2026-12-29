package com.thinklab.kit.test;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The real infrastructure of an integration suite, each part started once per JVM, the first time a test asks for it
 * (Testcontainers' Ryuk sidecar removes it when the JVM exits).
 *
 * <p>MongoDB runs as a single-node replica set, as in the platform: without it there are no transactions to test.
 */
public final class Containers {

    private static final class Mongo {
        static final MongoDBContainer SERVER = new MongoDBContainer(DockerImageName.parse("mongo:7.0")).withReplicaSet();

        static {
            SERVER.start();
        }
    }

    private static final class Nats {
        static final GenericContainer<?> SERVER = new GenericContainer<>(DockerImageName.parse("nats:2.10-alpine"))
                .withCommand("-js")
                .withExposedPorts(4222)
                .waitingFor(Wait.forLogMessage(".*Server is ready.*", 1));

        static {
            SERVER.start();
        }
    }

    private Containers() {
    }

    /** For {@code mongodb.uri}. Give each test class a database of its own. */
    public static String mongoUri(String database) {
        return Mongo.SERVER.getReplicaSetUrl(database);
    }

    /** For {@code thinklab.events.nats-url}. JetStream is on. */
    public static String natsUrl() {
        return "nats://" + Nats.SERVER.getHost() + ":" + Nats.SERVER.getMappedPort(4222);
    }
}
