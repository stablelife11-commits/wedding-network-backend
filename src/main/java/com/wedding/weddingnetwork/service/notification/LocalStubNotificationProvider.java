package com.wedding.weddingnetwork.service.notification;

import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.notifications.stub", havingValue = "true")
@Slf4j
public class LocalStubNotificationProvider implements NotificationChannelProvider {

    @Override
    public boolean supports(String channel) {
        return true;
    }

    @Override
    public SendResult send(Invitation invitation, Person recipient, Event event) {
        String msgId = "stub_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        log.info("[STUB-NOTIFY] channel={} eventId={} personId={} msgId={}",
                invitation.getChannel(), invitation.getEventId(), invitation.getPersonId(), msgId);
        return new SendResult(true, msgId, null);
    }
}

