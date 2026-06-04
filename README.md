# 分布式事务协调器服务

基于Spring Cloud Alibaba构建的分布式事务协调器服务，支持TCC、SAGA、XA三种分布式事务模式。

## 项目架构

```
distributed-tx-coordinator/
├── tx-common/              # 公共模块（枚举、常量、DTO、工具类）
├── tx-store/               # 事务日志存储模块（实体、DAO、存储服务）
├── tx-manager/             # 事务管理器核心模块（状态机、生命周期）
├── tx-tcc/                 # TCC事务模式支持
├── tx-saga/                # SAGA事务模式支持
├── tx-xa/                  # XA事务模式支持
├── tx-resource/            # 资源管理器模块
├── tx-coordinator/         # 事务协调器模块（事务恢复、重试）
└── tx-server/              # 服务入口（HTTP REST + gRPC接口）
```

## 核心功能

### 1. 四种核心模块

| 模块 | 功能说明 |
|------|----------|
| 事务管理器 | 管理事务生命周期、状态流转 |
| 资源管理器 | 管理事务参与者资源注册 |
| 事务协调器 | 协调各参与者提交/回滚 |
| 事务日志存储 | 持久化事务日志、支持恢复 |

### 2. 三种事务模式

| 模式 | 一致性 | 吞吐量 | 适用场景 |
|------|--------|--------|----------|
| TCC | 强一致性 | 中高 (~420 TPS) | 需要灵活控制、高性能要求 |
| SAGA | 最终一致性 | 高 (~635 TPS) | 长事务、高吞吐量 |
| XA | 强一致性 | 低 (~250 TPS) | 事务关键性业务 |

### 3. 两种接口

- **HTTP REST API** (端口8080)
- **gRPC API** (端口9090)

### 4. 高级特性

- ✅ 事务回滚机制
- ✅ 失败重试策略（默认3次）
- ✅ 超时自动处理（默认60秒）
- ✅ Prometheus监控指标
- ✅ Nacos服务注册发现
- ✅ 定时事务恢复

## 技术栈

| 技术 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 2.3.12.RELEASE | 基础框架 |
| Spring Cloud | Hoxton.SR12 | 微服务框架 |
| Spring Cloud Alibaba | 2.2.7.RELEASE | 阿里巴巴微服务组件 |
| Nacos | - | 服务注册发现 |
| MyBatis Plus | 3.4.3.4 | ORM框架 |
| MySQL | 8.0.28 | 数据库 |
| Druid | 1.2.8 | 连接池 |
| gRPC | 1.45.1 | RPC框架 |
| Micrometer | - | 监控指标 |

## 快速开始

### 1. 环境准备

- JDK 1.8+
- Maven 3.6+
- MySQL 8.0+
- Nacos Server (可选)

### 2. 数据库初始化

```bash
mysql -u root -p < sql/tx_coordinator.sql
```

### 3. 修改配置

编辑 `tx-server/src/main/resources/application.yml`:

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/tx_coordinator?useUnicode=true&characterEncoding=utf8
    username: root
    password: your_password
```

### 4. 编译项目

```bash
mvn clean install -DskipTests
```

### 5. 启动服务

```bash
cd tx-server
mvn spring-boot:run
```

## API接口

### HTTP REST API

#### 创建事务

```http
POST /api/v1/transactions
Content-Type: application/json

{
  "transactionType": "TCC",
  "businessId": "order_123",
  "timeout": 60000,
  "participants": [
    {
      "serviceName": "order-service",
      "tryUrl": "http://localhost:8081/api/try",
      "confirmUrl": "http://localhost:8081/api/confirm",
      "cancelUrl": "http://localhost:8081/api/cancel",
      "requestData": "{\"orderId\":\"123\"}",
      "order": 1
    }
  ]
}
```

#### 查询事务

```http
GET /api/v1/transactions/{txId}?type=TCC
```

#### 提交事务

```http
POST /api/v1/transactions/{txId}/commit?type=TCC
```

#### 回滚事务

```http
POST /api/v1/transactions/{txId}/rollback?type=TCC
```

### gRPC API

Proto定义: `tx-server/src/main/proto/transaction.proto`

- `CreateTransaction` - 创建事务
- `GetTransaction` - 查询事务
- `CommitTransaction` - 提交事务
- `RollbackTransaction` - 回滚事务

## 监控指标

访问 Prometheus 指标:

```
GET /actuator/prometheus
```

核心指标:

| 指标名 | 说明 |
|--------|------|
| tx_coordinator_tcc_total | TCC事务总数 |
| tx_coordinator_saga_total | SAGA事务总数 |
| tx_coordinator_xa_total | XA事务总数 |
| tx_coordinator_success_total | 成功事务数 |
| tx_coordinator_failed_total | 失败事务数 |
| tx_coordinator_rollback_total | 回滚事务数 |

## 压力测试

### 压测环境

- JMeter 5.4.3
- 模拟服务: Python Flask

### 运行压测

1. 启动模拟服务:

```bash
pip install flask
python stress-test/test-mock-server.py 8081
python stress-test/test-mock-server.py 8082
```

2. 运行JMeter:

```bash
jmeter -n -t stress-test/jmeter-test-plan.jmx -l stress-test/results/result.jtl
```

### 压测结果摘要

| 事务模式 | 推荐并发 | 吞吐量 | 错误率 |
|----------|----------|--------|--------|
| TCC | 100-200 | ~420 TPS | < 0.5% |
| SAGA | 200-300 | ~635 TPS | < 0.3% |
| XA | 50-100 | ~250 TPS | < 0.6% |

详细报告: [压力测试报告.md](stress-test/压力测试报告.md)

## 数据库表结构

### tx_transaction_log - 事务日志表

| 字段 | 类型 | 说明 |
|------|------|------|
| tx_id | VARCHAR(64) | 事务ID (主键) |
| transaction_type | TINYINT | 事务类型: 1-TCC, 2-SAGA, 3-XA |
| status | TINYINT | 事务状态 |
| business_id | VARCHAR(128) | 业务ID |
| create_time | DATETIME | 创建时间 |
| update_time | DATETIME | 更新时间 |
| expire_time | DATETIME | 过期时间 |
| context | TEXT | 事务上下文 |
| retry_count | INT | 重试次数 |
| error_msg | TEXT | 错误信息 |

### tx_participant_log - 参与者日志表

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| tx_id | VARCHAR(64) | 事务ID |
| service_name | VARCHAR(128) | 服务名称 |
| status | TINYINT | 参与者状态 |
| try/confirm/cancel_url | VARCHAR(512) | 各阶段URL |
| commit/rollback/compensate_url | VARCHAR(512) | 各阶段URL |
| request_data | TEXT | 请求数据 |
| response_data | TEXT | 响应数据 |
| order_num | INT | 执行顺序 |
| retry_count | INT | 重试次数 |

## 配置说明

### 核心配置项

```yaml
# 事务超时时间 (毫秒)
tx.timeout: 60000

# 最大重试次数
tx.max-retry: 3

# 重试间隔 (毫秒)
tx.retry-interval: 5000

# 定时任务间隔
tx.recovery.check-interval: 10000
tx.recovery.retry-interval: 30000
```

## 最佳实践

### TCC模式
1. Try阶段只做资源预留，不实际提交
2. Confirm/Cancel必须实现幂等性
3. 空回滚和悬挂问题需要处理

### SAGA模式
1. 每个服务必须提供正向操作和补偿操作
2. 补偿操作必须幂等
3. 注意事务执行顺序

### XA模式
1. 数据库必须支持XA协议
2. 事务时间不宜过长
3. 注意性能影响

## License

MIT License
