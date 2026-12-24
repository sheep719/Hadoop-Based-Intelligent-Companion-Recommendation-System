# STEP-04 · Hadoop 安装与环境变量

| 项 | 值 |
| --- | --- |
| 目标 | master 安装 Hadoop 3.5.0 并分发到 node1/node2，三台版本一致 |
| 前置条件 | STEP-03 完成 |
| 预计耗时 | 40–60 分钟（主要耗时在下载/传输） |
| 产出 | `/home/hadoop/app/hadoop` 三节点一致，`hadoop version` 可用 |

---

## 1. 操作步骤

> **推荐走一键脚本**（无剪贴板共享，命令手敲）。宿主机已预下载 Hadoop 3.5.0 并通过 `192.168.88.1:8001` 提供，虚拟机走局域网拉取，不用连外网。

### 1.0 一键方案（仅在 master 执行一次，hadoop 用户）

```
curl -O http://192.168.88.1:8000/hadoop-setup.sh && bash hadoop-setup.sh
```

脚本自动完成：从 `8001` 拉取安装包 → 字节数与 tar 完整性校验 → 解压到 `/home/hadoop/app/hadoop` → 实测 JAVA_HOME 并写入 `hadoop-env.sh`（绝对路径）→ 写 `.bashrc` → `scp -r` 分发到 node1/node2 并配好环境变量 → 三台 `hadoop version` 验证。

> **当前终端提示**：脚本内 `source ~/.bashrc` 只作用于脚本子进程，不会改变你所在父终端的 PATH。执行完后在当前终端补一次 `source ~/.bashrc`（或重新登录），否则直接敲 `hdfs` / `start-dfs.sh` 会报 `command not found`。新开终端自动加载，无需重复处理。

看到三行 `master -> Hadoop 3.5.0` / `node1 -> Hadoop 3.5.0` / `node2 -> Hadoop 3.5.0` 即完成，跳过下面 1.1–1.7。

---

### 1.1 下载（master，hadoop 用户，手动备选）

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
| `hadoop` / `hdfs`: command not found | 当前终端未加载新 PATH，执行 `source ~/.bashrc` 或重新登录；若仍失败检查是否写进 `/root/.bashrc` |
| `hadoop version` 报 JAVA_HOME 错 | 检查 hadoop-env.sh 的绝对路径 |
| scp  distrib 失败 | 回到 STEP-02 检查免密 SSH |
| 磁盘不足 | `df -h` 检查，解压前需约 1 GB 空间 |

## 4. 完成判定

三台 Hadoop 安装一致 → 进入 [STEP-05](./STEP-05-核心配置精解.md)。
