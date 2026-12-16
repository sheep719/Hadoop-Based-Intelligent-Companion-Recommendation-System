# STEP-05 · 核心配置精解

| 项 | 值 |
| --- | --- |
| 目标 | 在 master 完成 5 个配置文件，理解每一项的含义，再整体分发 |
| 前置条件 | STEP-04 完成 |
| 预计耗时 | 1 小时 |
| 产出 | 三台完全一致的 Hadoop 配置 |

---

## 1. 铁律

1. **只在 master 改配置**，改完整体 `scp` 分发到 node1/node2。禁止单边修改——三台配置不一致是 DataNode 注册失败的第一大原因。
2. 配置改完后用 `md5sum` 验证三台一致（见 3.6）。
3. XML 里的 `<name>`/`<value>` 必须顶格写对，不能有多余空格。指导书 PDF 里 `f s.def ault FS` 这类空格是文档提取问题，**实际配置不能有空格**。

## 2. 配置逐项精解

所有文件位于 `/home/hadoop/app/hadoop/etc/hadoop/`。

### 2.1 core-site.xml — Hadoop 核心

```xml
<configuration>
    <property>
        <name>fs.defaultFS</name>
        <value>hdfs://master:9000</value>
        <description>默认文件系统。客户端靠它找到 NameNode，必须是主机名而非 IP。</description>
    </property>
    <property>
        <name>hadoop.tmp.dir</name>
        <value>/home/hadoop/data/tmp</value>
        <description>Hadoop 临时目录。需提前创建并授权，否则格式化失败。</description>
    </property>
</configuration>
```

### 2.2 hdfs-site.xml — HDFS

```xml
<configuration>
    <property>
        <name>dfs.replication</name>
        <value>2</value>
        <description>副本数。集群只有 2 个 DataNode，设 2 才能两副本都落地；设 3 会一直欠副本告警。</description>
    </property>
    <property>
        <name>dfs.namenode.name.dir</name>
        <value>file:///home/hadoop/data/namenode</value>
        <description>NameNode 元数据目录，仅在 master 使用。生产环境应配多目录做冗余。</description>
    </property>
    <property>
        <name>dfs.datanode.data.dir</name>
        <value>file:///home/hadoop/data/datanode</value>
        <description>DataNode 数据块目录，在 node1/node2 使用。</description>
    </property>
    <property>
        <name>dfs.namenode.secondary.http-address</name>
        <value>node1:9868</value>
        <description>SecondaryNameNode 的 HTTP 地址，放在 node1，Web 端口 9868。</description>
    </property>
</configuration>
```

> `file:///` 三个斜杠是 URI 语法，表示本地文件系统路径，不要写成两个或四个。

### 2.3 mapred-site.xml — MapReduce 框架

```xml
<configuration>
    <property>
        <name>mapreduce.framework.name</name>
        <value>yarn</value>
        <description>计算框架交给 YARN。不配则默认 local，不会走集群调度。</description>
    </property>
    <property>
        <name>mapreduce.application.classpath</name>
        <value>$HADOOP_HOME/share/hadoop/mapreduce/*:$HADOOP_HOME/share/hadoop/mapreduce/lib/*</value>
        <description>MapReduce 运行时 classpath。注意：$HADOOP_HOME 在 XML 中不会被 shell 展开，需实测验证（见 2.3.1）。</description>
    </property>
</configuration>
```

#### 2.3.1 已知坑（指导书没讲）：`$HADOOP_HOME` 不展开

Hadoop 的 Configuration 在读取 XML 时，对 `$VAR` 的展开行为依赖版本和加载路径，**不保证** `$HADOOP_HOME` 被替换。表现是：WordCount 提交后报 `ClassNotFoundException` 或容器启动失败。

**处理办法（按优先级）：**

1. 先按上面写法配置，进入 STEP-08 跑 WordCount 实测。
2. 若失败，取 `hadoop classpath` 的输出，把结果整段粘进 `<value>`：

```bash
hadoop classpath
# 复制输出的完整内容，替换 mapreduce.application.classpath 的 value
```

3. 或写成展开后的绝对路径：

```xml
<value>/home/hadoop/app/hadoop/share/hadoop/mapreduce/*:/home/hadoop/app/hadoop/share/hadoop/mapreduce/lib/*</value>
```

> 这一步的价值：指导书让"照抄即可"，但实测常失败。这里给出可验证的兜底方案。

### 2.4 yarn-site.xml — 资源管理

```xml
<configuration>
    <property>
        <name>yarn.resourcemanager.hostname</name>
        <value>master</value>
        <description>ResourceManager 所在节点。</description>
    </property>
    <property>
        <name>yarn.nodemanager.aux-services</name>
        <value>mapreduce_shuffle</value>
        <description>NodeManager 的 Shuffle 服务，MapReduce 必须项。</description>
    </property>
    <property>
        <name>yarn.nodemanager.aux-services.mapreduce.shuffle.class</name>
        <value>org.apache.hadoop.mapred.ShuffleHandler</value>
        <description>Shuffle 服务实现类。注意属性名是 mapreduce.shuffle.class（点号），不是 mapreduce_shuffle.class。</description>
    </property>
</configuration>
```

> 指导书里该属性名写成 `mapreduce_shuffle.class`（下划线）是 PDF 提取导致的误差，Hadoop 3.5.0 正确名称是 `mapreduce.shuffle.class`。写错会导致 Shuffle 失败，Reduce 阶段拿不到数据。

### 2.5 workers — 工作节点列表

```bash
vim $HADOOP_HOME/etc/hadoop/workers
```

内容（**只有两行**，master 不跑 DataNode/NodeManager）：

```
node1
node2
```

> Hadoop 2.x 里这个文件叫 `slaves`，3.5.0 用 `workers`。两个文件都存在时以 `workers` 为准。

### 2.6 hadoop-env.sh（复核）

确认 STEP-04 设置的 `export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64` 仍在。

## 3. 分发与验证

### 3.1 创建数据目录（master 与 worker 不同）

```bash
# master 执行
mkdir -p /home/hadoop/data/{tmp,namenode}
ssh node1  'mkdir -p /home/hadoop/data/{tmp,datanode}'
ssh node2  'mkdir -p /home/hadoop/data/{tmp,datanode}'
```

### 3.2 授权（三台）

```bash
ssh master 'chown -R hadoop:hadoop /home/hadoop/data'
ssh node1  'chown -R hadoop:hadoop /home/hadoop/data'
ssh node2  'chown -R hadoop:hadoop /home/hadoop/data'
```

### 3.3 分发配置（master）

```bash
scp -r $HADOOP_HOME/etc/hadoop hadoop@node1:$HADOOP_HOME/etc/
scp -r $HADOOP_HOME/etc/hadoop hadoop@node2:$HADOOP_HOME/etc/
```

### 3.4 一致性校验

```bash
for h in master node1 node2; do
  echo "== $h =="
  ssh $h 'md5sum $HADOOP_HOME/etc/hadoop/{core-site.xml,hdfs-site.xml,mapred-site.xml,yarn-site.xml,workers}'
done
```

预期：三台输出的 md5 值完全相同。

### 3.5 语法自检

```bash
xmlstarlet val $HADOOP_HOME/etc/hadoop/core-site.xml
```

若未装 xmlstarlet，可用 `python3 -c "import xml.dom.minidom as m; m.parse('$HADOOP_HOME/etc/hadoop/core-site.xml')"` 代替。

## 4. 验收清单

- [ ] 5 个配置文件都在 master 完成并经 `scp` 分发
- [ ] 三台 md5sum 一致
- [ ] 属性名无多余空格，`mapreduce.shuffle.class` 拼写正确
- [ ] 数据目录已创建且属主为 hadoop
- [ ] `workers` 只有 node1、node2 两行

## 5. 排查

| 症状 | 处理 |
| --- | --- |
| XML 解析报错 | 检查标签闭合与是否有非法字符 |
| 三台 md5 不一致 | 重新执行 3.3 整体分发 |
| `chown: permission denied` | 用 sudo 执行 chown |
| 目录属主是 root | Hadoop 进程以 hadoop 用户启动会写不进去，必须 chown |

## 6. 完成判定

配置三节点一致 → 进入 [STEP-06](./STEP-06-数据目录与格式化.md)。
