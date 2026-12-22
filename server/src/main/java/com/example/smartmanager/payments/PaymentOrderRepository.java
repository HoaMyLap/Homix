package com.example.smartmanager.payments;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentOrderEntity p WHERE p.id = :id")
    Optional<PaymentOrderEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentOrderEntity p WHERE p.transactionId = :txId")
    Optional<PaymentOrderEntity> findByTransactionIdForUpdate(@Param("txId") String txId);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM PaymentOrderEntity p WHERE UPPER(p.status) = 'COMPLETED'")
    Long sumCompletedRevenue();

    @Query("SELECT COUNT(p) FROM PaymentOrderEntity p WHERE UPPER(p.status) = 'COMPLETED'")
    long countCompletedOrders();
}
