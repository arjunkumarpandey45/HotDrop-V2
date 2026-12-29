package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.service.UserService;
import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.arjun.hotdrop_backend.utils.CookieUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.arjun.hotdrop_backend.utils.ResponseHandler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.beans.PropertyEditorSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@Tag(name = "User Management", description = "Endpoints for user profile, followings, and settings")
public class UserController {
   private final UserService userService;
   private final JwtService jwtService;
   private final RefreshTokenService refreshTokenService;
   private final CookieProperties cookieProperties;
   @Autowired(required = false)
   private TokenBlacklistService tokenBlacklistService;

   @InitBinder
   public void initBinder(WebDataBinder binder) {
      binder.registerCustomEditor(MultipartFile.class, new PropertyEditorSupport() {
         @Override
         public void setAsText(String text) {
            setValue(null);
         }
      });
   }

   @RateLimited(capacity = 30, refillTokens = 30, refillDurationSeconds = 60)
   @GetMapping("/search/{hotdropId}")
   @Operation(summary = "Search user profile by HotDrop ID")
   public ResponseEntity<ApiResponse<UserResponseOnSearchDto>> searchUserProfile(
           @PathVariable String hotdropId,
           @AuthenticationPrincipal UserDetails userDetails) {
      String currentLoggedInHotdropId = (userDetails != null) ? userDetails.getUsername() : null;
      log.info("Looking for user profile: {} (viewed by {})", MaskUtils.maskIdentifier(hotdropId), MaskUtils.maskIdentifier(currentLoggedInHotdropId));

      UserResponseOnSearchDto searchDto = userService.getUserByHotDropId(hotdropId, currentLoggedInHotdropId);
      log.info("Found profile for user: {}", MaskUtils.maskIdentifier(hotdropId));

      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              "User profile fetched successfully",
              searchDto
      );
   }

   @PostMapping("/follow")
   @RateLimited(capacity = 20, refillTokens = 20, refillDurationSeconds = 60)
   @Operation(summary = "Toggle follow/unfollow for a user")
   public ResponseEntity<ApiResponse<FollowResponseDto>> toggleFollow(
           @RequestBody Map<String, String> requestBody,
           @AuthenticationPrincipal UserDetails userDetails) {

      String currentHotdropId = userDetails.getUsername();
      UUID userIdToFollow = UUID.fromString(requestBody.get("userIdToFollow"));
      log.info("User {} wants to follow or unfollow user ID: {}", MaskUtils.maskIdentifier(currentHotdropId), userIdToFollow);

      FollowResponseDto responseDto = userService.toggleFollowUser(userIdToFollow, currentHotdropId);

      String dynamicMessage = responseDto.isFollowing()
              ? "Successfully followed @" + responseDto.getHotdropId()
              : "Successfully unfollowed @" + responseDto.getHotdropId();

      log.info("User {} {} @{}", MaskUtils.maskIdentifier(currentHotdropId), responseDto.isFollowing() ? "followed" : "unfollowed", MaskUtils.maskIdentifier(responseDto.getHotdropId()));

      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              dynamicMessage,
              responseDto
      );
   }

   @GetMapping("/{userId}/get-all-followers")
   @Operation(summary = "Get paginated followers for a user")
   public ResponseEntity<ApiResponse<PagedResponse<FollowerUserDto>>> getFollowers(
           @PathVariable UUID userId,
           @RequestParam(defaultValue = "0") int page,
           @RequestParam(defaultValue = "10") int size,
           @AuthenticationPrincipal UserDetails userDetails) {

      String currentHotdropId = (userDetails != null) ? userDetails.getUsername() : null;
      log.info("Getting followers for user ID: {}, page: {}, size: {} (viewed by {})", userId, page, size, MaskUtils.maskIdentifier(currentHotdropId));

      PagedResponse<FollowerUserDto> followers = userService.getUserFollowers(userId, currentHotdropId, page, size);
      log.info("Loaded {} followers for user ID: {}", followers.getContent().size(), userId);

      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              "Followers fetched successfully",
              followers
      );
   }

   @Operation(
           summary = "Update current user profile",
           description = "Updates the authenticated user's profile details. Bio and other text updates do not require uploading a profile picture."
   )
   @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 60)
   @PutMapping(
           value = {"/update-profile"},
           consumes = MediaType.MULTIPART_FORM_DATA_VALUE
   )
   public ResponseEntity<ApiResponse<UserResponseDto>> updateCurrentUserProfile(
           @Valid @ModelAttribute ProfileUpdateRequestDto requestDto,
           @AuthenticationPrincipal UserDetails userDetails,
           HttpServletRequest request) {
      return processProfileUpdate(null, requestDto, userDetails, request);
   }

   @Operation(
           summary = "Update profile by user ID",
           description = "Updates user profile by ID. The provided ID must match the authenticated user's ID."
   )
   @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 60)
   @PutMapping(
           value = "/update-profile/{userIdFromParams}",
           consumes = MediaType.MULTIPART_FORM_DATA_VALUE
   )
   public ResponseEntity<ApiResponse<UserResponseDto>> updateProfileWithId(
           @Parameter(description = "User ID (must match the authenticated user)", required = true)
           @PathVariable UUID userIdFromParams,
           @Valid @ModelAttribute ProfileUpdateRequestDto requestDto,
           @AuthenticationPrincipal UserDetails userDetails,
           HttpServletRequest request) {
      return processProfileUpdate(userIdFromParams, requestDto, userDetails, request);
   }

   private ResponseEntity<ApiResponse<UserResponseDto>> processProfileUpdate(
            UUID userIdFromParams,
            ProfileUpdateRequestDto requestDto,
            UserDetails userDetails,
            HttpServletRequest request) {
       if (userDetails == null) {
          log.warn("Cannot update profile: user is not authenticated or token missing.");
          return ResponseHandler.generateResponse(HttpStatus.UNAUTHORIZED, "User session not found or token missing", null);
       }

       String currentHotdropId = userDetails.getUsername();
       log.info("Updating profile for user ID: {} by: {}", userIdFromParams, MaskUtils.maskIdentifier(currentHotdropId));

       UserResponseDto updatedProfile = userService.updateProfileDetails(
               userIdFromParams,
               currentHotdropId,
               requestDto
       );
       log.info("Updated profile for user: {}", MaskUtils.maskIdentifier(currentHotdropId));

       String newHotdropId = updatedProfile != null ? updatedProfile.getHotdropId() : null;
       boolean hotdropIdChanged = (newHotdropId != null && !newHotdropId.equalsIgnoreCase(currentHotdropId));

       var responseBuilder = ResponseEntity.ok();

       if (hotdropIdChanged && jwtService != null && refreshTokenService != null && cookieProperties != null) {
          log.info("Hotdrop ID changed from {} to {}. Rotating tokens.",
                  MaskUtils.maskIdentifier(currentHotdropId), MaskUtils.maskIdentifier(newHotdropId));

          try {
             String oldAccessToken = CookieUtils.extractAccessToken(request, null, null);
             if (oldAccessToken != null && !oldAccessToken.isBlank() && tokenBlacklistService != null) {
                long remainingTtl = jwtService.getRemainingExpirationTime(oldAccessToken);
                if (remainingTtl > 0) {
                   tokenBlacklistService.blacklistToken(oldAccessToken, remainingTtl);
                }
             }
             String oldRefreshToken = CookieUtils.extractCookie(request, CookieUtils.REFRESH_TOKEN_COOKIE);
             if (oldRefreshToken != null && !oldRefreshToken.isBlank()) {
                refreshTokenService.revokeByRawToken(oldRefreshToken);
             }

             String newAccessToken = jwtService.generateTokenFromHotdropId(newHotdropId);
             RefreshToken newRefreshToken = refreshTokenService.createRefreshToken(newHotdropId);
             boolean secure = CookieUtils.resolveIsSecure(cookieProperties, request);

             ResponseCookie newAccessCookie = CookieUtils.buildAccessTokenCookie(
                     newAccessToken, jwtService.getJwtExpirationSeconds(), secure, cookieProperties);

             ResponseCookie newRefreshCookie = CookieUtils.buildRefreshTokenCookie(
                     newRefreshToken.getToken(), refreshTokenService.getRefreshExpirationSeconds(), secure, cookieProperties);

             responseBuilder.header(HttpHeaders.SET_COOKIE, newAccessCookie.toString());
             responseBuilder.header(HttpHeaders.SET_COOKIE, newRefreshCookie.toString());
          } catch (Exception e) {
             log.error("Failed to issue new cookies after ID change: {}", e.getMessage(), e);
          }
       }

       ApiResponse<UserResponseDto> responseBody = ApiResponse.<UserResponseDto>builder()
               .statusCode(HttpStatus.OK.value())
               .message("Profile updated successfully! ✨")
               .data(updatedProfile)
               .build();

       return responseBuilder.body(responseBody);
    }

   @GetMapping("/me")
   @Operation(summary = "Get current authenticated user profile")
   public ResponseEntity<ApiResponse<MeResponseDto>> getMe(Authentication authentication) {
      if (authentication == null || !authentication.isAuthenticated()) {
         log.warn("Cannot load profile: user is not logged in or token missing.");
         return ResponseHandler.generateResponse(HttpStatus.UNAUTHORIZED, "User session not found or token missing", null);
      }

      String hotdropId = authentication.getName();
      log.info("Getting profile details for: {}", MaskUtils.maskIdentifier(hotdropId));

      MeResponseDto response = userService.getMeByHotdropId(hotdropId);
      log.info("Loaded profile details for: {}", MaskUtils.maskIdentifier(hotdropId));

      return ResponseHandler.generateResponse(HttpStatus.OK, "User found successfully", response);
   }

   @GetMapping("/{userId}/get-all-following")
   @Operation(summary = "Get paginated following list for a user")
   public ResponseEntity<ApiResponse<PagedResponse<FollowerUserDto>>> getFollowing(
           @PathVariable UUID userId,
           @AuthenticationPrincipal UserDetails userDetails,
           @RequestParam(defaultValue = "0") int page,
           @RequestParam(defaultValue = "10") int size) {
      String currentHotdropId = userDetails != null ? userDetails.getUsername() : null;
      log.info("Getting following list for user ID: {}, viewer: {}, page: {}, size: {}", userId, currentHotdropId, page, size);
      PagedResponse<FollowerUserDto> followingList = userService.getFollowingList(userId, currentHotdropId, page, size);
      log.info("Loaded {} users followed by user ID: {}", followingList.getContent().size(), userId);
      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              "Following list fetched successfully",
              followingList
      );
   }

   @RateLimited(capacity = 45, refillTokens = 45, refillDurationSeconds = 60)
   @GetMapping("/suggestions/{query}")
   @Operation(summary = "Search user suggestions")
   public ResponseEntity<ApiResponse<List<PostResponseDto.UserSummaryDto>>> searchUsersSuggestions(@PathVariable String query) {
      log.info("Searching users matching: '{}'", query);
      List<PostResponseDto.UserSummaryDto> suggestions = userService.searchTop5Users(query);
      log.info("Found {} matching users for: '{}'", suggestions.size(), query);

      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              "User search suggestions fetched successfully",
              suggestions
      );
   }

   @PutMapping("/location")
   @RateLimited(capacity = 10, refillTokens = 10, refillDurationSeconds = 60)
   @Operation(summary = "Update current authenticated user's browser location")
   public ResponseEntity<ApiResponse<Void>> updateLocation(
           @Valid @RequestBody LocationUpdateRequestDto requestDto,
           @AuthenticationPrincipal UserDetails userDetails) {
      if (userDetails == null) {
         return ResponseHandler.generateResponse(HttpStatus.UNAUTHORIZED, "User session not found or token missing", null);
      }

      String currentHotdropId = userDetails.getUsername();
      userService.updateLocation(currentHotdropId, requestDto.getLocation());

      return ResponseHandler.generateResponse(
              HttpStatus.OK,
              "Location updated successfully",
              null
      );
   }
}
