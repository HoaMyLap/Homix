package com.example.smartmanager.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentOrderRepository extends JpaRepository<PaymentOrderEntity, UUID> {
    Optional<PaymentOrderEntity> findByTransactionId(String transactionId);
    List<PaymentOrderEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    List<PaymentOrderEntity> findAllByOrderByCreatedAtDesc();
    List<PaymentOrderEntity> findTop10ByOrderByCreatedAtDesc();

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM PaymentOrderEntity p WHERE UPPER(p.status) = 'COMPLETED'")
    Long sumCompletedRevenue();
}
