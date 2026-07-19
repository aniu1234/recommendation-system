# 推荐技术架构引擎产品级示例

这是一个可本地降级、也可用 Docker Compose 启动实时数据链路的推荐系统示例。Kafka、Flink、Redis、HBase 和 Elasticsearch 使用真实适配器；向量召回、排序模型、实验指标仍是进程内演示实现，控制台会明确显示为 simulated/embedded-demo。

## 工程结构

```text
recommendation-system/
  backend/          Spring Boot 在线推荐 API
  flink-jobs/       Flink 实时画像、热榜、行为历史计算任务
  frontend/         React + Ant Design 推荐控制台
  data-simulator/   Kafka 用户行为事件模拟器
  infra/            Kafka/HBase/Elasticsearch 初始化脚本
  docker-compose.yml
```

## 架构映射

| 架构层 | 示例实现 |
| --- | --- |
| 数据入口 | 前端行为模拟、`POST /api/recommend/behavior`、`data-simulator` |
| 事件总线 | Kafka `user-behavior` topic，非法事件进入 `user-behavior-dlq` |
| Flink 实时计算 | 热榜、画像、历史、兴趣、日志聚合，带检查点、重启策略和状态 TTL |
| 特征与画像存储 | Redis 热榜/结果缓存/行为历史、HBase 画像与历史，本地默认内存降级 |
| 在线推荐引擎 | 多路召回、融合、特征拼接、精排、重排、结果返回 |
| 实验与监控 | `/api/dashboard`、`/api/engine/overview`、前端实验看板 |
| 策略治理 | 召回权重、探索、多样性、类目配额、Redis 版本快照与回滚 |

## 本地快速启动

本地模式不要求启动中间件，后端使用内存目录、画像和结果缓存完成推荐流程。它适合开发和演示，不会伪装成实时集群模式。

```bash
cd /Users/aniu/others/gzh/recommendation-system/backend
mvn spring-boot:run
```

另开一个终端：

```bash
cd /Users/aniu/others/gzh/recommendation-system/frontend
npm ci
npm run dev
```

访问：

```text
http://localhost:3000
```

## 完整中间件启动

```bash
cd /Users/aniu/others/gzh/recommendation-system
cp .env.example .env
# 编辑 .env，把 REC_ADMIN_TOKEN 换成长随机值
docker compose up --build
```

Compose 会等待基础服务健康，创建 Kafka topics 和 HBase tables，启动 Flink JobManager/TaskManager，并自动提交推荐任务。Flink 检查点保存在命名卷中；无法解析或越界的事件写入 DLQ。Docker 模式下，策略发布、回滚、行为模拟和用户画像接口要求 `X-Admin-Token`；前端顶部的“管理令牌”输入框用于保存本次会话令牌。

Docker 模式以 Redis 作为策略和推荐缓存的共享数据源：策略发布使用短时分布式锁、原子版本号和不可变历史快照，多实例最长约 1 秒刷新；Redis 不可用时策略读取使用最后已知快照，但发布返回 `503`，避免实例间静默分叉。Redis 的淘汰策略只清理带 TTL 的缓存键，不淘汰策略快照。

服务端口：

| 服务 | 地址 |
| --- | --- |
| 前端控制台 | `http://localhost:3000` |
| 后端 API | `http://localhost:8082` |
| Flink UI | `http://localhost:8081` |
| Kafka UI | `http://localhost:8080` |
| Redis Insight | `http://localhost:8001` |
| HBase UI | `http://localhost:16010` |
| Kibana | `http://localhost:5601` |

所有映射端口均只绑定到 `127.0.0.1`，避免开发组件意外暴露到外网。

## 核心接口

```http
GET  /api/dashboard
GET  /api/engine/overview
GET  /api/engine/products?limit=24
GET  /api/engine/policy
GET  /api/engine/policy/history
POST /api/engine/policy/publish              # Docker 模式需 X-Admin-Token
POST /api/engine/policy/rollback/{version}   # Docker 模式需 X-Admin-Token
GET  /api/recommend?userId=user_demo_1&topN=8&strategy=hybrid
POST /api/recommend
POST /api/recommend/behavior                 # Docker 模式需 X-Admin-Token
GET  /api/recommend/user/{userId}/profile    # Docker 模式需 X-Admin-Token
```

行为事件示例：

```json
{
  "userId": "user_demo_1",
  "productId": 12,
  "action": "purchase",
  "scene": "home-feed"
}
```

## 前端页面能力

- 推荐调度台：用户、场景、策略、返回数量可调。
- 响应式控制台：顶部操作、指标卡、商品卡和策略表格适配桌面与窄屏，并为无推荐、无召回和无事件提供明确空状态。
- 实时运行观测：指标、系统状态和最近事件每 10 秒自动刷新，同时支持手动刷新、30 分钟趋势和侧栏快速定位。
- 行为事件模拟：浏览、点击、收藏、购买、不感兴趣会回写推荐链路，并在写入期间防止重复操作。
- 在线推荐结果：展示推荐分、理由、标签与商品操作。
- 排序服务链路：展示实验路由、多路召回、候选融合、特征拼接、规则精排、重排和结果缓存。
- 召回与实验：展示各召回通道权重、候选规模和标记为 simulated 的演示实验数据。
- 架构运行状态：通过短连接探测展示 Kafka/Flink/Redis/HBase/Elasticsearch 状态，并区分进程内向量与规则排序。
- 运行指标：事件数、活跃用户、转化率、行为分布和 30 分钟趋势均来自本进程启动后的真实事件；商品目录热度明确保留演示基线。
- 请求观测：响应回传 `X-Request-Id`，日志、成功载荷和错误载荷使用同一标识；看板展示真实推荐请求数、缓存命中率、平均延迟和 P95 延迟。
- 推荐策略中心：在线调整召回权重和流量护栏，校验后发布并支持历史回滚。
- 决策解释：按商品展示分数贡献、策略命中、请求标识和策略版本。

详细设计见 [`docs/recommendation-system-design-v2.md`](docs/recommendation-system-design-v2.md)。

## 设计取舍

- 默认内存降级：方便产品演示和代码阅读，不需要本地一次启动全部中间件。
- 保留真实技术边界：Kafka、Redis、HBase、Flink 的配置、Docker 服务和任务代码仍在工程中。
- 清晰流程优先：推荐 API 会返回 `pipeline`、`recallChannels`、`runtimeContext`，前端能直观看到每一步。
- 可恢复写入：行为事件携带稳定 `eventId`；旧事件按原始载荷生成确定性 ID，HBase 行键和 Elasticsearch 文档 ID 可幂等重放。

## 验证

```bash
(cd backend && mvn test)
(cd flink-jobs && mvn test)
(cd frontend && npm ci && npm run build)
REC_ADMIN_TOKEN=compose-check docker compose config --quiet
```

CI 配置位于 `.github/workflows/ci.yml`。当前自动覆盖策略版本与 Redis 恢复、跨实例缓存、请求追踪、类目过滤、负反馈、非法参数、管理令牌、Flink 容错、DLQ、稳定事件 ID 和幂等 HBase 行键。

## 明确边界

- 当前向量召回是小规模内存遍历，精排是可解释的加权规则，不是独立 ANN 或机器学习模型服务。
- 实验 CTR/CVR 是演示数据，不用于生产决策。
- 本地模式的策略版本保存在进程内；Docker 模式持久化到 Redis。正式生产仍需持久审计库、RBAC、审批流和自动回滚。
- Flink 检查点保证 Kafka 偏移和算子状态一致；Redis/HBase/Elasticsearch 使用幂等键抵御重放，但示例没有跨存储分布式事务。
- Compose 适合功能联调，不包含生产级高可用、TLS、资源隔离和灾备配置。
