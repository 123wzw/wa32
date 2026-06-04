package com.txcoordinator.server.controller;

import com.txcoordinator.common.dto.MonitorDTO;
import com.txcoordinator.monitor.cluster.ClusterManager;
import com.txcoordinator.monitor.cluster.DistributedLock;
import com.txcoordinator.monitor.service.AlertService;
import com.txcoordinator.monitor.service.ManualInterventionService;
import com.txcoordinator.monitor.service.MonitorService;
import com.txcoordinator.monitor.trace.TraceCollector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/monitor")
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorService monitorService;
    private final AlertService alertService;
    private final ManualInterventionService manualInterventionService;
    private final ClusterManager clusterManager;
    private final DistributedLock distributedLock;

    @GetMapping("/dashboard")
    public ResponseEntity<MonitorDTO.DashboardOverview> getDashboard() {
        try {
            MonitorDTO.DashboardOverview overview = monitorService.getDashboardOverview();
            overview.setActiveNodes(clusterManager.getClusterNodes().size());
            return ResponseEntity.ok(overview);
        } catch (Exception e) {
            log.error("Get dashboard failed", e);
            return ResponseEntity.status(500).build();
        }
    }

    @GetMapping("/trend")
    public ResponseEntity<List<MonitorDTO.TransactionTrend>> getTrend(
            @RequestParam(defaultValue = "24") int hours) {
        return ResponseEntity.ok(monitorService.getTransactionTrend(hours));
    }

    @GetMapping("/participants/performance")
    public ResponseEntity<List<MonitorDTO.ParticipantPerformance>> getParticipantPerformance() {
        return ResponseEntity.ok(monitorService.getParticipantPerformance());
    }

    @GetMapping("/alerts/active")
    public ResponseEntity<List<MonitorDTO.AlertInfo>> getActiveAlerts() {
        return ResponseEntity.ok(alertService.getActiveAlerts());
    }

    @GetMapping("/alerts/history")
    public ResponseEntity<List<MonitorDTO.AlertInfo>> getAlertHistory(
            @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(alertService.getAlertHistory(limit));
    }

    @PostMapping("/alerts/{alertId}/resolve")
    public ResponseEntity<Map<String, Object>> resolveAlert(
            @PathVariable String alertId,
            @RequestBody(required = false) Map<String, String> body) {
        String remark = body != null ? body.get("remark") : null;
        boolean success = alertService.resolveAlert(alertId, remark);
        Map<String, Object> result = new HashMap<>();
        result.put("success", success);
        result.put("message", success ? "Alert resolved" : "Alert not found");
        return ResponseEntity.ok(result);
    }

    @PostMapping("/transactions/{txId}/commit")
    public ResponseEntity<MonitorDTO.ManualOperationResult> manualCommit(
            @PathVariable String txId,
            @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? (String) body.get("operator") : "admin";
        String remark = body != null && body.get("remark") != null ? (String) body.get("remark") : "Manual commit";

        MonitorDTO.ManualOperationRequest request = MonitorDTO.ManualOperationRequest.builder()
                .txId(txId)
                .operationType("COMMIT")
                .operator(operator)
                .remark(remark)
                .build();

        return ResponseEntity.ok(manualInterventionService.manualCommit(request));
    }

    @PostMapping("/transactions/{txId}/rollback")
    public ResponseEntity<MonitorDTO.ManualOperationResult> manualRollback(
            @PathVariable String txId,
            @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? (String) body.get("operator") : "admin";
        String remark = body != null && body.get("remark") != null ? (String) body.get("remark") : "Manual rollback";

        MonitorDTO.ManualOperationRequest request = MonitorDTO.ManualOperationRequest.builder()
                .txId(txId)
                .operationType("ROLLBACK")
                .operator(operator)
                .remark(remark)
                .build();

        return ResponseEntity.ok(manualInterventionService.manualRollback(request));
    }

    @PostMapping("/transactions/{txId}/retry")
    public ResponseEntity<MonitorDTO.ManualOperationResult> manualRetry(
            @PathVariable String txId,
            @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? (String) body.get("operator") : "admin";
        String remark = body != null && body.get("remark") != null ? (String) body.get("remark") : "Manual retry";

        MonitorDTO.ManualOperationRequest request = MonitorDTO.ManualOperationRequest.builder()
                .txId(txId)
                .operationType("RETRY")
                .operator(operator)
                .remark(remark)
                .build();

        return ResponseEntity.ok(manualInterventionService.manualRetry(request));
    }

    @PostMapping("/transactions/{txId}/force-fail")
    public ResponseEntity<MonitorDTO.ManualOperationResult> forceFail(
            @PathVariable String txId,
            @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? (String) body.get("operator") : "admin";
        String remark = body != null && body.get("remark") != null ? (String) body.get("remark") : "Force fail";

        MonitorDTO.ManualOperationRequest request = MonitorDTO.ManualOperationRequest.builder()
                .txId(txId)
                .operationType("FORCE_FAIL")
                .operator(operator)
                .remark(remark)
                .build();

        return ResponseEntity.ok(manualInterventionService.forceFail(request));
    }

    @PostMapping("/transactions/{txId}/force-success")
    public ResponseEntity<MonitorDTO.ManualOperationResult> forceSuccess(
            @PathVariable String txId,
            @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? (String) body.get("operator") : "admin";
        String remark = body != null && body.get("remark") != null ? (String) body.get("remark") : "Force success";

        MonitorDTO.ManualOperationRequest request = MonitorDTO.ManualOperationRequest.builder()
                .txId(txId)
                .operationType("FORCE_SUCCESS")
                .operator(operator)
                .remark(remark)
                .build();

        return ResponseEntity.ok(manualInterventionService.forceSuccess(request));
    }

    @GetMapping("/cluster/nodes")
    public ResponseEntity<List<MonitorDTO.ClusterNodeInfo>> getClusterNodes() {
        return ResponseEntity.ok(clusterManager.getClusterNodes());
    }

    @GetMapping("/cluster/local")
    public ResponseEntity<MonitorDTO.ClusterNodeInfo> getLocalNode() {
        return ResponseEntity.ok(clusterManager.getLocalNode());
    }

    @GetMapping("/cluster/leader")
    public ResponseEntity<Map<String, Object>> isLeader() {
        Map<String, Object> result = new HashMap<>();
        result.put("isLeader", clusterManager.isLeader());
        result.put("nodeId", clusterManager.getNodeId());
        return ResponseEntity.ok(result);
    }

    @GetMapping("/trace/{traceId}")
    public ResponseEntity<MonitorDTO.TransactionTrace> getTrace(@PathVariable String traceId) {
        MonitorDTO.TransactionTrace trace = TraceCollector.getTraceTree(traceId);
        if (trace == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(trace);
    }

    @GetMapping("/trace/search")
    public ResponseEntity<List<MonitorDTO.TransactionTrace>> searchTraces(
            @RequestParam(required = false) String txId,
            @RequestParam(required = false) String serviceName,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime,
            @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(TraceCollector.searchTraces(txId, serviceName, startTime, endTime, limit));
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> healthCheck() {
        Map<String, Object> result = new HashMap<>();
        result.put("status", "UP");
        result.put("timestamp", LocalDateTime.now());
        result.put("nodeId", clusterManager.getNodeId());
        result.put("isLeader", clusterManager.isLeader());
        return ResponseEntity.ok(result);
    }
}
