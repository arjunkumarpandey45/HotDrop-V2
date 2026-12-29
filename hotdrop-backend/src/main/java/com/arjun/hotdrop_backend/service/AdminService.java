package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;

public interface AdminService {
    PagedResponse<AdminUserDto> getAllUsers(int page, int size);

    PagedResponse<AdminUserDto> getAllUsers(AdminUserQueryDto query);

    AdminUserStatsDto getUserStats();
}
