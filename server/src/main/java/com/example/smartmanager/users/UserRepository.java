package com.example.smartmanager.users;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByEmail(String email);
    Optional<UserEntity> findByEmailIgnoreCase(String email);
    boolean existsByEmail(String email);
    boolean existsByEmailIgnoreCase(String email);
    long countBySubscriptionPlanIgnoreCase(String subscriptionPlan);
    List<UserEntity> findBySubscriptionPlanNotAndSubscriptionExpiresAtBefore(String subscriptionPlan, LocalDateTime now);
    List<UserEntity> findBySubscriptionPlanNotAndSubscriptionExpiresAtBetween(String subscriptionPlan, LocalDateTime start, LocalDateTime end);
}
