package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.dto.EditPostDto;
import com.arjun.hotdrop_backend.dto.LinkVerificationResponseDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.dto.PostResponseDto;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.scheduler.LinkTrackingScheduler;
import com.arjun.hotdrop_backend.service.PostService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PostControllerTest {

    private MockMvc mockMvc;

    @Mock
    private PostService postService;

    @Mock
    private LinkTrackingScheduler linkTrackingScheduler;

    @InjectMocks
    private PostController postController;

    private UsernamePasswordAuthenticationToken currentAuth;

    @BeforeEach
    void setUp() {
        ErrorMapper errorMapper = new ErrorMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(postController)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(errorMapper))
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        currentAuth = null;
    }

    private void authenticateAs(String username) {
        UserDetails userDetails = new User(username, "password", Collections.emptyList());
        currentAuth = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(currentAuth);
    }

    @Test
    @DisplayName("POST /posts/verify-link should pass authenticated user's hotdropId to PostService")
    void verifyLink_Authenticated_PassesHotdropId() throws Exception {
        authenticateAs("creator_dev");

        LinkVerificationResponseDto responseDto = LinkVerificationResponseDto.builder()
                .isLive(true)
                .url("https://example.com")
                .message("Link is Live!")
                .detectedTags(List.of("react"))
                .build();

        when(postService.verifyProjectLink("https://example.com", "creator_dev"))
                .thenReturn(responseDto);

        mockMvc.perform(post("/posts/verify-link")
                        .principal(currentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.url").value("https://example.com"));

        verify(postService).verifyProjectLink("https://example.com", "creator_dev");
    }

    @Test
    @DisplayName("POST /posts/verify-link should return 401 when unauthenticated")
    void verifyLink_Unauthenticated_Returns401() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        mockMvc.perform(post("/posts/verify-link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postService);
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should return 401 when unauthenticated")
    void editPost_Unauthenticated_Returns401() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;
        UUID postId = UUID.randomUUID();

        mockMvc.perform(MockMvcRequestBuilders.multipart("/posts/edit-post/{postId}", postId)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .param("title", "Updated Title"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postService);
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should update post with multipart fields and optional files")
    void editPost_AuthenticatedMultipart_Returns200() throws Exception {
        authenticateAs("creator_dev");
        UUID postId = UUID.randomUUID();

        MockMultipartFile imageFile = new MockMultipartFile(
                "files", "updated.png", "image/png", "png-bytes".getBytes()
        );

        PostResponseDto responseDto = PostResponseDto.builder()
                .id(postId)
                .title("Updated App")
                .description("Updated Description")
                .projectUrl("https://updated-app.com")
                .shareUrl("updated-app-123")
                .imageUrls(List.of("https://res.cloudinary.com/demo/updated.png"))
                .tags(List.of("java", "spring boot"))
                .build();

        when(postService.editPost(eq(postId), any(EditPostDto.class), any(), eq("creator_dev")))
                .thenReturn(responseDto);

        mockMvc.perform(multipart("/posts/edit-post/{postId}", postId)
                        .file(imageFile)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "Updated App")
                        .param("description", "Updated Description")
                        .param("projectUrl", "https://updated-app.com")
                        .param("tags", "Java, Spring Boot")
                        .param("keepImageUrls[0]", "https://res.cloudinary.com/demo/c_fill,w_400/existing.png"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.title").value("Updated App"))
                .andExpect(jsonPath("$.data.projectUrl").value("https://updated-app.com"));

        verify(postService).editPost(
                eq(postId),
                org.mockito.ArgumentMatchers.argThat(dto ->
                        dto.getKeepImageUrls() != null
                                && dto.getKeepImageUrls().size() == 1
                                && "https://res.cloudinary.com/demo/c_fill,w_400/existing.png".equals(dto.getKeepImageUrls().get(0))
                ),
                any(),
                eq("creator_dev")
        );
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should return 403 when non-owner tries to edit")
    void editPost_NotOwner_Returns403() throws Exception {
        authenticateAs("other_dev");
        UUID postId = UUID.randomUUID();

        when(postService.editPost(eq(postId), any(EditPostDto.class), any(), eq("other_dev")))
                .thenThrow(new AccessDeniedException("Access Denied: You can only edit your own post!!"));

        mockMvc.perform(multipart("/posts/edit-post/{postId}", postId)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "Tampered"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should return 403 ACCOUNT_BANNED when user is banned")
    void editPost_BannedUser_Returns403AccountBanned() throws Exception {
        authenticateAs("banned_dev");
        UUID postId = UUID.randomUUID();

        when(postService.editPost(eq(postId), any(EditPostDto.class), any(), eq("banned_dev")))
                .thenThrow(new AccountBannedException("Your account has been banned."));

        mockMvc.perform(multipart("/posts/edit-post/{postId}", postId)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "Updated"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_BANNED"));
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should return 404 when post does not exist")
    void editPost_PostNotFound_Returns404() throws Exception {
        authenticateAs("creator_dev");
        UUID postId = UUID.randomUUID();

        when(postService.editPost(eq(postId), any(EditPostDto.class), any(), eq("creator_dev")))
                .thenThrow(new ResourceNotFoundException("Post not found!"));

        mockMvc.perform(multipart("/posts/edit-post/{postId}", postId)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "Updated"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("PUT /posts/edit-post/{postId} should return 400 when title exceeds 255 characters or UUID invalid")
    void editPost_ValidationAndInvalidUuid_Returns400() throws Exception {
        authenticateAs("creator_dev");
        UUID postId = UUID.randomUUID();

        mockMvc.perform(multipart("/posts/edit-post/{postId}", postId)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "a".repeat(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.title").exists());

        mockMvc.perform(multipart("/posts/edit-post/{postId}", "not-a-uuid")
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .principal(currentAuth)
                        .param("title", "Valid Title"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(postService);
    }

    @Test
    @DisplayName("POST /posts/save-post/{postId} should save post for authenticated user and return 401 when unauthenticated")
    void savePost_AuthAndSuccess() throws Exception {
        UUID postId = UUID.randomUUID();

        mockMvc.perform(post("/posts/save-post/{postId}", postId))
                .andExpect(status().isUnauthorized());

        authenticateAs("reader_dev");
        PostResponseDto dto = PostResponseDto.builder().id(postId).isSaved(true).build();
        when(postService.savePost(postId, "reader_dev")).thenReturn(dto);

        mockMvc.perform(post("/posts/save-post/{postId}", postId)
                        .principal(currentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Post saved"))
                .andExpect(jsonPath("$.data.saved").value(true));
    }

    @Test
    @DisplayName("DELETE /posts/save-post/{postId} should unsave post and handle invalid UUID")
    void unsavePost_SuccessAndInvalidUuid() throws Exception {
        UUID postId = UUID.randomUUID();

        mockMvc.perform(delete("/posts/save-post/{postId}", postId))
                .andExpect(status().isUnauthorized());

        authenticateAs("reader_dev");
        PostResponseDto dto = PostResponseDto.builder().id(postId).isSaved(false).build();
        when(postService.unsavePost(postId, "reader_dev")).thenReturn(dto);

        mockMvc.perform(delete("/posts/save-post/{postId}", postId)
                        .principal(currentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Post removed from saved"))
                .andExpect(jsonPath("$.data.saved").value(false));

        mockMvc.perform(delete("/posts/save-post/{postId}", "bad-id")
                        .principal(currentAuth))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /posts/saved should require auth and return authenticated user's saved posts")
    void getSavedPosts_AuthAndSuccess() throws Exception {
        mockMvc.perform(get("/posts/saved"))
                .andExpect(status().isUnauthorized());

        authenticateAs("reader_dev");
        PostResponseDto dto = PostResponseDto.builder().id(UUID.randomUUID()).isSaved(true).build();
        PagedResponse<PostResponseDto> paged = PagedResponse.<PostResponseDto>builder()
                .content(List.of(dto))
                .pageNumber(0)
                .pageSize(10)
                .totalElements(1)
                .totalPages(1)
                .isLastPage(true)
                .build();
        when(postService.getSavedPosts("reader_dev", 0, 10)).thenReturn(paged);

        mockMvc.perform(get("/posts/saved")
                        .param("page", "0")
                        .param("size", "10")
                        .principal(currentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Saved posts fetched"))
                .andExpect(jsonPath("$.data.content[0].saved").value(true));
    }
}
