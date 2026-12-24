# STEP-07 · 启动与进程验证

| 项 | 值 |
| --- | --- |
| 目标 | 按顺序启动 HDFS 与 YARN，确认每个节点进程符合角色规划 |
| 前置条件 | STEP-06 完成 |
| 预计耗时 | 15 分钟 |
| 产出 | 运行中的集群 + Web UI 可访问 |

---

## 0. 一键路径（推荐）

在 **master** 上以 `hadoop` 用户执行：

```bash
curl -O http://192.168.88.1:8000/cluster-start.sh && bash cluster-start.sh
```

脚本按顺序启动 HDFS → YARN，等待 6 秒后输出三台 `jps`、`hdfs dfsadmin -report` 摘要、master 监听端口与 ClusterID。看到 `=== CLUSTER UP ===` 且 `Live datanodes: 2` 即通过。

下方第 1 节是手工命令与逐项说明。

---

## 1. 操作步骤

### 1.1 启动（master，hadoop 用户，顺序不能反）

```bash
start-dfs.sh
start-yarn.sh
```

> 先 HDFS 后 YARN：YARN 的部分组件依赖 HDFS 可用。

### 1.2 查看进程（三台都查）

```bash
jps
```

预期：

| 节点 | 应有进程 |
| --- | --- |
| master | `NameNode`、`ResourceManager`（以及 `Jps`） |
| node1 | `SecondaryNameNode`、`DataNode`、`NodeManager`（以及 `Jps`） |
| node2 | `DataNode`、`NodeManager`（以及 `Jps`） |

一键远程查看：

```bash
for h in master node1 node2; do echo "===== $h ====="; ssh $h jps; done
```

### 1.3 查看 HDFS 报告

```bash
hdfs dfsadmin -report
```

重点看 `Live datanodes (2)`。若显示 1 或 0，跳到排查表。

### 1.4 Web UI 验证

浏览器打开（仅在虚拟机内网访问）：

- NameNode：http://192.168.88.10:9870 → 应看到 Overview，Datanodes 数为 2
- ResourceManager：http://192.168.88.10:8088 → Nodes 列表有 node1、node2
- SecondaryNameNode：http://192.168.88.11:9868

> 宿主机访问不了时先确认 VMware 网络模式与防火墙；不要在路由器上做端口映射暴露公网。

### 1.5 测试关闭与重启（验证流程可重复）

```bash
stop-yarn.sh
stop-dfs.sh
for h in master node1 node2; do echo "== $h =="; ssh $h jps; done   # 应无 Hadoop 进程
start-dfs.sh
start-yarn.sh
```

> 这一步有意做一次完整启停，确认集群可重复运维，而不是"一次性跑通"。

## 2. 验收清单

- [ ] 三台 jps 进程与角色规划表一致
- [ ] `dfsadmin -report` 显示 `Live datanodes: 2`
- [ ] 三个 Web 页面均可访问且信息正确
- [ ] 一次完整 stop → start 后集群恢复正常

## 3. 排查

| 症状 | 处理 |
| --- | --- |
| 没有 DataNode | ① 看 node1/node2 日志 `tail -n 100 $HADOOP_HOME/logs/hadoop-hadoop-datanode-*.log`；② 检查配置是否同步、目录权限；③ 对比 ClusterID |
| ClusterID 不一致 | 对比 master 与 node1/node2 的 `*/current/VERSION` 中 clusterID；不一致说明曾重新格式化，需清理 DataNode 数据目录后重启（**仅在数据可丢弃时**） |
| ResourceManager 未启动 | `yarn resourcemanager` 日志；检查 `yarn-site.xml` 的 hostname |
| Web 打不开 | `jps` 确认进程在；`ss -lntp` 看端口监听；`sudo ufw status` 看防火墙 |
| `start-dfs.sh` 卡住 | 多半是 SSH 免密失效，回 STEP-02 |

## 4. 完成判定

集群稳定运行、进程正确 → 进入 [STEP-08](./STEP-08-HDFS与WordCount冒烟.md)。
