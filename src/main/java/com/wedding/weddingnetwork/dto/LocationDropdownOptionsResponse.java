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
public class LocationDropdownOptionsResponse {
    private List<String> districts;
    private List<String> tehsils;
    private List<String> postOffices;
    private List<String> villages;
}