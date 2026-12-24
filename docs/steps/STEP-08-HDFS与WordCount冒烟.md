# STEP-08 · HDFS 操作与 WordCount 冒烟

| 项 | 值 |
| --- | --- |
| 目标 | 验证 HDFS 读写、块与副本分布，并跑通第一个 MapReduce 作业 |
| 前置条件 | STEP-07 完成，集群运行正常 |
| 预计耗时 | 40–60 分钟 |
| 产出 | 冒烟记录：文件上传/下载/查看/删除成功，WordCount 结果正确 |

> **这一步同时验证 STEP-05 的 `mapreduce.application.classpath` 坑。** 如果 WordCount 失败，按本文排查表处理。

---

## 0. 一键路径（推荐）

在 **master** 上以 `hadoop` 用户执行：

```bash
curl -O http://192.168.88.1:8000/smoke-test.sh && bash smoke-test.sh
```

脚本自动完成：HDFS 创建/上传/查看/diff 下载/删除 → `fsck` 块与副本检查 → WordCount 提交到 YARN → 打印结果。看到 `=== SMOKE PASS ===` 且词频正确即通过。

下方第 1–2 节是逐条手工命令与原理说明，供排障核对。

---

## 1. HDFS 文件操作

### 1.1 查看集群与根目录

```bash
hdfs dfs -ls /
hdfs dfsadmin -report | grep -A3 "Live datanodes"
```

### 1.2 创建目录、上传、查看

```bash
mkdir -p /home/hadoop/test
cat > /home/hadoop/test/hello.txt <<'EOF'
Hello Hadoop! Hello HDFS! Hello Big Data!
Hadoop is a distributed computing framework.
EOF

hdfs dfs -mkdir -p /input
hdfs dfs -put /home/hadoop/test/hello.txt /input/
hdfs dfs -ls /input
hdfs dfs -cat /input/hello.txt
```

### 1.3 查看块与副本分布

```bash
hdfs fsck /input/hello.txt -files -blocks -locations
```

预期：文件较小，1 个块，但 `replicated=2` 且分布在 node1 与 node2 两个 DataNode 上。这直接验证了 `dfs.replication=2` 生效。

### 1.4 下载与删除

```bash
mkdir -p /home/hadoop/download
hdfs dfs -get /input/hello.txt /home/hadoop/download/
diff /home/hadoop/test/hello.txt /home/hadoop/download/hello.txt && echo "下载内容一致"

hdfs dfs -rm /input/hello.txt
hdfs dfs -rm -r /input
```

## 2. WordCount 冒烟

### 2.1 准备数据

```bash
mkdir -p /home/hadoop/wordcount
cat > /home/hadoop/wordcount/input.txt <<'EOF'
hello hadoop hello java hadoop mapreduce hello world
EOF

hdfs dfs -mkdir -p /wordcount/input
hdfs dfs -put /home/hadoop/wordcount/input.txt /wordcount/input/
```

### 2.2 执行

```bash
hdfs dfs -rm -r -f /wordcount/output
hadoop jar $HADOOP_HOME/share/hadoop/mapreduce/hadoop-mapreduce-examples-3.5.0.jar \
  wordcount /wordcount/input /wordcount/output
```

**观察 YARN 日志输出**，应看到 job 提交、map/reduce 进度到 100%，最终 `Job... SUCCEEDED`。

### 2.3 查看结果

```bash
hdfs dfs -cat /wordcount/output/part-r-00000
```

预期（顺序可能不同）：

```
hadoop  2
hello   3
java    1
mapreduce 1
world   1
```

### 2.4 在 Web UI 交叉确认

打开 http://192.168.88.10:8088，应看到刚完成的 job 记录（状态 SUCCEEDED）。这一步确认 YARN 调度确实发生，而非 local 模式。

### 2.5 失败时的 classpath 兜底

若 2.2 报 `ClassNotFoundException` 或容器启动失败，回到 master 修改 `mapred-site.xml`：

```bash
hadoop classpath
```

把输出整段替换 `<name>mapreduce.application.classpath</name>` 的 `<value>`，然后：

```bash
scp $HADOOP_HOME/etc/hadoop/mapred-site.xml hadoop@node1:$HADOOP_HOME/etc/hadoop/
scp $HADOOP_HOME/etc/hadoop/mapred-site.xml hadoop@node2:$HADOOP_HOME/etc/hadoop/
hdfs dfs -rm -r -f /wordcount/output
hadoop jar ... wordcount /wordcount/input /wordcount/output
```

## 3. 验收清单

- [ ] 文件上传/下载/查看/删除全部成功，下载内容与源一致
- [ ] `fsck` 显示 2 个副本分布在不同 DataNode
- [ ] WordCount 输出与预期一致
- [ ] 8088 页面能看到 SUCCEEDED 的 job
- [ ] 冒烟结果记入 `docs/CLUSTER_BASELINE.md`

## 4. 排查

| 症状 | 处理 |
| --- | --- |
| `ClassNotFoundException` | `mapreduce.application.classpath` 未展开，按 2.5 兜底 |
| job 一直 ACCEPTED 不运行 | YARN 资源不足（内存 4 GB）；检查 nodemanager 日志 |
| Reduce 阶段卡住/失败 | Shuffle 配置错误，回 STEP-05 核对属性名 `yarn.nodemanager.aux-services.mapreduce_shuffle.class` |
| 输出目录已存在 | `hdfs dfs -rm -r -f <output>` 后重跑 |
| `fsck` 显示 1 副本 | `dfs.replication` 配置未分发或 DataNode 只有 1 个在线 |

## 5. 完成判定

集群链路全部打通 → 进入 [STEP-09](./STEP-09-项目工程骨架.md)，开始项目代码部分。
