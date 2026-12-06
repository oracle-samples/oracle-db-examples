/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.time.Duration;
import java.util.Collections;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.header.Header;
import org.oracle.okafka.clients.consumer.KafkaConsumer;

/** Reads and commits batches of string records from a TxEventQ topic. */
public class SimpleConsumer {
    private static final String TOPIC = "EXAMPLE_TOPIC";
    private static final int COUNT = 10;

    public static void main(String[] args) throws Exception {
        // Connection settings are shared through config.properties; client settings are shown here.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        // Consumers in the same group share the topic's partitions.
        props.put("group.id", "SIMPLE_CONSUMER");
        // Disable automatic commits so this example commits after processing a batch.
        props.put("enable.auto.commit", "false");
        props.put("max.poll.records", "10");
        props.put("auto.offset.reset", "earliest");
        // Deserializers convert the received bytes back to strings.
        props.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        props.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            // The listener reports partition assignments and revocations as the group changes.
            consumer.subscribe(Collections.singletonList(TOPIC), new LoggingRebalanceListener("SIMPLE_CONSUMER"));
            System.out.println("Subscribed to " + TOPIC + " as SIMPLE_CONSUMER; polling for assignment and records.");
            int count = 0;
            while (count < COUNT) {
                // Poll joins the group as needed and fetches a batch of available records.
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
                if (records.isEmpty()) {
                    System.out.println("No records received; polling again.");
                    continue;
                }
                for (ConsumerRecord<String, String> record : records) {
                    System.out.printf("partition=%d offset=%d key=%s value=%s%n", record.partition(), record.offset(), record.key(), record.value());
                    for (Header header : record.headers()) {
                        System.out.println("Header " + header.key() + "=" +
                                (header.value() == null ? "null" : new String(header.value(), java.nio.charset.StandardCharsets.UTF_8)));
                    }
                }
                // Acknowledge only after the batch has been processed.
                consumer.commitSync();
                count += records.count();
            }
            System.out.println("Consumed " + count + " records");
        } catch (RuntimeException e) {
            System.err.println("Consumer failed before completing: " + e);
            throw e;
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
