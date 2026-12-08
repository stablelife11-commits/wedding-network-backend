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
public class TreeNodeResponse {
    private PersonResponse person;
    private PersonResponse father;
    private PersonResponse mother;
    private List<PersonResponse> spouses;
    private List<PersonResponse> brothers;
    private List<PersonResponse> sisters;
    private int siblingsCount;
    private List<PersonResponse> children;
    private int childrenCount;
    private List<PersonAddressResponse> addresses;
}

