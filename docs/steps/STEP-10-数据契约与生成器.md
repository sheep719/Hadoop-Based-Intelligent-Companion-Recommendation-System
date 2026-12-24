# STEP-10 · 数据契约与生成器

| 项 | 值 |
| --- | --- |
| 目标 | 固化数据字典，产出可复现的模拟事件，按分区上传 HDFS |
| 前置条件 | STEP-09 完成 |
| 预计耗时 | 1.5 小时 |
| 产出 | `conf/dictionaries.json`、`scripts/generate_events.py`、`/companion/raw/dt=*` |

---

## 0. 一键路径（已由工程侧生成，用户只需上传 HDFS）

生成器 `scripts/generate_events.py`、校验器 `scripts/validate_events.py` 与 `conf/dictionaries.json` 已完成并验证：

- 两次生成 md5 一致：`18756ca3acd5defb819896484f4ace3a`
- 校验结果：`total=19600 valid=19200 invalid=400`，非法行数与注入脏数据数精确相等
- 生成数据存于 `data/raw/dt=2026-12-16/`（已被 `.gitignore` 排除，不入库），由 `conf/app.properties` + 固定 seed 可随时复现

在 **master** 上执行一条命令下载并上传 HDFS：

```bash
curl -O http://192.168.88.1:8000/data-upload.sh && bash data-upload.sh
```

下方第 1–2 节是契约说明与本地复现命令。

---

## 1. 数据契约（先定死，再生成）

完整字段见 `TECHNICAL_DESIGN.md` §4。这里只强调三条容易被忽略的约束：

1. **一行一事件**，JSONL 或 TSV 二选一，全程不混用。
2. `feedback` 取值：`1` 正向 / `0` 负向 / `-1` 无反馈。共现矩阵只统计 `feedback=1`。
3. 所有枚举值来自 `conf/dictionaries.json`，生成器与校验器读同一份，杜绝两套定义。

创建 `conf/dictionaries.json`：

```json
{
  "topic": ["emotion_support", "daily_chat", "life_advice", "knowledge", "entertainment", "sleep_aid"],
  "emotion": ["calm", "happy", "anxious", "low", "angry", "neutral"],
  "event_type": ["view", "click", "feedback", "duration"]
}
```

## 2. 操作步骤

### 2.1 生成器（`scripts/generate_events.py`）

要点：

- 读 `conf/app.properties` 的 `event.count`、`dirty.ratio`、`random.seed`、`batch.date`
- 用固定 seed 的 `random.Random(seed)`，保证同参数两次生成**逐字节一致**
- 用户数设为事件数的 1/20（2 万事件 ≈ 1000 用户），避免画像过于稀疏
- 内容池 200 条，覆盖 6 个 topic
- 按 `dirty.ratio` 注入脏数据：字段缺失、非法枚举、重复 event_id
- 输出到 `data/raw/dt=<date>/`，单文件 ≤ 128 MB（2 万事件远小于此，单文件即可）
- 生成 `_MANIFEST.json`：记录事件数、用户数、脏数据数、参数快照、代码版本

运行：

```bash
cd /d/github_projects/Hadoop-Based-Intelligent-Companion-Recommendation-System
python scripts/generate_events.py --conf conf/app.properties
```

验证可复现：

```bash
python scripts/generate_events.py --conf conf/app.properties
md5sum data/raw/dt=2026-12-16/events.jsonl data/raw/dt=2026-12-16/events.jsonl.bak   # 两次结果应一致
```

### 2.2 本地校验

```bash
python scripts/validate_events.py --input data/raw/dt=2026-12-16/events.jsonl \
  --dict conf/dictionaries.json
```

输出：总行数、合法行数、非法行数（应等于注入的脏数据数）、各类非法原因分布。

### 2.3 上传 HDFS（master）

```bash
hdfs dfs -mkdir -p /companion/raw/dt=2026-12-16
hdfs dfs -put data/raw/dt=2026-12-16/events.jsonl /companion/raw/dt=2026-12-16/

# 核对行数与副本
hdfs dfs -cat /companion/raw/dt=2026-12-16/events.jsonl | wc -l
hdfs fsck /companion/raw/dt=2026-12-16/events.jsonl -files -blocks -locations
```

> 从 Windows 上传时先 `scp` 到 master 本地，再 `hdfs dfs -put`；不要指望 Windows 直接连 HDFS。

### 2.4 建批次清单到 HDFS

```bash
hdfs dfs -put _MANIFEST.json /companion/_meta/
hdfs dfs -put conf/dictionaries.json /companion/_meta/
```

## 3. 验收清单

- [ ] 两次生成结果 md5 一致（可复现）
- [ ] 校验器报告的非法行数 = 注入脏数据数
- [ ] HDFS 行数 = 本地行数
- [ ] `fsck` 显示 2 副本
- [ ] `_MANIFEST.json` 与字典已上传

## 4. 排查

| 症状 | 处理 |
| --- | --- |
| 两次 md5 不同 | 生成器用了未固定 seed 的 random 或遍历了无序 dict |
| 非法行数不符 | 校验器与生成器的字典不一致，或脏数据注入逻辑有 off-by-one |
| put 失败 | HDFS 目录权限或磁盘空间；`hdfs dfsadmin -report` 看剩余空间 |
| 中文乱码 | 文件统一 UTF-8，Windows 下注意换行符与编码 |

## 5. 完成判定

原始数据可复现且落 HDFS → 进入 [STEP-11](./STEP-11-离线作业与画像推荐.md)。
