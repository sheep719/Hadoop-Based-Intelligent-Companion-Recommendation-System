# STEP-11 · 离线作业与画像推荐

| 项 | 值 |
| --- | --- |
| 目标 | 依次跑通 CleanJob → AggregateJob → ProfileJob → RecommendJob，产出画像与 Top-N 推荐 |
| 前置条件 | STEP-10 完成，`/companion/raw/dt=*` 可读取 |
| 预计耗时 | 2.5–3.5 小时 |
| 产出 | `/companion/profile/dt=*`、`/companion/recommend/dt=*`、`_meta/metrics` |

---

## 0. 通用作业规范（四个作业都遵守）

- 输入/输出路径通过 `args` 传入，禁止硬编码；调用形如 `hadoop jar X.jar MainClass <input> <output>`
- 输出目录存在时先 `hdfs dfs -rm -r -f <output>`，保证幂等
- Mapper 只做解析与投影，聚合放 Reducer；Combiner 仅在满足结合律时使用
- 自定义 Writable 的 `write/readFields` 字段顺序严格一致
- 关键指标写入 Counter，收尾导出到 `/companion/_meta/metrics`

## 1. CleanJob（M3）

**逻辑**：解析事件 → 校验字段与枚举 → 按 `event_id` 去重 → 合法写 `/clean`，非法写 `/clean/invalid`。

```bash
hdfs dfs -rm -r -f /companion/clean/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-clean-1.0.0-SNAPSHOT.jar \
  com.companion.clean.CleanJob \
  /companion/raw/dt=2026-12-16/events.jsonl \
  /companion/clean/dt=2026-12-16
```

验收：`clean` 行数 = 总行数 − 脏数据数；`invalid` 计数 = 注入脏数据数。

## 2. AggregateJob（M3）

**逻辑**：按 `(user_id, content_id)` 聚合，输出 `count`、正反馈数、最近时间戳。

```bash
hdfs dfs -rm -r -f /companion/aggregate/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-aggregate-1.0.0-SNAPSHOT.jar \
  com.companion.aggregate.AggregateJob \
  /companion/clean/dt=2026-12-16 \
  /companion/aggregate/dt=2026-12-16
```

验收：输出 key 无重复；任一 key 的 count 与原始数据手工统计一致（抽样 3 个）。

## 3. ProfileJob（M4）

**逻辑**：读 aggregate，按 user 聚合出活跃度、top topics（归一化权重）、主导情绪、正反馈率、偏好时段。

```bash
hdfs dfs -rm -r -f /companion/profile/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-profile-1.0.0-SNAPSHOT.jar \
  com.companion.profile.ProfileJob \
  /companion/aggregate/dt=2026-12-16 \
  /home/hadoop/conf/dictionaries.json \
  /companion/profile/dt=2026-12-16
```

验收：画像行数 = 用户数；权重和为 1.0（允许 4 位小数误差）；抽样 5 个用户人工核对维度非空。

## 4. RecommendJob（M5）

**逻辑**：三步，建议拆成三个 job 串跑。

### 4.1 共现矩阵

按用户的行为序列，两两组合 `(item_a, item_b)` 计数，只取 `feedback=1`。输出 `/companion/_tmp/cooccurrence`。

### 4.2 相似度

`sim(a,b) = cooc(a,b) / sqrt(cnt(a) * cnt(b))`，输出 item 相似度矩阵到 `/companion/_tmp/similarity`。

### 4.3 混合打分与 Top-N

```
score(u,i) = 0.5*CF(u,i) + 0.3*ContentMatch(u,i) + 0.2*Popularity(i)
```

- 过滤用户已消费内容
- 按 score 降序，同分按 content_id 升序（保证稳定）
- 冷启动用户走 `ContentMatch + Popularity`
- 输出 `/companion/recommend/dt=2026-12-16`，附 `recall_source` 字段

```bash
hdfs dfs -rm -r -f /companion/recommend/dt=2026-12-16
hadoop jar /home/hadoop/jobs/companion-recommend-1.0.0-SNAPSHOT.jar \
  com.companion.recommend.RecommendJob \
  /companion/aggregate/dt=2026-12-16 \
  /companion/profile/dt=2026-12-16 \
  /companion/_tmp/similarity \
  /home/hadoop/conf/app.properties \
  /companion/recommend/dt=2026-12-16
```

验收：每个活跃用户有 5 条结果；无重复、无已消费项；按分降序；`recall_source` 分布合理。

### 4.4 指标输出

计算覆盖率（有推荐的用户/总用户）与命中率（推荐项落在测试集的比例），写入：

```bash
hdfs dfs -put metrics.json /companion/_meta/metrics
```

## 5. 验收清单

- [ ] 四个作业全部 SUCCEEDED（8088 页面可查）
- [ ] 各阶段行数守恒符合预期
- [ ] 画像权重归一、维度非空
- [ ] Top-N 无重复无已消费项、按分降序
- [ ] 指标写入 `_meta/metrics`

## 6. 排查

| 症状 | 处理 |
| --- | --- |
| 作业 OOM/容器被 kill | 数据量过大或 reducer 过多；减小 `event.count` 或设 `mapreduce.job.reduces=2` |
| 输出为空 | 上游分区路径写错，或 CleanJob 把全部数据判为非法 |
| 相似度异常（NaN/Inf） | 冷门 item 的 cnt 为 0；加分母下限保护 |
| 结果含已消费内容 | 过滤集合构造有误，检查 left outer join 逻辑 |
| 同分顺序不稳定 | 未加 content_id 二级排序 |

## 7. 完成判定

画像与推荐结果产出且校验通过 → 进入 [STEP-12](./STEP-12-全链路验收与交付.md)。
