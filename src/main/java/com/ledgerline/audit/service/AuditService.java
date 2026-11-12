package com.ledgerline.audit.service;

import com.ledgerline.audit.entity.AuditLog;
import com.ledgerline.audit.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public AuditLog logEvent(String actorId, String actorRole, String action, String resourceType, String resourceId, String status, String ipAddress, String details) {
        AuditLog auditLog = new AuditLog(
                UUID.randomUUID(),
                UUID.randomUUID(),
                actorId,
                actorRole,
                action,
                resourceType,
                resourceId,
                status,
                ipAddress,
                details
        );
        return auditLogRepository.save(auditLog);
    }
}

