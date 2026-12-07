/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.sql.Connection;
import java.time.Duration;
import java.util.Collections;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.errors.DisconnectException;
import org.oracle.okafka.clients.consumer.KafkaConsumer;

/** Processes dequeued records and optional database work in the same transaction. */
public class TransactionalConsumer {
    private static final String TOPIC = "EXAMPLE_TOPIC";
    private static final int COUNT = 10;

    public static void main(String[] args) throws Exception {
        // Connection settings are shared through config.properties; client settings are shown here.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        // Disable automatic commits so application work and dequeues can be committed together.
        props.put("group.id", "TX_CONSUMER");
        props.put("enable.auto.commit", "false");
        props.put("max.poll.records", "10");
        props.put("auto.offset.reset", "earliest");
        props.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        props.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(Collections.singletonList(TOPIC), new LoggingRebalanceListener("TX_CONSUMER"));
            System.out.println("Subscribed to " + TOPIC + " as TX_CONSUMER; polling for assignment and records.");
            int count = 0;
            while (count < COUNT) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
                if (records.isEmpty()) {
                    System.out.println("No records received; polling again.");
                    continue;
                }
                // Use the consumer's connection for any application DML in this batch.
                Connection connection = consumer.getDBConnection();
                boolean commitAttempted = false;
                try {
                    for (ConsumerRecord<String, String> record : records)
                        processRecord(connection, record);
                    // Commits the dequeues and any DML on this connection together.
                    commitAttempted = true;
                    consumer.commitSync();
                    count += records.count();
                } catch (Exception e) {
                    if (commitAttempted) {
                        System.err.println("Commit failed; its outcome may be unknown: " + e);
                        throw e;
                    }
                    if (e instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                        throw e;
                    }
                    if (e instanceof DisconnectException) throw e;
                    try {
                        // Roll back the dequeue and any DML performed on this connection.
                        connection.rollback();
                    } catch (Exception rollbackFailure) {
                        e.addSuppressed(rollbackFailure);
                        System.err.println("Rollback failed; stopping: " + rollbackFailure);
                        throw e;
                    }
                    System.err.println("Rolled back the batch after processing failed: " + e);
                    // Poll again after rollback; the rolled-back records can be delivered again.
                    System.err.println("Continuing to poll after rollback.");
                }
            }
            System.out.println("Committed " + count + " consumed records");
        } catch (Exception e) {
            System.err.println("Transactional consumer failed: " + e);
            throw e;
        }
    }

    private static void processRecord(Connection connection, ConsumerRecord<String, String> record) throws Exception {
        // Application DML can use connection before commitSync().
        System.out.printf("partition=%d offset=%d key=%s value=%s%n", record.partition(), record.offset(), record.key(), record.value());
        for (org.apache.kafka.common.header.Header header : record.headers()) {
            System.out.println("Header: " + header.key());
        }
    }

    /** Reports partition changes for this consumer's group. */
    private static final class LoggingRebalanceListener implements org.apache.kafka.clients.consumer.ConsumerRebalanceListener {
        private final String group;

        private LoggingRebalanceListener(String group) {
            this.group = group;
        }

        @Override
        public void onPartitionsAssigned(java.util.Collection<org.apache.kafka.common.TopicPartition> partitions) {
            System.out.printf("[rebalance] group=%s assigned partitions: %s%n", group, partitions);
        }

        @Override
        public void onPartitionsRevoked(java.util.Collection<org.apache.kafka.common.TopicPartition> partitions) {
            System.out.printf("[rebalance] group=%s revoked partitions: %s%n", group, partitions);
        }
    }
}
