package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.dto.ChangePasswordRequestDto;
import com.arjun.hotdrop_backend.dto.SetPasswordRequestDto;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.AuthService;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AuthService authService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthController authController;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        ErrorMapper errorMapper = new ErrorMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(errorMapper))
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String username) {
        UserDetails userDetails = new User(username, "password", Collections.emptyList());
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    @DisplayName("POST /auth/set-password should return 200 when authenticated and input valid")
    void testSetPassword_Success() throws Exception {
        authenticateAs("johndoe");

        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("Secret123")
                .confirmPassword("Secret123")
                .build();

        doNothing().when(authService).setPassword(eq("johndoe"), any(SetPasswordRequestDto.class));

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password set successfully."));

        verify(authService).setPassword(eq("johndoe"), any(SetPasswordRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/set-password should return 401 when unauthenticated")
    void testSetPassword_Unauthenticated() throws Exception {
        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("Secret123")
                .confirmPassword("Secret123")
                .build();

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/set-password should return 400 when validation fails (short password)")
    void testSetPassword_ValidationFailure() throws Exception {
        authenticateAs("johndoe");

        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("123")
                .confirmPassword("123")
                .build();

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/change-password should return 200 when authenticated and valid")
    void testChangePassword_Success() throws Exception {
        authenticateAs("johndoe");

        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("OldPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        doNothing().when(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password changed successfully."));

        verify(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/change-password should return 401 when unauthenticated")
    void testChangePassword_Unauthenticated() throws Exception {
        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("OldPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/change-password should return 401 when current password is wrong")
    void testChangePassword_BadCredentials() throws Exception {
        authenticateAs("johndoe");

        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("WrongPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        doThrow(new BadCredentialsException("Current password is incorrect."))
                .when(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verify(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));
    }
}
