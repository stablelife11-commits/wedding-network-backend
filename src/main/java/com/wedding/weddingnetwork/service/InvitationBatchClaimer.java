package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.config.DatabasePlatformDetector;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.repository.InvitationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class InvitationBatchClaimer {

    private static final int BATCH_SIZE = 100;

    private final InvitationRepository invitationRepository;
    private final DatabasePlatformDetector databasePlatformDetector;

    /**
     * Claims up to 100 QUEUED invitations inside a short transaction using FOR UPDATE SKIP LOCKED
     * on MySQL 8, transitioning them to PROCESSING so no two workers can double-send.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<Invitation> claimNextBatch() {
        LocalDateTime now = LocalDateTime.now();
        List<Invitation> batch = databasePlatformDetector.isMySql()
                ? invitationRepository.claimNextBatchMysql(BATCH_SIZE)
                : invitationRepository.findNextQueuedBatchFallback(now, PageRequest.of(0, BATCH_SIZE));

        if (batch.isEmpty()) {
            return List.of();
        }

        List<Long> ids = batch.stream().map(Invitation::getInvitationId).toList();
        invitationRepository.markBatchProcessing(ids, now);
        batch.forEach(inv -> {
            inv.setDeliveryStatus("PROCESSING");
            inv.setUpdatedAt(now);
        });
        return batch;
    }
}

