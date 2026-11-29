package com.arjun.hotdrop_backend.service.impl;


import com.arjun.hotdrop_backend.dto.DeveloperDashboardStatsDto;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.mapper.DeveloperDashboardMapper;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.DeveloperDashboardService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeveloperDashboardServiceImpl implements DeveloperDashboardService {

    private final PostRepo postRepository;
    private final UserRepo userRepository;
    private final DeveloperDashboardMapper developerDashboardMapper;

    @Transactional(readOnly = true)
    public DeveloperDashboardStatsDto getUserDashboardStats(String hotdropId) {
        log.info("Calculating dashboard stats for user: {}", MaskUtils.maskIdentifier(hotdropId));

        User user = userRepository.findByHotdropId(hotdropId).orElseThrow(() -> new UsernameNotFoundException("User not found: " + hotdropId));
        if (user.isBanned()) {
            log.warn("Dashboard stats blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }
        UUID userId = user.getId();




        PostRepo.PostStatsProjection stats = postRepository.getStatsByUserId(userId);

        long total = stats.getTotalDrops();
        long live = stats.getLiveDrops();
        long dead = stats.getDeadDrops();
        long totalLikes = stats.getTotalLikes();
        long totalComments=stats.getTotalComments();

        double healthPercentage = total > 0
                ? Math.round(((double) live / total) * 1000.0) / 10.0
                : 0.0;


        List<Object[]> techRows = postRepository.getTopTechStacksByUserId(userId);
        Map<String, Long> topTech = new LinkedHashMap<>();
        for (Object[] row : techRows) {
            String techName = (String) row[0];
            Long count = ((Number) row[1]).longValue();
            topTech.put(techName, count);
        }

        return developerDashboardMapper.toStatsDto(total, live, dead, healthPercentage, totalLikes, totalComments, topTech);
    }
}
