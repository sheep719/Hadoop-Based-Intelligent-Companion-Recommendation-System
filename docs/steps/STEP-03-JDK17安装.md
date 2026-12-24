# STEP-03 · JDK 17 安装

| 项 | 值 |
| --- | --- |
| 目标 | 三台安装 OpenJDK 17，`JAVA_HOME` 正确且一致 |
| 前置条件 | STEP-02 完成；当前以 hadoop 用户操作（安装时用 sudo） |
| 预计耗时 | 20 分钟 |
| 产出 | `java -version` 与 `echo $JAVA_HOME` 三台一致 |

---

## 1. 操作步骤

> **推荐走一键脚本**（无剪贴板共享，命令手敲）。宿主机 HTTP 服务 `192.168.88.1:8000` 提供 `jdk-setup.sh`。

### 1.0 一键方案（三台各执行一次）

在每台虚拟机以 `hadoop` 用户手敲：

```
curl -O http://192.168.88.1:8000/jdk-setup.sh && sudo bash jdk-setup.sh
```

脚本自动完成：apt 安装 OpenJDK 17 → `readlink -f` 实测真实路径 → 写入 `/home/hadoop/.bashrc`（显式避开 sudo 下 `~` 指向 `/root` 的坑）→ 幂等追加，不重复写 → 输出 `JDK READY` 和 `java -version`。

三台都看到 `JDK READY on xxx: JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64` 即完成，跳过下面 1.1–1.3。

---

### 1.1 安装（三台都做，手动备选）

```bash
sudo apt update
sudo apt install -y openjdk-17-jdk
java -version
```

预期输出包含 `openjdk version "17.x.x"`。

### 1.2 确认真实路径（三台都做，不要照抄网上的路径）

```bash
readlink -f $(which java)
```

输出形如 `/usr/lib/jvm/java-17-openjdk-amd64/bin/java`，去掉末尾 `/bin/java` 即为 `JAVA_HOME`。

> Ubuntu 不同版本路径可能是 `java-17-openjdk-amd64` 或其他，**必须用 readlink 实测**，写错会导致 Hadoop 启动报 `JAVA_HOME is not set`。

### 1.3 配置环境变量（三台都做）

```bash
vim ~/.bashrc
```

末尾加入（路径以 1.2 实测为准）：

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export PATH=$JAVA_HOME/bin:$PATH
```

生效并验证：

```bash
source ~/.bashrc
echo $JAVA_HOME
java -version
```

## 2. 验收清单

- [ ] 三台 `java -version` 均为 17.x
- [ ] 三台 `echo $JAVA_HOME` 指向真实存在的目录
- [ ] `hadoop` 用户下（非 root）能读到 `JAVA_HOME`

## 3. 排查

| 症状 | 处理 |
| --- | --- |
| `java -version` 不是 17 | 系统有多个 JDK，用 `sudo update-alternatives --config java` 选择 17 |
| `echo $JAVA_HOME` 为空 | 没 `source ~/.bashrc`，或写进了 root 的 `.bashrc`；确认当前用户是 hadoop |
| 路径写错 | 重新 `readlink -f $(which java)`，去掉 `/bin/java` 后修正 |

## 4. 完成判定

三台 JDK 17 就绪 → 进入 [STEP-04](./STEP-04-Hadoop安装与环境变量.md)。
