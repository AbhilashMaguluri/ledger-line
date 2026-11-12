package com.ledgerline.idempotency.service;

import com.ledgerline.common.exception.IdempotencyConflictException;
import com.ledgerline.common.exception.IdempotencyPayloadMismatchException;
import com.ledgerline.idempotency.entity.IdempotencyRecord;
import com.ledgerline.idempotency.enums.IdempotencyStatus;
import com.ledgerline.idempotency.repository.IdempotencyRecordRepository;
import com.ledgerline.users.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);
    private static final int IN_PROGRESS_EXPIRY_SECONDS = 120; // 2 minutes timeout for active execution
    private static final int COMPLETED_EXPIRY_SECONDS = 172800; // 48 hours retention

    private final IdempotencyRecordRepository idempotencyRecordRepository;

    public IdempotencyService(IdempotencyRecordRepository idempotencyRecordRepository) {
        this.idempotencyRecordRepository = idempotencyRecordRepository;
    }

    public String computeSha256(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IdempotencyResult startOrCheck(String idempotencyKey, User user, String requestPath, String payloadHash) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return IdempotencyResult.notApplicable();
        }

        String key = idempotencyKey.trim();
        Optional<IdempotencyRecord> existingOpt = idempotencyRecordRepository.findByIdempotencyKeyForUpdate(key);

        if (existingOpt.isPresent()) {
            IdempotencyRecord record = existingOpt.get();

            // 1. Reusing key with different request payload MUST be rejected (HTTP 422)
            if (!record.getRequestHash().equals(payloadHash)) {
                log.warn("Idempotency key [{}] reused with differing payload. Stored: [{}], Current: [{}]",
                        key, record.getRequestHash(), payloadHash);
                throw new IdempotencyPayloadMismatchException("Idempotency key reused with different request payload");
            }

            // 2. If COMPLETED, return cached record immediately
            if (record.getStatus() == IdempotencyStatus.COMPLETED) {
                log.info("Idempotency key [{}] already completed. Replaying cached response.", key);
                return IdempotencyResult.cached(record);
            }

            // 3. If IN_PROGRESS and not expired, reject concurrent duplicate (HTTP 409)
            if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
                if (record.getExpiresAt().isAfter(Instant.now())) {
                    log.warn("Idempotency key [{}] is currently in progress", key);
                    throw new IdempotencyConflictException("Transaction currently in progress with key: " + key + ". Please retry shortly.");
                } else {
                    // Expired in-progress lease; recover and reclaim lease
                    log.info("Idempotency key [{}] in-progress lease expired. Reclaiming lease.", key);
                    record.setExpiresAt(Instant.now().plusSeconds(IN_PROGRESS_EXPIRY_SECONDS));
                    idempotencyRecordRepository.save(record);
                    return IdempotencyResult.proceed();
                }
            }

            // 4. If FAILED, allow safe retry
            if (record.getStatus() == IdempotencyStatus.FAILED) {
                log.info("Idempotency key [{}] previously failed. Retrying execution.", key);
                record.setStatus(IdempotencyStatus.IN_PROGRESS);
                record.setExpiresAt(Instant.now().plusSeconds(IN_PROGRESS_EXPIRY_SECONDS));
                idempotencyRecordRepository.save(record);
                return IdempotencyResult.proceed();
            }
        }

        // Create new IN_PROGRESS lease record
        try {
            IdempotencyRecord newRecord = new IdempotencyRecord(
                    UUID.randomUUID(),
                    key,
                    user,
                    requestPath,
                    payloadHash,
                    IdempotencyStatus.IN_PROGRESS,
                    Instant.now().plusSeconds(IN_PROGRESS_EXPIRY_SECONDS)
            );
            idempotencyRecordRepository.saveAndFlush(newRecord);
            return IdempotencyResult.proceed();
        } catch (DataIntegrityViolationException e) {
            // Concurrent race condition: another thread inserted the same key
            log.warn("Concurrent insert race for idempotency key [{}]: {}", key, e.getMessage());
            Optional<IdempotencyRecord> raceRecord = idempotencyRecordRepository.findByIdempotencyKey(key);
            if (raceRecord.isPresent()) {
                if (!raceRecord.get().getRequestHash().equals(payloadHash)) {
                    throw new IdempotencyPayloadMismatchException("Idempotency key reused with different request payload");
                }
                if (raceRecord.get().getStatus() == IdempotencyStatus.COMPLETED) {
                    return IdempotencyResult.cached(raceRecord.get());
                }
            }
            throw new IdempotencyConflictException("Transaction currently in progress with key: " + key + ". Please retry shortly.");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void completeOperation(String idempotencyKey, int responseStatus, String responseBodyJson) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }

        String key = idempotencyKey.trim();
        idempotencyRecordRepository.findByIdempotencyKeyForUpdate(key).ifPresent(record -> {
            record.setStatus(IdempotencyStatus.COMPLETED);
            record.setResponseStatus(responseStatus);
            record.setResponseBody(responseBodyJson);
            record.setExpiresAt(Instant.now().plusSeconds(COMPLETED_EXPIRY_SECONDS));
            idempotencyRecordRepository.save(record);
            log.info("Idempotency key [{}] marked COMPLETED", key);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failOperation(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }

        String key = idempotencyKey.trim();
        idempotencyRecordRepository.findByIdempotencyKeyForUpdate(key).ifPresent(record -> {
            record.setStatus(IdempotencyStatus.FAILED);
            record.setExpiresAt(Instant.now().plusSeconds(IN_PROGRESS_EXPIRY_SECONDS));
            idempotencyRecordRepository.save(record);
            log.info("Idempotency key [{}] marked FAILED. Stuck IN_PROGRESS prevented.", key);
        });
    }

    @Transactional(readOnly = true)
    public Optional<IdempotencyRecord> checkExisting(String idempotencyKey, String currentPayloadHash) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }

        Optional<IdempotencyRecord> recordOpt = idempotencyRecordRepository.findByIdempotencyKey(idempotencyKey.trim());
        if (recordOpt.isEmpty()) {
            return Optional.empty();
        }

        IdempotencyRecord record = recordOpt.get();

        if (!record.getRequestHash().equals(currentPayloadHash)) {
            throw new IdempotencyPayloadMismatchException("Idempotency key reused with different request payload");
        }

        if (record.getStatus() == IdempotencyStatus.IN_PROGRESS && record.getExpiresAt().isAfter(Instant.now())) {
            throw new IdempotencyConflictException("Transaction currently in progress with key: " + idempotencyKey + ". Please retry shortly.");
        }

        if (record.getStatus() == IdempotencyStatus.COMPLETED) {
            return Optional.of(record);
        }

        return Optional.empty();
    }
}
