package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.config.SecurityConfig;
import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.security.oauth2.CustomOAuth2UserService;
import com.arjun.hotdrop_backend.security.oauth2.CustomOidcUserService;
import com.arjun.hotdrop_backend.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository;
import com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationFailureHandler;
import com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationSuccessHandler;
import com.arjun.hotdrop_backend.service.AdminService;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminController.class)
@Import({SecurityConfig.class, ErrorMapper.class})
class AdminSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminService adminService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    @MockitoBean
    private CustomOidcUserService customOidcUserService;

    @MockitoBean
    private OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler;

    @MockitoBean
    private OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler;

    @MockitoBean
    private CookieProperties cookieProperties;

    @MockitoBean
    private HttpCookieOAuth2AuthorizationRequestRepository cookieAuthorizationRequestRepository;

    @Test
    @DisplayName("GET /admin/get-all-users should return 401 when unauthenticated")
    void getAllUsers_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/admin/get-all-users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(adminService);
    }

    @Test
    @WithMockUser(username = "normal_user", roles = "USER")
    @DisplayName("GET /admin/get-all-users should return 403 when authenticated as USER")
    void getAllUsers_UserRole_Returns403() throws Exception {
        mockMvc.perform(get("/admin/get-all-users"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(adminService);
    }

    @Test
    @WithMockUser(username = "admin_user", roles = "ADMIN")
    @DisplayName("GET /admin/get-all-users should return 200 when authenticated as ADMIN")
    void getAllUsers_AdminRole_Returns200() throws Exception {
        PagedResponse<AdminUserDto> page = PagedResponse.<AdminUserDto>builder()
                .content(List.of(AdminUserDto.builder().hotdropId("dev_one").location("Bengaluru, India").build()))
                .pageNumber(0)
                .pageSize(20)
                .totalElements(1)
                .totalPages(1)
                .isLastPage(true)
                .build();

        when(adminService.getAllUsers(any(AdminUserQueryDto.class))).thenReturn(page);

        mockMvc.perform(get("/admin/get-all-users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.content[0].hotdropId").value("dev_one"))
                .andExpect(jsonPath("$.data.content[0].location").value("Bengaluru, India"));

        verify(adminService).getAllUsers(any(AdminUserQueryDto.class));
    }

    @Test
    @DisplayName("GET /admin/users/stats should return 401 when unauthenticated")
    void getUserStats_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/admin/users/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(adminService);
    }

    @Test
    @WithMockUser(username = "normal_user", roles = "USER")
    @DisplayName("GET /admin/users/stats should return 403 when authenticated as USER")
    void getUserStats_UserRole_Returns403() throws Exception {
        mockMvc.perform(get("/admin/users/stats"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(adminService);
    }

    @Test
    @WithMockUser(username = "admin_user", roles = "ADMIN")
    @DisplayName("GET /admin/users/stats should return 200 when authenticated as ADMIN")
    void getUserStats_AdminRole_Returns200() throws Exception {
        when(adminService.getUserStats()).thenReturn(AdminUserStatsDto.builder()
                .totalUsers(10)
                .activeUsers(9)
                .bannedUsers(1)
                .adminUsers(1)
                .emailVerifiedUsers(8)
                .neverLoggedInUsers(2)
                .build());

        mockMvc.perform(get("/admin/users/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.totalUsers").value(10));

        verify(adminService).getUserStats();
    }

    @Test
    @DisplayName("GET /admin/get-all-users?banned=true should return 401 when unauthenticated")
    void getAllUsersBannedFilter_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/admin/get-all-users").param("banned", "true"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(adminService);
    }

    @Test
    @WithMockUser(username = "normal_user", roles = "USER")
    @DisplayName("GET /admin/get-all-users?banned=true should return 403 when authenticated as USER")
    void getAllUsersBannedFilter_UserRole_Returns403() throws Exception {
        mockMvc.perform(get("/admin/get-all-users").param("banned", "true"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(adminService);
    }
}
