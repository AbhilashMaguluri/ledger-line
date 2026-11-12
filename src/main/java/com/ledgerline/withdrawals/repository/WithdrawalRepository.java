package com.ledgerline.withdrawals.repository;

import com.ledgerline.withdrawals.entity.Withdrawal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface WithdrawalRepository extends JpaRepository<Withdrawal, UUID> {

    List<Withdrawal> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    List<Withdrawal> findByRequestedByUserIdOrderByCreatedAtDesc(UUID userId);
}

