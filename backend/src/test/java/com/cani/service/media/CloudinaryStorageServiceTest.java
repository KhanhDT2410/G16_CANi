package com.cani.service.media;

import com.cani.config.CloudinaryProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudinaryStorageServiceTest {

    @Test
    @DisplayName("1. Khi chưa cấu hình Cloudinary trả về Optional.empty() không gọi mạng")
    void uploadPublicImage_WhenDisabled_ReturnsEmpty() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(false);
        CloudinaryStorageService service = new CloudinaryStorageService(props);

        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1, 2, 3});
        assertThat(service.uploadPublicImage("avatars", "user_1", file)).isEmpty();
    }

    @Test
    @DisplayName("2. Ký tham số Cloudinary đúng chuẩn SHA-1 theo thứ tự alphabet")
    void signParams_ComputesExpectedSha1() throws Exception {
        CloudinaryProperties props = new CloudinaryProperties();
        CloudinaryStorageService service = new CloudinaryStorageService(props);

        TreeMap<String, String> params = new TreeMap<>();
        params.put("timestamp", "1315588621");
        params.put("public_id", "sample_image");
        params.put("eager", "w_400,h_300,c_pad|w_260,h_200,c_crop");

        // Chuỗi chuẩn Cloudinary phải sắp xếp alphabet: eager=...&public_id=...&timestamp=... + apiSecret
        String expectedRaw = "eager=w_400,h_300,c_pad|w_260,h_200,c_crop&public_id=sample_image&timestamp=1315588621abcd";
        byte[] expectedDigest = java.security.MessageDigest.getInstance("SHA-1")
                .digest(expectedRaw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String expectedHex = java.util.HexFormat.of().formatHex(expectedDigest);

        String sig = service.signParams(params, "abcd");
        assertThat(sig).isEqualTo(expectedHex);
    }

    @Test
    @DisplayName("3. Upload thành công trả về secure_url từ Cloudinary")
    void uploadPublicImage_Success_ReturnsSecureUrl() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);
        props.setCloudName("cani-cloud");
        props.setApiKey("key123");
        props.setApiSecret("secret456");
        props.setFolderPrefix("cani");

        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.cloudinary.com/v1_1");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.cloudinary.com/v1_1/cani-cloud/image/upload"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"secure_url\":\"https://res.cloudinary.com/cani-cloud/image/upload/v1/cani/avatars/user_1.png\"}",
                        MediaType.APPLICATION_JSON
                ));

        CloudinaryStorageService service = new CloudinaryStorageService(props, builder.build());
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[]{1, 2, 3});

        Optional<String> url = service.uploadPublicImage("avatars", "user_1", file);
        assertThat(url).contains("https://res.cloudinary.com/cani-cloud/image/upload/v1/cani/avatars/user_1.png");
        server.verify();
    }

    @Test
    @DisplayName("4. Trích xuất public_id từ Cloudinary URL bỏ version và phần mở rộng")
    void extractPublicId_ParsesCorrectly() {
        CloudinaryProperties props = new CloudinaryProperties();
        CloudinaryStorageService service = new CloudinaryStorageService(props);

        Optional<String> id = service.extractPublicId(
                "https://res.cloudinary.com/cani-cloud/image/upload/v1700000123/cani/avatars/user_1.webp",
                "cani-cloud"
        );
        assertThat(id).contains("cani/avatars/user_1");
    }
}
