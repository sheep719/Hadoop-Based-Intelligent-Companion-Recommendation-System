# STEP-01 · 虚拟机与网络基线

| 项 | 值 |
| --- | --- |
| 目标 | 三台 Ubuntu 虚拟机互通：主机名正确、静态 IP、防火墙放行 |
| 前置条件 | VMware Workstation 可用；Ubuntu Server 22.04/24.04 镜像；STEP-00 完成 |
| 预计耗时 | 1.5–2 小时 |
| 产出 | 三台可互相 ping 通、可解析主机名的机器 |

---

## 1. 规划表（先抄到纸上，全程照此填）

| 主机名 | IP | 角色 | CPU | 内存 | 磁盘 |
| --- | --- | --- | --- | --- | --- |
| `master` | 192.168.88.10 | NameNode + ResourceManager | 2 核 | 4 GB | 40 GB |
| `node1` | 192.168.88.11 | SecondaryNameNode + DataNode + NodeManager | 2 核 | 4 GB | 40 GB |
| `node2` | 192.168.88.12 | DataNode + NodeManager | 2 核 | 4 GB | 40 GB |

> 网关/子网按实际 VMware 网络确认（NAT 模式常见网关 192.168.88.2）。若你的网段不是 192.168.88.0/24，全局替换即可，但三台必须同段。

## 2. 操作步骤

### 2.1 创建三台虚拟机

- VMware 新建虚拟机：典型 → 稍后安装 OS → Linux / Ubuntu 64 位
- 资源配置按规划表；网络选 **NAT**（或桥接，只要三台同段且能互通）
- 安装 Ubuntu Server，创建用户 `hadoop`（或先建任意用户，STEP-02 再统一建 `hadoop`）
- 三台都装 OpenSSH Server（安装时勾选，或见 STEP-02）
- **装完后各打一个快照**：`Clean-Baseline`，后续配置出错可回滚

### 2.2 设置静态 IP（三台都做）

Ubuntu 22.04+ 使用 Netplan。查看配置文件名：

```bash
ls /etc/netplan/
```

编辑（文件名以实际为准，如 `00-installer-config.yaml`）：

```bash
sudo vim /etc/netplan/00-installer-config.yaml
```

master 示例（node1/node2 把 addresses 改成 .11 / .12）：

```yaml
network:
  version: 2
  ethernets:
    ens33:                      # 网卡名以 ip a 查到的为准
      dhcp4: false
      addresses: [192.168.88.10/24]
      routes:
        - to: default
          via: 192.168.88.2     # 网关按实际填
      nameservers:
        addresses: [8.8.8.8, 114.114.114.114]
```

应用并验证：

```bash
sudo netplan apply
ip a | grep -A2 ens33
ping -c 3 8.8.8.8
```

> 注意 YAML 缩进必须用空格，不能用 Tab；缩进错位会导致 netplan apply 失败。

### 2.3 设置主机名（分别执行）

```bash
sudo hostnamectl set-hostname master    # 在 master 上
sudo hostnamectl set-hostname node1     # 在 node1 上
sudo hostnamectl set-hostname node2     # 在 node2 上
```

### 2.4 配置 hosts（三台都做，内容完全相同）

```bash
sudo vim /etc/hosts
```

加入：

```
192.168.88.10  master
192.168.88.11  node1
192.168.88.12  node2
```

### 2.5 防火墙与时间

```bash
sudo ufw status                       # 若 inactive 可跳过端口放行
sudo ufw allow 9000/tcp               # HDFS RPC
sudo ufw allow 9870/tcp               # NameNode Web
sudo ufw allow 8088/tcp               # RM Web
sudo ufw allow 9868/tcp               # SNN Web
sudo ufw allow 22/tcp                 # SSH
```

> 安全原则：这些端口只在虚拟机内网开放，**不要**做端口转发暴露到公网。

时间同步（避免 YARN 任务因时钟偏差异常）：

```bash
sudo timedatectl set-timezone Asia/Shanghai
timedatectl status
```

### 2.6 连通性验证（三台互相测）

```bash
ping -c 3 master
ping -c 3 node1
ping -c 3 node2
```

## 3. 验收清单

- [ ] 三台 IP 与规划表一致，重启后不变
- [ ] `hostnamectl` 显示的主机名正确
- [ ] 任意一台 `ping master/node1/node2` 全通、无丢包
- [ ] 防火墙状态已知，端口按需放行
- [ ] 三台时区一致

## 4. 排查

| 症状 | 原因与处理 |
| --- | --- |
| `netplan apply` 报错 | YAML 缩进错或网卡名错；用 `ip a` 确认网卡名 |
| 配完静态 IP 断网 | 网关填错；先用 DHCP 恢复，确认网关后重设 |
| 能 ping IP 不能 ping 主机名 | `/etc/hosts` 没同步到全部机器 |
| 虚拟机间完全不通 | VMware 虚拟网络编辑器里网段不一致，或宿主机防火墙拦截 |

## 5. 完成判定

三台互通且主机名解析正常 → 进入 [STEP-02](./STEP-02-用户与SSH免密.md)。
