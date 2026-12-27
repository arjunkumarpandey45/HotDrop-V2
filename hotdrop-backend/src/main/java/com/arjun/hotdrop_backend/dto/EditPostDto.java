package com.arjun.hotdrop_backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request payload for editing an existing post")
public class EditPostDto {

    @Schema(description = "Updated post title (optional; omit to keep existing)", maxLength = 255, nullable = true)
    @Size(max = 255, message = "Title cannot exceed 255 characters.")
    private String title;

    @Schema(description = "Updated post description (optional; omit to keep existing)", maxLength = 5000, nullable = true)
    @Size(max = 5000, message = "Description cannot exceed 5000 characters.")
    private String description;

    @Schema(description = "Updated live project URL (optional; changing requires prior /posts/verify-link verification)", maxLength = 512, nullable = true)
    @Size(max = 512, message = "URL size exceeds limits.")
    private String projectUrl;

    @Schema(description = "Comma-separated tags (optional; pass empty string to clear tags)", nullable = true)
    private String tags;

    @Schema(description = "Existing image URLs from this post to retain (optional)", nullable = true)
    private List<String> keepImageUrls;

    @Schema(description = "Existing image URLs from this post to remove (optional)", nullable = true)
    private List<String> removeImageUrls;

    @Schema(description = "When true, replaces all existing post images with the newly uploaded files", defaultValue = "false")
    @Builder.Default
    private boolean replaceImages = false;
}
