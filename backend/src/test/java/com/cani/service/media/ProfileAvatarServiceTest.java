package com.cani.service.media;

import com.cani.entity.User;
import com.cani.exception.BadRequestException;
import com.cani.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileAvatarServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CloudinaryStorageService cloudinaryStorageService;

    @InjectMocks
    private ProfileAvatarService profileAvatarService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(profileAvatarService, "cloudinaryStorageService", cloudinaryStorageService);
    }

    @Test
    @DisplayName("1. uploadAvatar hợp lệ đẩy lên Cloudinary và lưu avatarUrl vào User")
    void uploadAvatar_ValidPng_UpdatesUserAvatarUrl() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = User.builder().userId(userId).fullName("Nguyễn Văn A").build();
        byte[] validPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", validPng);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cloudinaryStorageService.uploadWithFallback(
                eq("avatars"),
                eq("user_" + userId),
                any(),
                eq("avatars"),
                eq(ProfileAvatarService.LOCAL_AVATAR_DIR),
                eq(ProfileAvatarService.LOCAL_AVATAR_URL_PREFIX),
                any(),
                eq(file)
        )).thenReturn("https://res.cloudinary.com/demo/image/upload/v1/cani/avatars/user_" + userId + ".png");

        String url = profileAvatarService.uploadAvatar(userId, file);

        assertThat(url).startsWith("https://res.cloudinary.com/");
        assertThat(user.getAvatarUrl()).isEqualTo(url);
        verify(userRepository).save(user);
    }

    @Test
    @DisplayName("2. removeAvatar xóa avatarUrl trong User và gọi destroy trên Cloudinary")
    void removeAvatar_ClearsUserAndCallsDestroy() {
        UUID userId = UUID.randomUUID();
        String oldUrl = "https://res.cloudinary.com/demo/image/upload/v1/cani/avatars/user_" + userId + ".png";
        User user = User.builder().userId(userId).fullName("Nguyễn Văn A").avatarUrl(oldUrl).build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        profileAvatarService.removeAvatar(userId);

        assertThat(user.getAvatarUrl()).isNull();
        verify(userRepository).save(user);
        verify(cloudinaryStorageService).destroyByUrlQuietly(oldUrl);
    }

    @Test
    @DisplayName("3. loadLocalAvatar chặn Path Traversal")
    void loadLocalAvatar_PathTraversal_ThrowsBadRequest() {
        assertThatThrownBy(() -> profileAvatarService.loadLocalAvatar("../secret.txt"))
                .isInstanceOf(BadRequestException.class);
    }
}
