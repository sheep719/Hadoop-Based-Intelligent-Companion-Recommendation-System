# STEP-06 · 数据目录与格式化

| 项 | 值 |
| --- | --- |
| 目标 | 首次格式化 NameNode，初始化 HDFS 元数据 |
| 前置条件 | STEP-05 完成，三台配置一致、目录权限正确 |
| 预计耗时 | 10 分钟 |
| 产出 | `/home/hadoop/data/namenode/current/` 下有 VERSION、fsimage 等文件 |

---

## 1. ⚠️ 格式化前的硬性检查

**NameNode 格式化是不可逆操作，会清空 HDFS 全部元数据。** 以下三条必须全部满足才允许执行：

- [ ] 这是**首次**部署，HDFS 里没有任何需要保留的数据
- [ ] `/home/hadoop/data/namenode` 为空或仅含格式化产生的旧文件
- [ ] 已对虚拟机打了 `Clean-Baseline` 快照（STEP-01）

> 如果集群曾启动过且写入过数据，不要格式化。DataNode 与 NameNode 的 ClusterID 会不一致，导致 DataNode 注册失败。真要重来，先备份数据目录再做。

## 2. 操作步骤

### 2.1 复核目录状态

```bash
ls -la /home/hadoop/data/namenode
ls -la /home/hadoop/data/tmp
```

预期：目录存在、属主 hadoop、内容为空。

### 2.2 执行格式化（master，hadoop 用户）

```bash
hdfs namenode -format
```

关键输出：

```
INFO common.Storage: Storage directory /home/hadoop/data/namenode has been successfully formatted.
INFO namenode.FSImage: Saving image file ...
```

出现 `successfully formatted` 即成功。

### 2.3 检查 ClusterID

```bash
cat /home/hadoop/data/namenode/current/VERSION
```

记下 `clusterID` 的值，例如 `clusterID=CID-9f3a2b1c-...`。STEP-07 启动后若 DataNode 注册失败，要用这个值对比 node1/node2 的 `VERSION`。

### 2.4 记录到配置快照

把格式化时间、ClusterID、配置摘要写入 `docs/CLUSTER_BASELINE.md`（仓库内），便于后续排查和交接。模板：

```markdown
# 集群配置快照

- 格式化时间：2026-12-16 09:xx
- ClusterID：CID-xxxx
- Hadoop：3.5.0，JDK：17.x
- 副本数：2，workers：node1,node2
- 配置 md5（三台一致）：<粘贴 STEP-05 的输出>
```

## 3. 验收清单

- [ ] `hdfs namenode -format` 输出 `successfully formatted`
- [ ] `current/VERSION` 存在且含 clusterID
- [ ] 格式化日志已记入 `docs/CLUSTER_BASELINE.md`
- [ ] 未对已有数据的集群执行过格式化

## 4. 排查

| 症状 | 处理 |
| --- | --- |
| `Permission denied` | 目录属主不对，回 STEP-05 执行 chown |
| `Storage directory ... already contains data` | 已格式化过；若确认可丢弃，删除目录内容后重跑，否则不要动 |
| 格式化成功但之后 DataNode 起不来 | ClusterID 不匹配，见 STEP-07 排查 |

## 5. 完成判定

格式化成功且记录完整 → 进入 [STEP-07](./STEP-07-启动与进程验证.md)。
