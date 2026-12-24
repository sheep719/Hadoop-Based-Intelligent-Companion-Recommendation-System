# STEP-02 · 用户与 SSH 免密

| 项 | 值 |
| --- | --- |
| 目标 | 三台统一 `hadoop` 用户；master 可免密登录 master/node1/node2 |
| 前置条件 | STEP-01 完成，三台互通 |
| 预计耗时 | 20–30 分钟 |
| 产出 | 免密登录链路，Hadoop 脚本才能远程拉起进程 |

---

## 1. 背景

`start-dfs.sh` / `start-yarn.sh` 会通过 SSH 登录 node1/node2 启动进程。若需输密码，启动会卡住。所以免密不是"方便"，是 Hadoop 启动的**必要前提**。

## 2. 操作步骤

> **推荐走一键脚本**（无剪贴板共享，命令手敲）。宿主机 HTTP 服务 `192.168.88.1:8000` 提供 `ssh-setup.sh` 与 `ssh-keys.sh`。

### 2.0 一键方案

**第一步：三台各装 SSH server**（每台手敲一条，输 hadoop 密码）：

```
curl -O http://192.168.88.1:8000/ssh-setup.sh && sudo bash ssh-setup.sh
```

看到 `SSH READY on master/node1/node2` 即成功。注意：命令不要在 `-s`，以便失败时能看到报错。

**第二步：仅在 master，以 hadoop 用户执行**：

```
curl -O http://192.168.88.1:8000/ssh-keys.sh && bash ssh-keys.sh
```

脚本自动生成密钥、写入 known_hosts、分发公钥到三台（`ssh-copy-id` 会依次提示输入三台 hadoop 密码），最后自动跑 `BatchMode=yes` 免密验证。

看到三行 `master -> master` / `node1 -> node1` / `node2 -> node2` 即完成，跳过下面 2.1–2.6。

---

### 2.1 安装并启动 SSH（三台，手动备选）

```bash
sudo apt update
sudo apt install -y openssh-server openssh-client
sudo systemctl enable --now ssh
sudo systemctl status ssh
```

### 2.2 创建 hadoop 用户（三台都做）

```bash
sudo adduser hadoop          # 按提示设密码，其余可回车跳过
sudo usermod -aG sudo hadoop
su - hadoop
```

> 后续所有 Hadoop 安装、配置、启动操作**都以 hadoop 用户执行**，不要用 root 或其他用户，否则文件权限混乱。

### 2.3 生成密钥（仅在 master，以 hadoop 用户）

```bash
ssh-keygen -t rsa -P '' -f ~/.ssh/id_rsa
```

一路回车即可。生成 `~/.ssh/id_rsa`（私钥）与 `id_rsa.pub`（公钥）。

### 2.4 分发公钥（master 上执行）

```bash
ssh-copy-id hadoop@master
ssh-copy-id hadoop@node1
ssh-copy-id hadoop@node2
```

首次需要输入目标机器 hadoop 用户的密码。

### 2.5 修正权限（三台都检查，权限错会导致免密失败）

```bash
chmod 700 ~/.ssh
chmod 600 ~/.ssh/authorized_keys
chmod 600 ~/.ssh/id_rsa        # 仅 master 有私钥
```

### 2.6 验证免密（master 上执行）

```bash
ssh master 'hostname && exit'
ssh node1  'hostname && exit'
ssh node2  'hostname && exit'
```

预期：分别直接输出 `master` / `node1` / `node2`，全程无密码提示。

> 如果 STEP-01 安装系统时已创建 `hadoop` 用户，跳过 2.2，但确认三台该用户密码一致，且 home 目录为 `/home/hadoop`。

## 3. 验收清单

- [ ] 三台都存在 `hadoop` 用户，home 为 `/home/hadoop`
- [ ] `ssh node1 hostname` 从 master 执行无需密码
- [ ] `ssh node2 hostname` 从 master 执行无需密码
- [ ] `~/.ssh` 权限 700、`authorized_keys` 权限 600

## 4. 排查

| 症状 | 处理 |
| --- | --- |
| 仍提示输入密码 | 检查 `~/.ssh` 与 `authorized_keys` 权限；确认公钥确实追加到了目标 `authorized_keys` |
| `ssh: connect to host node1 port 22: Connection refused` | 目标机 sshd 未启动：`sudo systemctl enable --now ssh` |
| `Permission denied (publickey,password)` | 公钥指纹不匹配或用户错；确认用的是 `hadoop@node1` |
| 首次连接卡在指纹确认 | 输入 `yes`，或提前 `ssh-keyscan node1 >> ~/.ssh/known_hosts` |

## 5. 完成判定

master 能无密码 SSH 到三台 → 进入 [STEP-03](./STEP-03-JDK17安装.md)。
