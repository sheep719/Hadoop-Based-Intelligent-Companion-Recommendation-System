# 集群配置快照（Baseline）

## 1. 格式化标识

| 项 | 值 |
| --- | --- |
| 首次格式化时间 | 2026-12-24 13:19:51 GMT+8（05:19:51 UTC） |
| `clusterID` | `CID-455c2432-48bd-48f5-91ea-9bed8bb86339` |
| `blockPoolID` | `BP-708962240-192.168.88.10-1798089591752` |
| `namespaceID` | `1471304831` |
| `layoutVersion` | `-67` |
| NameNode 存储目录 | `/home/hadoop/data/namenode` |

> 排查依据：DataNode 注册失败时对比各节点 `*/current/VERSION` 中的 `clusterID`，必须与上表一致。

## 2. 软件版本

| 组件 | 版本 |
| --- | --- |
| OS | Ubuntu Server 24.04.5 LTS |
| Kernel | 6.8.0-155-generic x86_64 |
| JDK | OpenJDK 17.0.21 (`/usr/lib/jvm/java-17-openjdk-amd64`) |
| Hadoop | 3.5.0 (`/home/hadoop/app/hadoop`) |
| VMware Workstation | 25.0.1 |

## 3. 节点规划

| 节点 | IP | 网卡 | 角色 |
| --- | --- | --- | --- |
| master | 192.168.88.10 | ens33 | NameNode, ResourceManager |
| node1 | 192.168.88.11 | ens33 | SecondaryNameNode, DataNode, NodeManager |
| node2 | 192.168.88.12 | ens33 | DataNode, NodeManager |

- 网段：`192.168.88.0/24`（VMware NAT VMnet8，宿主机 `.1`，网关 `192.168.88.2`）
- 副本数：`2`；`workers`：`node1`, `node2`
- 配置一致性：STEP-05 已对 5 个配置文件执行三台 `md5sum` 校验，全部一致

## 4. 关键配置决策

- `mapreduce.application.classpath` 使用绝对路径，规避 XML 不展开 `$HADOOP_HOME` 的问题
- `yarn.nodemanager.aux-services.mapreduce_shuffle.class` 使用下划线（与 `aux-services` 服务名 `mapreduce_shuffle` 一致，依据 Hadoop 3.5.0 `AuxServices` 源码）
- `hadoop-env.sh` 的 `JAVA_HOME` 为绝对路径
- cloud-init 网络覆盖已禁用，三台静态 IP 经重启验证持久生效
