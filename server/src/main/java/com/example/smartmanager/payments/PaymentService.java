package com.example.smartmanager.payments;

import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Slf4j
public class PaymentService {

    private static final Set<String> VALID_PLANS = Set.of("PRO", "ENTERPRISE");
    private static final Set<String> VALID_CYCLES = Set.of("monthly", "annual");
    private static final Set<String> VALID_METHODS = Set.of("VNPAY", "PAYPAL", "MOMO", "CREDIT_CARD");

    private final PaymentOrderRepository paymentOrderRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final com.example.smartmanager.email.EmailService emailService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = createRestTemplate();

    @Value("${PAYPAL_CLIENT_ID:}")
    private String paypalClientId;

    @Value("${PAYPAL_CLIENT_SECRET:}")
    private String paypalClientSecret;

    @Value("${PAYPAL_MODE:sandbox}")
    private String paypalMode;

    @Value("${PAYPAL_APP_NAME:Homix}")
    private String paypalAppName;

    @Value("${VNPAY_TMN_CODE:}")
    private String vnpTmnCode;

    @Value("${VNPAY_HASH_SECRET:}")
    private String vnpHashSecret;

    @Value("${VNPAY_PAY_URL:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}")
    private String vnpPayUrl;

    @Value("${VNPAY_RETURN_URL:http://localhost:3000/checkout}")
    private String vnpReturnUrl;

    @Value("${MOMO_SECRET_KEY:}")
    private String momoSecretKey;

    @Value("${app.public-url:http://localhost:3000}")
    private String appPublicUrl;

    @Value("${app.payment.allow-mock:false}")
    private boolean allowMockPayment;

    public PaymentService(
            PaymentOrderRepository paymentOrderRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            com.example.smartmanager.email.EmailService emailService
    ) {
        this.paymentOrderRepository = paymentOrderRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.emailService = emailService;
    }

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(15000);
        return new RestTemplate(factory);
    }

    public boolean isAllowMockPayment() {
        return allowMockPayment;
    }

    public boolean isMomoConfigured() {
        return momoSecretKey != null && !momoSecretKey.isBlank();
    }

    @Transactional
    public PaymentOrderEntity createOrder(
            String userId,
            String planType,
            String billingCycle,
            String paymentMethod,
            String voucherCode
    ) {
        return createOrder(userId, planType, billingCycle, paymentMethod, voucherCode, "127.0.0.1");
    }

    @Transactional
    public PaymentOrderEntity createOrder(
            String userId,
            String planType,
            String billingCycle,
            String paymentMethod,
            String voucherCode,
            String clientIp
    ) {
        UUID uId = UUID.fromString(userId);

        String normalizedPlan = planType != null ? planType.trim().toUpperCase(Locale.ROOT) : "PRO";
        String normalizedCycle = billingCycle != null ? billingCycle.trim().toLowerCase(Locale.ROOT) : "annual";
        String normalizedMethod = paymentMethod != null ? paymentMethod.trim().toUpperCase(Locale.ROOT) : "VNPAY";

        if (!VALID_PLANS.contains(normalizedPlan)) {
            throw new IllegalArgumentException("Gói dịch vụ không hợp lệ. Chỉ chấp nhận PRO hoặc ENTERPRISE.");
        }
        if (!VALID_CYCLES.contains(normalizedCycle)) {
            throw new IllegalArgumentException("Chu kỳ thanh toán không hợp lệ. Chỉ chấp nhận monthly hoặc annual.");
        }
        if (!VALID_METHODS.contains(normalizedMethod)) {
            throw new IllegalArgumentException("Phương thức thanh toán không được hỗ trợ.");
        }

        // Price calculation (VND)
        long basePrice = "ENTERPRISE".equals(normalizedPlan)
                ? ("annual".equals(normalizedCycle) ? 399000L : 499000L)
                : ("annual".equals(normalizedCycle) ? 159000L : 199000L);

        double discount = 0.0;
        String normalizedVoucher = (voucherCode != null && !voucherCode.isBlank()) ? voucherCode.trim().toUpperCase(Locale.ROOT) : null;
        if ("HOMIX2026".equals(normalizedVoucher)) {
            discount = 0.20;
        }

        long finalAmount = Math.max(0L, Math.round(basePrice * (1.0 - discount)));
        String txnRef = "HOMIX_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);

        PaymentOrderEntity order = new PaymentOrderEntity();
        order.setUserId(uId);
        order.setPlanType(normalizedPlan);
        order.setBillingCycle(normalizedCycle);
        order.setAmount(finalAmount);
        order.setCurrency("VND");
        order.setPaymentMethod(normalizedMethod);
        order.setStatus("PENDING");
        order.setTransactionId(txnRef);
        order.setVoucherCode(normalizedVoucher);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());

        String qrData = "HOMIX_PAYMENT_" + txnRef + "_" + finalAmount;

        if ("VNPAY".equals(normalizedMethod)) {
            String safeIp = (clientIp != null && !clientIp.isBlank()) ? clientIp : "127.0.0.1";
            String vnpUrl = buildVnPayUrl(txnRef, finalAmount, safeIp);
            order.setPaymentUrl(vnpUrl);
            order.setQrCodeUrl("https://api.qrserver.com/v1/create-qr-code/?size=220x220&data=" + URLEncoder.encode("VNPAY:" + vnpUrl, StandardCharsets.UTF_8));
        } else if ("MOMO".equals(normalizedMethod)) {
            order.setPaymentUrl(null);
            order.setQrCodeUrl("https://api.qrserver.com/v1/create-qr-code/?size=220x220&data=" + URLEncoder.encode("MOMO:" + qrData, StandardCharsets.UTF_8));
        } else if ("PAYPAL".equals(normalizedMethod)) {
            double usdAmount = calculateExpectedUsdAmount(normalizedPlan, normalizedCycle, normalizedVoucher);
            String itemName = URLEncoder.encode("Homix " + normalizedPlan + " VIP Subscription (" + normalizedCycle + ")", StandardCharsets.UTF_8);
            String encodedTxn = URLEncoder.encode(txnRef, StandardCharsets.UTF_8);
            String normalizedPublic = appPublicUrl != null && appPublicUrl.endsWith("/")
                    ? appPublicUrl.substring(0, appPublicUrl.length() - 1)
                    : (appPublicUrl != null ? appPublicUrl : "http://localhost:3000");
            String returnUrl = URLEncoder.encode(normalizedPublic + "/checkout?status=success", StandardCharsets.UTF_8);
            String paypalWebBase = "live".equalsIgnoreCase(paypalMode)
                    ? "https://www.paypal.com/cgi-bin/webscr"
                    : "https://www.sandbox.paypal.com/cgi-bin/webscr";
            order.setPaymentUrl(paypalWebBase + "?cmd=_xclick&item_name=" + itemName + "&amount=" + String.format(Locale.US, "%.2f", usdAmount) + "&currency_code=USD&custom=" + encodedTxn + "&return=" + returnUrl);
            order.setQrCodeUrl("https://api.qrserver.com/v1/create-qr-code/?size=220x220&data=" + URLEncoder.encode("PAYPAL_APP:" + paypalAppName + "|ORDER:" + txnRef, StandardCharsets.UTF_8));
        } else {
            order.setPaymentUrl(null);
            order.setQrCodeUrl("https://api.qrserver.com/v1/create-qr-code/?size=220x220&data=" + URLEncoder.encode("VIETQR:" + qrData, StandardCharsets.UTF_8));
        }

        return paymentOrderRepository.save(order);
    }

    public double calculateExpectedUsdAmount(String planType, String billingCycle, String voucherCode) {
        double baseUsd = "ENTERPRISE".equalsIgnoreCase(planType)
                ? ("annual".equalsIgnoreCase(billingCycle) ? 19.99 : 24.99)
                : ("annual".equalsIgnoreCase(billingCycle) ? 7.99 : 9.99);
        double discount = "HOMIX2026".equalsIgnoreCase(voucherCode) ? 0.20 : 0.0;
        return Math.max(0.01, Math.round(baseUsd * (1.0 - discount) * 100.0) / 100.0);
    }

    private String buildVnPayUrl(String txnRef, long amount, String clientIp) {
        if (vnpTmnCode == null || vnpTmnCode.isBlank() || vnpHashSecret == null || vnpHashSecret.isBlank()) {
            log.warn("Chưa cấu hình VNPAY_TMN_CODE hoặc VNPAY_HASH_SECRET");
            return vnpPayUrl;
        }
        try {
            Map<String, String> vnpParams = new HashMap<>();
            vnpParams.put("vnp_Version", "2.1.0");
            vnpParams.put("vnp_Command", "pay");
            vnpParams.put("vnp_TmnCode", vnpTmnCode);
            vnpParams.put("vnp_Amount", String.valueOf(amount * 100));
            vnpParams.put("vnp_CurrCode", "VND");
            vnpParams.put("vnp_TxnRef", txnRef);
            vnpParams.put("vnp_OrderInfo", "Thanh toan don hang Homix " + txnRef);
            vnpParams.put("vnp_OrderType", "other");
            vnpParams.put("vnp_Locale", "vn");
            vnpParams.put("vnp_ReturnUrl", vnpReturnUrl);
            vnpParams.put("vnp_IpAddr", clientIp);

            Calendar cld = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
            SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
            formatter.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
            vnpParams.put("vnp_CreateDate", formatter.format(cld.getTime()));

            cld.add(Calendar.MINUTE, 15);
            vnpParams.put("vnp_ExpireDate", formatter.format(cld.getTime()));

            List<String> fieldNames = new ArrayList<>(vnpParams.keySet());
            Collections.sort(fieldNames);

            StringBuilder hashData = new StringBuilder();
            StringBuilder query = new StringBuilder();

            for (String fieldName : fieldNames) {
                String fieldValue = vnpParams.get(fieldName);
                if (fieldValue != null && !fieldValue.isEmpty()) {
                    if (hashData.length() > 0) {
                        hashData.append('&');
                        query.append('&');
                    }
                    String encodedVal = URLEncoder.encode(fieldValue, StandardCharsets.US_ASCII);
                    hashData.append(fieldName).append('=').append(encodedVal);
                    query.append(URLEncoder.encode(fieldName, StandardCharsets.US_ASCII)).append('=').append(encodedVal);
                }
            }

            String vnpSecureHash = hmacSHA512(vnpHashSecret, hashData.toString());
            return vnpPayUrl + "?" + query + "&vnp_SecureHash=" + vnpSecureHash;
        } catch (Exception e) {
            log.error("Lỗi tạo URL thanh toán VNPay: {}", e.getMessage());
            return vnpPayUrl;
        }
    }

    private String hmacSHA512(String key, String data) {
        try {
            Mac hmac512 = Mac.getInstance("HmacSHA512");
            SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512");
            hmac512.init(secretKey);
            byte[] result = hmac512.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(2 * result.length);
            for (byte b : result) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tính toán chữ ký HMAC-SHA512", ex);
        }
    }

    private String hmacSHA256(String key, String data) {
        try {
            Mac hmac256 = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            hmac256.init(secretKey);
            byte[] result = hmac256.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(2 * result.length);
            for (byte b : result) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tính toán chữ ký HMAC-SHA256", ex);
        }
    }

    /**
     * Đối soát chữ ký số HMAC-SHA512 từ VNPay Return / IPN Callback
     */
    public boolean verifyVnPayHash(Map<String, String> params) {
        if (params == null || params.isEmpty() || vnpHashSecret == null || vnpHashSecret.isBlank()) {
            return false;
        }
        String vnpSecureHash = params.get("vnp_SecureHash");
        if (vnpSecureHash == null || vnpSecureHash.trim().isEmpty()) {
            return false;
        }

        Map<String, String> fields = new HashMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getKey() != null && entry.getKey().startsWith("vnp_")) {
                fields.put(entry.getKey(), entry.getValue());
            }
        }
        fields.remove("vnp_SecureHash");
        fields.remove("vnp_SecureHashType");

        List<String> fieldNames = new ArrayList<>(fields.keySet());
        Collections.sort(fieldNames);

        StringBuilder hashData = new StringBuilder();
        for (String fieldName : fieldNames) {
            String fieldValue = fields.get(fieldName);
            if (fieldValue != null && !fieldValue.isEmpty()) {
                if (hashData.length() > 0) {
                    hashData.append('&');
                }
                hashData.append(fieldName).append('=').append(URLEncoder.encode(fieldValue, StandardCharsets.US_ASCII));
            }
        }

        String calculatedHash = hmacSHA512(vnpHashSecret, hashData.toString());
        return MessageDigest.isEqual(
                calculatedHash.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                vnpSecureHash.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Kiểm tra toàn diện tham số callback/return từ VNPay cho một đơn hàng cụ thể.
     */
    public void verifyVnPayOrderCallback(PaymentOrderEntity order, Map<String, String> params) {
        if (!verifyVnPayHash(params)) {
            throw new IllegalArgumentException("Chữ ký giao dịch VNPay không hợp lệ hoặc bị thiếu.");
        }
        String responseCode = params.get("vnp_ResponseCode");
        if (!"00".equals(responseCode)) {
            throw new IllegalArgumentException("Giao dịch VNPay chưa hoàn tất (Mã: " + responseCode + ").");
        }
        String txnStatus = params.get("vnp_TransactionStatus");
        if (txnStatus != null && !"00".equals(txnStatus)) {
            throw new IllegalArgumentException("Trạng thái giao dịch VNPay không thành công (Status: " + txnStatus + ").");
        }
        String vnpTxnRef = params.get("vnp_TxnRef");
        if (vnpTxnRef == null || !vnpTxnRef.equals(order.getTransactionId())) {
            throw new IllegalArgumentException("Mã giao dịch VNPay không khớp với đơn hàng.");
        }
        String vnpAmount = params.get("vnp_Amount");
        long expectedAmount = order.getAmount() * 100L;
        if (vnpAmount == null || !String.valueOf(expectedAmount).equals(vnpAmount.trim())) {
            throw new IllegalArgumentException("Số tiền thanh toán VNPay không khớp với giá trị đơn hàng.");
        }
        String tmnCode = params.get("vnp_TmnCode");
        if (vnpTmnCode != null && !vnpTmnCode.isBlank() && tmnCode != null && !vnpTmnCode.equals(tmnCode)) {
            throw new IllegalArgumentException("Mã đối tác VNPay (vnp_TmnCode) không hợp lệ.");
        }
    }

    /**
     * Xác thực chữ ký HMAC-SHA256 của MoMo IPN
     */
    public boolean verifyMomoIpnSignature(Map<String, Object> body) {
        if (!isMomoConfigured() || body == null) {
            return false;
        }
        Object sigObj = body.get("signature");
        if (sigObj == null || sigObj.toString().isBlank()) {
            return false;
        }
        String rawSignature = String.format(
                "accessKey=%s&amount=%s&extraData=%s&message=%s&orderId=%s&orderInfo=%s&orderType=%s&partnerCode=%s&payType=%s&requestId=%s&responseTime=%s&resultCode=%s&transId=%s",
                String.valueOf(body.getOrDefault("accessKey", "")),
                String.valueOf(body.getOrDefault("amount", "")),
                String.valueOf(body.getOrDefault("extraData", "")),
                String.valueOf(body.getOrDefault("message", "")),
                String.valueOf(body.getOrDefault("orderId", "")),
                String.valueOf(body.getOrDefault("orderInfo", "")),
                String.valueOf(body.getOrDefault("orderType", "")),
                String.valueOf(body.getOrDefault("partnerCode", "")),
                String.valueOf(body.getOrDefault("payType", "")),
                String.valueOf(body.getOrDefault("requestId", "")),
                String.valueOf(body.getOrDefault("responseTime", "")),
                String.valueOf(body.getOrDefault("resultCode", "")),
                String.valueOf(body.getOrDefault("transId", ""))
        );
        String expected = hmacSHA256(momoSecretKey, rawSignature);
        return MessageDigest.isEqual(
                expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                sigObj.toString().trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Xác thực và Capture đơn hàng PayPal trực tiếp qua PayPal Orders v2 REST API
     */
    @Transactional
    public PaymentOrderEntity captureAndVerifyPayPalOrder(String orderIdOrTxnId, String paypalOrderId) {
        if (paypalOrderId == null || paypalOrderId.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã đơn hàng PayPal (paypalOrderId) để đối soát.");
        }
        if (paypalClientId == null || paypalClientId.isBlank() || paypalClientSecret == null || paypalClientSecret.isBlank()) {
            throw new IllegalStateException("Hệ thống chưa cấu hình đầy đủ PAYPAL_CLIENT_ID và PAYPAL_CLIENT_SECRET.");
        }

        PaymentOrderEntity existingOrder = getOrderById(orderIdOrTxnId);
        if (!"PAYPAL".equalsIgnoreCase(existingOrder.getPaymentMethod())) {
            throw new IllegalArgumentException("Đơn hàng này không sử dụng phương thức thanh toán PayPal.");
        }
        if ("COMPLETED".equalsIgnoreCase(existingOrder.getStatus())) {
            return existingOrder;
        }

        String apiBase = "live".equalsIgnoreCase(paypalMode)
                ? "https://api-m.paypal.com"
                : "https://api-m.sandbox.paypal.com";

        String accessToken = fetchPayPalAccessToken(apiBase);
        JsonNode orderNode = captureOrFetchPayPalOrder(apiBase, accessToken, paypalOrderId.trim());

        String status = orderNode.path("status").asText("");
        if (!"COMPLETED".equalsIgnoreCase(status)) {
            throw new IllegalArgumentException("Giao dịch PayPal chưa hoàn tất (Trạng thái: " + status + ").");
        }

        double expectedUsd = calculateExpectedUsdAmount(
                existingOrder.getPlanType(),
                existingOrder.getBillingCycle(),
                existingOrder.getVoucherCode()
        );
        double paidUsd = extractPayPalPaidAmount(orderNode);
        if (paidUsd + 0.01 < expectedUsd) {
            throw new IllegalArgumentException("Số tiền PayPal thanh toán (" + paidUsd + " USD) không khớp yêu cầu (" + expectedUsd + " USD).");
        }

        return confirmAndCompleteOrder(existingOrder.getId().toString());
    }

    private String fetchPayPalAccessToken(String apiBase) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            String basic = Base64.getEncoder().encodeToString(
                    (paypalClientId + ":" + paypalClientSecret).getBytes(StandardCharsets.UTF_8)
            );
            headers.set("Authorization", "Basic " + basic);
            HttpEntity<String> req = new HttpEntity<>("grant_type=client_credentials", headers);
            ResponseEntity<String> res = restTemplate.postForEntity(apiBase + "/v1/oauth2/token", req, String.class);
            JsonNode json = objectMapper.readTree(res.getBody());
            String token = json.path("access_token").asText("");
            if (token.isBlank()) {
                throw new IllegalStateException("Không thể lấy access_token từ PayPal.");
            }
            return token;
        } catch (Exception e) {
            throw new IllegalStateException("Xác thực API PayPal thất bại: " + e.getMessage(), e);
        }
    }

    private JsonNode captureOrFetchPayPalOrder(String apiBase, String accessToken, String paypalOrderId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);
        String safeOrderId = URLEncoder.encode(paypalOrderId, StandardCharsets.UTF_8);
        try {
            ResponseEntity<String> captureRes = restTemplate.postForEntity(
                    apiBase + "/v2/checkout/orders/" + safeOrderId + "/capture",
                    new HttpEntity<>("{}", headers),
                    String.class
            );
            return objectMapper.readTree(captureRes.getBody());
        } catch (HttpClientErrorException ex) {
            // If client SDK already captured, verify order details directly from PayPal
            if (ex.getStatusCode().value() == 422 && ex.getResponseBodyAsString().contains("ORDER_ALREADY_CAPTURED")) {
                try {
                    ResponseEntity<String> getRes = restTemplate.exchange(
                            apiBase + "/v2/checkout/orders/" + safeOrderId,
                            HttpMethod.GET,
                            new HttpEntity<>(headers),
                            String.class
                    );
                    return objectMapper.readTree(getRes.getBody());
                } catch (Exception inner) {
                    throw new IllegalArgumentException("Không thể đối soát trạng thái đơn PayPal: " + inner.getMessage());
                }
            }
            throw new IllegalArgumentException("PayPal từ chối xác nhận giao dịch: " + ex.getStatusCode());
        } catch (Exception e) {
            throw new IllegalArgumentException("Lỗi kết nối đối soát PayPal: " + e.getMessage());
        }
    }

    private double extractPayPalPaidAmount(JsonNode orderNode) {
        JsonNode unit = orderNode.path("purchase_units").path(0);
        String capturedVal = unit.path("payments").path("captures").path(0).path("amount").path("value").asText("");
        if (capturedVal.isBlank()) {
            capturedVal = unit.path("amount").path("value").asText("");
        }
        try {
            return Double.parseDouble(capturedVal);
        } catch (Exception e) {
            return 0.0;
        }
    }

    @Transactional
    public PaymentOrderEntity confirmAndCompleteOrder(String orderIdOrTxnId) {
        if (orderIdOrTxnId == null || orderIdOrTxnId.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã đơn hàng thanh toán");
        }

        PaymentOrderEntity order = null;
        try {
            UUID id = UUID.fromString(orderIdOrTxnId);
            order = paymentOrderRepository.findByIdForUpdate(id)
                    .or(() -> paymentOrderRepository.findById(id))
                    .orElse(null);
        } catch (IllegalArgumentException e) {
            order = paymentOrderRepository.findByTransactionIdForUpdate(orderIdOrTxnId)
                    .or(() -> paymentOrderRepository.findByTransactionId(orderIdOrTxnId))
                    .orElse(null);
        }

        if (order == null) {
            throw new IllegalArgumentException("Không tìm thấy đơn hàng thanh toán: " + orderIdOrTxnId);
        }

        if ("COMPLETED".equalsIgnoreCase(order.getStatus())) {
            return order;
        }

        order.setStatus("COMPLETED");
        order.setUpdatedAt(LocalDateTime.now());
        PaymentOrderEntity savedOrder = paymentOrderRepository.save(order);

        Optional<UserEntity> userOpt = userRepository.findById(savedOrder.getUserId());
        if (userOpt.isPresent()) {
            UserEntity user = userOpt.get();
            user.setSubscriptionPlan(savedOrder.getPlanType());
            int days = "annual".equalsIgnoreCase(savedOrder.getBillingCycle()) ? 365 : 30;
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime baseDate = (user.getSubscriptionExpiresAt() != null && user.getSubscriptionExpiresAt().isAfter(now))
                    ? user.getSubscriptionExpiresAt()
                    : now;
            user.setSubscriptionExpiresAt(baseDate.plusDays(days));
            userRepository.save(user);

            final String targetUserId = user.getId().toString();
            final String targetEmail = user.getEmail();
            final String targetFullname = user.getFullname();
            final String plan = savedOrder.getPlanType();
            final String cycle = savedOrder.getBillingCycle();
            final String amountText = savedOrder.getAmount() + " VND";
            final String txId = savedOrder.getTransactionId();

            Runnable postCommitTask = () -> {
                try {
                    notificationService.createNotification(
                            targetUserId,
                            "Nâng cấp gói dịch vụ thành công!",
                            "Chúc mừng! Bạn đã nâng cấp thành công gói dịch vụ Homix v2.0 " + plan + " (" + cycle + ").",
                            "SYSTEM"
                    );
                } catch (Exception e) {
                    log.warn("Failed to send subscription upgrade notification: {}", e.getMessage());
                }
                try {
                    emailService.sendPaymentSuccessEmail(targetEmail, targetFullname, plan, amountText, txId);
                } catch (Exception e) {
                    log.warn("Failed to send subscription upgrade email: {}", e.getMessage());
                }
            };

            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        postCommitTask.run();
                    }
                });
            } else {
                postCommitTask.run();
            }
        }

        return savedOrder;
    }

    public PaymentOrderEntity getOrderById(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Mã đơn hàng không được để trống");
        }
        try {
            UUID id = UUID.fromString(orderId);
            return paymentOrderRepository.findById(id)
                    .orElseThrow(() -> new NoSuchElementException("Đơn hàng không tồn tại: " + orderId));
        } catch (IllegalArgumentException notUuid) {
            return paymentOrderRepository.findByTransactionId(orderId)
                    .orElseThrow(() -> new NoSuchElementException("Đơn hàng không tồn tại: " + orderId));
        }
    }

    public List<PaymentOrderEntity> getUserOrders(String userId) {
        return paymentOrderRepository.findByUserIdOrderByCreatedAtDesc(UUID.fromString(userId));
    }

    @Transactional
    public void cancelSubscription(String userId) {
        UUID uId = UUID.fromString(userId);
        UserEntity user = userRepository.findById(uId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông tin người dùng"));

        user.setSubscriptionPlan("FREE");
        user.setSubscriptionExpiresAt(null);
        userRepository.save(user);

        final String targetUserId = user.getId().toString();
        Runnable postCommitTask = () -> {
            try {
                notificationService.createNotification(
                        targetUserId,
                        "Đã hủy gói dịch vụ thành công",
                        "Bạn đã hủy gói dịch vụ trả phí thành công. Tài khoản của bạn đã chuyển về Gói Miễn Phí (FREE). Bạn có thể đổi gói bất kỳ lúc nào.",
                        "SYSTEM"
                );
            } catch (Exception e) {
                log.warn("Failed to send subscription cancellation notification: {}", e.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    postCommitTask.run();
                }
            });
        } else {
            postCommitTask.run();
        }
    }
}
