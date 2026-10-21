package com.arjun.hotdrop_backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.springframework.web.multipart.MultipartFile;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "User profile update request data")
public class ProfileUpdateRequestDto {

    @Schema(description = "User biography", example = "Full-stack developer passionate about open source", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 250, message = "Bio cannot exceed 250 characters")
    private String bio;

    @Schema(description = "First name", example = "Arjun", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 50, message = "First name cannot exceed 50 characters")
    private String firstName;

    @Schema(description = "Last name", example = "Pandey", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 50, message = "Last name cannot exceed 50 characters")
    private String lastName;

    @Schema(description = "Unique alphanumeric HotDrop ID", example = "arjun45", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Pattern(regexp = "^$|^[a-zA-Z0-9_]+$", message = "Only letters, digits, and _ can be used in hotdropId")
    @Size(max = 30, message = "Hotdrop ID cannot exceed 30 characters")
    private String hotdropId;

    @Schema(description = "GitHub profile URL", example = "https://github.com/username", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 255, message = "GitHub URL cannot exceed 255 characters")
    private String githubUrl;

    @Schema(description = "LinkedIn profile URL", example = "https://linkedin.com/in/username", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 255, message = "LinkedIn URL cannot exceed 255 characters")
    private String linkedinUrl;

    @Schema(description = "LeetCode profile URL", example = "https://leetcode.com/u/username", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 255, message = "LeetCode URL cannot exceed 255 characters")
    private String leetcodeUrl;

    @Schema(description = "Personal portfolio website URL", example = "https://myportfolio.com", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 255, message = "Portfolio URL cannot exceed 255 characters")
    private String portfolioUrl;

    @Schema(description = "Optional profile picture file", type = "string", format = "binary", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private MultipartFile profilePicture;
}