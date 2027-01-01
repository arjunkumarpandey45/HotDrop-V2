package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.entity.*;
import com.arjun.hotdrop_backend.enums.NotificationType;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.ExternalServiceException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.mapper.CommentMapper;
import com.arjun.hotdrop_backend.mapper.PostMapper;
import com.arjun.hotdrop_backend.repository.*;
import com.arjun.hotdrop_backend.service.impl.PostServiceImpl;
import com.arjun.hotdrop_backend.utils.RedisEvictionHelper;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import com.arjun.hotdrop_backend.security.ssrf.LinkCheckResult;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpService;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.time.Duration;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PostServiceImplTest {

    @Mock
    private LikeRepo likeRepo;
    @Mock
    private SavedPostRepo savedPostRepo;
    @Mock
    private UserRepo userRepo;
    @Mock
    private PostRepo postRepo;
    @Mock
    private CloudinaryService cloudinaryService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private TechStackDetectorService techStackDetectorService;
    @Mock
    private UserAgentProvider userAgentProvider;
    @Mock
    private CommentRepo commentRepo;
    @Mock
    private PostAsyncService postAsyncService;
    @Mock
    private PostMapper postMapper;
    @Mock
    private CommentMapper commentMapper;
    @Mock
    private UserImageHistoryRepo userImageHistoryRepo;
    @Mock
    private RedisEvictionHelper redisEvictionHelper;
    @Mock
    private SafeOutboundHttpService safeOutboundHttpService;
    @Mock
    private UrlSecurityValidator urlSecurityValidator;
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private PostServiceImpl postService;

    private User postOwner;
    private User regularUser;
    private Post samplePost;
    private UUID samplePostId;

    @BeforeEach
    void setUp() {
        samplePostId = UUID.randomUUID();

        postOwner = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("owner_dev")
                .email("owner@hotdrop.io")
                .build();

        regularUser = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("regular_dev")
                .email("regular@hotdrop.io")
                .build();

        samplePost = Post.builder()
                .id(samplePostId)
                .title("Awesome Project")
                .description("A cool project description")
                .projectUrl("https://coolproject.com")
                .shareUrl("awesome-project-12345")
                .likeCount(5)
                .commentCount(2)
                .tags(new ArrayList<>(List.of("react", "springboot")))
                .user(postOwner)
                .images(new ArrayList<>())
                .build();

        lenient().when(urlSecurityValidator.validate(anyString()))
                .thenReturn(UrlValidationResult.valid(URI.create("https://coolproject.com"), List.of()));
    }

    @Nested
    @DisplayName("verifyProjectLink Tests")
    class VerifyProjectLinkTests {

        @Test
        @DisplayName("Should reject null or blank hotdropId without calling HTTP client or Redis")
        void verifyProjectLink_NullOrBlankHotdropId_ThrowsException() {
            assertThatThrownBy(() -> postService.verifyProjectLink("https://coolproject.com", null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Authenticated user is required to verify a link.");

            assertThatThrownBy(() -> postService.verifyProjectLink("https://coolproject.com", "   "))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Authenticated user is required to verify a link.");

            verifyNoInteractions(urlSecurityValidator, safeOutboundHttpService, redisTemplate);
        }

        @Test
        @DisplayName("Should return invalid response when link is null or blank")
        void verifyProjectLink_NullOrBlank_ReturnsInvalid() {
            LinkVerificationResponseDto mockDto = new LinkVerificationResponseDto();
            when(postMapper.toLinkVerificationResponseDto(eq(false), isNull(), eq("URL cannot be empty!"), isNull()))
                    .thenReturn(mockDto);

            LinkVerificationResponseDto result = postService.verifyProjectLink(null, "owner_dev");

            assertThat(result).isNotNull();
            verify(postMapper).toLinkVerificationResponseDto(eq(false), isNull(), eq("URL cannot be empty!"), isNull());
            verifyNoInteractions(redisTemplate);
        }

        @Test
        @DisplayName("Should store LIVE in Redis with 10-minute TTL when link is live using normalized key")
        void verifyProjectLink_LiveLink_StoresInRedisWithTtl() {
            String inputUrl = "  CoolProject.com/  ";
            String normalizedUrl = "https://CoolProject.com";
            String expectedKey = "verified_link:owner_dev:https://coolproject.com";

            LinkVerificationResponseDto mockDto = new LinkVerificationResponseDto(
                    true, normalizedUrl, "Link is Live! 🔥 (Verified via HEAD)", List.of("react")
            );
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(urlSecurityValidator.validate(normalizedUrl))
                    .thenReturn(UrlValidationResult.valid(URI.create(normalizedUrl), List.of()));
            when(safeOutboundHttpService.checkLink(normalizedUrl))
                    .thenReturn(LinkCheckResult.live(false, 200, URI.create(normalizedUrl)));
            when(techStackDetectorService.detectTechStack(normalizedUrl)).thenReturn(Set.of("react"));
            when(postMapper.toLinkVerificationResponseDto(eq(true), eq(normalizedUrl), contains("Live!"), anyList()))
                    .thenReturn(mockDto);

            LinkVerificationResponseDto result = postService.verifyProjectLink(inputUrl, "Owner_Dev");

            assertThat(result).isNotNull();
            assertThat(result.isLive()).isTrue();
            verify(valueOperations).set(expectedKey, "LIVE", Duration.ofMinutes(10));
        }

        @Test
        @DisplayName("Should handle unreachable URL gracefully, return dead status, and not store in Redis")
        void verifyProjectLink_UnreachableHost_ReturnsDead() {
            LinkVerificationResponseDto mockDto = new LinkVerificationResponseDto();
            when(urlSecurityValidator.validate("https://unreachable-domain-12345.xyz"))
                    .thenReturn(UrlValidationResult.valid(URI.create("https://unreachable-domain-12345.xyz"), List.of()));
            when(safeOutboundHttpService.checkLink("https://unreachable-domain-12345.xyz"))
                    .thenReturn(LinkCheckResult.dead(0, null, "Unreachable"));
            when(postMapper.toLinkVerificationResponseDto(eq(false), eq("https://unreachable-domain-12345.xyz"), contains("dead"), anyList()))
                    .thenReturn(mockDto);

            LinkVerificationResponseDto result = postService.verifyProjectLink("https://unreachable-domain-12345.xyz", "owner_dev");

            assertThat(result).isNotNull();
            verify(postMapper).toLinkVerificationResponseDto(eq(false), eq("https://unreachable-domain-12345.xyz"), contains("dead"), anyList());
            verifyNoInteractions(redisTemplate);
        }

        @Test
        @DisplayName("Should reject prohibited URL without calling HTTP client or storing in Redis")
        void verifyProjectLink_ProhibitedUrl_ReturnsInvalidAndBlocksHttp() {
            LinkVerificationResponseDto mockDto = new LinkVerificationResponseDto();
            when(urlSecurityValidator.validate("http://127.0.0.1:8080"))
                    .thenReturn(UrlValidationResult.invalid("Loopback IP prohibited"));
            when(postMapper.toLinkVerificationResponseDto(eq(false), eq("http://127.0.0.1:8080"), contains("Destination is not permitted"), anyList()))
                    .thenReturn(mockDto);

            LinkVerificationResponseDto result = postService.verifyProjectLink("http://127.0.0.1:8080", "owner_dev");

            assertThat(result).isNotNull();
            verify(urlSecurityValidator).validate("http://127.0.0.1:8080");
            verifyNoInteractions(safeOutboundHttpService, redisTemplate);
        }
    }

    @Nested
    @DisplayName("createNewPost Tests")
    class CreateNewPostTests {

        @Test
        @DisplayName("Should throw IllegalArgumentException when files array is null or empty")
        void createNewPost_EmptyFiles_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Test Title");

            assertThatThrownBy(() -> postService.createNewPost(dto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("At least 1 image must be uploaded.");

            MultipartFile emptyFile = mock(MultipartFile.class);
            when(emptyFile.isEmpty()).thenReturn(true);
            MultipartFile[] files = new MultipartFile[]{emptyFile};

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("At least 1 image must be uploaded.");

            verifyNoInteractions(userRepo);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when user is not found")
        void createNewPost_UserNotFound_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Test Title");

            MultipartFile mockFile = mock(MultipartFile.class);
            when(mockFile.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{mockFile};

            when(userRepo.findByHotdropId("unknown_dev")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "unknown_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("User not found");

            verify(postRepo, never()).save(any(Post.class));
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when project URL is null or blank")
        void createNewPost_BlankProjectUrl_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Test Title");
            dto.setDescription("Test Description");
            dto.setProjectUrl("   ");

            MultipartFile mockFile = mock(MultipartFile.class);
            when(mockFile.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{mockFile};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Project URL is mandatory.");

            verifyNoInteractions(cloudinaryService, redisTemplate);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should reject unverified project URL without calling Cloudinary upload or postRepo.save")
        void createNewPost_UnverifiedProjectUrl_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Unverified App");
            dto.setDescription("Not yet verified");
            dto.setProjectUrl("https://unverified.com/");

            MultipartFile mockFile = mock(MultipartFile.class);
            when(mockFile.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{mockFile};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://unverified.com")).thenReturn(false);

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Please verify your project link before creating a post.");

            verifyNoInteractions(cloudinaryService);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should successfully upload image, persist normalized URL, and delete Redis key afterCommit")
        void createNewPost_Success() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("New App");
            dto.setDescription("Cool App");
            dto.setProjectUrl("newapp.com/");
            dto.setTags("React, TypeScript");

            MultipartFile mockFile = mock(MultipartFile.class);
            when(mockFile.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{mockFile};

            String expectedKey = "verified_link:owner_dev:https://newapp.com";
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey(expectedKey)).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(mockFile)).thenReturn(Map.of(
                    "url", "https://res.cloudinary.com/demo/image/upload/v1/new_post.jpg",
                    "publicId", "new_post_id"
            ));
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> {
                Post p = inv.getArgument(0);
                p.setId(UUID.randomUUID());
                return p;
            });

            PostResponseDto mockResponseDto = new PostResponseDto();
            when(postMapper.toResponseDto(any(Post.class), eq(false), eq(false), any())).thenReturn(mockResponseDto);

            TransactionSynchronizationManager.initSynchronization();
            try {
                PostResponseDto result = postService.createNewPost(dto, files, "owner_dev");

                assertThat(result).isNotNull();
                verify(cloudinaryService).uploadImageForPost(mockFile);
                verify(postRepo).save(argThat(p -> "https://newapp.com".equals(p.getProjectUrl())));
                verify(redisTemplate, never()).delete(anyString());

                List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
                assertThat(syncs).hasSize(1);
                syncs.forEach(TransactionSynchronization::afterCommit);

                verify(redisTemplate).delete(expectedKey);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when project URL is prohibited by SSRF validator")
        void createNewPost_ProhibitedProjectUrl_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Test Title");
            dto.setDescription("Test Description");
            dto.setProjectUrl("http://169.254.169.254/latest/meta-data/");

            MultipartFile mockFile = mock(MultipartFile.class);
            when(mockFile.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{mockFile};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(urlSecurityValidator.validate("http://169.254.169.254/latest/meta-data"))
                    .thenReturn(UrlValidationResult.invalid("Prohibited cloud metadata"));

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid or prohibited project URL");

            verifyNoInteractions(cloudinaryService, redisTemplate);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should successfully upload multiple images and attach all to post")
        void createNewPost_MultipleImages_Success() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Multi Image App");
            dto.setDescription("Cool App with multiple images");
            dto.setProjectUrl("https://multiapp.com");

            MultipartFile file1 = mock(MultipartFile.class);
            MultipartFile file2 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{file1, file2};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://multiapp.com")).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of("url", "https://cloud.com/img1.jpg", "publicId", "pub_1"));
            when(cloudinaryService.uploadImageForPost(file2)).thenReturn(Map.of("url", "https://cloud.com/img2.jpg", "publicId", "pub_2"));

            when(postRepo.save(any(Post.class))).thenAnswer(inv -> {
                Post p = inv.getArgument(0);
                p.setId(UUID.randomUUID());
                return p;
            });
            when(postMapper.toResponseDto(any(Post.class), eq(false), eq(false), any())).thenReturn(new PostResponseDto());

            TransactionSynchronizationManager.initSynchronization();
            try {
                PostResponseDto result = postService.createNewPost(dto, files, "owner_dev");

                assertThat(result).isNotNull();
                verify(cloudinaryService).uploadImageForPost(file1);
                verify(cloudinaryService).uploadImageForPost(file2);
                verify(cloudinaryService, never()).deleteImage(anyString());
                verify(postRepo).save(argThat(p -> p.getImages() != null && p.getImages().size() == 2));
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("Should cleanup previously uploaded images when later image fails and abort post creation")
        void createNewPost_SecondImageUploadFails_CleansUpFirstImageAndAbortsSave() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Failing App");
            dto.setDescription("Will fail on second image");
            dto.setProjectUrl("https://failingapp.com");

            MultipartFile file1 = mock(MultipartFile.class);
            MultipartFile file2 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{file1, file2};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://failingapp.com")).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of("url", "https://cloud.com/img1.jpg", "publicId", "pub_1"));
            when(cloudinaryService.uploadImageForPost(file2)).thenThrow(new ExternalServiceException("Image upload service is temporarily unavailable."));
            when(cloudinaryService.deleteImage("pub_1")).thenReturn(true);

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(ExternalServiceException.class)
                    .hasMessageContaining("Image upload service is temporarily unavailable.");

            verify(cloudinaryService).uploadImageForPost(file1);
            verify(cloudinaryService).uploadImageForPost(file2);
            verify(cloudinaryService).deleteImage("pub_1");
            verify(postRepo, never()).save(any());
            verifyNoInteractions(postAsyncService);
        }

        @Test
        @DisplayName("Should attach suppressed exception if cleanup fails and preserve original exception")
        void createNewPost_SecondImageFails_CleanupAlsoFails_AttachesSuppressedException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Cleanup Failing App");
            dto.setProjectUrl("https://cleanupfailing.com");

            MultipartFile file1 = mock(MultipartFile.class);
            MultipartFile file2 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{file1, file2};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://cleanupfailing.com")).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of("url", "https://cloud.com/img1.jpg", "publicId", "pub_1"));
            when(cloudinaryService.uploadImageForPost(file2)).thenThrow(new ExternalServiceException("502 Bad Gateway"));
            when(cloudinaryService.deleteImage("pub_1")).thenReturn(false);

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(ExternalServiceException.class)
                    .hasMessageContaining("502 Bad Gateway")
                    .satisfies(ex -> {
                        assertThat(ex.getSuppressed()).isNotEmpty();
                        assertThat(ex.getSuppressed()[0].getMessage()).contains("Failed to clean up orphaned Cloudinary image with public ID: pub_1");
                    });

            verify(cloudinaryService).deleteImage("pub_1");
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should throw IllegalStateException and cleanup uploaded images if metadata is incomplete")
        void createNewPost_IncompleteMetadata_CleansUpAndThrowsIllegalStateException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Incomplete Meta App");
            dto.setProjectUrl("https://incompletemeta.com");

            MultipartFile file1 = mock(MultipartFile.class);
            MultipartFile file2 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{file1, file2};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://incompletemeta.com")).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of("url", "https://cloud.com/img1.jpg", "publicId", "pub_1"));
            when(cloudinaryService.uploadImageForPost(file2)).thenReturn(Map.of("url", "https://cloud.com/img2.jpg"));
            when(cloudinaryService.deleteImage("pub_1")).thenReturn(true);

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Cloudinary response missing required secure_url or public_id.");

            verify(cloudinaryService).deleteImage("pub_1");
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should clean up uploaded images if postRepo.save throws DataIntegrityViolationException")
        void createNewPost_DatabaseSaveFails_CleansUpAllImagesAndRollsBack() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("DB Error App");
            dto.setProjectUrl("https://dberror.com");

            MultipartFile file1 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            MultipartFile[] files = new MultipartFile[]{file1};

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://dberror.com")).thenReturn(true);
            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of("url", "https://cloud.com/img1.jpg", "publicId", "pub_1"));
            when(cloudinaryService.deleteImage("pub_1")).thenReturn(true);
            when(postRepo.save(any(Post.class))).thenThrow(new DataIntegrityViolationException("Unique constraint violation"));

            assertThatThrownBy(() -> postService.createNewPost(dto, files, "owner_dev"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("Unique constraint violation");

            verify(cloudinaryService).deleteImage("pub_1");
            verifyNoInteractions(postAsyncService);
        }

        @Test
        @DisplayName("Should reject creating post with more than 4 images")
        void createNewPost_MoreThan4Images_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Too Many Images");
            dto.setDescription("More than 4");
            dto.setProjectUrl("https://toomany.com");

            MultipartFile[] fiveFiles = new MultipartFile[5];
            for (int i = 0; i < 5; i++) {
                fiveFiles[i] = mock(MultipartFile.class);
                when(fiveFiles[i].isEmpty()).thenReturn(false);
            }

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://toomany.com")).thenReturn(true);

            assertThatThrownBy(() -> postService.createNewPost(dto, fiveFiles, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("more than 4 images");

            verifyNoInteractions(cloudinaryService);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should reject creating post when single image exceeds 5 MB or total images exceed 20 MB")
        void createNewPost_ImageExceeds5MbPerImageOr20MbTotal_ThrowsException() {
            CreatePostDto dto = new CreatePostDto();
            dto.setTitle("Huge Image");
            dto.setDescription("Over 5 MB per image or 20 MB total");
            dto.setProjectUrl("https://hugeimg.com");

            MultipartFile hugeFile = mock(MultipartFile.class);
            when(hugeFile.isEmpty()).thenReturn(false);
            when(hugeFile.getSize()).thenReturn(5L * 1024 * 1024 + 1);

            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://hugeimg.com")).thenReturn(true);

            assertThatThrownBy(() -> postService.createNewPost(dto, new MultipartFile[]{hugeFile}, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Each uploaded image cannot exceed 5 MB");

            MultipartFile[] fiveFilesOf4_5Mb = new MultipartFile[5];
            for (int i = 0; i < 5; i++) {
                fiveFilesOf4_5Mb[i] = mock(MultipartFile.class);
                when(fiveFilesOf4_5Mb[i].isEmpty()).thenReturn(false);
                when(fiveFilesOf4_5Mb[i].getSize()).thenReturn(4_718_592L); // 4.5 MB each -> 22.5 MB total
            }

            assertThatThrownBy(() -> postService.createNewPost(dto, fiveFilesOf4_5Mb, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Total uploaded images size cannot exceed 20 MB");

            verifyNoInteractions(cloudinaryService);
            verify(postRepo, never()).save(any());
        }
    }

    @Nested
    @DisplayName("deleteExistingPost Tests")
    class DeleteExistingPostTests {

        @Test
        @DisplayName("Should throw ResourceNotFoundException when post does not exist")
        void deleteExistingPost_PostNotFound_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.deleteExistingPost(samplePostId, "owner_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found!");

            verify(postRepo, never()).delete(any(Post.class));
        }

        @Test
        @DisplayName("Should throw AccessDeniedException when authenticated user not found")
        void deleteExistingPost_UserNotFound_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("unknown_dev")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.deleteExistingPost(samplePostId, "unknown_dev"))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("Authenticated user session data not found");

            verify(postRepo, never()).delete(any(Post.class));
        }

        @Test
        @DisplayName("Should throw AccessDeniedException when non-owner attempts to delete post")
        void deleteExistingPost_NotOwner_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));

            assertThatThrownBy(() -> postService.deleteExistingPost(samplePostId, "regular_dev"))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("Access Denied: You can only delete your own post!!");

            verify(postRepo, never()).delete(any(Post.class));
        }

        @Test
        @DisplayName("Should archive images, delete post, and evict caches when owner deletes post")
        void deleteExistingPost_Success() {
            PostImage image = PostImage.builder()
                    .url("https://res.cloudinary.com/demo/image/upload/v1/img.jpg")
                    .publicId("img_pub_id")
                    .post(samplePost)
                    .build();
            samplePost.setImages(List.of(image));

            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            postService.deleteExistingPost(samplePostId, "owner_dev");

            verify(userImageHistoryRepo).saveAll(anyList());
            verify(postRepo).delete(samplePost);
            verify(redisEvictionHelper).evictCacheEntryExact("postDetails", samplePostId.toString());
            verify(redisEvictionHelper).evictEntireCache("compiledFeed");
        }
    }

    @Nested
    @DisplayName("Feed and Retrieval Tests")
    class FeedAndRetrievalTests {

        @Test
        @DisplayName("getAllPostsCompiledFeed should query feed engine and return mapped feed DTO")
        void getAllPostsCompiledFeed_Success() {
            Pageable pageable = PageRequest.of(0, 10, Sort.by("created_at").descending());
            Page<Post> postPage = new PageImpl<>(List.of(samplePost));
            when(postRepo.searchFeedEngine(eq("react"), any(Pageable.class))).thenReturn(postPage);

            PostListResponseDto mockResponse = new PostListResponseDto();
            when(postMapper.toPostListResponseDto(anyList(), eq(0), eq(1), eq(1L), eq(1), eq(true)))
                    .thenReturn(mockResponse);

            PostListResponseDto result = postService.getAllPostsCompiledFeed(0, 10, "createdAt", "DESC", "react", "owner_dev");

            assertThat(result).isNotNull();
            verify(postRepo).searchFeedEngine(eq("react"), any(Pageable.class));
        }

        @Test
        @DisplayName("getPostByPostId should return mapped DTO when post exists")
        void getPostByPostId_Found_ReturnsDto() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            PostResponseDto mockDto = new PostResponseDto();
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any())).thenReturn(mockDto);

            PostResponseDto result = postService.getPostByPostId(samplePostId);
            assertThat(result).isNotNull();
        }

        @Test
        @DisplayName("getPostByPostId should return null when post does not exist")
        void getPostByPostId_NotFound_ReturnsNull() {
            UUID missingId = UUID.randomUUID();
            when(postRepo.findById(missingId)).thenReturn(Optional.empty());

            PostResponseDto result = postService.getPostByPostId(missingId);
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("getPostByPostId should return null when post author is banned")
        void getPostByPostId_BannedAuthor_ReturnsNull() {
            postOwner.setBanned(true);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));

            PostResponseDto result = postService.getPostByPostId(samplePostId);
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("getPostByShareUrl should throw ResourceNotFoundException when post author is banned")
        void getPostByShareUrl_BannedAuthor_ThrowsNotFound() {
            postOwner.setBanned(true);
            when(postRepo.findByShareUrl("banned-project")).thenReturn(Optional.of(samplePost));

            assertThatThrownBy(() -> postService.getPostByShareUrl("banned-project", "guest"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found with shareUrl / id: banned-project");
        }

        @Test
        @DisplayName("getPostByShareUrl should find post by slug or fallback to UUID")
        void getPostByShareUrl_Success() {
            when(postRepo.findByShareUrl("awesome-project-12345")).thenReturn(Optional.of(samplePost));
            PostResponseDto mockDto = new PostResponseDto();
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any())).thenReturn(mockDto);

            PostResponseDto result = postService.getPostByShareUrl("awesome-project-12345", "guest");

            assertThat(result).isNotNull();
        }

        @Test
        @DisplayName("getPostByShareUrl should throw ResourceNotFoundException when post not found")
        void getPostByShareUrl_NotFound_ThrowsException() {
            when(postRepo.findByShareUrl("unknown-slug")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.getPostByShareUrl("unknown-slug", "guest"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found with shareUrl / id: unknown-slug");
        }

        @Test
        @DisplayName("getPostsByUserIdPaged should return paged posts or throw if target user missing or banned")
        void getPostsByUserIdPaged_Tests() {
            when(userRepo.existsByIdAndBannedFalse(postOwner.getId())).thenReturn(true);
            Page<Post> page = new PageImpl<>(List.of(samplePost));
            when(postRepo.findByUserId(eq(postOwner.getId()), any(Pageable.class))).thenReturn(page);

            PagedResponse<PostResponseDto> result = postService.getPostsByUserIdPaged(postOwner.getId(), 0, 10, "guest");
            assertThat(result).isNotNull();

            UUID missingOrBannedUserId = UUID.randomUUID();
            when(userRepo.existsByIdAndBannedFalse(missingOrBannedUserId)).thenReturn(false);
            assertThatThrownBy(() -> postService.getPostsByUserIdPaged(missingOrBannedUserId, 0, 10, "guest"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Target user not found");
        }
    }

    @Nested
    @DisplayName("Active-Only Count Batching Tests")
    class ActiveCountAggregationTests {

        @Test
        @DisplayName("getAllPostsCompiledFeed should batch active counts in 2 queries total and handle zero counts without mutating stored Post counts")
        void getAllPostsCompiledFeed_BatchesCountsNoNPlusOne() {
            UUID post2Id = UUID.randomUUID();
            Post post2 = Post.builder().id(post2Id).title("Second").user(postOwner).likeCount(7).commentCount(4).build();
            samplePost.setLikeCount(5);
            samplePost.setCommentCount(3);

            Page<Post> postPage = new PageImpl<>(List.of(samplePost, post2));
            when(postRepo.searchFeedEngine(isNull(), any(Pageable.class))).thenReturn(postPage);
            when(likeRepo.countActiveLikesByPostIds(List.of(samplePostId, post2Id)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 2L}));
            when(commentRepo.countActiveCommentsByPostIds(List.of(samplePostId, post2Id)))
                    .thenReturn(Collections.singletonList(new Object[]{post2Id, 1L}));
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any()))
                    .thenReturn(PostResponseDto.builder().id(samplePostId).likeCount(5).commentCount(3).build());
            when(postMapper.toResponseDto(eq(post2), eq(false), eq(false), any()))
                    .thenReturn(PostResponseDto.builder().id(post2Id).likeCount(7).commentCount(4).build());
            when(postMapper.toPostListResponseDto(anyList(), eq(0), eq(2), eq(2L), eq(1), eq(true)))
                    .thenAnswer(inv -> PostListResponseDto.builder()
                            .posts(inv.getArgument(0))
                            .pageNumber(inv.getArgument(1))
                            .pageSize(inv.getArgument(2))
                            .totalElements(inv.getArgument(3))
                            .totalPages(inv.getArgument(4))
                            .isLastPage(inv.getArgument(5))
                            .build());

            PostListResponseDto feed = postService.getAllPostsCompiledFeed(0, 10, "createdAt", "DESC", null, "guest");

            assertThat(feed.getPosts()).hasSize(2);
            assertThat(feed.getPosts().get(0).getLikeCount()).isEqualTo(2);
            assertThat(feed.getPosts().get(0).getCommentCount()).isZero();
            assertThat(feed.getPosts().get(1).getLikeCount()).isZero();
            assertThat(feed.getPosts().get(1).getCommentCount()).isEqualTo(1);
            // Stored entity columns must remain untouched.
            assertThat(samplePost.getLikeCount()).isEqualTo(5);
            assertThat(samplePost.getCommentCount()).isEqualTo(3);
            assertThat(post2.getLikeCount()).isEqualTo(7);
            assertThat(post2.getCommentCount()).isEqualTo(4);
            // Exactly 1 batch query per metric regardless of page size.
            verify(likeRepo, times(1)).countActiveLikesByPostIds(List.of(samplePostId, post2Id));
            verify(commentRepo, times(1)).countActiveCommentsByPostIds(List.of(samplePostId, post2Id));
        }

        @Test
        @DisplayName("getPostsByUserIdPaged should skip batch queries on empty page and batch active counts on non-empty page")
        void getPostsByUserIdPaged_EmptyAndNonEmpty() {
            when(userRepo.existsByIdAndBannedFalse(postOwner.getId())).thenReturn(true);
            when(postRepo.findByUserId(eq(postOwner.getId()), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(Collections.emptyList()));

            PagedResponse<PostResponseDto> emptyRes = postService.getPostsByUserIdPaged(postOwner.getId(), 0, 10, "guest");
            assertThat(emptyRes.getContent()).isEmpty();
            verify(likeRepo, never()).countActiveLikesByPostIds(anyCollection());
            verify(commentRepo, never()).countActiveCommentsByPostIds(anyCollection());

            when(postRepo.findByUserId(eq(postOwner.getId()), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(samplePost)));
            when(likeRepo.countActiveLikesByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 3L}));
            when(commentRepo.countActiveCommentsByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 1L}));
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any()))
                    .thenReturn(PostResponseDto.builder().id(samplePostId).likeCount(5).commentCount(2).build());

            PagedResponse<PostResponseDto> pagedRes = postService.getPostsByUserIdPaged(postOwner.getId(), 0, 10, "guest");
            assertThat(pagedRes.getContent().get(0).getLikeCount()).isEqualTo(3);
            assertThat(pagedRes.getContent().get(0).getCommentCount()).isEqualTo(1);
            verify(likeRepo, times(1)).countActiveLikesByPostIds(List.of(samplePostId));
            verify(commentRepo, times(1)).countActiveCommentsByPostIds(List.of(samplePostId));
        }

        @Test
        @DisplayName("getPostByPostId and getPostByShareUrl should return active-only counts without mutating stored Post counts")
        void singlePostReads_ReturnActiveCounts() {
            samplePost.setLikeCount(10);
            samplePost.setCommentCount(8);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(postRepo.findByShareUrl("slug-1")).thenReturn(Optional.of(samplePost));
            when(likeRepo.countActiveLikesByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 4L}));
            when(commentRepo.countActiveCommentsByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 2L}));
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any()))
                    .thenAnswer(inv -> PostResponseDto.builder().id(samplePostId).likeCount(10).commentCount(8).build());

            PostResponseDto detailDto = postService.getPostByPostId(samplePostId);
            assertThat(detailDto.getLikeCount()).isEqualTo(4);
            assertThat(detailDto.getCommentCount()).isEqualTo(2);

            PostResponseDto shareDto = postService.getPostByShareUrl("slug-1", "guest");
            assertThat(shareDto.getLikeCount()).isEqualTo(4);
            assertThat(shareDto.getCommentCount()).isEqualTo(2);

            assertThat(samplePost.getLikeCount()).isEqualTo(10);
            assertThat(samplePost.getCommentCount()).isEqualTo(8);
        }
    }

    @Nested
    @DisplayName("toggleLike Tests")
    class ToggleLikeTests {

        @Test
        @DisplayName("Should add like, increment likeCount, and send notification when not previously liked")
        void toggleLike_AddLike_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            when(likeRepo.findByUserAndPost(regularUser, samplePost)).thenReturn(Optional.empty());
            when(likeRepo.countActiveLikesByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 4L}));
            when(commentRepo.countActiveCommentsByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 1L}));

            PostResponseDto mockDto = PostResponseDto.builder().likeCount(99).commentCount(99).build();
            when(postMapper.toResponseDto(eq(samplePost), eq(true), eq(false), any())).thenReturn(mockDto);

            PostResponseDto result = postService.toggleLike(samplePostId, "regular_dev");

            assertThat(result).isNotNull();
            assertThat(result.getLikeCount()).isEqualTo(4);
            assertThat(result.getCommentCount()).isEqualTo(1);
            assertThat(samplePost.getLikeCount()).isEqualTo(6);
            org.mockito.InOrder inOrder = inOrder(likeRepo);
            inOrder.verify(likeRepo).save(any(Like.class));
            inOrder.verify(likeRepo).flush();
            inOrder.verify(likeRepo).countActiveLikesByPostIds(List.of(samplePostId));
            verify(notificationService).sendNotification(
                    eq(regularUser),
                    eq(postOwner),
                    eq(NotificationType.LIKE),
                    contains("liked your post"),
                    eq(samplePost.getId())
            );
            verify(postRepo).save(samplePost);
        }

        @Test
        @DisplayName("Should remove like and decrement likeCount when already liked")
        void toggleLike_RemoveLike_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            Like existingLike = Like.builder().user(regularUser).post(samplePost).build();
            when(likeRepo.findByUserAndPost(regularUser, samplePost)).thenReturn(Optional.of(existingLike));
            when(likeRepo.countActiveLikesByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.emptyList());
            when(commentRepo.countActiveCommentsByPostIds(List.of(samplePostId)))
                    .thenReturn(Collections.singletonList(new Object[]{samplePostId, 1L}));

            PostResponseDto mockDto = PostResponseDto.builder().likeCount(99).commentCount(99).build();
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any())).thenReturn(mockDto);

            PostResponseDto result = postService.toggleLike(samplePostId, "regular_dev");

            assertThat(result).isNotNull();
            assertThat(result.getLikeCount()).isEqualTo(0);
            assertThat(result.getCommentCount()).isEqualTo(1);
            assertThat(samplePost.getLikeCount()).isEqualTo(4);
            org.mockito.InOrder inOrder = inOrder(likeRepo);
            inOrder.verify(likeRepo).delete(existingLike);
            inOrder.verify(likeRepo).flush();
            inOrder.verify(likeRepo).countActiveLikesByPostIds(List.of(samplePostId));
            verifyNoInteractions(notificationService);
            verify(postRepo).save(samplePost);
        }

        @Test
        @DisplayName("toggleLike should throw ResourceNotFoundException when post not found")
        void toggleLike_PostNotFound_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.toggleLike(samplePostId, "regular_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found");
        }

        @Test
        @DisplayName("toggleLike should throw AccessDeniedException when user not found")
        void toggleLike_UserNotFound_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("unknown_dev")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.toggleLike(samplePostId, "unknown_dev"))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("User not found");
        }
    }

    @Nested
    @DisplayName("Comment Tests")
    class CommentTests {

        @Test
        @DisplayName("addCommentToPost should throw IllegalArgumentException when comment text is null or blank")
        void addCommentToPost_NullOrBlank_ThrowsException() {
            assertThatThrownBy(() -> postService.addCommentToPost(samplePostId, "regular_dev", null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Comment text cannot be empty");

            assertThatThrownBy(() -> postService.addCommentToPost(samplePostId, "regular_dev", "   "))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Comment text cannot be empty");

            verifyNoInteractions(postRepo);
        }

        @Test
        @DisplayName("addCommentToPost should add comment, increment commentCount, and send notification")
        void addCommentToPost_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));

            Comment comment = Comment.builder().id(UUID.randomUUID()).text("Great work!").user(regularUser).post(samplePost).build();
            when(commentRepo.save(any(Comment.class))).thenReturn(comment);

            CommentResponseDto mockCommentDto = new CommentResponseDto();
            when(commentMapper.toResponseDto(eq(comment), any())).thenReturn(mockCommentDto);

            CommentResponseDto result = postService.addCommentToPost(samplePostId, "regular_dev", "Great work!");

            assertThat(result).isNotNull();
            assertThat(samplePost.getCommentCount()).isEqualTo(3);
            verify(commentRepo).save(any(Comment.class));
            verify(notificationService).sendNotification(
                    eq(regularUser),
                    eq(postOwner),
                    eq(NotificationType.COMMENT),
                    contains("commented: Great work!"),
                    eq(samplePost.getId())
            );
            verify(postRepo).save(samplePost);
        }

        @Test
        @DisplayName("deleteComment should throw ResourceNotFoundException when comment does not exist")
        void deleteComment_NotFound_ThrowsException() {
            UUID commentId = UUID.randomUUID();
            when(commentRepo.findById(commentId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.deleteComment(commentId, "owner_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Comment not found");
        }

        @Test
        @DisplayName("deleteComment should soft delete comment (set deleted=true) and decrement commentCount when user is authorized")
        void deleteComment_AuthorizedUser_Success() {
            UUID commentId = UUID.randomUUID();
            Comment comment = Comment.builder().id(commentId).user(regularUser).post(samplePost).deleted(false).build();
            when(commentRepo.findById(commentId)).thenReturn(Optional.of(comment));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));

            postService.deleteComment(commentId, "regular_dev");

            assertThat(comment.isDeleted()).isTrue();
            assertThat(samplePost.getCommentCount()).isEqualTo(1);
            verify(commentRepo).save(comment);
            verify(postRepo).save(samplePost);
        }

        @Test
        @DisplayName("deleteComment should throw AccessDeniedException when user is not comment owner or post owner")
        void deleteComment_UnauthorizedUser_ThrowsException() {
            UUID commentId = UUID.randomUUID();
            User intruder = User.builder().id(UUID.randomUUID()).hotdropId("intruder_dev").email("intruder@hotdrop.io").build();
            Comment comment = Comment.builder().id(commentId).user(regularUser).post(samplePost).deleted(false).build();
            when(commentRepo.findById(commentId)).thenReturn(Optional.of(comment));
            when(userRepo.findByHotdropId("intruder_dev")).thenReturn(Optional.of(intruder));

            assertThatThrownBy(() -> postService.deleteComment(commentId, "intruder_dev"))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("You are not authorized to delete this comment");

            verify(commentRepo, never()).save(any(Comment.class));
        }

        @Test
        @DisplayName("getCommentsByPostId should return paged comments excluding banned commenters")
        void getCommentsByPostId_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            Comment comment = Comment.builder().id(UUID.randomUUID()).user(regularUser).post(samplePost).build();
            Page<Comment> commentPage = new PageImpl<>(List.of(comment));
            when(commentRepo.findByPostIdAndDeletedFalseAndUserBannedFalse(eq(samplePostId), any(Pageable.class))).thenReturn(commentPage);

            CommentResponseDto mockDto = new CommentResponseDto();
            when(commentMapper.toResponseDto(eq(comment), any())).thenReturn(mockDto);

            PagedResponse<CommentResponseDto> result = postService.getCommentsByPostId(samplePostId, 0, 10);

            assertThat(result).isNotNull();
            assertThat(result.getContent()).hasSize(1);
            verify(commentRepo).findByPostIdAndDeletedFalseAndUserBannedFalse(eq(samplePostId), any(Pageable.class));
        }

        @Test
        @DisplayName("getCommentsByPostId should throw ResourceNotFoundException when post author is banned")
        void getCommentsByPostId_BannedAuthor_ThrowsNotFound() {
            postOwner.setBanned(true);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));

            assertThatThrownBy(() -> postService.getCommentsByPostId(samplePostId, 0, 10))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found with ID:");

            verifyNoInteractions(commentRepo);
        }

        @Test
        @DisplayName("getUsersWhoLikedPost should return paged users excluding banned likers")
        void getUsersWhoLikedPost_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            Like like = Like.builder().user(regularUser).post(samplePost).build();
            Page<Like> likePage = new PageImpl<>(List.of(like));
            when(likeRepo.findByPostAndUserBannedFalse(eq(samplePost), any(Pageable.class))).thenReturn(likePage);

            PostResponseDto.UserSummaryDto summaryDto = new PostResponseDto.UserSummaryDto();
            when(postMapper.toUserSummaryDto(regularUser)).thenReturn(summaryDto);

            PagedResponse<PostResponseDto.UserSummaryDto> result = postService.getUsersWhoLikedPost(samplePostId, 0, 10);

            assertThat(result).isNotNull();
            assertThat(result.getContent()).hasSize(1);
            verify(likeRepo).findByPostAndUserBannedFalse(eq(samplePost), any(Pageable.class));
        }

        @Test
        @DisplayName("getUsersWhoLikedPost should throw ResourceNotFoundException when post author is banned")
        void getUsersWhoLikedPost_BannedAuthor_ThrowsNotFound() {
            postOwner.setBanned(true);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));

            assertThatThrownBy(() -> postService.getUsersWhoLikedPost(samplePostId, 0, 10))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found with ID:");

            verifyNoInteractions(likeRepo);
        }
    }

    @Nested
    @DisplayName("editPost Tests")
    class EditPostTests {

        private PostImage existingImg1;
        private PostImage existingImg2;

        @BeforeEach
        void setUpImages() {
            existingImg1 = PostImage.builder()
                    .id(UUID.randomUUID())
                    .url("https://res.cloudinary.com/demo/image/upload/v1/img1.jpg")
                    .publicId("pub_img1")
                    .post(samplePost)
                    .build();
            existingImg2 = PostImage.builder()
                    .id(UUID.randomUUID())
                    .url("https://res.cloudinary.com/demo/image/upload/v1/img2.jpg")
                    .publicId("pub_img2")
                    .post(samplePost)
                    .build();
            samplePost.setImages(new ArrayList<>(List.of(existingImg1, existingImg2)));
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when post does not exist")
        void editPost_PostNotFound_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.empty());

            EditPostDto dto = EditPostDto.builder().title("Updated Title").build();

            assertThatThrownBy(() -> postService.editPost(samplePostId, dto, null, "owner_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found!");

            verifyNoInteractions(cloudinaryService, redisTemplate, postAsyncService);
        }

        @Test
        @DisplayName("Should throw AccountBannedException when post owner is banned")
        void editPost_BannedUser_ThrowsException() {
            postOwner.setBanned(true);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto dto = EditPostDto.builder().title("Updated Title").build();

            assertThatThrownBy(() -> postService.editPost(samplePostId, dto, null, "owner_dev"))
                    .isInstanceOf(AccountBannedException.class)
                    .hasMessageContaining("banned");

            verify(postRepo, never()).save(any());
            verifyNoInteractions(cloudinaryService, redisTemplate, postAsyncService);
        }

        @Test
        @DisplayName("Should throw AccessDeniedException when non-owner attempts to edit post")
        void editPost_NotOwner_ThrowsAccessDenied() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));

            EditPostDto dto = EditPostDto.builder().title("Hacked Title").build();

            assertThatThrownBy(() -> postService.editPost(samplePostId, dto, null, "regular_dev"))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("Access Denied: You can only edit your own post!!");

            verify(postRepo, never()).save(any());
            verifyNoInteractions(cloudinaryService, redisTemplate, postAsyncService);
        }

        @Test
        @DisplayName("Should reject blank title or blank description when explicitly provided")
        void editPost_BlankTitleOrDescription_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto blankTitleDto = EditPostDto.builder().title("   ").build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, blankTitleDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Title cannot be empty.");

            EditPostDto blankDescDto = EditPostDto.builder().description("  ").build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, blankDescDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Description cannot be empty.");

            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should validate tag lengths (<= 50), max tag count (<= 20), and allow clearing tags")
        void editPost_TagValidationAndClear_Tests() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto longTagDto = EditPostDto.builder().tags("a".repeat(51)).build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, longTagDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("50 characters");

            String tooManyTags = String.join(",", java.util.stream.IntStream.range(0, 21).mapToObj(i -> "tag" + i).toList());
            EditPostDto manyTagsDto = EditPostDto.builder().tags(tooManyTags).build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, manyTagsDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("20 tags");

            EditPostDto clearTagsDto = EditPostDto.builder().tags("").build();
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            postService.editPost(samplePostId, clearTagsDto, null, "owner_dev");
            assertThat(samplePost.getTags()).isEmpty();
        }

        @Test
        @DisplayName("Should reject prohibited SSRF URL and non-HTTP schemes before Redis or Cloudinary")
        void editPost_ProhibitedOrNonHttpUrl_Rejected() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto jsDto = EditPostDto.builder().projectUrl("javascript:alert(1)").build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, jsDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid or prohibited project URL");

            EditPostDto ssrfDto = EditPostDto.builder().projectUrl("http://169.254.169.254/latest/meta-data/").build();
            when(urlSecurityValidator.validate("http://169.254.169.254/latest/meta-data"))
                    .thenReturn(UrlValidationResult.invalid("Prohibited metadata IP"));

            assertThatThrownBy(() -> postService.editPost(samplePostId, ssrfDto, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid or prohibited project URL");

            verifyNoInteractions(redisTemplate, cloudinaryService);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should reject changed projectUrl without prior /posts/verify-link Redis proof")
        void editPost_ChangedUrlWithoutRedisVerification_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://newapp.com")).thenReturn(false);

            EditPostDto dto = EditPostDto.builder()
                    .title("Updated Title")
                    .projectUrl("https://newapp.com/")
                    .build();

            MultipartFile newFile = mock(MultipartFile.class);

            assertThatThrownBy(() -> postService.editPost(samplePostId, dto, new MultipartFile[]{newFile}, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Please verify your project link before updating the post.");

            verifyNoInteractions(cloudinaryService);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should update changed projectUrl with Redis proof, consume key afterCommit, trigger async tech detection, and evict caches")
        void editPost_ChangedUrlWithVerification_Success() {
            samplePost.setLinkDead(true);
            String originalShareUrl = samplePost.getShareUrl();
            String expectedKey = "verified_link:owner_dev:https://newapp.com";

            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey(expectedKey)).thenReturn(true);
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder()
                    .title("  Updated App Title  ")
                    .description("Updated description")
                    .projectUrl("newapp.com/")
                    .tags("React, TypeScript")
                    .build();

            TransactionSynchronizationManager.initSynchronization();
            try {
                PostResponseDto result = postService.editPost(samplePostId, dto, null, "owner_dev");

                assertThat(result).isNotNull();
                assertThat(samplePost.getTitle()).isEqualTo("Updated App Title");
                assertThat(samplePost.getDescription()).isEqualTo("Updated description");
                assertThat(samplePost.getProjectUrl()).isEqualTo("https://newapp.com");
                assertThat(samplePost.getShareUrl()).isEqualTo(originalShareUrl);
                assertThat(samplePost.isLinkDead()).isFalse();
                assertThat(samplePost.getTags()).containsExactly("react", "typescript");
                assertThat(samplePost.getImages()).hasSize(2);

                verify(redisTemplate, never()).delete(anyString());
                verifyNoInteractions(postAsyncService);

                List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
                assertThat(syncs).hasSize(1);
                syncs.forEach(TransactionSynchronization::afterCommit);

                verify(redisTemplate).delete(expectedKey);
                verify(postAsyncService).processTechStackAndStatusAsync(samplePostId, "https://newapp.com");
                verify(redisEvictionHelper).evictCacheEntryExact("postDetails", samplePostId.toString());
                verify(redisEvictionHelper).evictCacheEntriesByPrefix("postByShareUrl", "url:" + originalShareUrl);
                verify(redisEvictionHelper).evictCacheEntriesByPrefix("postByShareUrl", "url:" + samplePostId.toString());
                verify(redisEvictionHelper).evictCacheEntriesByPrefix("userPostsPaged", "user:" + postOwner.getId().toString());
                verify(redisEvictionHelper).evictEntireCache("compiledFeed");
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("Should allow editing text/tags when projectUrl is unchanged (case/trailing-slash equivalent) without Redis proof")
        void editPost_UnchangedUrlWithoutRedisProof_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey("verified_link:owner_dev:https://coolproject.com")).thenReturn(false);
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder()
                    .title("New Title Only")
                    .projectUrl("CoolProject.com/")
                    .build();

            PostResponseDto result = postService.editPost(samplePostId, dto, null, "owner_dev");

            assertThat(result).isNotNull();
            assertThat(samplePost.getTitle()).isEqualTo("New Title Only");
            assertThat(samplePost.getProjectUrl()).isEqualTo("https://coolproject.com");
            verifyNoInteractions(postAsyncService);
        }

        @Test
        @DisplayName("Should reset dead link and run tech detection when unchanged URL is explicitly re-verified in Redis")
        void editPost_UnchangedDeadUrlReverified_ResetsLinkDead() {
            samplePost.setLinkDead(true);
            String expectedKey = "verified_link:owner_dev:https://coolproject.com";

            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey(expectedKey)).thenReturn(true);
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder().projectUrl("https://coolproject.com").build();

            postService.editPost(samplePostId, dto, null, "owner_dev");

            assertThat(samplePost.isLinkDead()).isFalse();
            verify(redisTemplate).delete(expectedKey);
            verify(postAsyncService).processTechStackAndStatusAsync(samplePostId, "https://coolproject.com");
        }

        @Test
        @DisplayName("Should keep selected images, archive removed images, and upload new files")
        void editPost_KeepSubsetAndUploadNew_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            MultipartFile newFile = mock(MultipartFile.class);
            when(newFile.isEmpty()).thenReturn(false);
            when(cloudinaryService.uploadImageForPost(newFile)).thenReturn(Map.of(
                    "url", "https://res.cloudinary.com/demo/image/upload/v1/img3.jpg",
                    "publicId", "pub_img3"
            ));
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder()
                    .keepImageUrls(List.of(existingImg1.getUrl()))
                    .build();

            postService.editPost(samplePostId, dto, new MultipartFile[]{newFile}, "owner_dev");

            assertThat(samplePost.getImages()).hasSize(2);
            assertThat(samplePost.getImages().get(0).getUrl()).isEqualTo(existingImg1.getUrl());
            assertThat(samplePost.getImages().get(1).getUrl()).isEqualTo("https://res.cloudinary.com/demo/image/upload/v1/img3.jpg");
            verify(userImageHistoryRepo).saveAll(argThat(list -> {
                List<UserImageHistory> items = (List<UserImageHistory>) list;
                return items.size() == 1 && items.get(0).getPublicId().equals("pub_img2");
            }));
        }

        @Test
        @DisplayName("Should support removeImageUrls to delete specific images while keeping remaining")
        void editPost_RemoveImageUrls_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder()
                    .removeImageUrls(List.of(existingImg1.getUrl()))
                    .build();

            postService.editPost(samplePostId, dto, null, "owner_dev");

            assertThat(samplePost.getImages()).containsExactly(existingImg2);
            verify(userImageHistoryRepo).saveAll(argThat(list -> {
                List<UserImageHistory> items = (List<UserImageHistory>) list;
                return items.size() == 1 && items.get(0).getPublicId().equals("pub_img1");
            }));
        }

        @Test
        @DisplayName("Should replace all images when replaceImages=true and archive all old images")
        void editPost_ReplaceAllImages_Success() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            MultipartFile newFile = mock(MultipartFile.class);
            when(newFile.isEmpty()).thenReturn(false);
            when(cloudinaryService.uploadImageForPost(newFile)).thenReturn(Map.of(
                    "url", "https://res.cloudinary.com/demo/image/upload/v1/replaced.jpg",
                    "publicId", "pub_replaced"
            ));
            when(postRepo.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));
            when(postMapper.toResponseDto(any(Post.class), anyBoolean(), anyBoolean(), any())).thenReturn(new PostResponseDto());

            EditPostDto dto = EditPostDto.builder().replaceImages(true).build();

            postService.editPost(samplePostId, dto, new MultipartFile[]{newFile}, "owner_dev");

            assertThat(samplePost.getImages()).hasSize(1);
            assertThat(samplePost.getImages().get(0).getPublicId()).isEqualTo("pub_replaced");
            verify(userImageHistoryRepo).saveAll(argThat(list -> ((List<?>) list).size() == 2));
        }

        @Test
        @DisplayName("Should reject foreign/arbitrary image URLs in keepImageUrls or removeImageUrls")
        void editPost_ForeignImageUrlInjection_Rejected() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto keepForeign = EditPostDto.builder()
                    .keepImageUrls(List.of("https://evil.com/injected.png"))
                    .build();

            assertThatThrownBy(() -> postService.editPost(samplePostId, keepForeign, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("do not belong to this post");

            EditPostDto removeForeign = EditPostDto.builder()
                    .removeImageUrls(List.of("https://other-post.com/img.png"))
                    .build();

            assertThatThrownBy(() -> postService.editPost(samplePostId, removeForeign, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("do not belong to this post");

            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should reject conflicting image params, zero remaining images, or exceeding 4 images")
        void editPost_ImageCountAndConflictGuards_ThrowsException() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            EditPostDto conflicting = EditPostDto.builder()
                    .keepImageUrls(List.of(existingImg1.getUrl()))
                    .removeImageUrls(List.of(existingImg2.getUrl()))
                    .build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, conflicting, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Cannot specify both");

            EditPostDto zeroImages = EditPostDto.builder().replaceImages(true).build();
            assertThatThrownBy(() -> postService.editPost(samplePostId, zeroImages, null, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("At least 1 image must remain");

            MultipartFile[] threeFiles = new MultipartFile[3];
            for (int i = 0; i < 3; i++) {
                threeFiles[i] = mock(MultipartFile.class);
                when(threeFiles[i].isEmpty()).thenReturn(false);
            }
            assertThatThrownBy(() -> postService.editPost(samplePostId, new EditPostDto(), threeFiles, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("more than 4 images");

            verifyNoInteractions(cloudinaryService);
            verify(postRepo, never()).save(any());
        }

        @Test
        @DisplayName("Should reject SVG or non-image uploads, >5 MB per image / >20 MB total images, and 0-byte named files")
        void editPost_InvalidImageMimeSizeOrEmptyNamedFile_Rejected() {
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));

            MultipartFile svgFile = mock(MultipartFile.class);
            when(svgFile.isEmpty()).thenReturn(false);
            when(svgFile.getContentType()).thenReturn("image/svg+xml");

            assertThatThrownBy(() -> postService.editPost(samplePostId, new EditPostDto(), new MultipartFile[]{svgFile}, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Unsupported image format");

            MultipartFile hugeFile = mock(MultipartFile.class);
            when(hugeFile.isEmpty()).thenReturn(false);
            when(hugeFile.getSize()).thenReturn(5L * 1024 * 1024 + 1);

            assertThatThrownBy(() -> postService.editPost(samplePostId, new EditPostDto(), new MultipartFile[]{hugeFile}, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Each uploaded image cannot exceed 5 MB");

            MultipartFile[] fiveFilesOf4_5Mb = new MultipartFile[5];
            for (int i = 0; i < 5; i++) {
                fiveFilesOf4_5Mb[i] = mock(MultipartFile.class);
                when(fiveFilesOf4_5Mb[i].isEmpty()).thenReturn(false);
                when(fiveFilesOf4_5Mb[i].getSize()).thenReturn(4_718_592L);
            }

            assertThatThrownBy(() -> postService.editPost(samplePostId, new EditPostDto(), fiveFilesOf4_5Mb, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Total uploaded images size cannot exceed 20 MB");

            MultipartFile emptyNamed = mock(MultipartFile.class);
            when(emptyNamed.isEmpty()).thenReturn(true);
            when(emptyNamed.getOriginalFilename()).thenReturn("broken.png");

            assertThatThrownBy(() -> postService.editPost(samplePostId, new EditPostDto(), new MultipartFile[]{emptyNamed}, "owner_dev"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("cannot be empty");

            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("Should clean up newly uploaded Cloudinary images if a later upload or DB save fails")
        void editPost_UploadOrSaveFails_CleansUpNewCloudinaryImagesAndPreservesOldImages() {
            String expectedKey = "verified_link:owner_dev:https://newapp.com";
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(userRepo.findByHotdropId("owner_dev")).thenReturn(Optional.of(postOwner));
            when(redisTemplate.hasKey(expectedKey)).thenReturn(true);

            MultipartFile file1 = mock(MultipartFile.class);
            MultipartFile file2 = mock(MultipartFile.class);
            when(file1.isEmpty()).thenReturn(false);
            when(file2.isEmpty()).thenReturn(false);

            when(cloudinaryService.uploadImageForPost(file1)).thenReturn(Map.of(
                    "url", "https://res.cloudinary.com/demo/image/upload/v1/new1.jpg",
                    "publicId", "new_pub_1"
            ));
            when(cloudinaryService.uploadImageForPost(file2))
                    .thenThrow(new ExternalServiceException("Cloudinary unavailable"));
            when(cloudinaryService.deleteImage("new_pub_1")).thenReturn(true);

            EditPostDto dto = EditPostDto.builder()
                    .projectUrl("https://newapp.com")
                    .replaceImages(true)
                    .build();

            TransactionSynchronizationManager.initSynchronization();
            try {
                assertThatThrownBy(() -> postService.editPost(samplePostId, dto, new MultipartFile[]{file1, file2}, "owner_dev"))
                        .isInstanceOf(ExternalServiceException.class);

                verify(cloudinaryService).deleteImage("new_pub_1");
                verify(cloudinaryService, never()).deleteImage("pub_img1");
                verify(postRepo, never()).save(any());
                verify(redisTemplate, never()).delete(anyString());
                verifyNoInteractions(postAsyncService);
                assertThat(samplePost.getImages()).containsExactly(existingImg1, existingImg2);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
    }

    @Nested
    @DisplayName("Saved Post Tests")
    class SavedPostTests {

        @Test
        @DisplayName("savePost should save idempotently via insertIfAbsent and return saved=true")
        void savePost_SuccessAndDuplicateSafe() {
            PostResponseDto dto = PostResponseDto.builder().id(samplePostId).isSaved(true).build();
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(savedPostRepo.insertIfAbsent(any(UUID.class), eq(regularUser.getId()), eq(samplePostId), any()))
                    .thenReturn(1)
                    .thenReturn(0);
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(true), any())).thenReturn(dto);

            PostResponseDto first = postService.savePost(samplePostId, "regular_dev");
            PostResponseDto second = postService.savePost(samplePostId, "regular_dev");

            assertThat(first.isSaved()).isTrue();
            assertThat(second.isSaved()).isTrue();
            verify(savedPostRepo, times(2)).insertIfAbsent(any(UUID.class), eq(regularUser.getId()), eq(samplePostId), any());
        }

        @Test
        @DisplayName("savePost should reject missing post, banned author, and banned user")
        void savePost_ErrorCases() {
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            when(postRepo.findById(samplePostId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> postService.savePost(samplePostId, "regular_dev"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Post not found");

            postOwner.setBanned(true);
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            assertThatThrownBy(() -> postService.savePost(samplePostId, "regular_dev"))
                    .isInstanceOf(ResourceNotFoundException.class);
            postOwner.setBanned(false);

            regularUser.setBanned(true);
            assertThatThrownBy(() -> postService.savePost(samplePostId, "regular_dev"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("banned");
            regularUser.setBanned(false);
        }

        @Test
        @DisplayName("unsavePost should delete link and return saved=false, or null if post was deleted")
        void unsavePost_ExistingAndDeletedPost() {
            PostResponseDto dto = PostResponseDto.builder().id(samplePostId).isSaved(false).build();
            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            when(postRepo.findById(samplePostId)).thenReturn(Optional.of(samplePost));
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(false), any())).thenReturn(dto);

            PostResponseDto result = postService.unsavePost(samplePostId, "regular_dev");
            assertThat(result).isNotNull();
            assertThat(result.isSaved()).isFalse();
            verify(savedPostRepo).deleteByUserIdAndPostId(regularUser.getId(), samplePostId);

            when(postRepo.findById(samplePostId)).thenReturn(Optional.empty());
            PostResponseDto deletedResult = postService.unsavePost(samplePostId, "regular_dev");
            assertThat(deletedResult).isNull();
        }

        @Test
        @DisplayName("getSavedPosts should return only the authenticated user's saved posts with isSaved=true")
        void getSavedPosts_Success() {
            SavedPost savedPost = SavedPost.builder()
                    .id(UUID.randomUUID())
                    .user(regularUser)
                    .post(samplePost)
                    .build();
            Page<SavedPost> page = new PageImpl<>(List.of(savedPost), PageRequest.of(0, 10), 1);
            PostResponseDto dto = PostResponseDto.builder().id(samplePostId).isSaved(true).build();

            when(userRepo.findByHotdropId("regular_dev")).thenReturn(Optional.of(regularUser));
            when(savedPostRepo.findActiveByUserOrderByCreatedAtDesc(eq(regularUser), any(Pageable.class))).thenReturn(page);
            when(postMapper.toResponseDto(eq(samplePost), eq(false), eq(true), any())).thenReturn(dto);

            PagedResponse<PostResponseDto> result = postService.getSavedPosts("regular_dev", 0, 10);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).isSaved()).isTrue();
            assertThat(result.getTotalElements()).isEqualTo(1L);
            verify(savedPostRepo).findActiveByUserOrderByCreatedAtDesc(eq(regularUser), any(Pageable.class));
        }

        @Test
        @DisplayName("getSavedPosts should reject invalid page or size")
        void getSavedPosts_InvalidPagination() {
            assertThatThrownBy(() -> postService.getSavedPosts("regular_dev", -1, 10))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> postService.getSavedPosts("regular_dev", 0, 0))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> postService.getSavedPosts("regular_dev", 0, 51))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
