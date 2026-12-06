/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import org.oracle.okafka.clients.admin.AdminClient;
import org.oracle.okafka.clients.admin.DeleteTopicsOptions;
import org.oracle.okafka.clients.admin.KafkaAdminClient;

/** Deletes the named topic and its contents from the configured database. */
public class DeleteTopic {
    private static final String TOPIC = "EXAMPLE_TOPIC";

    public static void main(String[] args) throws Exception {
        delete(TOPIC);
    }

    static void delete(String topic) throws Exception {
        // Read the connection settings used by the admin client.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        try (AdminClient admin = AdminClient.create(props)) {
            // OKafka 23.5's Kafka-compatible overload returns null after waiting.
            // Use its result-returning overload to observe success or failure.
            KafkaAdminClient okafkaAdmin = (KafkaAdminClient) admin;
            // Wait for the deletion result before reporting success.
            okafkaAdmin.deleteTopics(Collections.singletonList(topic), new DeleteTopicsOptions()).all().get();
            System.out.println("Deleted " + topic);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Interrupted while waiting for topic deletion: " + topic);
            throw e;
        } catch (ExecutionException e) {
            System.err.println("Topic deletion failed for " + topic + ": " + e.getCause());
            throw e;
        } catch (RuntimeException e) {
            System.err.println("Unable to delete topic " + topic + ": " + e);
            throw e;
        }
    }
}
