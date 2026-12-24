# STEP-12 · 全链路验收与交付

| 项 | 值 |
| --- | --- |
| 目标 | 一键部署与复跑、查询脚本、全链路验收、文档与代码收口 |
| 前置条件 | STEP-11 通过（`run-pipeline.sh` 输出 `=== PIPELINE DONE ===` 且 `quality_gate: PASS`） |
| 预计耗时 | 0.5–1 h（含一次幂等重跑） |
| 产出 | `bin/query_profile.sh`、`bin/query_recommend.sh`、`scripts/bootstrap/verify-acceptance.sh`、验收记录 |

---

## 1. 一键部署与一键链路

所有脚本均在 master 上执行；Windows 宿主机的 HTTP 服务（8000 → `scripts/bootstrap`，8002 → 项目根）负责分发。

```bash
# 拉取最新 jar、配置、运行脚本与查询脚本
curl -fSL -O http://192.168.88.1:8000/deploy-jobs.sh && bash deploy-jobs.sh

# 幂等重跑全链路（自动清空输出分区，串跑 5 个 MapReduce 阶段 + 质量指标）
bash /home/hadoop/scripts/run-pipeline.sh 2026-12-16
```

`run-pipeline.sh` 内置质量门禁：行数断言不通过立即 `exit 2`，最后调用 `evaluate_recommend.py` 输出 `/companion/_meta/metrics/metrics.json`。

---

## 2. 查询脚本

部署后位于 `/home/hadoop/bin/`，统一错误码：`0` 成功 / `2` 参数错误 / `3` 分区或用户不存在 / `4` 读取或格式错误。

```bash
# 用户画像（表格 / JSON）
bash /home/hadoop/bin/query_profile.sh --user u-00001 --dt 2026-12-16
bash /home/hadoop/bin/query_profile.sh --user u-00001 --dt 2026-12-16 --format json

# Top-N 推荐（表格 / JSON）
bash /home/hadoop/bin/query_recommend.sh --user u-00001 --dt 2026-12-16 -n 5
bash /home/hadoop/bin/query_recommend.sh --user u-00001 --dt 2026-12-16 -n 5 --format json
```

画像字段：`user_id, event_count, last_active_ts, top_topics(JSON 权重), dominant_emotion, emotion_dist(JSON), positive_feedback_rate, preferred_session_len, preferred_time_bucket, profile_version, generated_at`。
推荐字段：`user_id, content_id, score, rank, recall_source, dt, generated_at`。

---

## 3. 全链路验收脚本

```bash
# 只读验收：集群层 / 数据层 / 计算层 / 查询脚本错误码
bash /home/hadoop/scripts/verify-acceptance.sh 2026-12-16

# 完整验收：额外重跑一次 run-pipeline.sh 并对比 recommend 分区 md5
bash /home/hadoop/scripts/verify-acceptance.sh 2026-12-16 --rerun
```

验收项与期望值：

| 层 | 检查项 | 期望 |
| --- | --- | --- |
| 集群 | jps 角色进程 | NameNode×1、ResourceManager×1、SecondaryNameNode×1、DataNode×2、NodeManager×2 |
| 集群 | `dfsadmin -report` / Web UI | Live datanodes=2；9870、8088 返回 200 |
| 数据 | 原始 / 清洗 / 非法行数 | 19600 / 19200 / 400 |
| 数据 | 原始分区副本与 fsck | 2 副本、HEALTHY |
| 计算 | 画像用户数 / 推荐行数 | 1000 / 5000 |
| 计算 | `metrics.json` | `quality_gate: PASS`、`violations: {}`、`coverage: 1.0` |
| 查询 | 存在用户 / 不存在用户 / 缺参 | 返回码 0 / 3 / 2 |
| 可复现 | `--rerun` 前后 recommend md5 | 完全一致 |

### 推荐质量说明

当前数据集按 200 个内容均匀随机生成，单用户正反馈记录稀疏，余弦相似度噪声较大；混合打分 `0.5 CF + 0.3 ContentMatch + 0.2 Popularity` 下，热度与内容匹配占主导，`recall_source_dist` 中 `popularity` 占比高属于数据分布的预期表现。CF 链路（共现 → 余弦相似度 → CF 打分）已完整实现并可独立查看：

```bash
hdfs dfs -cat /companion/_tmp/dt=2026-12-16/similarity/part-r-00000 | head -10
hdfs dfs -cat /companion/_meta/metrics/metrics.json
```

---

## 4. 仓库层收口（本地 Windows）

```bash
git status -sb
git show-ref
```

按本机合规约定对当前树、全部历史快照、tag 与 refs 三面执行非工程化表述扫描；三面均为零命中后，再执行提交与推送。按本机约定使用内嵌凭据 + HTTP/1.1，避免推送挂死。

---

## 5. 排查

| 症状 | 处理 |
| --- | --- |
| `verify-acceptance.sh` 中 `Web UI` 非 200 | 检查 `start-yarn.sh` / `start-dfs.sh` 与 `jps`，确认 ResourceManager、NameNode 存活 |
| `--rerun` 后 md5 不一致 | 检查 `ScoreEngine` 排序是否稳定（score 降序 + contentId 升序），以及 `generated_at` 是否按批次固定 |
| 查询脚本返回码 3 | 分区不存在或用户不在画像中，核对 `--dt` 与分区路径 |
| 查询脚本返回码 4 | TSV 列数与契约不符，先用 `hdfs dfs -cat <partition>/part-* \| head -1 \| awk -F'\t' '{print NF}'` 核对 |

---

## 6. 完成判定

只读验收与 `--rerun` 验收均为 `=== ACCEPTANCE PASS ===`，且仓库层审计干净 → 项目达到可交付状态。

---

**文档结束**。从头执行请回到 [文档索引](../README.md)。
