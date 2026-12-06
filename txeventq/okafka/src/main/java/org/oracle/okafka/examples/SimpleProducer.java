/* Copyright (c) 2026 Oracle and/or its affiliates. Licensed under UPL 1.0. */
package org.oracle.okafka.examples;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.oracle.okafka.clients.producer.KafkaProducer;

/** Publishes string records to a TxEventQ topic using the OKafka producer. */
public class SimpleProducer {
    private static final String TOPIC = "EXAMPLE_TOPIC";
    private static final int COUNT = 10;

    public static void main(String[] args) throws Exception {
        // Connection settings are shared through config.properties; client settings are shown here.
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(java.nio.file.Path.of("config.properties"))) {
            props.load(input);
        }
        // Serializers convert string keys and values to bytes for transport.
        props.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        props.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            for (int i = 0; i < COUNT; i++) {
                ProducerRecord<String, String> record =
                        new ProducerRecord<>(TOPIC, Integer.toString(i), "Example message " + i);
                // Headers carry optional metadata alongside the record's key and value.
                record.headers().add("CLIENT_ID", "SIMPLE_PRODUCER".getBytes(StandardCharsets.UTF_8));
                // Waiting for each future makes failures visible and keeps this example simple.
                RecordMetadata metadata = producer.send(record).get();
                // Metadata identifies where OKafka published the record.
                System.out.printf("Sent key=%s partition=%d offset=%d%n", record.key(), metadata.partition(), metadata.offset());
            }
            System.out.println("Produced " + COUNT + " records");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Interrupted while waiting for a send; its outcome may be unknown.");
            throw e;
        } catch (ExecutionException e) {
            System.err.println("Send failed: " + e.getCause());
            throw e;
        } catch (RuntimeException e) {
            System.err.println("Producer failed: " + e);
            throw e;
        }
    }
}
