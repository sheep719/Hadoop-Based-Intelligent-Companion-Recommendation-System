# 技术设计文档

| 项 | 值 |
| --- | --- |
| 项目 | 基于 Hadoop 的智能陪伴助手用户画像与个性化陪伴内容推荐系统 |
| 文档 | 技术设计（Technical Design） |
| 版本 | v0.1.0 |
| 状态 | 草案 · 待评审 |
| 日期 | 2026-12-16 |
| 仓库 | `sheep719/Hadoop-Based-Intelligent-Companion-Recommendation-System` |

> 本文档描述系统"是什么、怎么切分、模块之间如何协作"。实施顺序与交付节奏见 [PROJECT_PLAN.md](./PROJECT_PLAN.md)。
>
> 环境基线来源：项目内《Hadoop 完全分布式集群搭建参考文档》（3 节点、Hadoop 3.5.0、OpenJDK 17、Ubuntu Server 22.04/24.04）。

---

## 1 系统概述

### 1.1 目标

在三节点 Hadoop 完全分布式集群上，构建一条可运行、可复现、可验证的离线数据链路：从陪伴助手交互事件出发，产出**用户画像**与**个性化陪伴内容推荐结果**，并提供查询接口供上层对话服务消费。

### 1.2 范围（In Scope）

- 交互事件的生成、接入与 HDFS 分区存储
- 基于 MapReduce 的清洗、聚合与统计
- 用户画像的构建、版本化与落盘
- 基于协同过滤 + 内容属性的推荐计算
- 结果查询接口（CLI / HTTP 二选一，按阶段落地）
- 集群验证、作业幂等与数据质量校验

### 1.3 非目标（Out of Scope）

- 大模型对话生成、自然语言理解与情感推理模型（本项目只消费**已有标签**，不训练模型）
- 实时流计算（Flink/Kafka）、实时推荐
- NameNode 高可用、Kerberos 认证、生产级监控告警
- 前端界面与移动端应用（仅保留最小查询入口）

### 1.4 关键约束

| 约束 | 值 | 影响 |
| --- | --- | --- |
| 集群规模 | 3 节点（master / node1 / node2） | 计算并行度有限，数据量控制在可跑通量级 |
| Hadoop 版本 | 3.5.0 | API 与配置按该版本对齐 |
| JDK | OpenJDK 17 | 编译目标 `target/release = 17` |
| HDFS 副本数 | 2 | 与 2 个 DataNode 匹配；写入即双副本 |
| 角色分布 | master: NameNode + ResourceManager；node1: SecondaryNameNode + DataNode + NodeManager；node2: DataNode + NodeManager | 主节点不承担数据存储，避免单点过载 |
| 集群定位 | 基线部署，非生产 | 不引入 HA / 安全认证等额外复杂度 |

---

## 2 架构设计

### 2.1 分层与模块编号

系统按 **M0–M7** 划分，编号即依赖顺序，后续文档、目录、提交信息统一引用该编号。

| 编号 | 模块 | 职责一句话 |
| --- | --- | --- |
| M0 | 集群基线 | 提供可用的 HDFS + YARN 运行环境 |
| M1 | 数据接入 | 生成/导入交互事件，落地原始数据 |
| M2 | 存储组织 | 定义 HDFS 目录、分区与文件格式 |
| M3 | 离线计算 | 清洗、去重、聚合的 MapReduce 作业 |
| M4 | 用户画像 | 输出可解释的画像宽表 |
| M5 | 推荐引擎 | 产出 Top-N 陪伴内容推荐 |
| M6 | 查询服务 | 对外提供画像/推荐读取入口 |
| M7 | 质量与运维 | 校验、幂等、重跑、日志、资源释放 |

### 2.2 总体数据流

```mermaid
flowchart LR
    A[M1 事件生成<br/>JSON/TSV] --> B[M2 HDFS 原始层<br/>/raw/dt=*]
    B --> C[M3 CleanJob<br/>清洗去重]
    C --> D[M3 AggregateJob<br/>行为聚合]
    D --> E[M4 画像宽表<br/>/profile/dt=*]
    D --> F[M5 共现矩阵<br/>item co-occurrence]
    E --> G[M5 混合打分<br/>CF + 内容属性]
    F --> G
    G --> H[M5 Top-N 结果<br/>/recommend/dt=*]
    H --> I[M6 查询接口]
    E --> I
```

### 2.3 部署拓扑

```
                    ┌──────────────── master (192.168.88.10) ────────────────┐
                    │  NameNode :9000 / Web :9870                            │
                    │  ResourceManager :8088                                 │
                    └───────────────────────┬────────────────────────────────┘
                                            │ HDFS RPC / YARN
                ┌───────────────────────────┴───────────────────────────┐
                │                                                       │
    ┌───────────▼────────────┐                          ┌───────────────▼──────────┐
    │ node1 (192.168.88.11)  │                          │ node2 (192.168.88.12)    │
    │ SecondaryNameNode :9868│                          │ DataNode                 │
    │ DataNode / NodeManager │                          │ NodeManager              │
    └────────────────────────┘                          └──────────────────────────┘
```

**验证基线**：`jps` 进程分布与上表一致；`hdfs dfsadmin -report` 显示 `Live datanodes: 2`；`hadoop jar ... hadoop-mapreduce-examples-3.5.0.jar wordcount` 输出正确。

---

## 3 模块详细设计

### M0 集群基线

- **职责**：提供稳定、可重启的 HDFS/YARN 环境。
- **输入**：参考文档、3 台 Ubuntu Server 虚拟机。
- **输出**：可用集群 + `docs/CLUSTER_BASELINE.md`（配置快照）。
- **要点**：
  - 三节点统一 `/etc/hosts` 主机名解析、SSH 免密、`JAVA_HOME`、Hadoop 环境变量。
  - 配置文件以 master 为唯一修改点，改完后整体 `scp` 分发到 node1/node2，禁止单边修改。
  - NameNode 仅在首次部署执行一次 `hdfs namenode -format`；已有数据严禁重格式化。
  - `workers` 仅列 node1、node2。
- **已知坑（需实测确认）**：参考文档中 `mapreduce.application.classpath` 写的是字面量 `$HADOOP_HOME/...`，XML 配置不会自动展开 shell 变量。部署后必须验证 MapReduce 作业能否启动；如失败，改为展开后的绝对路径或 `hadoop classpath` 输出值。
- **验收**：WordCount 跑通 + Web UI 三页可访问 + 防火墙仅内网开放端口。

### M1 数据接入

- **职责**：生成可控规模的模拟交互事件，并上传至 HDFS 原始层。
- **输入**：事件规模参数、随机种子、内容目录表。
- **输出**：`/companion/raw/dt=YYYY-MM-DD/part-*.jsonl`。
- **要点**：
  - 生成器使用固定随机种子，保证同一批次可复现。
  - 单文件控制在 128 MB 以内（与 HDFS 默认块大小对齐），便于观察块与副本分布。
  - 同时注入少量脏数据（字段缺失、非法枚举、重复事件），用于验证 M3 清洗逻辑；脏数据比例作为配置项。
  - 上传前后记录行数与校验和，写入批次清单 `_MANIFEST`。
- **验收**：原始层数与行数 = 生成数；`hdfs fsck` 可见 2 副本分布。

### M2 存储组织

- **职责**：统一 HDFS 目录结构与命名，隔离各阶段数据。
- **目录规范**：

```
/companion/
├── raw/dt=YYYY-MM-DD/          # M1 原始事件（不可变）
├── clean/dt=YYYY-MM-DD/        # M3 清洗后事件
├── aggregate/dt=YYYY-MM-DD/    # M3 聚合中间结果
├── profile/dt=YYYY-MM-DD/      # M4 画像宽表
├── recommend/dt=YYYY-MM-DD/    # M5 推荐结果
└── _meta/                      # 字典、批次清单、作业指标
```

- **要点**：所有目录按 `dt` 分区；下游只读上游分区，禁止跨分区隐式依赖；每次重跑覆盖同名分区前先确认下游已重算。
- **验收**：任一分区可独立删除/重算，不影响其他分区。

### M3 离线计算

- **职责**：把原始事件转成可信的结构化数据。
- **作业拆分**：

| 作业 | Map 输出 Key | Reduce 逻辑 | 输出 |
| --- | --- | --- | --- |
| CleanJob | 事件 ID | 去重、字段校验、非法记录过滤 | `/clean/dt=*` |
| AggregateJob | `(user_id, content_id)` | 计数、求和、最近时间戳 | `/aggregate/dt=*` |

- **要点**：
  - Mapper 只做解析与投影，Reducer 做聚合；Combiner 仅在满足结合律时使用。
  - 所有作业通过命令行参数接收输入/输出路径，不在代码里硬编码路径。
  - 输出目录存在时先删除再跑，保证幂等；`FileAlreadyExistsException` 必须为显式处理分支。
  - 自定义 Writable 类型需正确实现 `readFields`/`write`，避免字段顺序不一致导致脏读。
- **验收**：同一输入跑两次，输出逐字节一致；脏数据隔离计数与注入数一致。

### M4 用户画像

- **职责**：产出可解释、可追溯的用户画像宽表。
- **维度**：

| 维度 | 字段 | 来源 |
| --- | --- | --- |
| 活跃度 | `event_count_7d`, `last_active_ts` | AggregateJob |
| 内容偏好 | `top_topics`（话题 ID + 归一化权重） | AggregateJob |
| 情绪倾向 | `dominant_emotion`, `emotion_dist` | 事件标签聚合 |
| 互动质量 | `positive_feedback_rate` | 事件反馈字段 |
| 陪伴偏好 | `preferred_session_len`, `preferred_time_bucket` | 会话聚合 |

- **要点**：画像行按 `user_id` 唯一；权重保留 4 位小数；输出附 `profile_version` 与生成时间戳，支持回溯。
- **验收**：抽取 N 个用户人工核对，维度非空率 100%，权重之和为 1.0。

### M5 推荐引擎

- **职责**：为每个活跃用户产出 Top-N 陪伴内容。
- **算法**：混合策略，避免冷启动单一依赖。

```
score(u, i) = α · CF(u, i) + β · ContentMatch(u, i) + γ · Popularity(i)
```

- `CF(u, i)`：基于 `item` 共现矩阵的协同过滤分（MapReduce 两阶段：共现统计 → 归一化相似度 → 用户历史加权）。
- `ContentMatch(u, i)`：候选内容话题与用户 `top_topics` 的余弦相似度。
- `Popularity(i)`：全局热度，兜底冷启动用户。
- `α + β + γ = 1`，默认值 `0.5 / 0.3 / 0.2`，通过配置文件调整，无需改代码。
- **要点**：
  - 过滤用户已消费内容；结果按 score 降序，同分按内容 ID 升序保证稳定。
  - 共现矩阵只统计正反馈事件，避免负样本污染。
  - 新用户走 `ContentMatch + Popularity` 分支；新内容走 `Popularity` 分支。
- **验收**：Top-N 无重复、无已消费项；覆盖率与命中率指标写入 `_meta/metrics`。

### M6 查询服务

- **职责**：提供画像/推荐的读取入口，屏蔽 HDFS 细节。
- **接口（CLI 一期）**：

```bash
bin/query_profile.sh --user <uid> --dt <date>       # 输出该用户画像
bin/query_recommend.sh --user <uid> --dt <date> -n 5 # 输出 Top-N
bin/run_pipeline.sh --dt <date>                      # 一键串联 M1→M5
```

- **要点**：脚本统一入口、统一参数校验、统一错误码（0 成功 / 2 参数错误 / 3 数据不存在 / 4 作业失败）；输出同时支持表格与 JSON。
- **验收**：任一命令在干净环境下可直接运行，错误码与提示一一对应。

### M7 质量与运维

- **职责**：保证数据可信、作业可重跑、故障可定位。
- **机制**：
  - **批次清单**：每批记录输入/输出行数、时间、代码版本、参数快照。
  - **数据质量断言**：非空率、枚举合法性、行数守恒、权重归一化、Top-N 去重。
  - **幂等**：所有作业支持同分区重跑，输出先删后写。
  - **日志**：MapReduce 作业保留 Counter 摘要到 `_meta/metrics`，异常保留堆栈到 `logs/`。
  - **资源释放**：临时文件统一放 `tmp/`，流程结束清理；HDFS 临时目录按批次命名，避免残留。
- **验收**：删掉任一中间分区后重跑 `run_pipeline.sh`，结果与基线一致。

---

## 4 数据契约

### 4.1 原始事件（JSONL，一行一事件）

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `event_id` | string | 是 | 全局唯一 |
| `user_id` | string | 是 | 用户标识 |
| `session_id` | string | 是 | 会话标识 |
| `ts` | string | 是 | `yyyy-MM-dd HH:mm:ss` |
| `event_type` | enum | 是 | `view` / `click` / `feedback` / `duration` |
| `content_id` | string | 是 | 内容标识 |
| `topic` | enum | 是 | 见 4.4 |
| `emotion` | enum | 否 | 见 4.4，允许为空 |
| `feedback` | int | 否 | `1` 正向 / `0` 负向 / `-1` 无反馈 |
| `duration_sec` | int | 否 | 会话时长（秒） |

### 4.2 画像宽表（TSV）

`user_id \t event_count_7d \t last_active_ts \t top_topics(json) \t dominant_emotion \t emotion_dist(json) \t positive_feedback_rate \t preferred_session_len \t preferred_time_bucket \t profile_version \t generated_at`

### 4.3 推荐结果（TSV）

`user_id \t content_id \t score \t rank \t recall_source \t dt \t generated_at`

`recall_source` 取值：`cf` / `content` / `popularity`，用于可解释性追溯。

### 4.4 枚举字典

| 类型 | 取值 |
| --- | --- |
| `topic` | `emotion_support`, `daily_chat`, `life_advice`, `knowledge`, `entertainment`, `sleep_aid` |
| `emotion` | `calm`, `happy`, `anxious`, `low`, `angry`, `neutral` |
| `event_type` | `view`, `click`, `feedback`, `duration` |

字典统一维护在 `_meta/dictionaries.json`，生成器与校验器共用同一份定义。

---

## 5 配置管理

- 所有可变参数集中在 `conf/app.properties`：`α/β/γ`、Top-N、随机种子、脏数据比例、HDFS 根路径、日期分区格式。
- 集群地址等环境参数集中在 `conf/cluster.properties`：`fs.defaultFS`、`yarn.resourcemanager.hostname`、端口。
- 代码中只读取配置，不写死任何路径或权重；配置变更需同步更新文档与批次清单。
- 提交前检查：配置文件中不含本机绝对路径、不含凭据。

---

## 6 非功能设计

| 项 | 策略 |
| --- | --- |
| 可复现 | 固定随机种子 + 配置快照 + 代码版本写入批次清单 |
| 幂等 | 分区覆盖前删除；同输入同输出 |
| 容错 | 单条脏数据不中断作业；异常计数进 Metrics |
| 资源 | HDFS 临时目录按批次隔离并清理；不必要常驻进程 |
| 安全边界 | 集群端口仅内网开放，不暴露公网；不引入认证体系 |
| 可观测 | 作业 Counter、批次清单、Web UI（9870 / 8088 / 9868）三处交叉验证 |

---

## 7 仓库目录结构

```
Hadoop-Based-Intelligent-Companion-Recommendation-System/
├── docs/
│   ├── TECHNICAL_DESIGN.md      # 本文档
│   ├── PROJECT_PLAN.md          # 计划与流程
│   └── CLUSTER_BASELINE.md      # 集群配置快照（M0 产出）
├── conf/
│   ├── app.properties
│   └── cluster.properties
├── scripts/                     # M1 生成器、M6 查询与一键流程
│   ├── generate_events.py
│   ├── run_pipeline.sh
│   ├── query_profile.sh
│   └── query_recommend.sh
├── jobs/                        # M3–M5 MapReduce 源码
│   ├── clean/
│   ├── aggregate/
│   ├── profile/
│   └── recommend/
├── tests/                       # 单元测试与数据断言
├── data/sample/                 # 小样本，不提交大体积数据
├── logs/                        # 本地运行日志（.gitignore）
└── README.md
```

---

## 8 风险与技术债

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| `mapreduce.application.classpath` 变量未展开 | 所有 MapReduce 作业启动失败 | M0 阶段先跑 WordCount 验证，失败则改绝对路径 |
| 三节点资源有限（2C/4G） | 大数据量下 YARN 容器失败 | 控制样本规模，调低 reducer 数 |
| 副本数 2 + 单节点宕机 | 仍有 1 副本可读，但写入告警 | 验证 fsck 报告，记录恢复步骤 |
| 模拟数据分布偏差 | 推荐指标失真 | 固定种子 + 分布校验 + 记录生成参数 |
| 中间分区被手工覆盖 | 结果不可复现 | 分区只读约定 + 批次清单校验 |

---

**变更记录**

| 版本 | 日期 | 变更 |
| --- | --- | --- |
| v0.1.0 | 2026-12-16 | 初稿：模块划分 M0–M7、数据契约、架构与风险 |
