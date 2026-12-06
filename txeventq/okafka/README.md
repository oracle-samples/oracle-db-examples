# Running the OKafka examples

These Java examples use the Kafka APIs for Oracle Transactional Event Queues (TxEventQ). They connect to Oracle Database through OKafka; a Kafka broker is not required. The examples are based on the [Oracle TxEventQ Kafka API documentation](https://docs.oracle.com/en/database/oracle/oracle-database/26/adque/Kafka_cient_interface_TEQ.html).

## 1. Prepare the database user

Before running the examples, create an Oracle Database user and grant it the privileges needed by OKafka to connect, administer topics, produce, and consume. Use that user for the connection configured below. The required privileges depend on the database environment; see **Database user configuration** in the [OKafka project README](https://github.com/oracle/okafka#database-user-configuration) for the lists for Oracle Database and Autonomous Database.

You also need a reachable Oracle Database with TxEventQ support, JDK 17, and Maven. The examples create their own Kafka-compatible TxEventQ topics in a later step. Maven downloads the OKafka library; a separate checkout of the OKafka repository is not required.

## 2. Get the examples

Clone the repository containing these examples, then open a terminal in its `txeventq/okafka` directory. Run all Maven commands in this guide from that directory: the examples read `config.properties` from the current working directory.

The source files are under `src/main/java/org/oracle/okafka/examples`. All examples share the connection properties in `config.properties`.

## 3. Configure the connection

Choose the connection method for your database. Do not commit your credentials or wallet files.

### Option A: PLAINTEXT connection

1. Edit `ojdbc.properties` in this directory and set the lowercase `user` and `password` entries to the database user and password prepared in step 1.
2. Edit `config.properties` to point to your database. The default `oracle.net.tns_admin=.` points to this directory when you run the commands from here:

   ```properties
   security.protocol=PLAINTEXT
   bootstrap.servers=your-database-host:1521
   oracle.service.name=your-database-service
   oracle.net.tns_admin=.
   ```

`bootstrap.servers` is the database listener address, and `oracle.service.name` is the database service name. Use forward slashes in paths in properties files. Replace the example values with your own.

### Option B: SSL connection with a wallet

1. Prepare the Oracle wallet and `tnsnames.ora` for your database. Configure authentication so the connection uses the database user prepared in step 1. Depending on the wallet and database configuration, credentials may be supplied by the wallet or through an `ojdbc.properties` file; a wallet used for TLS does not necessarily identify the database user.
2. Edit `config.properties`, remove or comment out the PLAINTEXT connection settings, and set the following values:

   ```properties
   security.protocol=SSL
   oracle.net.tns_admin=C:/path/to/wallet
   tns.alias=your_tns_alias
   ```

`oracle.net.tns_admin` must point to the directory containing the wallet and `tnsnames.ora`; `tns.alias` must match an alias in that file. Include `ojdbc.properties` there if your wallet configuration requires it. See the [OKafka README](https://github.com/oracle/okafka) and the [Oracle wallet connection guide](https://docs.oracle.com/en/cloud/paas/atp-cloud/atpug/connect-jdbc-thin-wallet.html) for details.

## 4. Build the examples

From the `okafka` directory, run:

```shell
mvn compile
```

Maven downloads OKafka and the other dependencies declared in `pom.xml` on the first run.

## 5. Create the input topic

Run the topic creation example:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.CreateTopic"
```

This creates the topic `EXAMPLE_TOPIC` with ten partitions and prints a confirmation when the operation succeeds. If the topic already exists, use an existing compatible topic or delete it only if its contents are no longer needed.

## 6. Run the simple producer and consumer

Open two terminals in the `okafka` directory. In the first, start the consumer and wait for it to subscribe and receive its partition assignment:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.SimpleConsumer"
```

In the second terminal, send ten records:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.SimpleProducer"
```

The producer prints the partition and offset for each successful send. The consumer prints the records and headers, commits each received batch, and exits after receiving at least ten records.

## 7. Run the transactional producer and consumer

Start the transactional consumer in one terminal and wait for its partition assignment:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.TransactionalConsumer"
```

In another terminal, run the transactional producer:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.TransactionalProducer"
```

The producer sends ten records and commits them together. The consumer processes and commits batches using its database connection. Both examples include a processing method showing where application database work could be added; the supplied methods do not execute DML.

## 8. Run consume-transform-produce

First, change the `TOPIC` constant in `CreateTopic.java` to `EXAMPLE_OUTPUT_TOPIC`, then recompile and run the creation example:

```shell
mvn compile
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.CreateTopic"
```

Start the combined example in one terminal and wait for its partition assignment:

```shell
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.TransactionalConsumeProduce"
```

Run `SimpleProducer` from another terminal to send input records. The combined example reads from `EXAMPLE_TOPIC`, converts each value to uppercase, and publishes it to `EXAMPLE_OUTPUT_TOPIC`. It uses the consumer's database connection for the producer, so the input dequeues and output sends are committed together. It exits after committing at least ten records.

## 9. Delete the example topics

When you no longer need the topics or their contents, set the `TOPIC` constant in `DeleteTopic.java` to the topic you want to delete, then recompile and run:

```shell
mvn compile
mvn exec:java "-Dexec.mainClass=org.oracle.okafka.examples.DeleteTopic"
```

The command deletes the named topic and its contents. To delete both `EXAMPLE_TOPIC` and `EXAMPLE_OUTPUT_TOPIC`, change the constant and repeat the commands for each topic.

## Notes on repeated runs and failures

The three consumers use separate group IDs. Existing subscriber state and topic retention affect what each group receives on a later run. Consumers wait until they receive at least ten records; use Ctrl+C to stop one that is waiting. Topic names and group IDs are defined in the Java example sources.

The examples report failures. The transactional consumer and consume-transform-produce examples continue polling after a successful rollback or abort of a failed batch. If rollback or abort fails, or a commit or connection fails, the examples stop because the outcome may be unknown; inspect database state before retrying. The transactional producer reports a failed transaction and exits.

## Observing consumer rebalancing

All three consumer examples register a rebalance listener. During `poll`, OKafka can invoke it and print messages like:

```text
[rebalance] group=SIMPLE_CONSUMER assigned partitions: [EXAMPLE_TOPIC-0, EXAMPLE_TOPIC-1]
[rebalance] group=SIMPLE_CONSUMER revoked partitions: [EXAMPLE_TOPIC-0, EXAMPLE_TOPIC-1]
```

An assignment message shows the callback and its partitions for that consumer, including its initial assignment. A revocation message shows partitions being revoked. The actual partitions and callback order depend on the group and database; the messages do not report the complete group-wide rebalance status. An empty poll or a lack of output does not establish that a rebalance failed.

To observe a group membership change, create `EXAMPLE_TOPIC` as above, then start `SimpleConsumer` in one terminal and wait for its assignment. Start a second `SimpleConsumer` in another terminal using the same configuration. Both use group `SIMPLE_CONSUMER`, so joining may cause their partition assignments to change. Observe the callback messages in both terminals; then stop one consumer and watch the remaining consumer for a further assignment change. Keep both consumers polling long enough to observe events. They exit after ten records, so use an idle topic or start with a fresh subscriber if existing records make them exit early. The transactional consumer and combined example use different group IDs, so starting one of each does not demonstrate a shared group rebalance.

