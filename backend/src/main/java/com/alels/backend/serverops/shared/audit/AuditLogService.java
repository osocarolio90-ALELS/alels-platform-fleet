package com.alels.backend.serverops.shared.audit;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class AuditLogService {
    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Async("auditTaskExecutor")
    public void logServerOpsRead(Long userId, Long companyId, String path, String method, int status, String ipAddress) {
        String metadata = "{\"method\":\"" + escape(method) + "\",\"path\":\"" + escape(path) + "\",\"status\":" + status + "}";
        auditLogRepository.insert(userId, companyId, "SERVEROPS_READ", "SERVER_OPERATIONS", path, ipAddress, metadata);
    }

    public void logTelemetryHistoryDeletion(Long userId, Long companyId, String imei, int deletedRows) {
        logHistoryDeletion(userId, companyId, imei, deletedRows, "DEVICE_TELEMETRY_HISTORY");
    }

    public void logTcpHistoryDeletion(Long userId, Long companyId, String imei, int deletedRows) {
        logHistoryDeletion(userId, companyId, imei, deletedRows, "DEVICE_TCP_HISTORY");
    }

    private void logHistoryDeletion(Long userId, Long companyId, String imei, int deletedRows, String entityType) {
        String metadata = "{\"imei\":\"" + escape(imei) + "\",\"deletedRows\":" + deletedRows + "}";
        auditLogRepository.insert(userId, companyId, "PERMANENT_DELETE", entityType, imei, null, metadata);
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
