package com.ledgerline.deposits.repository;

import com.ledgerline.deposits.entity.Deposit;
import com.ledgerline.deposits.enums.DepositStatus;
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
public interface DepositRepository extends JpaRepository<Deposit, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Deposit d WHERE d.id = :id")
    Optional<Deposit> findByIdForUpdate(@Param("id") UUID id);

    List<Deposit> findByStatusOrderByCreatedAtDesc(DepositStatus status);

    List<Deposit> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    List<Deposit> findByRequestedByUserIdOrderByCreatedAtDesc(UUID userId);
}


