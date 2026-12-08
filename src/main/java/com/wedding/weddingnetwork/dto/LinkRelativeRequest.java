package com.wedding.weddingnetwork.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LinkRelativeRequest {
    @NotBlank(message = "Relation type is required")
    @Pattern(regexp = "^(FATHER|MOTHER|BROTHER|SISTER|SIBLING|SPOUSE|CHILD)$",
            message = "Relation type must be FATHER, MOTHER, BROTHER, SISTER, SIBLING, SPOUSE, or CHILD")
    private String relationType;

    @Pattern(regexp = "^(MALE|FEMALE|OTHER)$", message = "Gender must be MALE, FEMALE, or OTHER")
    private String gender;

    private Long existingRelativeId;

    private String fullName;

    private Short birthYear;

    private Short weddingYear;
}
