package com.agenticrecon;

import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.ledger.TradeSide;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.awaitility.Awaitility.await;

/**
 * Trade fills arriving on the Kafka topic, against a real broker and a real
 * PostgreSQL in Docker.
 *
 * Messages with the same key go to the same partition and are read in order.
 * The tests use that to know an earlier message has been handled: they send a
 * second, valid message with the same key and wait for that one.
 */
@SpringBootTest(properties = {
        "test.database=kafka-test",
        "app.kafka.enabled=true",
        // Keep the retry tests quick.
        "app.kafka.retry.interval=100ms"
})
@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
class KafkaIngestTest extends ApiTestSupport {

    private static final String FILLS_TOPIC = "trades.fills";
    private static final String DEAD_LETTER_TOPIC = "trades.fills.DLT";
    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private ConsumerFactory<String, String> consumerFactory;
    @Autowired
    private TradeRecordRepository tradeRecordRepository;
    @Autowired
    private CompanyRepository companyRepository;

    @Test
    void validFillIsRecorded() throws Exception {
        String date = "2026-11-09";
        sendFill(COMPANY, "kafka_ok_1", "0.26392188", date);

        awaitRecorded("kafka_ok_1", date);
    }

    @Test
    void numbersSentAsJsonNumbersAreAcceptedToo() throws Exception {
        String date = "2026-11-09";
        String json = """
                {"companyCode":"%s","fillId":"kafka_plain_numbers","userId":"user_1","symbol":"MSFT",
                 "shares":0.12345678,"price":100,"notional":12.345678,"tradeDate":"%s"}
                """.formatted(COMPANY, date);
        send(COMPANY + ":kafka_plain_numbers", json);

        awaitRecorded("kafka_plain_numbers", date);
    }

    @Test
    void redeliveredFillIsRecordedOnce() throws Exception {
        String date = "2026-11-10";
        String key = "redelivery";
        String message = fill(COMPANY, "kafka_dup_1", "1.50000000", date);
        send(key, message);
        send(key, message);
        // Same key, so read after both copies above.
        send(key, fill(COMPANY, "kafka_dup_marker", "2.00000000", date));

        awaitRecorded("kafka_dup_marker", date);
        assertThat(tradeRecordRepository.countByCompanyIdAndTradeDate(companyId(), LocalDate.parse(date)))
                .isEqualTo(2);
    }

    @Test
    void unknownCompanyGoesToDeadLetterTopic() throws Exception {
        String key = sendFill("NO_SUCH_CO", "kafka_unknown_co", "1.00000000", "2026-11-11");

        ConsumerRecord<String, String> dead = awaitDeadLetter(key);
        assertThat(exceptionMessage(dead)).contains("no company with code NO_SUCH_CO");
    }

    @Test
    void weekendTradeDateGoesToDeadLetterTopic() throws Exception {
        // 2026-11-07 is a Saturday.
        String key = sendFill(COMPANY, "kafka_weekend", "1.00000000", "2026-11-07");

        ConsumerRecord<String, String> dead = awaitDeadLetter(key);
        assertThat(exceptionMessage(dead)).contains("is not a business day");
    }

    @Test
    void invalidFillGoesToDeadLetterTopicWithTheReason() throws Exception {
        String key = sendFill(COMPANY, "kafka_negative", "-1.00000000", "2026-11-11");

        ConsumerRecord<String, String> dead = awaitDeadLetter(key);
        assertThat(exceptionMessage(dead)).contains("shares must be greater than 0");
    }

    @Test
    void malformedJsonGoesToDeadLetterTopicAndTheNextMessageStillArrives() throws Exception {
        String date = "2026-11-12";
        String key = "malformed";
        String garbage = "{this is not json";
        send(key, garbage);
        send(key, fill(COMPANY, "kafka_after_garbage", "1.00000000", date));

        ConsumerRecord<String, String> dead = awaitDeadLetter(key);
        // The original text is kept, so it can be fixed and sent again.
        assertThat(dead.value()).isEqualTo(garbage);
        awaitRecorded("kafka_after_garbage", date);
    }

    @Test
    void sellIsRecordedAsASell() throws Exception {
        String date = "2026-11-16";
        String json = """
                {"companyCode":"%s","fillId":"kafka_sell_1","userId":"user_1","symbol":"AAPL","side":"SELL",
                 "shares":"0.50000000","price":"100","notional":"50","tradeDate":"%s"}
                """.formatted(COMPANY, date);
        send(COMPANY + ":kafka_sell_1", json);

        awaitRecorded("kafka_sell_1", date);
        TradeRecord fill = tradeRecordRepository.findByCompanyIdAndFillIdAndTradeDate(
                companyId(), "kafka_sell_1", LocalDate.parse(date)).orElseThrow();
        assertThat(fill.getSide()).isEqualTo(TradeSide.SELL);
    }

    @Test
    void cancelMessageCancelsTheFillOnce() throws Exception {
        String date = "2026-11-17";
        String key = sendFill(COMPANY, "kafka_cancel_1", "1.00000000", date);
        awaitRecorded("kafka_cancel_1", date);

        String cancel = """
                {"type":"CANCEL","companyCode":"%s","fillId":"kafka_cancel_1","tradeDate":"%s",
                 "reason":"Busted by the venue"}
                """.formatted(COMPANY, date);
        send(key, cancel);
        send(key, cancel);

        Long companyId = companyId();
        LocalDate tradeDate = LocalDate.parse(date);
        await().atMost(WAIT).until(() -> tradeRecordRepository
                .findByCompanyIdAndFillIdAndTradeDate(companyId, "kafka_cancel_1", tradeDate)
                .orElseThrow().isCancelled());
        TradeRecord fill = tradeRecordRepository
                .findByCompanyIdAndFillIdAndTradeDate(companyId, "kafka_cancel_1", tradeDate).orElseThrow();
        assertThat(fill.getCancelledBy()).isEqualTo("kafka");
        assertThat(fill.getCancelReason()).isEqualTo("Busted by the venue");
    }

    @Test
    void cancelOfAnUnknownFillGoesToDeadLetterTopic() throws Exception {
        String key = COMPANY + ":kafka_no_such_fill";
        send(key, """
                {"type":"CANCEL","companyCode":"%s","fillId":"kafka_no_such_fill","tradeDate":"2026-11-18",
                 "reason":"test"}
                """.formatted(COMPANY));

        ConsumerRecord<String, String> dead = awaitDeadLetter(key);
        assertThat(exceptionMessage(dead)).contains("No fill kafka_no_such_fill");
    }

    // --- helpers ---

    private static String fill(String companyCode, String fillId, String shares, String tradeDate) {
        return """
                {"companyCode":"%s","fillId":"%s","userId":"user_1","symbol":"AAPL",
                 "shares":"%s","price":"100","notional":"100","tradeDate":"%s"}
                """.formatted(companyCode, fillId, shares, tradeDate);
    }

    /** Sends a fill with the usual key, companyCode:fillId, and returns the key. */
    private String sendFill(String companyCode, String fillId, String shares, String tradeDate) throws Exception {
        String key = companyCode + ":" + fillId;
        send(key, fill(companyCode, fillId, shares, tradeDate));
        return key;
    }

    private void send(String key, String json) throws Exception {
        kafkaTemplate.send(FILLS_TOPIC, key, json).get();
    }

    private Long companyId() {
        return companyRepository.findByCode(COMPANY).orElseThrow().getId();
    }

    private void awaitRecorded(String fillId, String tradeDate) {
        Long companyId = companyId();
        LocalDate date = LocalDate.parse(tradeDate);
        await().atMost(WAIT).until(
                () -> tradeRecordRepository.existsByCompanyIdAndFillIdAndTradeDate(companyId, fillId, date));
    }

    /** Reads the dead-letter topic from the start until a message with this key turns up. */
    private ConsumerRecord<String, String> awaitDeadLetter(String key) {
        String groupId = "dlt-reader-" + UUID.randomUUID();
        try (Consumer<String, String> consumer = consumerFactory.createConsumer(groupId, null)) {
            consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
            long deadline = System.currentTimeMillis() + WAIT.toMillis();
            while (System.currentTimeMillis() < deadline) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> record : records) {
                    if (key.equals(record.key())) {
                        return record;
                    }
                }
            }
        }
        return fail("no message with key " + key + " on " + DEAD_LETTER_TOPIC + " within " + WAIT);
    }

    private static String exceptionMessage(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE);
        assertThat(header).as("dead-letter exception header").isNotNull();
        return new String(header.value(), StandardCharsets.UTF_8);
    }

}
