package com.darcode.day03.messaging;

import com.darcode.day03.domain.OutboxEvent;
import com.darcode.day03.repository.OutboxEventRepository;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Profile("outbox")
public class OutboxRelay {

    private static final Logger logger = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outboxEvents;
    private final EventPublisher publisher;
    private final int batchSize;


    public OutboxRelay(OutboxEventRepository outboxEvents, EventPublisher publisher,
                       @Value("${outbox.batch-size:50}") int batchSize) {
        this.outboxEvents = outboxEvents;
        this.publisher = publisher;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outboxEvents.findByPublishedAtIsNullOrderByIdAsc(Limit.of(batchSize));

        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event.getEventId(), event.getType(), event.getPayload());
            } catch (AmqpException e) {
                // Do not rethrow: that would roll back the events already marked in this batch
                // and publish them a second time. Keep what is done, retry the rest on the next tick.
                logger.warn("Broker unavailable ({}). {} event(s) stay in the outbox.",
                        e.getMessage(), batch.size());
                return;
            }
            event.markPublished();
        }
    }
}
