package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RelationPathResponse {
    private Long fromId;
    private Long toId;
    private boolean connected;
    private int hops;
    private String summary;
    private List<RelationStep> steps;
    private List<String> path;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RelationStep {
        private Long fromPersonId;
        private String fromName;
        private String relation;
        private Long toPersonId;
        private String toName;
        private String description;
    }
}

