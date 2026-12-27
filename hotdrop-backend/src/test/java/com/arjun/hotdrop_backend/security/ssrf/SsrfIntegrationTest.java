package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.dto.CreatePostDto;
import com.arjun.hotdrop_backend.dto.EditPostDto;
import com.arjun.hotdrop_backend.dto.LinkVerificationResponseDto;
import com.arjun.hotdrop_backend.entity.Post;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.mapper.CommentMapper;
import com.arjun.hotdrop_backend.mapper.PostMapper;
import com.arjun.hotdrop_backend.repository.CommentRepo;
import com.arjun.hotdrop_backend.repository.LikeRepo;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.repository.UserImageHistoryRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.scheduler.LinkTrackingScheduler;
import com.arjun.hotdrop_backend.service.CloudinaryService;
import com.arjun.hotdrop_backend.service.EmailService;
import com.arjun.hotdrop_backend.service.NotificationService;
import com.arjun.hotdrop_backend.service.TechStackDetectorService;
import com.arjun.hotdrop_backend.service.impl.PostAsyncServiceImpl;
import com.arjun.hotdrop_backend.service.impl.PostServiceImpl;
import com.arjun.hotdrop_backend.service.impl.TechStackDetectorServiceImpl;
import com.arjun.hotdrop_backend.utils.RedisEvictionHelper;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.*;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SsrfIntegrationTest {

    @Mock
    private HttpClient mockRawHttpClient;

    @Mock
    private UserAgentProvider userAgentProvider;

    @Mock
    private PostRepo postRepo;

    @Mock
    private UserRepo userRepo;

    @Mock
    private LikeRepo likeRepo;

    @Mock
    private CloudinaryService cloudinaryService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private CommentRepo commentRepo;

    @Mock
    private PostMapper postMapper;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private UserImageHistoryRepo userImageHistoryRepo;

    @Mock
    private RedisEvictionHelper redisEvictionHelper;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private EmailService emailService;

    private UrlSecurityValidator realValidator;
    private SafeOutboundHttpService safeHttpService;
    private TechStackDetectorService techStackDetectorService;
    private PostServiceImpl postService;
    private PostAsyncServiceImpl postAsyncService;
    private LinkTrackingScheduler linkTrackingScheduler;

    @BeforeEach
    void setUp() {
        lenient().when(userAgentProvider.getRandomUserAgent()).thenReturn("Mozilla/5.0 HotDropTest");

        // Mock DNS resolver allowing only example.com to resolve to public IP 93.184.216.34
        DnsResolver mockDns = host -> {
            if ("example.com".equalsIgnoreCase(host) || "www.example.com".equalsIgnoreCase(host)) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})};
            }
            if ("attacker-private.com".equalsIgnoreCase(host)) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{10, 0, 0, 1})};
            }
            throw new java.net.UnknownHostException("Mock DNS not found: " + host);
        };

        realValidator = new UrlSecurityValidator(mockDns);
        safeHttpService = new SafeOutboundHttpServiceImpl(realValidator, userAgentProvider, mockRawHttpClient);
        techStackDetectorService = new TechStackDetectorServiceImpl(userAgentProvider, safeHttpService, realValidator);

        postAsyncService = new PostAsyncServiceImpl(techStackDetectorService, postRepo, redisEvictionHelper, realValidator);

        postService = new PostServiceImpl(
                likeRepo,
                userRepo,
                postRepo,
                cloudinaryService,
                notificationService,
                techStackDetectorService,
                userAgentProvider,
                commentRepo,
                postAsyncService,
                postMapper,
                commentMapper,
                userImageHistoryRepo,
                redisEvictionHelper,
                safeHttpService,
                realValidator,
                redisTemplate
        );

        linkTrackingScheduler = new LinkTrackingScheduler(
                userAgentProvider,
                postRepo,
                transactionTemplate,
                notificationService,
                emailService,
                safeHttpService,
                realValidator
        );
    }

    @Test
    @DisplayName("verifyProjectLink: Prohibited URL (localhost) must be rejected without calling HTTP client")
    void verifyProjectLink_Localhost_BlockedWithoutNetwork() {
        when(postMapper.toLinkVerificationResponseDto(eq(false), eq("http://localhost:8080"), contains("Destination is not permitted"), anyList()))
                .thenReturn(new LinkVerificationResponseDto(false, "http://localhost:8080", "URL verification failed: Destination is not permitted.", Collections.emptyList()));

        LinkVerificationResponseDto response = postService.verifyProjectLink("http://localhost:8080", "creator");

        assertThat(response.isLive()).isFalse();
        assertThat(response.getMessage()).contains("Destination is not permitted");
        verifyNoInteractions(mockRawHttpClient);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("verifyProjectLink: Prohibited cloud metadata URL must not trigger GET fallback after blocked check")
    void verifyProjectLink_CloudMetadata_NeverCallsGet() {
        when(postMapper.toLinkVerificationResponseDto(eq(false), eq("http://169.254.169.254/latest/meta-data"), contains("Destination is not permitted"), anyList()))
                .thenReturn(new LinkVerificationResponseDto(false, "http://169.254.169.254/latest/meta-data", "URL verification failed: Destination is not permitted.", Collections.emptyList()));

        LinkVerificationResponseDto response = postService.verifyProjectLink("http://169.254.169.254/latest/meta-data/", "creator");

        assertThat(response.isLive()).isFalse();
        verifyNoInteractions(mockRawHttpClient);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("detectTechStack: Prohibited private IP hostname must return empty tags without any probe or fetch")
    void detectTechStack_PrivateDomain_BlockedWithoutNetworkOrProbe() {
        Set<String> tags = techStackDetectorService.detectTechStack("http://attacker-private.com");

        assertThat(tags).isEmpty();
        verifyNoInteractions(mockRawHttpClient);
    }

    @Test
    @DisplayName("processTechStackAndStatusAsync: Background thread must reject prohibited URL before calling tech detector")
    void processTechStackAndStatusAsync_ProhibitedUrl_AbortedEarly() {
        postAsyncService.processTechStackAndStatusAsync(UUID.randomUUID(), "http://127.0.0.1:3000");

        verifyNoInteractions(mockRawHttpClient);
        verifyNoInteractions(postRepo);
        verifyNoInteractions(redisEvictionHelper);
    }

    @Test
    @DisplayName("LinkTrackingScheduler: Scheduled tracking of prohibited link in DB must mark dead without HTTP request")
    void scheduledTracking_ProhibitedLink_MarksDeadWithoutHttp() {
        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        lenient().doAnswer(inv -> {
            Consumer<TransactionStatus> action = inv.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        User user = User.builder().id(UUID.randomUUID()).email("user@hotdrop.io").build();
        Post post = Post.builder()
                .id(UUID.randomUUID())
                .title("Attacker Project")
                .projectUrl("http://192.168.1.1:8080")
                .isLinkDead(false)
                .user(user)
                .build();

        when(postRepo.findAllWithActiveProjectLinks()).thenReturn(List.of(post));

        linkTrackingScheduler.startLiveTracking();

        assertThat(post.isLinkDead()).isTrue();
        verifyNoInteractions(mockRawHttpClient);
        verify(postRepo).saveAll(anyList());
    }

    @Test
    @DisplayName("createNewPost: Attempt to save post with prohibited loopback URL must be rejected with IllegalArgumentException")
    void createNewPost_ProhibitedProjectUrl_RejectedAtPostCreation() {
        CreatePostDto dto = new CreatePostDto();
        dto.setTitle("Test Title");
        dto.setDescription("Test Description");
        dto.setProjectUrl("http://127.0.0.1:5432");

        MultipartFile mockFile = mock(MultipartFile.class);
        when(mockFile.isEmpty()).thenReturn(false);
        MultipartFile[] files = new MultipartFile[]{mockFile};

        User user = User.builder().id(UUID.randomUUID()).hotdropId("creator").build();
        when(userRepo.findByHotdropId("creator")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> postService.createNewPost(dto, files, "creator"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid or prohibited project URL");

        verifyNoInteractions(mockRawHttpClient);
        verify(postRepo, never()).save(any());
    }

    @Test
    @DisplayName("editPost: Attempt to update post with prohibited loopback or private-IP domain URL must be rejected without network or DB save")
    void editPost_ProhibitedProjectUrl_RejectedWithoutNetworkOrSave() {
        User owner = User.builder().id(UUID.randomUUID()).hotdropId("creator").build();
        Post existingPost = Post.builder()
                .id(UUID.randomUUID())
                .title("Legit Project")
                .description("Legit Description")
                .projectUrl("https://example.com")
                .shareUrl("legit-project-123")
                .user(owner)
                .images(new ArrayList<>())
                .build();

        when(postRepo.findById(existingPost.getId())).thenReturn(Optional.of(existingPost));
        when(userRepo.findByHotdropId("creator")).thenReturn(Optional.of(owner));

        EditPostDto loopbackEdit = EditPostDto.builder()
                .projectUrl("http://127.0.0.1:5432")
                .build();

        assertThatThrownBy(() -> postService.editPost(existingPost.getId(), loopbackEdit, null, "creator"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid or prohibited project URL");

        EditPostDto privateDnsEdit = EditPostDto.builder()
                .projectUrl("https://attacker-private.com")
                .build();

        assertThatThrownBy(() -> postService.editPost(existingPost.getId(), privateDnsEdit, null, "creator"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid or prohibited project URL");

        verifyNoInteractions(mockRawHttpClient, cloudinaryService, redisTemplate);
        verify(postRepo, never()).save(any());
    }
}
