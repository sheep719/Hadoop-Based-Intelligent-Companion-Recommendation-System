# 环境与配置速查表

> 一页纸查所有固定值。与具体步骤冲突时以本表为准（本表是修正后的目标值）。

## 1. 节点规划

| 节点 | 主机名 | IP | 角色 | 内存/CPU/磁盘 |
| --- | --- | --- | --- | --- |
| Master | `master` | 192.168.88.10 | NameNode、ResourceManager | 4 GB / 2 核 / 40 GB |
| Node1 | `node1` | 192.168.88.11 | SecondaryNameNode、DataNode、NodeManager | 4 GB / 2 核 / 40 GB |
| Node2 | `node2` | 192.168.88.12 | DataNode、NodeManager | 4 GB / 2 核 / 40 GB |

> IP 段可按实际网络替换，但三台必须在同一网段。

## 2. 软件版本

| 软件 | 版本 | 安装路径 |
| --- | --- | --- |
| 宿主机虚拟化 | VMware Workstation 25.0.1 | `D:\VMware\VMware workstrtion\vmware.exe`（注意路径拼写为 workstrtion） |
| OS | Ubuntu Server 24.04.5 LTS | ISO：`D:\VM_ISO\ubuntu-24.04.5-live-server-amd64.iso` |
| JDK | OpenJDK 17 | `/usr/lib/jvm/java-17-openjdk-amd64`（以 `readlink -f $(which java)` 为准） |
| Hadoop | 3.5.0 | `/home/hadoop/app/hadoop` |
| 运行用户 | `hadoop` | `/home/hadoop` |

## 3. 端口

| 端口 | 服务 | 访问地址 |
| --- | --- | --- |
| 9000 | HDFS RPC (`fs.defaultFS`) | `hdfs://master:9000` |
| 9870 | NameNode Web | http://192.168.88.10:9870 |
| 8088 | ResourceManager Web | http://192.168.88.10:8088 |
| 9868 | SecondaryNameNode Web | http://192.168.88.11:9868 |
| 22 | SSH | — |

## 4. 配置文件目标值

### core-site.xml
| 属性 | 值 |
| --- | --- |
| `fs.defaultFS` | `hdfs://master:9000` |
| `hadoop.tmp.dir` | `/home/hadoop/data/tmp` |

### hdfs-site.xml
| 属性 | 值 |
| --- | --- |
| `dfs.replication` | `2` |
| `dfs.namenode.name.dir` | `file:///home/hadoop/data/namenode` |
| `dfs.datanode.data.dir` | `file:///home/hadoop/data/datanode` |
| `dfs.namenode.secondary.http-address` | `node1:9868` |

### mapred-site.xml
| 属性 | 值 |
| --- | --- |
| `mapreduce.framework.name` | `yarn` |
| `mapreduce.application.classpath` | `/home/hadoop/app/hadoop/share/hadoop/mapreduce/*:/home/hadoop/app/hadoop/share/hadoop/mapreduce/lib/*`（绝对路径） |

### yarn-site.xml
| 属性 | 值 |
| --- | --- |
| `yarn.resourcemanager.hostname` | `master` |
| `yarn.nodemanager.aux-services` | `mapreduce_shuffle` |
| `yarn.nodemanager.aux-services.mapreduce_shuffle.class` | `org.apache.hadoop.mapred.ShuffleHandler` |

### workers
```
node1
node2
```

## 5. 本地数据目录

| 路径 | 用途 | 所在节点 |
| --- | --- | --- |
| `/home/hadoop/data/tmp` | Hadoop 临时目录 | 三节点 |
| `/home/hadoop/data/namenode` | NameNode 元数据 | master |
| `/home/hadoop/data/datanode` | DataNode 数据块 | node1、node2 |
| `/home/hadoop/logs` | 运行日志 | 三节点（$HADOOP_HOME/logs） |
| `/home/hadoop/test` | 本地测试文件 | master |
| `/home/hadoop/download` | 下载目录 | master |

## 6. HDFS 业务目录

```
/companion/
├── raw/dt=YYYY-MM-DD/
├── clean/dt=YYYY-MM-DD/
├── aggregate/dt=YYYY-MM-DD/
├── profile/dt=YYYY-MM-DD/
├── recommend/dt=YYYY-MM-DD/
└── _meta/
```

## 7. 常用命令

```bash
# 集群
start-dfs.sh && start-yarn.sh
stop-yarn.sh && stop-dfs.sh
jps
hdfs dfsadmin -report

# HDFS
hdfs dfs -ls /
hdfs dfs -mkdir -p /companion/raw/dt=2026-12-16
hdfs dfs -put local.txt /companion/raw/dt=2026-12-16/
hdfs dfs -get /companion/raw/dt=2026-12-16/local.txt ./download/
hdfs dfs -cat /companion/raw/dt=2026-12-16/local.txt
hdfs dfs -rm -r -f /companion/raw/dt=2026-12-16
hdfs fsck /path -files -blocks -locations

# MapReduce 冒烟
hadoop jar $HADOOP_HOME/share/hadoop/mapreduce/hadoop-mapreduce-examples-3.5.0.jar wordcount /input /output
```

## 8. 故障速查

| 症状 | 先看哪里 |
| --- | --- |
| SSH 仍要密码 | `~/.ssh` 权限 700、`authorized_keys` 600 |
| 无 DataNode | node1/node2 的 `jps`、配置是否同步、数据目录权限、ClusterID |
| JAVA_HOME 未配置 | `echo $JAVA_HOME`、`hadoop-env.sh` |
| Web 打不开 | `jps`、`ss -lntp`、`sudo ufw status` |
| DataNode 注册失败 | 三节点配置一致性、hosts 解析、ClusterID、目录权限 |
| MR 作业起不来 | `mapreduce.application.classpath` 是否展开（见 STEP-05） |
