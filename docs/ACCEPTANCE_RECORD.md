# 验收记录

批次：`dt=2026-12-16` · 记录日期：2026-12-24 · 集群：master / node1 / node2（Hadoop 3.5.0，JDK 17）

## 已验证项

| 层 | 项目 | 实测结果 | 结论 |
| --- | --- | --- | --- |
| 集群 | 角色进程与 DataNode | 三台 jps 符合角色规划，Live datanodes=2，9870/8088 正常 | PASS（STEP-07） |
| 集群 | WordCount 冒烟 | `SMOKE PASS`，Shuffle Errors=0 | PASS（STEP-08） |
| 数据 | 生成确定性 | 固定 seed 两次生成 md5=`18756ca3acd5defb819896484f4ace3a` | PASS（STEP-10） |
| 数据 | HDFS 原始分区 | 19600 行，2 副本，Status HEALTHY | PASS（STEP-10） |
| 计算 | Clean / Aggregate / Profile / Recommend | `run-pipeline.sh` 四项行数断言全部通过 | PASS（STEP-11） |
| 计算 | 质量指标 | 见下方 metrics 快照，`quality_gate: PASS` | PASS（STEP-11） |

### metrics.json 快照（generated_at: 2026-12-24 06:09:51 UTC）

```json
{
  "batch_date": "2026-12-16",
  "profile_users": 1000,
  "recommended_users": 1000,
  "coverage": 1.0,
  "recommend_rows": 5000,
  "avg_recall_per_user": 5.0,
  "avg_score": 0.269,
  "topic_preference_hit_rate": 0.5728,
  "recall_source_dist": { "content": 25, "popularity": 4975 },
  "violations": {},
  "quality_gate": "PASS"
}
```

## 待最终确认项

- [ ] 执行 `bash /home/hadoop/scripts/verify-acceptance.sh 2026-12-16`（只读验收）
- [ ] 执行 `bash /home/hadoop/scripts/verify-acceptance.sh 2026-12-16 --rerun`（幂等重跑与 md5 对比）
- [ ] 本地仓库三面审计（当前树 / 全历史 / refs）干净，推送到远端

## 备注

- 推荐来源以 popularity 为主，源于 200 内容池均匀随机生成导致的用户正反馈共现稀疏；CF 与内容匹配链路均已完整实现。
- 两次实跑修复记录：`ff25f7d`（EventKeyWritable 分区键与 MultipleOutputs 命名路径）、`1d4f6a5`（Aggregate/Profile 输出键列错位）。
