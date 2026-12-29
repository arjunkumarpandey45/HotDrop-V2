package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.AdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AdminService adminService;

    @InjectMocks
    private AdminController adminController;

    private UsernamePasswordAuthenticationToken adminAuth;

    @BeforeEach
    void setUp() {
        ErrorMapper errorMapper = new ErrorMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(adminController)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(errorMapper))
                .build();

        UserDetails adminDetails = new User(
                "admin_user",
                "password",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        adminAuth = new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(adminAuth);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("GET /admin/get-all-users should use defaults page=0, size=20, CREATED_AT DESC")
    void getAllUsers_DefaultPagination_Success() throws Exception {
        UUID userId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        AdminUserDto dto = AdminUserDto.builder()
                .id(userId)
                .firstName("Arjun")
                .lastName("Pandey")
                .hotdropId("arjun_dev")
                .email("arjun@hotdrop.io")
                .profileImageUrl("https://res.cloudinary.com/demo/avatar.jpg")
                .location("Mumbai, Maharashtra, India")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .banned(false)
                .roles(Set.of("USER"))
                .postCount(5)
                .followerCount(10)
                .followingCount(3)
                .build();

        PagedResponse<AdminUserDto> page = PagedResponse.<AdminUserDto>builder()
                .content(List.of(dto))
                .pageNumber(0)
                .pageSize(20)
                .totalElements(1)
                .totalPages(1)
                .isLastPage(true)
                .build();

        when(adminService.getAllUsers(any(AdminUserQueryDto.class))).thenReturn(page);

        mockMvc.perform(get("/admin/get-all-users").principal(adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Users fetched successfully"))
                .andExpect(jsonPath("$.data.pageNumber").value(0))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.isLastPage").value(true))
                .andExpect(jsonPath("$.data.content[0].hotdropId").value("arjun_dev"))
                .andExpect(jsonPath("$.data.content[0].password").doesNotExist());

        ArgumentCaptor<AdminUserQueryDto> captor = ArgumentCaptor.forClass(AdminUserQueryDto.class);
        verify(adminService).getAllUsers(captor.capture());
        assertThat(captor.getValue().getPage()).isEqualTo(0);
        assertThat(captor.getValue().getSize()).isEqualTo(20);
        assertThat(captor.getValue().getSortBy()).isEqualTo(AdminUserSortBy.CREATED_AT);
        assertThat(captor.getValue().getSortDir()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    @DisplayName("GET /admin/get-all-users should forward search, sort, filters, date ranges, and pagination")
    void getAllUsers_FullQueryParams_Forwarded() throws Exception {
        PagedResponse<AdminUserDto> emptyPage = PagedResponse.<AdminUserDto>builder()
                .content(List.of())
                .pageNumber(2)
                .pageSize(50)
                .totalElements(100)
                .totalPages(2)
                .isLastPage(true)
                .build();

        when(adminService.getAllUsers(any(AdminUserQueryDto.class))).thenReturn(emptyPage);

        mockMvc.perform(get("/admin/get-all-users")
                        .param("page", "2")
                        .param("size", "50")
                        .param("sortBy", "FOLLOWER_COUNT")
                        .param("sortDir", "ASC")
                        .param("search", "arjun")
                        .param("role", "admin")
                        .param("banned", "false")
                        .param("emailVerified", "true")
                        .param("authProvider", "github")
                        .param("location", "India")
                        .param("registeredFrom", "2026-01-01")
                        .param("registeredTo", "2026-12-31")
                        .param("lastLoginFrom", "2026-06-01")
                        .param("lastLoginTo", "2026-06-30")
                        .param("neverLoggedIn", "false")
                        .principal(adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNumber").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(50));

        ArgumentCaptor<AdminUserQueryDto> captor = ArgumentCaptor.forClass(AdminUserQueryDto.class);
        verify(adminService).getAllUsers(captor.capture());
        AdminUserQueryDto q = captor.getValue();
        assertThat(q.getSortBy()).isEqualTo(AdminUserSortBy.FOLLOWER_COUNT);
        assertThat(q.getSortDir()).isEqualTo(Sort.Direction.ASC);
        assertThat(q.getSearch()).isEqualTo("arjun");
        assertThat(q.getRole()).isEqualTo(RoleType.ADMIN);
        assertThat(q.getBanned()).isFalse();
        assertThat(q.getEmailVerified()).isTrue();
        assertThat(q.getAuthProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(q.getLocation()).isEqualTo("India");
        assertThat(q.getRegisteredFrom()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(q.getRegisteredTo()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(q.getLastLoginFrom()).isEqualTo(LocalDate.of(2026, 6, 1));
        assertThat(q.getLastLoginTo()).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(q.getNeverLoggedIn()).isFalse();
    }

    @Test
    @DisplayName("GET /admin/get-all-users should return 400 for invalid sortBy, sortDir, role, or authProvider")
    void getAllUsers_InvalidEnumParams_Returns400() throws Exception {
        mockMvc.perform(get("/admin/get-all-users").param("sortBy", "DROP_TABLE").principal(adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/admin/get-all-users").param("sortDir", "SIDEWAYS").principal(adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/admin/get-all-users").param("role", "SUPERADMIN").principal(adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/admin/get-all-users").param("authProvider", "FACEBOOK").principal(adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(adminService);
    }

    @Test
    @DisplayName("GET /admin/get-all-users should return 400 when service rejects invalid page parameters")
    void getAllUsers_InvalidPage_Returns400() throws Exception {
        when(adminService.getAllUsers(any(AdminUserQueryDto.class)))
                .thenThrow(new IllegalArgumentException("Page index must not be negative"));

        mockMvc.perform(get("/admin/get-all-users")
                        .param("page", "-1")
                        .param("size", "20")
                        .principal(adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Page index must not be negative"));
    }

    @Test
    @DisplayName("GET /admin/users/stats should return platform user statistics")
    void getUserStats_Success() throws Exception {
        AdminUserStatsDto stats = AdminUserStatsDto.builder()
                .totalUsers(100)
                .activeUsers(94)
                .bannedUsers(6)
                .adminUsers(2)
                .emailVerifiedUsers(88)
                .neverLoggedInUsers(11)
                .build();
        when(adminService.getUserStats()).thenReturn(stats);

        mockMvc.perform(get("/admin/users/stats").principal(adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data.totalUsers").value(100))
                .andExpect(jsonPath("$.data.activeUsers").value(94))
                .andExpect(jsonPath("$.data.bannedUsers").value(6))
                .andExpect(jsonPath("$.data.adminUsers").value(2))
                .andExpect(jsonPath("$.data.emailVerifiedUsers").value(88))
                .andExpect(jsonPath("$.data.neverLoggedInUsers").value(11));

        verify(adminService).getUserStats();
    }

    @Test
    @DisplayName("GET /admin/get-all-users should forward banned=true, banned=false, and reject invalid banned value")
    void getAllUsers_BanStatusParam_Handled() throws Exception {
        PagedResponse<AdminUserDto> emptyPage = PagedResponse.<AdminUserDto>builder()
                .content(List.of())
                .pageNumber(0)
                .pageSize(20)
                .totalElements(0)
                .totalPages(0)
                .isLastPage(true)
                .build();
        when(adminService.getAllUsers(any(AdminUserQueryDto.class))).thenReturn(emptyPage);

        mockMvc.perform(get("/admin/get-all-users")
                        .param("banned", "true")
                        .param("page", "0")
                        .param("size", "10")
                        .param("search", "dev")
                        .param("sortBy", "EMAIL")
                        .param("sortDir", "ASC")
                        .principal(adminAuth))
                .andExpect(status().isOk());

        mockMvc.perform(get("/admin/get-all-users")
                        .param("banned", "false")
                        .principal(adminAuth))
                .andExpect(status().isOk());

        mockMvc.perform(get("/admin/get-all-users")
                        .param("banned", "maybe")
                        .principal(adminAuth))
                .andExpect(status().isBadRequest());

        ArgumentCaptor<AdminUserQueryDto> captor = ArgumentCaptor.forClass(AdminUserQueryDto.class);
        verify(adminService, org.mockito.Mockito.times(2)).getAllUsers(captor.capture());
        assertThat(captor.getAllValues().get(0).getBanned()).isTrue();
        assertThat(captor.getAllValues().get(0).getSearch()).isEqualTo("dev");
        assertThat(captor.getAllValues().get(0).getSortBy()).isEqualTo(AdminUserSortBy.EMAIL);
        assertThat(captor.getAllValues().get(1).getBanned()).isFalse();
    }
}
