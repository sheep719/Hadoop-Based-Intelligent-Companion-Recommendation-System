# STEP-12 · 全链路验收与交付

| 项 | 值 |
| --- | --- |
| 目标 | 一键脚本串起全流程，重跑验证一致，文档与代码收口 |
| 前置条件 | STEP-11 完成 |
| 预计耗时 | 1 小时 |
| 产出 | `scripts/run_pipeline.sh`、查询脚本、验收记录、可提交的干净仓库 |

---

## 1. 一键流程脚本

`scripts/run_pipeline.sh`：接收 `--dt` 参数，按顺序执行上传 → 四个作业 → 校验 → 查询。

```bash
#!/usr/bin/env bash
set -euo pipefail

DT="${1:?用法: run_pipeline.sh YYYY-MM-DD}"
ROOT="/companion"
HADOOP_HOME=/home/hadoop/app/hadoop

echo "[1/6] 校验原始数据"
python3 /home/hadoop/scripts/validate_events.py \
  --input "data/raw/dt=${DT}/events.jsonl" --dict /home/hadoop/conf/dictionaries.json

echo "[2/6] CleanJob"
hdfs dfs -rm -r -f "${ROOT}/clean/dt=${DT}"
hadoop jar /home/hadoop/jobs/companion-clean-1.0.0-SNAPSHOT.jar \
  com.companion.clean.CleanJob "${ROOT}/raw/dt=${DT}/events.jsonl" "${ROOT}/clean/dt=${DT}"

echo "[3/6] AggregateJob"
hdfs dfs -rm -r -f "${ROOT}/aggregate/dt=${DT}"
hadoop jar /home/hadoop/jobs/companion-aggregate-1.0.0-SNAPSHOT.jar \
  com.companion.aggregate.AggregateJob "${ROOT}/clean/dt=${DT}" "${ROOT}/aggregate/dt=${DT}"

echo "[4/6] ProfileJob"
hdfs dfs -rm -r -f "${ROOT}/profile/dt=${DT}"
hadoop jar /home/hadoop/jobs/companion-profile-1.0.0-SNAPSHOT.jar \
  com.companion.profile.ProfileJob "${ROOT}/aggregate/dt=${DT}" \
  /home/hadoop/conf/dictionaries.json "${ROOT}/profile/dt=${DT}"

echo "[5/6] RecommendJob"
hdfs dfs -rm -r -f "${ROOT}/recommend/dt=${DT}"
hadoop jar /home/hadoop/jobs/companion-recommend-1.0.0-SNAPSHOT.jar \
  com.companion.recommend.RecommendJob "${ROOT}/aggregate/dt=${DT}" \
  "${ROOT}/profile/dt=${DT}" "${ROOT}/_tmp/similarity" \
  /home/hadoop/conf/app.properties "${ROOT}/recommend/dt=${DT}"

echo "[6/6] 质量断言"
python3 /home/hadoop/scripts/assert_quality.py --dt "${DT}"

echo "完成: ${DT}"
```

> `set -euo pipefail` 保证任何一步失败立即中止，不会带着中间错误继续跑。

## 2. 查询脚本

```bash
# 查画像
bin/query_profile.sh --user <uid> --dt 2026-12-16

# 查推荐 Top-N
bin/query_recommend.sh --user <uid> --dt 2026-12-16 -n 5
```

统一错误码：`0` 成功 / `2` 参数错误 / `3` 数据不存在 / `4` 作业失败。输出支持表格与 JSON（`--format json`）。

## 3. 全链路验收清单

### 集群层

- [ ] 三台 jps 进程正确，`dfsadmin -report` 显示 2 个 DataNode
- [ ] WordCount 成功，8088 有 SUCCEEDED 记录

### 数据层

- [ ] 两次生成 md5 一致
- [ ] 行数守恒、脏数据隔离正确
- [ ] 2 副本分布正确

### 计算层

- [ ] 四作业 SUCCEEDED
- [ ] 画像维度非空、权重归一
- [ ] Top-N 无重复、无已消费项、按分降序
- [ ] 指标写入 `_meta/metrics`

### 可复现性（关键）

```bash
# 删除全部中间分区后重跑
hdfs dfs -rm -r -f /companion/clean/dt=2026-12-16 \
  /companion/aggregate/dt=2026-12-16 \
  /companion/profile/dt=2026-12-16 \
  /companion/recommend/dt=2026-12-16

bash scripts/run_pipeline.sh 2026-12-16

# 对比重跑前后的结果摘要
hdfs dfs -cat /companion/recommend/dt=2026-12-16/part-r-00000 | md5sum
```

与重跑前 md5 一致 → 幂等性通过。

### 仓库层

- [ ] 全仓 grep 无非工程化表述
- [ ] 无日志、大文件、凭据被跟踪
- [ ] 文档与代码一致（路径、参数名、默认值）

## 4. 提交与交付

```bash
git add -A
git status -sb                    # 复核无敏感文件
git commit -m "feat: complete companion recommendation pipeline with docs"
```

> 推送是外部动作，单独确认后再执行。按本机约定用内嵌凭据方式推送，避免挂死。

## 5. 排查

| 症状 | 处理 |
| --- | --- |
| 一键脚本中途失败 | `set -e` 会停住；看失败步骤的作业日志，修完重跑该步骤即可（幂等保证） |
| 重跑 md5 不一致 | 相似度计算有非确定性（如 HashMap 遍历顺序）；改用排序后累加 |
| 查询脚本返回码 3 | 分区不存在，检查日期参数与 HDFS 路径 |

## 6. 完成判定

全部验收项通过 → 项目达到可交付状态。

---

**文档结束**。从头执行请回到 [文档索引](../README.md)。
