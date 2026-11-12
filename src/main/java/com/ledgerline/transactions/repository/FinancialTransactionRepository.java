package com.ledgerline.transactions.repository;

import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FinancialTransactionRepository extends JpaRepository<FinancialTransaction, UUID> {

    Optional<FinancialTransaction> findByReferenceNumber(String referenceNumber);

    List<FinancialTransaction> findBySourceAccountIdOrDestinationAccountIdOrderByCreatedAtDesc(UUID sourceId, UUID destinationId);

    @Query("SELECT t FROM FinancialTransaction t WHERE (t.sourceAccount.user.id = :userId OR t.destinationAccount.user.id = :userId) AND t.transactionType = 'TRANSFER' ORDER BY t.createdAt DESC")
    List<FinancialTransaction> findTransfersByUserId(@Param("userId") UUID userId);

    @Query(value = "SELECT t FROM FinancialTransaction t " +
            "WHERE t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId " +
            "ORDER BY t.createdAt DESC, t.id DESC",
            countQuery = "SELECT count(t) FROM FinancialTransaction t " +
            "WHERE t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId")
    Page<FinancialTransaction> findByAccountId(@Param("accountId") UUID accountId, Pageable pageable);

    @Query(value = "SELECT t FROM FinancialTransaction t " +
            "WHERE (t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId) " +
            "AND t.transactionType = :type " +
            "ORDER BY t.createdAt DESC, t.id DESC",
            countQuery = "SELECT count(t) FROM FinancialTransaction t " +
            "WHERE (t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId) " +
            "AND t.transactionType = :type")
    Page<FinancialTransaction> findByAccountIdAndType(@Param("accountId") UUID accountId,
                                                      @Param("type") TransactionType type,
                                                      Pageable pageable);

    @Query("SELECT t FROM FinancialTransaction t " +
            "WHERE t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId " +
            "ORDER BY t.createdAt DESC, t.id DESC")
    List<FinancialTransaction> findByAccountIdOrderByCreatedAtDesc(@Param("accountId") UUID accountId);

    @Query("SELECT t FROM FinancialTransaction t " +
            "WHERE (t.sourceAccount.id = :accountId OR t.destinationAccount.id = :accountId) " +
            "AND t.transactionType = :type " +
            "ORDER BY t.createdAt DESC, t.id DESC")
    List<FinancialTransaction> findByAccountIdAndTypeOrderByCreatedAtDesc(@Param("accountId") UUID accountId,
                                                                          @Param("type") TransactionType type);
}

