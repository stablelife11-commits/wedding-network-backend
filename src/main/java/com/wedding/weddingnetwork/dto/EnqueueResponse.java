package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EnqueueResponse {
    private Long eventId;
    private Long hubId;
    private String district;
    private String addressScope;
    private long newlyQueued;
    private long skippedOrDuplicate;
    private String message;
}

