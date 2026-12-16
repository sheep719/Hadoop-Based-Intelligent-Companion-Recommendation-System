# 基于 Hadoop 的智能陪伴助手用户画像与个性化陪伴内容推荐系统

在 Hadoop 三节点完全分布式集群上，构建一条离线数据链路：从陪伴助手交互事件出发，产出用户画像与个性化陪伴内容推荐结果，并提供查询接口供上层服务消费。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 存储 | HDFS 3.5.0（按 `dt` 分区，副本数 2） |
| 计算 | MapReduce on YARN |
| 语言 | Java 17（作业）/ Python 3（数据与校验脚本） |
| 构建 | Maven 多模块 |
| 运行环境 | Ubuntu Server 22.04/24.04 · OpenJDK 17 · 3 节点 |

## 目录结构

```
.
├── docs/            # 实施文档（总控、13 个步骤、环境速查、技术设计）
├── conf/            # 应用与集群配置模板（不含凭据与本机绝对路径）
├── scripts/         # 事件生成、质量校验、一键流程、查询入口
├── jobs/            # MapReduce 作业：common / clean / aggregate / profile / recommend
├── tests/           # 单元测试与集成测试
├── data/sample/     # 小样本数据（大体积原始数据不入库）
├── logs/            # 运行日志（已忽略）
└── .gitignore
```

## 快速开始

1. **先看文档**：[docs/README.md](./docs/README.md) 是总控，按 STEP-00 → STEP-12 顺序执行，一次只做一个板块。
2. **集群部分**：STEP-01 ~ STEP-08 完成三节点 Hadoop 集群搭建与冒烟验证。
3. **项目部分**：STEP-09 ~ STEP-12 完成工程骨架、数据生成、四个作业与全链路验收。
4. **环境参数速查**：[docs/reference/ENVIRONMENT.md](./docs/reference/ENVIRONMENT.md)。

## 架构概要

```
交互事件 → HDFS raw → CleanJob → AggregateJob → ProfileJob（画像）
                                      ├→ 共现矩阵 → 相似度 ┐
                                      └→ ProfileJob ──────┴→ 混合打分 → Top-N 推荐
```

推荐打分：`score = 0.5·CF + 0.3·ContentMatch + 0.2·Popularity`，权重在 `conf/app.properties` 配置。

## 设计文档

- [技术设计（模块 M0–M7、数据契约）](./docs/TECHNICAL_DESIGN.md)
- [项目计划（阶段、任务、风险）](./docs/PROJECT_PLAN.md)
