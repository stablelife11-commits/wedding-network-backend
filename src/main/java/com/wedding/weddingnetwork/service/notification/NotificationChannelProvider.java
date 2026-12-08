package com.wedding.weddingnetwork.service.notification;

import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;

public interface NotificationChannelProvider {
    boolean supports(String channel);

    SendResult send(Invitation invitation, Person recipient, Event event);

    record SendResult(boolean success, String providerMessageId, String failureReason) {
    }
}

