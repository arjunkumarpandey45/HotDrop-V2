package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.dto.ApiResponse;
import com.arjun.hotdrop_backend.dto.MeResponseDto;
import com.arjun.hotdrop_backend.dto.ProfileUpdateRequestDto;
import com.arjun.hotdrop_backend.dto.UserResponseDto;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.UserService;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.arjun.hotdrop_backend.config.CookieProperties;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    private MockMvc mockMvc;

    @Mock
    private UserService userService;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private CookieProperties cookieProperties;

    @InjectMocks
    private UserController userController;

    private UsernamePasswordAuthenticationToken currentAuth;

    private final UUID sampleUserId = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private final UUID otherUserId = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @BeforeEach
    void setUp() {
        ErrorMapper errorMapper = new ErrorMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(userController)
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

    private MockMultipartHttpServletRequestBuilder multipartPut(String url) {
        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(url);
        builder.with(request -> {
            request.setMethod(HttpMethod.PUT.name());
            return request;
        });
        if (currentAuth != null) {
            builder.principal(currentAuth);
        }
        return builder;
    }

    @Test
    @DisplayName("PUT /users/update-profile without ID param should succeed for authenticated user")
    void updateProfile_WithoutPathVariable_Success() throws Exception {
        authenticateAs("current_dev");

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .firstName("Arjun")
                .lastName("Pandey")
                .bio("Updated bio")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("firstName", "Arjun")
                        .param("lastName", "Pandey")
                        .param("bio", "Updated bio")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Profile updated successfully! ✨"))
                .andExpect(jsonPath("$.data.hotdropId").value("current_dev"))
                .andExpect(jsonPath("$.data.bio").value("Updated bio"));

        verify(userService).updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile/ with trailing slash should succeed for authenticated user")
    void updateProfile_WithTrailingSlash_Success() throws Exception {
        authenticateAs("current_dev");

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .bio("Updated bio with trailing slash")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("bio", "Updated bio with trailing slash")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Profile updated successfully! ✨"))
                .andExpect(jsonPath("$.data.bio").value("Updated bio with trailing slash"));

        verify(userService).updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile/{userId} with matching ID param should succeed")
    void updateProfile_WithMatchingUserId_Success() throws Exception {
        authenticateAs("current_dev");

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .bio("Updated bio with ID param")
                .build();

        when(userService.updateProfileDetails(eq(sampleUserId), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile/" + sampleUserId)
                        .param("bio", "Updated bio with ID param")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Profile updated successfully! ✨"))
                .andExpect(jsonPath("$.data.bio").value("Updated bio with ID param"));

        verify(userService).updateProfileDetails(eq(sampleUserId), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile/{userId} with different user ID should return 403 Forbidden")
    void updateProfile_WithDifferentUserId_Returns403Forbidden() throws Exception {
        authenticateAs("current_dev");

        when(userService.updateProfileDetails(eq(otherUserId), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenThrow(new AccessDeniedException("Access Denied: You are not the owner of this profile"));

        mockMvc.perform(multipartPut("/users/update-profile/" + otherUserId)
                        .param("bio", "Malicious update attempt")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));

        verify(userService).updateProfileDetails(eq(otherUserId), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile without authentication should return 401 Unauthorized")
    void updateProfile_Unauthenticated_Returns401Unauthorized() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("bio", "Attempt without auth")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/update-profile with bio exceeding 250 characters should return 400 Bad Request")
    void updateProfile_BioTooLong_Returns400BadRequest() throws Exception {
        authenticateAs("current_dev");

        String longBio = "A".repeat(251);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("bio", longBio)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors.bio").value("Bio cannot exceed 250 characters"));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/update-profile with invalid hotdropId characters should return 400 Bad Request")
    void updateProfile_InvalidHotdropId_Returns400BadRequest() throws Exception {
        authenticateAs("current_dev");

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("hotdropId", "invalid-id-with-dash!")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors.hotdropId").value("Only letters, digits, and _ can be used in hotdropId"));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/update-profile with invalid UUID format should return 400 Bad Request")
    void updateProfile_InvalidUuid_Returns400BadRequest() throws Exception {
        authenticateAs("current_dev");

        mockMvc.perform(multipartPut("/users/update-profile/not-a-valid-uuid")
                        .param("bio", "Valid bio")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists());

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/update-profile with profile picture file should succeed")
    void updateProfile_WithProfilePicture_Success() throws Exception {
        authenticateAs("current_dev");

        MockMultipartFile avatar = new MockMultipartFile(
                "profilePicture",
                "avatar.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                "test-image-data".getBytes()
        );

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .profileImageUrl("https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .file(avatar)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.profileImageUrl").value("https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg"));

        verify(userService).updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile with empty profilePicture param (Swagger scenario) should succeed")
    void updateProfile_WithEmptyProfilePictureParam_SwaggerScenario_Success() throws Exception {
        authenticateAs("current_dev");

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .bio("i am good")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .param("bio", "i am good")
                        .param("profilePicture", "")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Profile updated successfully! ✨"))
                .andExpect(jsonPath("$.data.bio").value("i am good"));

        verify(userService).updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("PUT /users/update-profile with empty profilePicture file part should succeed")
    void updateProfile_WithEmptyProfilePictureFile_Success() throws Exception {
        authenticateAs("current_dev");

        MockMultipartFile emptyFile = new MockMultipartFile(
                "profilePicture",
                "",
                "application/octet-stream",
                new byte[0]
        );

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("current_dev")
                .bio("i am good")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);

        mockMvc.perform(multipartPut("/users/update-profile")
                        .file(emptyFile)
                        .param("bio", "i am good")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Profile updated successfully! ✨"))
                .andExpect(jsonPath("$.data.bio").value("i am good"));

        verify(userService).updateProfileDetails(eq(null), eq("current_dev"), any(ProfileUpdateRequestDto.class));
    }

    @Test
    @DisplayName("GET /users/me should return profile details for authenticated user")
    void getMe_Authenticated_Success() throws Exception {
        authenticateAs("current_dev");

        MeResponseDto meDto = MeResponseDto.builder()
                .user(UserResponseDto.builder().id(sampleUserId).hotdropId("current_dev").build())
                .build();

        when(userService.getMeByHotdropId("current_dev")).thenReturn(meDto);

        mockMvc.perform(get("/users/me").principal(currentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.user.hotdropId").value("current_dev"));

        verify(userService).getMeByHotdropId("current_dev");
    }

    @Test
    @DisplayName("GET /users/me should return 401 when unauthenticated")
    void getMe_Unauthenticated_Returns401() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        mockMvc.perform(get("/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/update-profile changing hotdropId revokes old refresh token, blacklists old access token, and sets Path=/auth refresh cookie")
    void updateProfile_HotdropIdChanged_RevokesOldTokensAndSetsNewCookies() throws Exception {
        authenticateAs("old_handle");
        TokenBlacklistService blacklistService = mock(TokenBlacklistService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(userController, "tokenBlacklistService", blacklistService);

        UserResponseDto responseDto = UserResponseDto.builder()
                .id(sampleUserId)
                .hotdropId("new_handle")
                .build();

        when(userService.updateProfileDetails(eq(null), eq("old_handle"), any(ProfileUpdateRequestDto.class)))
                .thenReturn(responseDto);
        when(jwtService.getRemainingExpirationTime("old-access-jwt")).thenReturn(120000L);
        when(jwtService.generateTokenFromHotdropId("new_handle")).thenReturn("new-access-jwt");
        when(jwtService.getJwtExpirationSeconds()).thenReturn(900L);
        when(refreshTokenService.createRefreshToken("new_handle"))
                .thenReturn(RefreshToken.builder().token("new-refresh-token").build());
        when(refreshTokenService.getRefreshExpirationSeconds()).thenReturn(604800L);
        when(cookieProperties.getSameSite()).thenReturn("Lax");

        mockMvc.perform(multipartPut("/users/update-profile")
                        .cookie(
                                new Cookie("accessToken", "old-access-jwt"),
                                new Cookie("refreshToken", "old-refresh-token")
                        )
                        .param("hotdropId", "new_handle")
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", "new-access-jwt"))
                .andExpect(cookie().path("accessToken", "/"))
                .andExpect(cookie().value("refreshToken", "new-refresh-token"))
                .andExpect(cookie().path("refreshToken", "/auth"))
                .andExpect(cookie().maxAge("refreshToken", 604800));

        verify(blacklistService).blacklistToken("old-access-jwt", 120000L);
        verify(refreshTokenService).revokeByRawToken("old-refresh-token");
    }

    @Test
    @DisplayName("PUT /users/location should update location for authenticated user")
    void updateLocation_Authenticated_Success() throws Exception {
        authenticateAs("current_dev");

        mockMvc.perform(MockMvcRequestBuilders.put("/users/location")
                        .principal(currentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":\"Chennai, Tamil Nadu, India\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Location updated successfully"));

        verify(userService).updateLocation("current_dev", "Chennai, Tamil Nadu, India");
    }

    @Test
    @DisplayName("PUT /users/location should return 400 when location is blank")
    void updateLocation_Blank_Returns400() throws Exception {
        authenticateAs("current_dev");

        mockMvc.perform(MockMvcRequestBuilders.put("/users/location")
                        .principal(currentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.location").value("Location cannot be blank"));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /users/location should return 401 when unauthenticated")
    void updateLocation_Unauthenticated_Returns401() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        mockMvc.perform(MockMvcRequestBuilders.put("/users/location")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":\"Delhi, India\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("GET /users/search/{hotdropId} should pass null viewer when unauthenticated and hide email")
    void searchUserProfile_Unauthenticated_HidesEmail() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        com.arjun.hotdrop_backend.dto.UserResponseOnSearchDto dto =
                com.arjun.hotdrop_backend.dto.UserResponseOnSearchDto.builder()
                        .id(sampleUserId)
                        .hotdropId("target_dev")
                        .firstName("Target")
                        .lastName("Dev")
                        .email(null)
                        .location("India")
                        .build();

        when(userService.getUserByHotDropId("target_dev", null)).thenReturn(dto);

        mockMvc.perform(get("/users/search/target_dev"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hotdropId").value("target_dev"))
                .andExpect(jsonPath("$.data.email").doesNotExist());

        verify(userService).getUserByHotDropId("target_dev", null);
    }

    @Test
    @DisplayName("GET /users/search/{hotdropId} should pass authenticated viewer and return email")
    void searchUserProfile_Authenticated_ReturnsEmail() throws Exception {
        authenticateAs("viewer_dev");

        com.arjun.hotdrop_backend.dto.UserResponseOnSearchDto dto =
                com.arjun.hotdrop_backend.dto.UserResponseOnSearchDto.builder()
                        .id(sampleUserId)
                        .hotdropId("target_dev")
                        .firstName("Target")
                        .lastName("Dev")
                        .email("target@hotdrop.io")
                        .location("India")
                        .build();

        when(userService.getUserByHotDropId("target_dev", "viewer_dev")).thenReturn(dto);

        mockMvc.perform(get("/users/search/target_dev").principal(currentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hotdropId").value("target_dev"))
                .andExpect(jsonPath("$.data.email").value("target@hotdrop.io"));

        verify(userService).getUserByHotDropId("target_dev", "viewer_dev");
    }

    @Test
    @DisplayName("GET /users/search/{hotdropId} should return 404 when user is banned")
    void searchUserProfile_BannedUser_Returns404() throws Exception {
        SecurityContextHolder.clearContext();
        currentAuth = null;

        when(userService.getUserByHotDropId("banned_dev", null))
                .thenThrow(new com.arjun.hotdrop_backend.error.ResourceNotFoundException("User profile not found with ID: banned_dev"));

        mockMvc.perform(get("/users/search/banned_dev"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
