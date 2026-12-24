# STEP-11 · 离线作业与画像推荐

| 项 | 值 |
| --- | --- |
| 目标 | 依次跑通 CleanJob → AggregateJob → ProfileJob → RecommendJob，产出画像与 Top-N 推荐 |
| 前置条件 | STEP-10 完成，`/companion/raw/dt=2026-12-16/events.jsonl` 与 `/companion/_meta/` 已就绪 |
| 预计耗时 | 1 小时（含部署、运行与验收） |
| 产出 | `/companion/clean/dt=*`、`/companion/aggregate/dt=*`、`/companion/profile/dt=*`、`/companion/recommend/dt=*`、`/companion/_meta/metrics/metrics.json` |

---

## 0. 一键路径（用户只需两条命令）

四个作业的 Java 实现与单元测试已在工程侧完成（`mvn clean package` 25 个单测全通过，4 个 shaded jar 均内置 `companion-common` 类）。

### 0.1 在 master 上部署 jar 与配置

```bash
curl -fSL -O http://192.168.88.1:8000/deploy-jobs.sh && bash deploy-jobs.sh
```

脚本做三件事：拉取 4 个作业 jar 与 `app.properties`/`dictionaries.json` 到 `/home/hadoop/{jobs,conf}`，下载 `run-pipeline.sh` 与 `evaluate_recommend.py` 到 `/home/hadoop/scripts`，同步字典与配置到 HDFS `/companion/_meta/`。

### 0.2 在 master 上执行全链路

```bash
bash /home/hadoop/scripts/run-pipeline.sh 2026-12-16
```

脚本按序执行 4 个主作业（RecommendJob 内部 5 个 MapReduce 阶段），并在每步后做行数断言，最后导出质量指标。预期输出包含：

```
[ASSERT] clean_rows: actual=19200 expected=19200
[ASSERT] invalid_rows: actual=400 expected=400
[ASSERT] profile_users: actual=1000 expected=1000
[ASSERT] recommend_rows: actual=5000 expected=5000
=== PIPELINE DONE dt=2026-12-16 ===
```

下方第 1–5 节是作业设计、单步命令、数据契约与排查说明。

---

## 1. 总体数据流与作业拓扑

```
/companion/raw/dt=*/events.jsonl (JSONL, 19600)
        │ CleanJob  [解析 + 字典校验 + event_id 去重]
        ├──────────────────────────────► /companion/clean/dt=*/invalid-* (400, 非法隔离)
        ▼
/companion/clean/dt=*/part-* (TSV, 19200)
        │ AggregateJob  [按 (user_id, content_id) 聚合]
        ▼
/companion/aggregate/dt=*/part-* (TSV)
        │ ProfileJob  [按 user 汇总画像宽表]
        ▼
/companion/profile/dt=*/part-* (TSV, 1000)
        │
        ├─► RecommendJob 内部 5 阶段（均落在 /companion/_tmp/dt=*/）
        │     1. content_meta : aggregate → content_id, topic, positive_total
        │     2. cooccur_raw  : clean → pairs-*(正反馈 item 对) + items-*(正反馈 item)
        │     3. item_counts  : cooccur_raw/items-* → item, positive_user_count
        │     4. similarity   : cooccur_raw/pairs-* + item_counts → a, b, cos_sim
        │     5. rank         : clean + profile + content_meta + similarity → Top-N
        ▼
/companion/recommend/dt=*/part-* (TSV, 5000)
        │ evaluate_recommend.py
        ▼
/companion/_meta/metrics/metrics.json
```

**通用作业规范**：

- 输入/输出路径全部通过 `args` 传入，代码不硬编码业务分区；`companion.reducers` 可覆盖 reducer 数（默认 2）。
- 每个输出分区在提交前先删除，保证幂等；同一输入重跑结果逐字节一致（`generated_at` 固定为批次日期 `00:00:00`，可用 `-D companion.generated_at="..."` 覆盖）。
- Mapper 只做解析与投影，聚合放 Reducer；Combiner 仅在满足结合律时使用，且保持 map-output 类型不变。
- 自定义 Writable（`AggregateWritable`、`ProfileWritable`、`EventKeyWritable`）的 `write/readFields` 字段顺序严格一致。
- 关键指标写入 MapReduce Counter，可在 8088 作业页查看。

---

## 2. CleanJob（M3）

**命令**：

```bash
hdfs dfs -rm -r -f /companion/clean/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-clean-1.0.0-SNAPSHOT.jar \
  com.companion.clean.CleanJob \
  /companion/raw/dt=2026-12-16/events.jsonl \
  /companion/clean/dt=2026-12-16
```

**逻辑**：

1. 从 HDFS `/companion/_meta/dictionaries.json` 加载枚举字典（可 `-D companion.dict=<path>` 覆盖）。
2. Mapper 逐行解析 JSONL，校验必填字段、时间戳格式、`feedback ∈ {-1,0,1}`、`duration_sec >= 0` 与字典枚举；合法记录按 `(event_id, 输入偏移量)` 作为 Map 输出 Key，非法记录写 `<output>/invalid-m-*`（Mapper 侧）与 `<output>/invalid-r-*`（Reducer 侧）（附原因）。
3. Reducer 以 `event_id` 分组、按偏移量升序，保留首条，其余按 `duplicate_event_id` 写入 invalid。分组依赖 `EventKeyWritable.hashCode()` 只基于 `eventId`，确保默认 HashPartitioner 把同一 event_id 的所有记录送到同一 reducer。

**输出契约**：合法 TSV 10 列 `event_id, user_id, session_id, ts, event_type, content_id, topic, emotion, feedback, duration_sec`（空情绪写 `-`）；非法隔离行在 Mapper 侧为 `<原始 JSONL>\t<原因>`，在 Reducer 侧为 `<合法 TSV 10 列>\tduplicate_event_id`（两类合计 400 行，仅供审计，不入下游）。

**验收**：

```bash
hdfs dfs -cat /companion/clean/dt=2026-12-16/part-* | wc -l       # 19200
hdfs dfs -cat /companion/clean/dt=2026-12-16/invalid-* | wc -l    # 400
# Counter: TOTAL_LINES=19600, VALID_SHAPE=19333, CLEAN_ROWS=19200,
#          INVALID_FIELD=267, DUPLICATE_EVENT_ID=133
```

> Hadoop `MultipleOutputs` 的命名输出文件名是 `<name>-m-00000` / `<name>-r-00000`（与 `part-*` 同目录），不是 `<name>/part-*`。下游只读 `<clean>/part-*`，天然排除 `invalid-*`。

---

## 3. AggregateJob（M3）

**命令**：

```bash
hdfs dfs -rm -r -f /companion/aggregate/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-aggregate-1.0.0-SNAPSHOT.jar \
  com.companion.aggregate.AggregateJob \
  '/companion/clean/dt=2026-12-16/part-*' \
  /companion/aggregate/dt=2026-12-16
```

**逻辑**：按 `(user_id, content_id)` 聚合事件数、正/负反馈数、时长总和、最大时间戳、6 类情绪计数与 4 个时段计数；Combiner 在本地预合并（满足结合律）。

**输出契约**（TSV 10 列）：
`user_id \t content_id \t topic \t count \t positive \t negative \t duration_sum \t last_ts \t emotion_counts \t hour_buckets`

其中 `emotion_counts` 形如 `calm=12,happy=5`，`hour_buckets` 形如 `0=3,3=7`（0=00-05, 1=06-11, 2=12-17, 3=18-23）。

**验收**：输出 key 无重复；`sum(count) = 19200`；抽样 3 个 key 与原始事件手工统计一致。

---

## 4. ProfileJob（M4）

**命令**：

```bash
hdfs dfs -rm -r -f /companion/profile/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-profile-1.0.0-SNAPSHOT.jar \
  com.companion.profile.ProfileJob \
  /companion/aggregate/dt=2026-12-16 \
  /companion/profile/dt=2026-12-16
```

**逻辑**：按 `user_id` 合并所有聚合行，产出画像宽表（TECHNICAL_DESIGN 4.2）。话题权重与情绪分布均归一化到 4 位小数，余量补到主导项，保证权重和精确为 `1.0000`；主导情绪与偏好时段并列时按字典序取前者，确保确定性。

**输出契约**（TSV 11 列）：
`user_id \t event_count_7d \t last_active_ts \t top_topics(json) \t dominant_emotion \t emotion_dist(json) \t positive_feedback_rate \t preferred_session_len \t preferred_time_bucket \t profile_version \t generated_at`

**验收**：

```bash
hdfs dfs -cat /companion/profile/dt=2026-12-16/part-* | wc -l        # 1000
hdfs dfs -cat /companion/profile/dt=2026-12-16/part-* | head -2
```

---

## 5. RecommendJob（M5）

**命令**：

```bash
hdfs dfs -rm -r -f /companion/recommend/dt=2026-12-16 /companion/_tmp/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-recommend-1.0.0-SNAPSHOT.jar \
  com.companion.recommend.RecommendJob \
  '/companion/clean/dt=2026-12-16/part-*' \
  /companion/aggregate/dt=2026-12-16 \
  /companion/profile/dt=2026-12-16 \
  /companion/recommend/dt=2026-12-16
```

**算法**：

- 共现矩阵只统计 `feedback=1` 的事件，按用户去重后两两组合，`sim(a,b) = cooc(a,b) / sqrt(cnt(a) * cnt(b))`。
- 混合打分：`score(u,i) = α·CF(u,i) + β·ContentMatch(u,i) + γ·Popularity(i)`，默认 `0.5 / 0.3 / 0.2` 从 `/home/hadoop/conf/app.properties` 读取；`CF` 取候选与用户已消费项的平均相似度，`ContentMatch` 取用户对该内容话题的画像权重，`Popularity` 取内容正反馈数 / 全局最大正反馈数。
- 过滤已消费内容；按 score 降序、同分按 `content_id` 升序取 Top-N（默认 5）；`recall_source` 取贡献最大的分量（`cf`/`content`/`popularity`）。
- 冷启动用户（无已消费记录）自动按 `β/(β+γ)` 与 `γ/(β+γ)` 重归一化，仅用内容匹配与热度。

**输出契约**（TSV 7 列）：
`user_id \t content_id \t score \t rank \t recall_source \t dt \t generated_at`

**验收**：

```bash
hdfs dfs -cat /companion/recommend/dt=2026-12-16/part-* | wc -l      # 5000 = 1000 * 5
hdfs dfs -cat /companion/recommend/dt=2026-12-16/part-* | head -5
```

---

## 6. 指标与质量门禁

`evaluate_recommend.py` 从 HDFS 导出的三个分区计算并写出 `/companion/_meta/metrics/metrics.json`：

| 指标 | 含义 |
| --- | --- |
| `coverage` | 有推荐用户 / 画像用户数 |
| `avg_recall_per_user` | 平均每用户推荐条数（应为 5） |
| `topic_preference_hit_rate` | 推荐内容话题命中用户第一偏好话题的比例（内容匹配代理指标） |
| `recall_source_dist` | `cf` / `content` / `popularity` 分布，用于可解释性 |
| `violations` | 重复推荐、已消费泄漏、排名跳跃、分数倒序等（必须为空） |
| `quality_gate` | `PASS` 当且仅当 `violations` 为空 |

> 说明：当前为离线自评，不含按用户切分的 held-out 测试集命中率；若后续需要严格命中率，需先按用户划分训练/测试正反馈再重算共现矩阵。

---

## 7. 排查

| 症状 | 处理 |
| --- | --- |
| `ClassNotFoundException: com.companion.common.*` | jar 未用 shaded 版本；重跑 `deploy-jobs.sh` 确认 jar 含 common 类 |
| CleanJob 报 `distributed cache file missing` 或字典空 | 确认 `/companion/_meta/dictionaries.json` 已上传且非空 |
| `invalid_rows` 不等于 400 | 检查 `invalid-*` 路径而非 `invalid/part-*`；字典是否与生成器同源；`EventKeyWritable.hashCode()` 是否只依赖 eventId（否则重复 ID 被分到不同 reducer） |
| `cat .../pairs/part-*` 报不存在 | MultipleOutputs 输出在同级的 `pairs-*` / `items-*`，不在子目录 |
| AggregateJob `BAD_ROWS` 增长 | 输入误包含 `invalid-*`；必须使用 `$CLEAN/part-*` 通配符 |
| Similarity/Rank 报 `cache file missing` | 确认 `/companion/_tmp/dt=*/item_counts/part-r-00000` 等单 reducer 输出存在 |
| 作业 OOM/容器被 kill | `-D companion.reducers=2`，或在 YARN 允许范围内调大容器内存 |
| 结果含已消费内容 | 检查 ConsumedMapper 输入是否为 `$CLEAN/part-*` |
| 同分顺序不稳定 | ScoreEngine 已内置 `score desc, content_id asc` 二级排序 |

---

## 8. 完成判定

四个主作业全部 SUCCEEDED，行数断言全部通过，`metrics.json` 的 `quality_gate=PASS` → 进入 [STEP-12](./STEP-12-全链路验收与交付.md)。
