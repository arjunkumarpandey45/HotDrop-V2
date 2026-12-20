package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.dto.LinkVerificationResponseDto;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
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
}
