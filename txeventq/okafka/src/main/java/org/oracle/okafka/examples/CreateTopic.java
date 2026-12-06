/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.oracle.okafka.clients.admin.AdminClient;

/** Creates a Kafka-compatible TxEventQ topic in the configured database. */
public class CreateTopic {
    private static final String TOPIC = "EXAMPLE_TOPIC";

    public static void main(String[] args) throws Exception {
        create(TOPIC);
    }

    static void create(String topic) throws Exception {
        // Load connection settings from the directory where the example is run.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        // The OKafka admin client uses the database connection to manage topics.
        try (Admin admin = AdminClient.create(props)) {
            // Create one topic with ten partitions and the replication factor used in the OKafka example.
            admin.createTopics(Collections.singletonList(new NewTopic(topic, 10, (short) 0))).all().get();
            System.out.println("Created " + topic);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Interrupted while waiting for topic creation: " + topic);
            throw e;
        } catch (ExecutionException e) {
            System.err.println("Topic creation failed for " + topic + ": " + e.getCause());
            throw e;
        } catch (RuntimeException e) {
            System.err.println("Unable to create topic " + topic + ": " + e);
            throw e;
        }
    }
}
