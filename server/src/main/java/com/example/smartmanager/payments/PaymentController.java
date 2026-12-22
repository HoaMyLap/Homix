package com.example.smartmanager.payments;

import com.example.smartmanager.auth.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/create-order")
    public ResponseEntity<?> createOrder(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestBody Map<String, String> request,
            HttpServletRequest servletRequest
    ) {
        if (userPrincipal == null || userPrincipal.getId() == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để thực hiện thanh toán đơn hàng."));
        }
        String userId = userPrincipal.getId();

        String planType = request.get("planType");
        if (planType == null || planType.isBlank()) planType = "PRO";
        String billingCycle = request.get("billingCycle");
        if (billingCycle == null || billingCycle.isBlank()) billingCycle = "annual";
        String paymentMethod = request.get("paymentMethod");
        if (paymentMethod == null || paymentMethod.isBlank()) paymentMethod = "VNPAY";
        String voucherCode = request.get("voucherCode");

        String clientIp = servletRequest.getHeader("X-Real-IP");
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = servletRequest.getRemoteAddr();
        }

        PaymentOrderEntity order = paymentService.createOrder(
                userId,
                planType,
                billingCycle,
                paymentMethod,
                voucherCode,
                clientIp
        );

        return ResponseEntity.ok(order);
    }

    @PostMapping("/confirm-payment")
    public ResponseEntity<?> confirmPayment(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestBody Map<String, String> request
    ) {
        if (userPrincipal == null || userPrincipal.getId() == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để xác nhận thanh toán."));
        }

        String orderId = request.get("orderId");
        if (orderId == null || orderId.trim().isEmpty()) {
            orderId = request.get("transactionId");
        }
        if (orderId == null || orderId.trim().isEmpty()) {
            orderId = request.get("vnp_TxnRef");
        }
        if (orderId == null || orderId.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Thiếu mã đơn hàng thanh toán."));
        }

        PaymentOrderEntity existingOrder;
        try {
            existingOrder = paymentService.getOrderById(orderId);
        } catch (NoSuchElementException | IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }

        if (!existingOrder.getUserId().toString().equals(userPrincipal.getId())) {
            return ResponseEntity.status(403).body(Map.of("error", "Bạn không có quyền xác nhận đơn hàng của người khác."));
        }

        String method = existingOrder.getPaymentMethod() != null ? existingOrder.getPaymentMethod().toUpperCase() : "";
        switch (method) {
            case "VNPAY" -> {
                try {
                    paymentService.verifyVnPayOrderCallback(existingOrder, request);
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
                }
            }
            case "CREDIT_CARD" -> {
                if (!paymentService.isAllowMockPayment()) {
                    return ResponseEntity.status(403).body(Map.of("error", "Thanh toán thẻ trực tiếp chưa được kích hoạt trên môi trường sản phẩm."));
                }
            }
            case "PAYPAL" -> {
                return ResponseEntity.badRequest().body(Map.of("error", "Đơn hàng PayPal phải được xác nhận qua /api/payments/paypal/capture kèm paypalOrderId."));
            }
            default -> {
                return ResponseEntity.badRequest().body(Map.of("error", "Phương thức " + method + " chỉ được xác nhận tự động qua IPN/Webhook hợp lệ."));
            }
        }

        PaymentOrderEntity completed = paymentService.confirmAndCompleteOrder(existingOrder.getId().toString());
        return ResponseEntity.ok(completed);
    }

    @GetMapping("/order-status/{orderId}")
    public ResponseEntity<?> getOrderStatus(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @PathVariable("orderId") String orderId
    ) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập."));
        }
        PaymentOrderEntity order;
        try {
            order = paymentService.getOrderById(orderId);
        } catch (NoSuchElementException | IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
        if (!order.getUserId().toString().equals(userPrincipal.getId())) {
            return ResponseEntity.status(403).body(Map.of("error", "Không có quyền truy cập đơn hàng này."));
        }
        Map<String, Object> response = new HashMap<>();
        response.put("orderId", order.getId());
        response.put("transactionId", order.getTransactionId());
        response.put("status", order.getStatus());
        response.put("planType", order.getPlanType());
        response.put("amount", order.getAmount());
        response.put("paymentMethod", order.getPaymentMethod());
        response.put("updatedAt", order.getUpdatedAt());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/user-orders")
    public ResponseEntity<?> getUserOrders(
            @AuthenticationPrincipal UserPrincipal userPrincipal
    ) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập."));
        }
        return ResponseEntity.ok(paymentService.getUserOrders(userPrincipal.getId()));
    }

    @PostMapping("/cancel-subscription")
    public ResponseEntity<?> cancelSubscription(
            @AuthenticationPrincipal UserPrincipal userPrincipal
    ) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để thực hiện thao tác này."));
        }
        var updated = paymentService.cancelSubscription(userPrincipal.getId());
        Map<String, Object> response = new HashMap<>();
        response.put("message", "Đã hủy tự động gia hạn gói dịch vụ thành công. Gói hiện tại vẫn tiếp tục sử dụng đến hết hạn.");
        response.put("subscriptionPlan", updated.getSubscriptionPlan());
        response.put("subscriptionExpiresAt", updated.getSubscriptionExpiresAt() != null ? updated.getSubscriptionExpiresAt().toString() : "");
        response.put("subscriptionAutoRenew", Boolean.TRUE.equals(updated.getSubscriptionAutoRenew()));
        return ResponseEntity.ok(response);
    }

    // =========================================================================
    // GATEWAY CALLBACKS & WEBHOOK IPN ENDPOINTS
    // =========================================================================

    @GetMapping("/vnpay/callback")
    public ResponseEntity<Map<String, String>> vnpayCallback(
            @RequestParam Map<String, String> allParams
    ) {
        Map<String, String> res = new HashMap<>();
        String txnRef = allParams.get("vnp_TxnRef");
        if (txnRef == null || txnRef.isBlank()) {
            res.put("status", "FAILED");
            res.put("message", "Thiếu mã giao dịch vnp_TxnRef");
            return ResponseEntity.badRequest().body(res);
        }

        try {
            PaymentOrderEntity order = paymentService.getOrderById(txnRef);
            paymentService.verifyVnPayOrderCallback(order, allParams);
            paymentService.confirmAndCompleteOrder(order.getId().toString());
            res.put("status", "SUCCESS");
            res.put("message", "Giao dịch VNPay thành công");
            return ResponseEntity.ok(res);
        } catch (NoSuchElementException | IllegalArgumentException e) {
            res.put("status", "FAILED");
            res.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(res);
        }
    }

    @PostMapping("/momo/ipn")
    public ResponseEntity<Map<String, String>> momoIpn(
            @RequestBody Map<String, Object> body
    ) {
        Map<String, String> res = new HashMap<>();
        if (!paymentService.isMomoConfigured()) {
            res.put("status", "FAILED");
            res.put("message", "Cổng thanh toán MoMo chưa được cấu hình khóa bí mật IPN.");
            return ResponseEntity.status(501).body(res);
        }

        if (!paymentService.verifyMomoIpnSignature(body)) {
            res.put("status", "FAILED");
            res.put("message", "Chữ ký xác thực MoMo IPN không hợp lệ.");
            return ResponseEntity.badRequest().body(res);
        }

        String orderId = body.get("orderId") != null ? body.get("orderId").toString() : null;
        int resultCode = -1;
        Object rcObj = body.get("resultCode");
        if (rcObj instanceof Number n) {
            resultCode = n.intValue();
        } else if (rcObj != null) {
            try {
                resultCode = Integer.parseInt(rcObj.toString());
            } catch (NumberFormatException ignored) {
            }
        }

        if (resultCode == 0 && orderId != null && !orderId.isBlank()) {
            try {
                PaymentOrderEntity order = paymentService.getOrderById(orderId);
                if (!"MOMO".equalsIgnoreCase(order.getPaymentMethod())) {
                    res.put("status", "FAILED");
                    res.put("message", "Đơn hàng không sử dụng phương thức MoMo.");
                    return ResponseEntity.badRequest().body(res);
                }
                Object amountObj = body.get("amount");
                if (amountObj != null && !String.valueOf(order.getAmount()).equals(amountObj.toString())) {
                    res.put("status", "FAILED");
                    res.put("message", "Số tiền MoMo IPN không khớp.");
                    return ResponseEntity.badRequest().body(res);
                }
                paymentService.confirmAndCompleteOrder(order.getId().toString());
                res.put("status", "SUCCESS");
                return ResponseEntity.ok(res);
            } catch (NoSuchElementException | IllegalArgumentException e) {
                res.put("status", "FAILED");
                res.put("message", e.getMessage());
                return ResponseEntity.badRequest().body(res);
            }
        }

        res.put("status", "FAILED");
        res.put("message", "Giao dịch MoMo không thành công.");
        return ResponseEntity.ok(res);
    }

    @PostMapping("/paypal/capture")
    public ResponseEntity<Map<String, String>> paypalCapture(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestBody Map<String, String> body
    ) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("status", "FAILED", "error", "Vui lòng đăng nhập.", "message", "Vui lòng đăng nhập."));
        }
        String orderId = body.get("orderId");
        String txnId = body.get("transactionId");
        String paypalOrderId = body.get("paypalOrderId");
        String ref = (orderId != null && !orderId.isBlank()) ? orderId : txnId;

        if (ref == null || ref.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "error", "Thiếu mã đơn hàng nội bộ.", "message", "Thiếu mã đơn hàng nội bộ."));
        }
        if (paypalOrderId == null || paypalOrderId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "error", "Thiếu mã giao dịch PayPal (paypalOrderId).", "message", "Thiếu mã giao dịch PayPal (paypalOrderId)."));
        }

        PaymentOrderEntity existingOrder;
        try {
            existingOrder = paymentService.getOrderById(ref);
        } catch (NoSuchElementException | IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("status", "FAILED", "error", e.getMessage(), "message", e.getMessage()));
        }

        if (!existingOrder.getUserId().toString().equals(userPrincipal.getId())) {
            return ResponseEntity.status(403).body(Map.of("status", "FAILED", "error", "Bạn không có quyền xác nhận đơn hàng của người khác.", "message", "Bạn không có quyền xác nhận đơn hàng của người khác."));
        }

        try {
            PaymentOrderEntity completed = paymentService.captureAndVerifyPayPalOrder(existingOrder.getId().toString(), paypalOrderId);
            Map<String, String> res = new HashMap<>();
            res.put("id", completed.getId().toString());
            res.put("orderId", completed.getId().toString());
            res.put("transactionId", completed.getTransactionId());
            res.put("status", "COMPLETED");
            res.put("paymentMethod", completed.getPaymentMethod());
            res.put("message", "Giao dịch PayPal hoàn tất thành công");
            return ResponseEntity.ok(res);
        } catch (IllegalArgumentException | IllegalStateException e) {
            String msg = e.getMessage() != null ? e.getMessage() : "Xác thực giao dịch PayPal thất bại.";
            return ResponseEntity.badRequest().body(Map.of("status", "FAILED", "error", msg, "message", msg));
        }
    }
}
