package com.wedding.weddingnetwork.service.notification;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.entity.UserAccount;
import com.wedding.weddingnetwork.entity.UserDevice;
import com.wedding.weddingnetwork.repository.UserAccountRepository;
import com.wedding.weddingnetwork.repository.UserDeviceRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.fcm.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class FcmPushProvider implements NotificationChannelProvider {

    private final UserAccountRepository userAccountRepository;
    private final UserDeviceRepository userDeviceRepository;

    @Value("${app.fcm.credentials-path:}")
    private String credentialsPath;

    private boolean initialized = false;

    @PostConstruct
    public void init() {
        if (credentialsPath == null || credentialsPath.isBlank()) {
            log.warn("FCM is enabled but app.fcm.credentials-path is blank; push notifications will be skipped.");
            return;
        }
        try (InputStream serviceAccount = new FileInputStream(credentialsPath)) {
            if (FirebaseApp.getApps().isEmpty()) {
                FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(serviceAccount))
                        .build();
                FirebaseApp.initializeApp(options);
            }
            initialized = true;
            log.info("Firebase Admin SDK initialized for FCM push notifications");
        } catch (Exception ex) {
            log.error("Failed to initialize Firebase Admin SDK: {}", ex.getMessage());
        }
    }

    @Override
    public boolean supports(String channel) {
        return "PUSH".equalsIgnoreCase(channel);
    }

    @Override
    public SendResult send(Invitation invitation, Person recipient, Event event) {
        if (!initialized) {
            return new SendResult(false, null, "FCM is not initialized");
        }
        Optional<UserAccount> accountOpt = userAccountRepository.findByPersonId(invitation.getPersonId());
        if (accountOpt.isEmpty()) {
            return new SendResult(false, null, "No registered user account for push recipient");
        }
        List<String> tokens = userDeviceRepository.findByAccountId(accountOpt.get().getAccountId()).stream()
                .map(UserDevice::getFcmToken)
                .toList();
        if (tokens.isEmpty()) {
            return new SendResult(false, null, "No FCM device tokens registered for recipient");
        }

        try {
            MulticastMessage message = MulticastMessage.builder()
                    .addAllTokens(tokens)
                    .setNotification(Notification.builder()
                            .setTitle(event != null ? event.getEventTitle() : "Wedding Invitation")
                            .setBody("You have received a wedding invitation!")
                            .build())
                    .putData("eventId", String.valueOf(invitation.getEventId()))
                    .putData("rsvpToken", invitation.getRsvpToken())
                    .build();

            var batchResponse = FirebaseMessaging.getInstance().sendEachForMulticast(message);
            if (batchResponse.getSuccessCount() > 0) {
                return new SendResult(true, "fcm_sent_" + batchResponse.getSuccessCount(), null);
            }
            return new SendResult(false, null, "FCM delivery failed for all registered devices");
        } catch (Exception ex) {
            log.warn("FCM push error for invitationId={}: {}", invitation.getInvitationId(), ex.getMessage());
            return new SendResult(false, null, ex.getMessage());
        }
    }
}

