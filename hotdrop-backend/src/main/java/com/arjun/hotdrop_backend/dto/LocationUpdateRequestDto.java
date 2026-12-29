package com.arjun.hotdrop_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LocationUpdateRequestDto {

    @NotBlank(message = "Location cannot be blank")
    @Size(max = 150, message = "Location cannot exceed 150 characters")
    private String location;
}
