package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.repository.EventRepository;
import com.wedding.weddingnetwork.repository.InvitationRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.service.notification.NotificationChannelProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class InvitationDispatchWorker {

    private static final int MAX_RETRIES = 3;

    private final InvitationBatchClaimer batchClaimer;
    private final InvitationRepository invitationRepository;
    private final PersonRepository personRepository;
    private final EventRepository eventRepository;
    private final List<NotificationChannelProvider> providers;

    @Scheduled(fixedDelayString = "${app.invitation.poll-interval-ms:5000}")
    @ConditionalOnProperty(name = "app.invitation.worker-enabled", havingValue = "true", matchIfMissing = true)
    public void pollAndProcessScheduled() {
        processOneBatch();
    }

    @Async("taskExecutor")
    public void processAvailableBatchesAsync() {
        int processed;
        do {
            processed = processOneBatch();
        } while (processed > 0);
    }

    public int processOneBatch() {
        List<Invitation> claimed = batchClaimer.claimNextBatch();
        if (claimed.isEmpty()) {
            return 0;
        }

        Set<Long> personIds = claimed.stream().map(Invitation::getPersonId).collect(Collectors.toSet());
        Set<Long> eventIds = claimed.stream().map(Invitation::getEventId).collect(Collectors.toSet());

        Map<Long, Person> persons = personRepository.findActiveByIds(personIds).stream()
                .collect(Collectors.toMap(Person::getPersonId, Function.identity()));
        Map<Long, Event> events = eventRepository.findAllById(eventIds).stream()
                .collect(Collectors.toMap(Event::getEventId, Function.identity()));

        LocalDateTime now = LocalDateTime.now();

        for (Invitation inv : claimed) {
            Person recipient = persons.get(inv.getPersonId());
            Event event = events.get(inv.getEventId());

            NotificationChannelProvider.SendResult result = dispatchViaProvider(inv, recipient, event);
            if (result.success()) {
                inv.setDeliveryStatus("SENT");
                inv.setProviderMessageId(result.providerMessageId());
                inv.setNextRetryAt(null);
                inv.setUpdatedAt(now);
            } else {
                applyRetryOrFail(inv, now, result.failureReason());
            }
        }

        invitationRepository.saveAll(claimed);
        return claimed.size();
    }

    public void applyRetryOrFail(Invitation inv, LocalDateTime now, String reason) {
        int currentRetries = inv.getRetryCount() != null ? inv.getRetryCount() : 0;
        int nextRetries = currentRetries + 1;
        inv.setRetryCount(nextRetries);
        inv.setUpdatedAt(now);

        if (nextRetries < MAX_RETRIES) {
            long backoffMinutes = 2L * (1L << currentRetries); // 2m, 4m
            inv.setDeliveryStatus("QUEUED");
            inv.setNextRetryAt(now.plusMinutes(backoffMinutes));
            log.warn("Invitation {} failed (attempt {}/{}): {}. Scheduled retry in {}m",
                    inv.getInvitationId(), nextRetries, MAX_RETRIES, reason, backoffMinutes);
        } else {
            inv.setDeliveryStatus("FAILED");
            inv.setNextRetryAt(null);
            log.error("Invitation {} permanently failed after {} attempts: {}",
                    inv.getInvitationId(), nextRetries, reason);
        }
    }

    private NotificationChannelProvider.SendResult dispatchViaProvider(
            Invitation inv, Person recipient, Event event) {
        for (NotificationChannelProvider provider : providers) {
            if (provider.supports(inv.getChannel())) {
                try {
                    return provider.send(inv, recipient, event);
                } catch (Exception ex) {
                    return new NotificationChannelProvider.SendResult(false, null, ex.getMessage());
                }
            }
        }
        return new NotificationChannelProvider.SendResult(
                false, null, "No notification provider available for channel: " + inv.getChannel());
    }
}

