package com.cani.service.eo;

import com.cani.config.PayOSConfig;
import com.cani.dto.subscription.PayOSPaymentResponseDto;
import com.cani.exception.AppException;
import com.cani.service.PayOSService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("PayOSService & PayOSConfig Unit Tests")
class PayOSServiceTest {

    private PayOSConfig payOSConfig;
    private PayOSService payOSService;
    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        payOSConfig = new PayOSConfig();
        payOSConfig.setEndpoint("https://api-merchant.payos.vn");
        payOSConfig.setReturnUrl("http://localhost:5173/eo");
        payOSConfig.setCancelUrl("http://localhost:5173/eo?cancel=true");
        payOSService = new PayOSService(payOSConfig);

        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(payOSService, "restTemplate");
        mockServer = MockRestServiceServer.createServer(restTemplate);
    }

    @Test
    @DisplayName("Thiếu credentials PayOS và không có defaultAccountNumber -> ném AppException 503 rõ ràng, không văng 500")
    void createPaymentRequest_MissingCredentialsAndNoFallback_Throws503AppException() {
        payOSConfig.setClientId("");
        payOSConfig.setApiKey("");
        payOSConfig.setChecksumKey("");
        payOSConfig.setDefaultAccountNumber("");

        assertThatThrownBy(() -> payOSService.createPaymentRequest(
                1000000001L, 85000, "CANI Goi Doanh Nghiep", "Hung", "hung@cani.vn"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessageContaining("PAYOS_CLIENT_ID");
    }

    @Test
    @DisplayName("Thiếu credentials PayOS nhưng có defaultAccountNumber -> fallback VietQR đúng số tiền 85.000đ và checkoutUrl rỗng")
    void createPaymentRequest_MissingCredentialsWithFallbackAccount_ReturnsVietQrWithExactAmount() {
        payOSConfig.setClientId("");
        payOSConfig.setApiKey("");
        payOSConfig.setChecksumKey("");
        payOSConfig.setDefaultAccountNumber("2622014789096");
        payOSConfig.setDefaultAccountName("CANi Platform");
        payOSConfig.setDefaultBin("970422");

        PayOSPaymentResponseDto dto = payOSService.createPaymentRequest(
                1000000002L, 85000, "CANI Goi Doanh Nghiep", "Hung", "hung@cani.vn");

        assertThat(dto.getOrderCode()).isEqualTo(1000000002L);
        assertThat(dto.getAmount()).isEqualTo(85000);
        assertThat(dto.getCheckoutUrl()).isEmpty();
        assertThat(dto.getQrCode()).contains("img.vietqr.io").contains("amount=85000");
    }

    @Test
    @DisplayName("Đủ credentials PayOS và Gateway trả code 00 -> trả về checkoutUrl và đúng amount")
    void createPaymentRequest_ValidCredentialsAndGatewaySuccess_ReturnsCheckoutUrl() {
        payOSConfig.setClientId("client-id-demo");
        payOSConfig.setApiKey("api-key-demo");
        payOSConfig.setChecksumKey("checksum-key-demo-secret");

        String responseJson = """
                {
                  "code": "00",
                  "desc": "success",
                  "data": {
                    "orderCode": 1000000003,
                    "amount": 85000,
                    "description": "CANI Goi Doanh Nghiep",
                    "accountNumber": "2622014789096",
                    "accountName": "CANi Platform",
                    "bin": "970422",
                    "checkoutUrl": "https://pay.payos.vn/web/abc123",
                    "qrCode": "000201010212...",
                    "status": "PENDING"
                  }
                }
                """;

        mockServer.expect(requestTo("https://api-merchant.payos.vn/v2/payment-requests"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        PayOSPaymentResponseDto dto = payOSService.createPaymentRequest(
                1000000003L, 85000, "CANI Goi Doanh Nghiep", "Hung", "hung@cani.vn");

        mockServer.verify();
        assertThat(dto.getOrderCode()).isEqualTo(1000000003L);
        assertThat(dto.getAmount()).isEqualTo(85000);
        assertThat(dto.getCheckoutUrl()).isEqualTo("https://pay.payos.vn/web/abc123");
        assertThat(dto.getQrCode()).isEqualTo("000201010212...");
    }

    @Test
    @DisplayName("verifyWebhookSignature trả về false an toàn khi checksumKey rỗng")
    void verifyWebhookSignature_BlankChecksumKey_ReturnsFalse() {
        payOSConfig.setChecksumKey("");
        assertThat(payOSConfig.verifyWebhookSignature(Map.of("orderCode", 123L), "sig")).isFalse();
    }
}
