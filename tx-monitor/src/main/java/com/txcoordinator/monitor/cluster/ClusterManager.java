package com.txcoordinator.monitor.cluster;

import com.alibaba.fastjson.JSON;
import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.dto.MonitorDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClusterManager {

    private final TxCoordinatorProperties properties;

    @Value("${server.port:8080}")
    private int serverPort;

    @Value("${spring.application.name:tx-coordinator}")
    private String appName;

    private String nodeId;
    private String nodeName;
    private String host;
    private volatile boolean running = false;
    private volatile boolean isLeader = false;

    private final Map<String, ClusterNode> clusterNodes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    @PostConstruct
    public void init() {
        try {
            host = InetAddress.getLocalHost().getHostAddress();
            String hostName = InetAddress.getLocalHost().getHostName();
            nodeId = UUID.randomUUID().toString();
            nodeName = hostName + "-" + serverPort;

            ClusterNode localNode = new ClusterNode();
            localNode.nodeId = nodeId;
            localNode.nodeName = nodeName;
            localNode.host = host;
            localNode.port = serverPort;
            localNode.status = "ACTIVE";
            localNode.registerTime = LocalDateTime.now();
            localNode.lastHeartbeat = LocalDateTime.now();
            localNode.isLeader = true;
            localNode.handledTransactions = 0;

            clusterNodes.put(nodeId, localNode);
            isLeader = true;
            running = true;

            startHeartbeat();
            startClusterMonitor();

            log.info("Cluster node initialized: nodeId={}, nodeName={}, host={}, port={}",
                    nodeId, nodeName, host, serverPort);

        } catch (Exception e) {
            log.error("Failed to initialize cluster manager", e);
        }
    }

    @PreDestroy
    public void destroy() {
        running = false;
        scheduler.shutdown();
        clusterNodes.remove(nodeId);
        log.info("Cluster node shutdown: {}", nodeId);
    }

    private void startHeartbeat() {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                ClusterNode localNode = clusterNodes.get(nodeId);
                if (localNode != null) {
                    localNode.lastHeartbeat = LocalDateTime.now();
                    localNode.cpuUsage = getCpuUsage();
                    localNode.memoryUsage = getMemoryUsage();
                }
            } catch (Exception e) {
                log.error("Heartbeat error", e);
            }
        }, 0, 5, TimeUnit.SECONDS);
    }

    private void startClusterMonitor() {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                checkNodeHealth();
                electLeaderIfNeeded();
            } catch (Exception e) {
                log.error("Cluster monitor error", e);
            }
        }, 30, 30, TimeUnit.SECONDS);
    }

    private void checkNodeHealth() {
        LocalDateTime now = LocalDateTime.now();
        List<String> deadNodes = new ArrayList<>();

        for (Map.Entry<String, ClusterNode> entry : clusterNodes.entrySet()) {
            ClusterNode node = entry.getValue();
            if (!node.nodeId.equals(nodeId)) {
                long secondsSinceHeartbeat = java.time.Duration.between(node.lastHeartbeat, now).getSeconds();
                if (secondsSinceHeartbeat > 60) {
                    deadNodes.add(entry.getKey());
                    log.warn("Node {} appears dead, last heartbeat {} seconds ago", node.nodeName, secondsSinceHeartbeat);
                }
            }
        }

        for (String deadNodeId : deadNodes) {
            ClusterNode deadNode = clusterNodes.remove(deadNodeId);
            if (deadNode != null && deadNode.isLeader) {
                log.info("Leader node {} is dead, triggering leader election", deadNode.nodeName);
                isLeader = false;
            }
        }
    }

    private void electLeaderIfNeeded() {
        if (isLeader) {
            return;
        }

        Optional<ClusterNode> activeNode = clusterNodes.values().stream()
                .filter(n -> "ACTIVE".equals(n.status))
                .min(Comparator.comparing(n -> n.registerTime));

        if (activeNode.isPresent() && activeNode.get().nodeId.equals(nodeId)) {
            isLeader = true;
            activeNode.get().isLeader = true;
            log.info("Current node elected as leader: {}", nodeName);
        }
    }

    public void registerNode(ClusterNode node) {
        clusterNodes.put(node.nodeId, node);
        log.info("Node registered: {}", node.nodeName);
    }

    public List<MonitorDTO.ClusterNodeInfo> getClusterNodes() {
        List<MonitorDTO.ClusterNodeInfo> result = new ArrayList<>();
        for (ClusterNode node : clusterNodes.values()) {
            result.add(MonitorDTO.ClusterNodeInfo.builder()
                    .nodeId(node.nodeId)
                    .nodeName(node.nodeName)
                    .host(node.host)
                    .port(node.port)
                    .status(node.status)
                    .registerTime(node.registerTime)
                    .lastHeartbeat(node.lastHeartbeat)
                    .handledTransactions(node.handledTransactions)
                    .cpuUsage(Math.round(node.cpuUsage * 100.0) / 100.0)
                    .memoryUsage(Math.round(node.memoryUsage * 100.0) / 100.0)
                    .isLeader(node.isLeader)
                    .build());
        }
        return result;
    }

    public MonitorDTO.ClusterNodeInfo getLocalNode() {
        ClusterNode node = clusterNodes.get(nodeId);
        if (node == null) {
            return null;
        }
        return MonitorDTO.ClusterNodeInfo.builder()
                .nodeId(node.nodeId)
                .nodeName(node.nodeName)
                .host(node.host)
                .port(node.port)
                .status(node.status)
                .registerTime(node.registerTime)
                .lastHeartbeat(node.lastHeartbeat)
                .handledTransactions(node.handledTransactions)
                .cpuUsage(Math.round(node.cpuUsage * 100.0) / 100.0)
                .memoryUsage(Math.round(node.memoryUsage * 100.0) / 100.0)
                .isLeader(node.isLeader)
                .build();
    }

    public boolean isLeader() {
        return isLeader;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void incrementHandledTransactions() {
        ClusterNode node = clusterNodes.get(nodeId);
        if (node != null) {
            node.handledTransactions++;
        }
    }

    private double getCpuUsage() {
        try {
            com.sun.management.OperatingSystemMXBean osBean =
                    (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            return osBean.getSystemCpuLoad() * 100;
        } catch (Exception e) {
            return 0.0;
        }
    }

    private double getMemoryUsage() {
        try {
            Runtime runtime = Runtime.getRuntime();
            long totalMemory = runtime.totalMemory();
            long freeMemory = runtime.freeMemory();
            long usedMemory = totalMemory - freeMemory;
            return (usedMemory * 100.0) / totalMemory;
        } catch (Exception e) {
            return 0.0;
        }
    }

    @lombok.Data
    public static class ClusterNode {
        String nodeId;
        String nodeName;
        String host;
        int port;
        String status;
        LocalDateTime registerTime;
        LocalDateTime lastHeartbeat;
        long handledTransactions;
        double cpuUsage;
        double memoryUsage;
        boolean isLeader;
    }

    public String getClusterInfoJson() {
        return JSON.toJSONString(getClusterNodes());
    }
}
