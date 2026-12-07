package com.cani.service;

import com.cani.config.PayOSConfig;
import com.cani.dto.subscription.PayOSPaymentResponseDto;
import com.cani.exception.AppException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class PayOSService {

    private final PayOSConfig payOSConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    /**
     * Khởi tạo giao dịch tạo link thanh toán qua PayOS v2 API
     */
    public PayOSPaymentResponseDto createPaymentRequest(
            long orderCode,
            int amount,
            String description,
            String buyerName,
            String buyerEmail
    ) {
        String cleanDesc = description != null ? description.trim() : "CANI DICH VU";
        if (cleanDesc.length() > 25) {
            cleanDesc = cleanDesc.substring(0, 25);
        }

        String cancelUrl = payOSConfig.getCancelUrl() != null ? payOSConfig.getCancelUrl() : "";
        String returnUrl = payOSConfig.getReturnUrl() != null ? payOSConfig.getReturnUrl() : "";

        if (hasPayOSCredentials()) {
            try {
                String signature = payOSConfig.createRequestSignature(amount, cancelUrl, cleanDesc, orderCode, returnUrl);

                Map<String, Object> body = new HashMap<>();
                body.put("orderCode", orderCode);
                body.put("amount", amount);
                body.put("description", cleanDesc);
                body.put("buyerName", buyerName != null ? buyerName : "Khách hàng CANi");
                body.put("buyerEmail", buyerEmail != null ? buyerEmail : "user@cani.vn");
                body.put("cancelUrl", cancelUrl);
                body.put("returnUrl", returnUrl);
                body.put("signature", signature);

                List<Map<String, Object>> items = new ArrayList<>();
                Map<String, Object> item = new HashMap<>();
                item.put("name", cleanDesc);
                item.put("quantity", 1);
                item.put("price", amount);
                items.add(item);
                body.put("items", items);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set("x-client-id", payOSConfig.getClientId());
                headers.set("x-api-key", payOSConfig.getApiKey());

                HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
                String url = payOSConfig.getEndpoint() + "/v2/payment-requests";

                log.info("Gửi yêu cầu tạo liên kết thanh toán PayOS orderCode: {}, amount: {}, desc: {}", orderCode, amount, cleanDesc);
                ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
                log.info("PayOS response: Status={}, Body={}", response.getStatusCode(), response.getBody());

                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode root = objectMapper.readTree(response.getBody());
                    String code = root.path("code").asText("");
                    if ("00".equals(code)) {
                        JsonNode data = root.path("data");
                        String rawQr = data.path("qrCode").asText("");
                        String checkoutUrl = data.path("checkoutUrl").asText("");
                        String accNum = data.path("accountNumber").asText(payOSConfig.getDefaultAccountNumber());
                        String accName = data.path("accountName").asText(payOSConfig.getDefaultAccountName());
                        String bin = data.path("bin").asText(payOSConfig.getDefaultBin());

                        String qrCode = rawQr;
                        if (qrCode.isBlank() && accNum != null && !accNum.isBlank()) {
                            qrCode = buildVietQrUrl(bin, accNum, amount, cleanDesc, accName);
                        }

                        return PayOSPaymentResponseDto.builder()
                                .orderCode(data.path("orderCode").asLong())
                                .amount(data.path("amount").asInt())
                                .description(data.path("description").asText())
                                .accountNumber(accNum)
                                .accountName(accName)
                                .bin(bin)
                                .checkoutUrl(checkoutUrl)
                                .qrCode(qrCode)
                                .status(data.path("status").asText("PENDING"))
                                .build();
                    } else {
                        log.warn(
                                "PayOS trả về mã không thành công: {} - {}",
                                code,
                                root.path("desc").asText()
                        );
                    }
                }
            } catch (Exception e) {
                log.error("Lỗi gọi PayOS API: {}", e.getMessage(), e);
            }
        } else {
            log.warn("Chưa cấu hình đầy đủ PayOS (PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY).");
        }

        // Fallback: Tạo VietQR trực tiếp nếu hệ thống có cấu hình tài khoản mặc định
        String fallbackAccNum = payOSConfig.getDefaultAccountNumber();
        if (fallbackAccNum == null || fallbackAccNum.isBlank()) {
            if (!hasPayOSCredentials()) {
                throw new AppException(
                        "Cổng thanh toán PayOS chưa được cấu hình "
                                + "(thiếu PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY).",
                        HttpStatus.SERVICE_UNAVAILABLE
                );
            }
            throw new AppException(
                    "Không thể khởi tạo phiên thanh toán PayOS VietQR. "
                            + "Vui lòng kiểm tra cấu hình cổng thanh toán hoặc thử lại sau.",
                    HttpStatus.BAD_GATEWAY
            );
        }

        String fallbackAccName = payOSConfig.getDefaultAccountName();
        String fallbackBin = payOSConfig.getDefaultBin();
        String vietQrImage = buildVietQrUrl(fallbackBin, fallbackAccNum, amount, cleanDesc, fallbackAccName);

        return PayOSPaymentResponseDto.builder()
                .orderCode(orderCode)
                .amount(amount)
                .description(cleanDesc)
                .accountNumber(fallbackAccNum)
                .accountName(fallbackAccName)
                .bin(fallbackBin)
                .checkoutUrl("")
                .qrCode(vietQrImage)
                .status("PENDING")
                .build();
    }

    private boolean hasPayOSCredentials() {
        return payOSConfig.getClientId() != null && !payOSConfig.getClientId().isBlank()
                && payOSConfig.getApiKey() != null && !payOSConfig.getApiKey().isBlank()
                && payOSConfig.getChecksumKey() != null && !payOSConfig.getChecksumKey().isBlank();
    }

    private String buildVietQrUrl(String bin, String accNum, int amount, String desc, String accName) {
        String safeBin = (bin != null && !bin.isBlank()) ? bin : "970422";
        String safeAccName = accName != null ? accName : "CANi Platform";
        return "https://img.vietqr.io/image/" + safeBin + "-" + accNum + "-compact2.png?amount="
                + amount + "&addInfo=" + URLEncoder.encode(desc, StandardCharsets.UTF_8)
                + "&accountName=" + URLEncoder.encode(safeAccName, StandardCharsets.UTF_8);
    }

    /**
     * Tra cứu trạng thái giao dịch thanh toán trực tiếp từ PayOS v2 API
     */
    public String getPaymentStatus(long orderCode) {
        Map<String, Object> details = getPaymentOrderDetails(orderCode);
        if (details != null && details.containsKey("status")) {
            return details.get("status").toString();
        }
        return "UNKNOWN";
    }

    /**
     * Tra cứu chi tiết đơn hàng (status, amount, description) từ PayOS v2 API
     */
    public Map<String, Object> getPaymentOrderDetails(long orderCode) {
        if (payOSConfig.getClientId() == null || payOSConfig.getClientId().isBlank()
                || payOSConfig.getApiKey() == null || payOSConfig.getApiKey().isBlank()) {
            return null;
        }
        String url = payOSConfig.getEndpoint() + "/v2/payment-requests/" + orderCode;
        HttpHeaders headers = new HttpHeaders();
        headers.set("x-client-id", payOSConfig.getClientId());
        headers.set("x-api-key", payOSConfig.getApiKey());
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                if ("00".equals(root.path("code").asText())) {
                    JsonNode data = root.path("data");
                    Map<String, Object> map = new HashMap<>();
                    map.put("status", data.path("status").asText("PENDING"));
                    map.put("amount", data.path("amount").asInt());
                    map.put("description", data.path("description").asText(""));
                    return map;
                }
            }
        } catch (Exception e) {
            log.warn("Lỗi kiểm tra trạng thái đơn hàng PayOS {}: {}", orderCode, e.getMessage());
        }
        return null;
    }
}

