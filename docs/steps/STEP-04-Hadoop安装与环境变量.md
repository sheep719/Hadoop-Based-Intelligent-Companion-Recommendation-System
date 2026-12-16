# STEP-04 · Hadoop 安装与环境变量

| 项 | 值 |
| --- | --- |
| 目标 | master 安装 Hadoop 3.5.0 并分发到 node1/node2，三台版本一致 |
| 前置条件 | STEP-03 完成 |
| 预计耗时 | 40–60 分钟（主要耗时在下载/传输） |
| 产出 | `/home/hadoop/app/hadoop` 三节点一致，`hadoop version` 可用 |

---

## 1. 操作步骤

### 1.1 下载（master，hadoop 用户）

```bash
cd /home/hadoop
wget https://archive.apache.org/dist/hadoop/common/hadoop-3.5.0/hadoop-3.5.0.tar.gz
```

若虚拟机下载慢或失败，在宿主机下载后用 SCP / FinalShell 上传：

```bash
# 在 Windows 侧执行
scp hadoop-3.5.0.tar.gz hadoop@master:/home/hadoop/
```

### 1.2 校验并解压

```bash
cd /home/hadoop
tar -zxvf hadoop-3.5.0.tar.gz
mkdir -p /home/hadoop/app
mv /home/hadoop/hadoop-3.5.0 /home/hadoop/app/hadoop
```

### 1.3 配置环境变量（master）

```bash
vim ~/.bashrc
```

加入：

```bash
export HADOOP_HOME=/home/hadoop/app/hadoop
export PATH=$HADOOP_HOME/bin:$HADOOP_HOME/sbin:$PATH
export HADOOP_LOG_DIR=/home/hadoop/logs
```

生效并验证：

```bash
source ~/.bashrc
hadoop version
```

预期显示 `Hadoop 3.5.0`。

### 1.4 配置 hadoop-env.sh（master）

```bash
vim $HADOOP_HOME/etc/hadoop/hadoop-env.sh
```

找到或新增 `JAVA_HOME` 行，改为 STEP-03 实测路径：

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
```

> 这一行必须是**展开的绝对路径**，不能写 `$JAVA_HOME` 变量引用——hadoop-env.sh 的加载时机可能导致变量未定义。

### 1.5 分发 Hadoop 到 node1/node2（master 上）

```bash
ssh node1  'mkdir -p /home/hadoop/app'
ssh node2  'mkdir -p /home/hadoop/app'
scp -r /home/hadoop/app/hadoop hadoop@node1:/home/hadoop/app/
scp -r /home/hadoop/app/hadoop hadoop@node2:/home/hadoop/app/
```

### 1.6 配置 node1/node2 的环境变量（分别登录执行）

```bash
vim ~/.bashrc
```

加入：

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export HADOOP_HOME=/home/hadoop/app/hadoop
export PATH=$JAVA_HOME/bin:$HADOOP_HOME/bin:$HADOOP_HOME/sbin:$PATH
export HADOOP_LOG_DIR=/home/hadoop/logs
```

```bash
source ~/.bashrc
hadoop version
```

### 1.7 三台一致性检查

```bash
for h in master node1 node2; do echo "== $h =="; ssh $h 'hadoop version | head -2'; done
```

## 2. 验收清单

- [ ] 三台 `hadoop version` 均为 3.5.0
- [ ] 三台 `$HADOOP_HOME` 指向 `/home/hadoop/app/hadoop`
- [ ] 三台 `hadoop-env.sh` 的 `JAVA_HOME` 为绝对路径且一致
- [ ] 三台 `$HADOOP_LOG_DIR` 一致

## 3. 排查

| 症状 | 处理 |
| --- | --- |
| `hadoop: command not found` | `.bashrc` 未 source，或 PATH 写错用户 |
| `hadoop version` 报 JAVA_HOME 错 | 检查 hadoop-env.sh 的绝对路径 |
| scp  distrib 失败 | 回到 STEP-02 检查免密 SSH |
| 磁盘不足 | `df -h` 检查，解压前需约 1 GB 空间 |

## 4. 完成判定

三台 Hadoop 安装一致 → 进入 [STEP-05](./STEP-05-核心配置精解.md)。
