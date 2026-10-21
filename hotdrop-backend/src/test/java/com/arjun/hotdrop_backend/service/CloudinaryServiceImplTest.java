package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.error.ExternalServiceException;
import com.arjun.hotdrop_backend.service.impl.CloudinaryServiceImpl;
import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CloudinaryServiceImplTest {

    @Mock
    private Cloudinary cloudinary;

    @Mock
    private Uploader uploader;

    @InjectMocks
    private CloudinaryServiceImpl cloudinaryService;

    @Mock
    private MultipartFile multipartFile;

    @BeforeEach
    void setUp() {
        lenient().when(cloudinary.uploader()).thenReturn(uploader);
        cloudinaryService.setSleeper(millis -> {}); // Immediate execution in tests
    }

    @Nested
    @DisplayName("Upload Image For Post Tests")
    class UploadImageForPostTests {

        @Test
        @DisplayName("Should successfully upload image for post on first attempt and return url and publicId")
        void uploadImageForPost_Success() throws IOException {
            byte[] fileBytes = "test image data".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            Map<String, Object> mockCloudinaryResponse = Map.of(
                    "secure_url", "https://res.cloudinary.com/demo/image/upload/v1/sample.jpg",
                    "public_id", "sample_public_id"
            );
            when(uploader.upload(eq(fileBytes), anyMap())).thenReturn(mockCloudinaryResponse);

            Map<String, String> result = cloudinaryService.uploadImageForPost(multipartFile);

            assertThat(result).isNotNull();
            assertThat(result.get("url")).isEqualTo("https://res.cloudinary.com/demo/image/upload/v1/sample.jpg");
            assertThat(result.get("publicId")).isEqualTo("sample_public_id");
            verify(uploader, times(1)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when post file is null")
        void uploadImageForPost_NullFile_ThrowsException() {
            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Cannot upload empty file.");

            verifyNoInteractions(uploader);
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when post file is empty")
        void uploadImageForPost_EmptyFile_ThrowsException() {
            when(multipartFile.isEmpty()).thenReturn(true);

            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(multipartFile))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Cannot upload empty file.");

            verifyNoInteractions(uploader);
        }

        @Test
        @DisplayName("Should retry on transient 502 Bad Gateway and succeed on second attempt")
        void uploadImageForPost_Transient502ThenSuccess_RetriesAndSucceeds() throws IOException {
            byte[] fileBytes = "image bytes".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            Map<String, Object> successResponse = Map.of(
                    "secure_url", "https://res.cloudinary.com/demo/image/upload/v1/success.jpg",
                    "public_id", "success_pub_id"
            );

            when(uploader.upload(eq(fileBytes), anyMap()))
                    .thenThrow(new RuntimeException("Server returned unexpected status code - 502 - <html>Bad Gateway</html>"))
                    .thenReturn(successResponse);

            Map<String, String> result = cloudinaryService.uploadImageForPost(multipartFile);

            assertThat(result).isNotNull();
            assertThat(result.get("url")).isEqualTo("https://res.cloudinary.com/demo/image/upload/v1/success.jpg");
            assertThat(result.get("publicId")).isEqualTo("success_pub_id");
            verify(uploader, times(2)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should exhaust retries on persistent 502 and throw ExternalServiceException after 3 attempts")
        void uploadImageForPost_Transient502Exhaustion_ThrowsExternalServiceException() throws IOException {
            byte[] fileBytes = "image bytes".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            when(uploader.upload(eq(fileBytes), anyMap()))
                    .thenThrow(new RuntimeException("Server returned unexpected status code - 502 - Bad Gateway"));

            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(multipartFile))
                    .isInstanceOf(ExternalServiceException.class)
                    .hasMessageContaining("Image upload failed after 3 attempts due to external service unavailability.");

            verify(uploader, times(3)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should exhaust retries on transient network SocketTimeoutException and throw ExternalServiceException")
        void uploadImageForPost_TransientTimeoutExhaustion_ThrowsExternalServiceException() throws IOException {
            byte[] fileBytes = "image bytes".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            when(uploader.upload(eq(fileBytes), anyMap()))
                    .thenThrow(new SocketTimeoutException("Read timed out"));

            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(multipartFile))
                    .isInstanceOf(ExternalServiceException.class)
                    .hasMessageContaining("Image upload failed after 3 attempts due to external service unavailability.");

            verify(uploader, times(3)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should fail immediately without retry on non-transient HTTP 400 Bad Request")
        void uploadImageForPost_Permanent400_ThrowsImmediatelyWithoutRetry() throws IOException {
            byte[] fileBytes = "corrupt image".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            when(uploader.upload(eq(fileBytes), anyMap()))
                    .thenThrow(new RuntimeException("Server returned unexpected status code - 400 - Invalid image format"));

            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(multipartFile))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Cloudinary HTTP 400 (Bad Request)");

            verify(uploader, times(1)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should throw IllegalStateException when Cloudinary response is missing secure_url or public_id")
        void uploadImageForPost_MissingMetadata_ThrowsIllegalStateException() throws IOException {
            byte[] fileBytes = "valid image".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            when(uploader.upload(eq(fileBytes), anyMap())).thenReturn(Map.of("secure_url", "https://only-url.com"));

            assertThatThrownBy(() -> cloudinaryService.uploadImageForPost(multipartFile))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Cloudinary response missing required secure_url or public_id.");

            verify(uploader, times(1)).upload(eq(fileBytes), anyMap());
        }
    }

    @Nested
    @DisplayName("Upload Image For Profile Picture Tests")
    class UploadImageForProfileImageTests {

        @Test
        @DisplayName("Should successfully upload profile image and return url and publicId")
        void uploadImageForProfileImage_Success() throws IOException {
            byte[] fileBytes = "avatar data".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            Map<String, Object> mockCloudinaryResponse = Map.of(
                    "secure_url", "https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg",
                    "public_id", "avatar_public_id"
            );
            when(uploader.upload(eq(fileBytes), anyMap())).thenReturn(mockCloudinaryResponse);

            Map<String, String> result = cloudinaryService.uploadImageForProfileImage(multipartFile);

            assertThat(result).isNotNull();
            assertThat(result.get("url")).isEqualTo("https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg");
            assertThat(result.get("publicId")).isEqualTo("avatar_public_id");
            verify(uploader, times(1)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when profile picture file is null")
        void uploadImageForProfileImage_NullFile_ThrowsException() {
            assertThatThrownBy(() -> cloudinaryService.uploadImageForProfileImage(null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Cannot upload empty file.");

            verifyNoInteractions(uploader);
        }

        @Test
        @DisplayName("Should throw IllegalArgumentException when profile picture file is empty")
        void uploadImageForProfileImage_EmptyFile_ThrowsException() {
            when(multipartFile.isEmpty()).thenReturn(true);

            assertThatThrownBy(() -> cloudinaryService.uploadImageForProfileImage(multipartFile))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Cannot upload empty file.");

            verifyNoInteractions(uploader);
        }

        @Test
        @DisplayName("Should retry transient 503 and succeed on second attempt for profile image")
        void uploadImageForProfileImage_Transient503ThenSuccess() throws IOException {
            byte[] fileBytes = "avatar data".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);

            Map<String, Object> mockCloudinaryResponse = Map.of(
                    "secure_url", "https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg",
                    "public_id", "avatar_public_id"
            );
            when(uploader.upload(eq(fileBytes), anyMap()))
                    .thenThrow(new RuntimeException("Server returned unexpected status code - 503 - Service Unavailable"))
                    .thenReturn(mockCloudinaryResponse);

            Map<String, String> result = cloudinaryService.uploadImageForProfileImage(multipartFile);

            assertThat(result).isNotNull();
            assertThat(result.get("url")).isEqualTo("https://res.cloudinary.com/demo/image/upload/v1/avatar.jpg");
            verify(uploader, times(2)).upload(eq(fileBytes), anyMap());
        }

        @Test
        @DisplayName("Should throw ExternalServiceException when profile picture upload exhausts retries")
        void uploadImageForProfileImage_Exhaustion_ThrowsExternalServiceException() throws IOException {
            byte[] fileBytes = "avatar data".getBytes();
            when(multipartFile.isEmpty()).thenReturn(false);
            when(multipartFile.getBytes()).thenReturn(fileBytes);
            when(uploader.upload(eq(fileBytes), anyMap())).thenThrow(new IOException("connection reset"));

            assertThatThrownBy(() -> cloudinaryService.uploadImageForProfileImage(multipartFile))
                    .isInstanceOf(ExternalServiceException.class)
                    .hasMessageContaining("Image upload failed after 3 attempts due to external service unavailability.");

            verify(uploader, times(3)).upload(eq(fileBytes), anyMap());
        }
    }

    @Nested
    @DisplayName("Delete Image Tests")
    class DeleteImageTests {

        @Test
        @DisplayName("Should return true when Cloudinary destroy returns ok")
        void deleteImage_Success_ReturnsTrue() throws IOException {
            when(uploader.destroy(eq("public_id_to_delete"), anyMap()))
                    .thenReturn(Map.of("result", "ok"));

            boolean result = cloudinaryService.deleteImage("public_id_to_delete");

            assertThat(result).isTrue();
            verify(uploader).destroy(eq("public_id_to_delete"), anyMap());
        }

        @Test
        @DisplayName("Should return true when Cloudinary destroy returns not found")
        void deleteImage_NotFound_ReturnsTrue() throws IOException {
            when(uploader.destroy(eq("missing_id"), anyMap()))
                    .thenReturn(Map.of("result", "not found"));

            boolean result = cloudinaryService.deleteImage("missing_id");

            assertThat(result).isTrue();
            verify(uploader).destroy(eq("missing_id"), anyMap());
        }

        @Test
        @DisplayName("Should return false when Cloudinary destroy returns error")
        void deleteImage_ErrorResult_ReturnsFalse() throws IOException {
            when(uploader.destroy(eq("error_id"), anyMap()))
                    .thenReturn(Map.of("result", "error"));

            boolean result = cloudinaryService.deleteImage("error_id");

            assertThat(result).isFalse();
            verify(uploader).destroy(eq("error_id"), anyMap());
        }

        @Test
        @DisplayName("Should catch IOException during delete and return false without escaping exception")
        void deleteImage_IOException_ReturnsFalseGracefully() throws IOException {
            when(uploader.destroy(eq("failing_id"), anyMap())).thenThrow(new IOException("Delete failed"));

            boolean result = cloudinaryService.deleteImage("failing_id");

            assertThat(result).isFalse();
            verify(uploader).destroy(eq("failing_id"), anyMap());
        }

        @Test
        @DisplayName("Should return false when publicId is null or blank without calling uploader")
        void deleteImage_NullOrBlank_ReturnsFalse() {
            assertThat(cloudinaryService.deleteImage(null)).isFalse();
            assertThat(cloudinaryService.deleteImage("   ")).isFalse();

            verifyNoInteractions(uploader);
        }
    }
}
