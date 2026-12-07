/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.sql.Connection;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.DisconnectException;
import org.oracle.okafka.clients.producer.KafkaProducer;

/** Publishes a group of records in one database transaction. */
public class TransactionalProducer {
    private static final String TOPIC = "EXAMPLE_TOPIC";
    private static final int COUNT = 10;

    public static void main(String[] args) throws Exception {
        // Connection settings are shared through config.properties; client settings are shown here.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        props.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        props.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        // This OKafka property enables transactions and access to the producer's connection.
        props.put("oracle.transactional.producer", "true");
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            // Initialize the transactional producer, then start one transaction for the batch.
            producer.initTransactions();
            Connection connection = producer.getDBConnection();
            producer.beginTransaction();
            boolean commitAttempted = false;
            try {
                for (int i = 0; i < COUNT; i++) {
                    ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC,
                            Integer.toString(i), "Transactional message " + i);
                    processRecord(connection, record);
                    // Observe every send result before committing the transaction.
                    producer.send(record).get();
                }
                commitAttempted = true;
                // Commit all sends and any DML performed through the same connection.
                producer.commitTransaction();
                System.out.println("Committed " + COUNT + " records");
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                Throwable cause = e instanceof ExecutionException ? e.getCause() : e;
                if (commitAttempted || cause instanceof DisconnectException) {
                    System.err.println("Transaction outcome may be unknown; inspect database state before retrying: " + cause);
                } else {
                    try {
                        // A failure before commit can be rolled back with the pending sends.
                        producer.abortTransaction();
                        System.err.println("Transaction aborted after failure: " + cause);
                    } catch (Exception abortFailure) {
                        e.addSuppressed(abortFailure);
                        System.err.println("Abort failed; transaction outcome may be unknown: " + abortFailure);
                    }
                }
                throw e;
            }
        } catch (Exception e) {
            System.err.println("Transactional producer failed: " + e);
            throw e;
        }
    }

    private static void processRecord(Connection connection, ProducerRecord<String, String> record) throws Exception {
        // Application DML can use connection and will participate in the same transaction.
        System.out.println("Preparing record " + record.key());
    }
}
