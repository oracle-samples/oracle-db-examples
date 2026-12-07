/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.sql.Connection;
import java.time.Duration;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.DisconnectException;
import org.oracle.okafka.clients.consumer.KafkaConsumer;
import org.oracle.okafka.clients.producer.KafkaProducer;

/**
 * Consumes, transforms and produces atomically using one database connection.
 *
 * Before running this example, create both EXAMPLE_TOPIC and EXAMPLE_OUTPUT_TOPIC.
 * To create the output topic, set the TOPIC constant in CreateTopic.java to
 * EXAMPLE_OUTPUT_TOPIC and run CreateTopic.
 */
public class TransactionalConsumeProduce {
    private static final String TOPIC = "EXAMPLE_TOPIC";
    private static final String OUTPUT_TOPIC = "EXAMPLE_OUTPUT_TOPIC";
    private static final int COUNT = 10;

    public static void main(String[] args) throws Exception {
        // Connection settings are shared through config.properties; client settings are shown here.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        // Keep automatic commits off: the producer commits the shared transaction.
        props.put("group.id", "TRANSFORM_CONSUMER");
        props.put("enable.auto.commit", "false");
        props.put("max.poll.records", "10");
        props.put("auto.offset.reset", "earliest");
        props.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        props.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        java.util.Properties producerProps = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            producerProps.load(input);
        }
        producerProps.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        producerProps.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        // A transactional producer can use the connection obtained from the consumer.
        producerProps.put("oracle.transactional.producer", "true");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(Collections.singletonList(TOPIC), new LoggingRebalanceListener("TRANSFORM_CONSUMER"));
            System.out.println("Subscribed to " + TOPIC + " as TRANSFORM_CONSUMER; polling for assignment and records.");
            // Obtain the consumer's connection before polling and supply the same connection
            // to the transactional producer. Both clients then participate in one transaction.
            Connection connection = consumer.getDBConnection();
            try (KafkaProducer<String, String> producer = new KafkaProducer<>(producerProps, connection)) {
                producer.initTransactions();
                int count = 0;
                while (count < COUNT) {
                    ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
                    if (records.isEmpty()) {
                        System.out.println("No records received; polling again.");
                        continue;
                    }
                    // Process this batch and send its output within one transaction.
                    producer.beginTransaction();
                    boolean commitAttempted = false;
                    try {
                        for (ConsumerRecord<String, String> record : records) {
                            String transformed = processConsumerRecord(connection, record);
                            ProducerRecord<String, String> output =
                                    new ProducerRecord<>(OUTPUT_TOPIC, record.key(), transformed);
                            processProducerRecord(connection, output);
                            // Observe the send result before committing the batch.
                            producer.send(output).get();
                        }
                        // Commits the input dequeues, output records, and any DML on connection.
                        commitAttempted = true;
                        producer.commitTransaction();
                        count += records.count();
                        System.out.println("Committed " + count + " transformed records");
                    } catch (DisconnectException e) {
                        // The connection is no longer usable; close the clients and propagate.
                        System.err.println("Disconnected; transaction outcome may be unknown: " + e);
                        throw e;
                    } catch (Exception e) {
                        if (e instanceof InterruptedException) {
                            Thread.currentThread().interrupt();
                            throw e;
                        }
                        Throwable cause = e instanceof ExecutionException ? e.getCause() : e;
                        if (commitAttempted || cause instanceof DisconnectException) {
                            System.err.println("Transaction outcome may be unknown; inspect database state before retrying: " + cause);
                            throw e;
                        }
                        // Roll back the input dequeues, output sends, and any application DML.
                        try {
                            producer.abortTransaction();
                        } catch (Exception abortFailure) {
                            e.addSuppressed(abortFailure);
                            System.err.println("Abort failed; transaction outcome may be unknown: " + abortFailure);
                            throw e;
                        }
                        System.err.println("Aborted batch after failure: " + cause);
                        // Poll again; rolled-back input records can be delivered again.
                        System.err.println("Continuing to poll after abort.");
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Consume-transform-produce failed: " + e);
            throw e;
        }
    }

    private static String processConsumerRecord(Connection connection, ConsumerRecord<String, String> record) {
        System.out.printf("Received partition=%d offset=%d key=%s value=%s%n",
                record.partition(), record.offset(), record.key(), record.value());
        // Add application database work using connection here if needed.
        return record.value() == null ? null : record.value().toUpperCase(Locale.ROOT);
    }

    private static void processProducerRecord(Connection connection, ProducerRecord<String, String> record) {
        // Add application database work using connection before sending the record.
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
