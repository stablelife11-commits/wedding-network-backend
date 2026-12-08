package com.wedding.weddingnetwork;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.entity.UserAccount;
import com.wedding.weddingnetwork.repository.EventRepository;
import com.wedding.weddingnetwork.repository.InvitationRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.repository.UserAccountRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.service.InvitationDispatchWorker;
import com.wedding.weddingnetwork.service.InvitationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class InvitationEngineTest {

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private InvitationRepository invitationRepository;

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private InvitationDispatchWorker dispatchWorker;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void enqueueWorkerBackoffAndRsvpStats() {
        Person host = personRepository.save(Person.builder()
                .fullName("Host Patel")
                .gender("MALE")
                .phoneNumber("+919833333301")
                .whatsappOptIn(true)
                .build());
        Person guest2 = personRepository.save(Person.builder()
                .fullName("Guest Two")
                .gender("FEMALE")
                .phoneNumber("+919833333302")
                .whatsappOptIn(true)
                .build());

        UserAccount hostAcc = userAccountRepository.save(UserAccount.builder()
                .personId(host.getPersonId())
                .phoneE164(host.getPhoneNumber())
                .role("USER")
                .isVerified(true)
                .isActive(true)
                .build());

        AuthenticatedUser principal = new AuthenticatedUser(
                hostAcc.getAccountId(), host.getPersonId(), hostAcc.getPhoneE164(), "USER", null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));

        Event event = eventRepository.save(Event.builder()
                .eventTitle("Patel Reception")
                .eventDate(LocalDateTime.now().plusDays(15))
                .hostPersonId(host.getPersonId())
                .build());

        // First bulk enqueue
        EnqueueResponse firstEnqueue = invitationService.enqueueAllForEvent(event.getEventId(), null, null, "CURRENT");
        assertTrue(firstEnqueue.getNewlyQueued() >= 2);

        // Second bulk enqueue skips duplicates
        EnqueueResponse secondEnqueue = invitationService.enqueueAllForEvent(event.getEventId(), null, null, "CURRENT");
        assertEquals(0L, secondEnqueue.getNewlyQueued());
        assertTrue(secondEnqueue.getSkippedOrDuplicate() >= 2);

        // Worker processes claimed batch using LocalStubNotificationProvider
        int processed = dispatchWorker.processOneBatch();
        assertTrue(processed >= 2);

        // Test exponential retry & permanent FAILED on 3rd attempt
        Invitation sampleInv = invitationRepository.findByEventId(
                event.getEventId(), org.springframework.data.domain.PageRequest.of(0, 10)).getContent().getFirst();
        LocalDateTime now = LocalDateTime.now();
        sampleInv.setRetryCount(0);
        dispatchWorker.applyRetryOrFail(sampleInv, now, "Temporary timeout");
        assertEquals("QUEUED", sampleInv.getDeliveryStatus());
        assertEquals(1, sampleInv.getRetryCount());
        assertNotNull(sampleInv.getNextRetryAt());

        sampleInv.setRetryCount(2);
        dispatchWorker.applyRetryOrFail(sampleInv, now, "Permanent failure");
        assertEquals("FAILED", sampleInv.getDeliveryStatus());
        assertEquals(3, sampleInv.getRetryCount());
        assertNull(sampleInv.getNextRetryAt());

        // Public RSVP flow with MAYBE & COMING
        List<Invitation> allInvs = invitationRepository.findByEventId(
                event.getEventId(), org.springframework.data.domain.PageRequest.of(0, 10)).getContent();
        Invitation inv1 = allInvs.get(0);
        Invitation inv2 = allInvs.get(1);

        invitationService.updatePublicRsvp(inv1.getRsvpToken(), new RsvpUpdateRequest("COMING", 4));
        invitationService.updatePublicRsvp(inv2.getRsvpToken(), new RsvpUpdateRequest("MAYBE", 2));

        InvitationStatsResponse stats = invitationService.getEventStats(event.getEventId());
        assertEquals(4L, stats.getTotalConfirmedGuests());
        assertEquals(1L, stats.getMaybeGuests());
        assertEquals(0L, stats.getDeclinedGuests());

        // WhatsApp webhook callback transitions SENT -> DELIVERED
        String msgId = inv2.getProviderMessageId();
        assertNotNull(msgId);
        String webhookPayload = """
                {
                  "entry": [{
                    "changes": [{
                      "value": {
                        "statuses": [{ "id": "%s", "status": "delivered" }]
                      }
                    }]
                  }]
                }
                """.formatted(msgId);
        invitationService.processWhatsappWebhook(webhookPayload, null);
        Invitation updatedInv2 = invitationRepository.findById(inv2.getInvitationId()).orElseThrow();
        assertEquals("DELIVERED", updatedInv2.getDeliveryStatus());
    }
}

