# 静态 IP 配置（保姆级）

> 把三台从 DHCP 自动获取改成固定 IP。这是 Hadoop 集群的硬性前提——所有配置都按主机名通信，IP 一旦变动整集群瘫痪。

---

## 为什么必须做

| 现状 | 问题 |
| --- | --- |
| DHCP 分配的 IP 会变 | 重启虚拟机后 IP 可能变，Hadoop 配置写死的地址全部失效 |
| node1 / node2 都是 `.129` | 两台 IP 撞车，网络通信异常。这是克隆后 DHCP 租约残留导致的，配静态 IP 后自然消失 |

---

## 目标规划

| 主机 | 静态 IP | 网卡 | 网关 |
| --- | --- | --- | --- |
| master | `192.168.88.10` | ens33 | `192.168.88.2` |
| node1 | `192.168.88.11` | ens33 | `192.168.88.2` |
| node2 | `192.168.88.12` | ens33 | `192.168.88.2` |

> 静态 IP 用 `.10/.11/.12`，避开 DHCP 分配池（通常是 `.128`–`.254`），防止和其他设备抢地址。

---

## 第 0 步：确认网关（在任意一台执行）

```bash
ip route | grep default
```

预期输出：

```
default via 192.168.88.2 dev ens33 proto dhcp src 192.168.88.128 metric 100
```

- 中间的 `192.168.88.2` 就是网关。
- **如果显示的不是 `.2`，停下来把输出发给我**——我改完配置你再往下走。网关填错会导致断网。

---

## 第 1 步：禁用 cloud-init 网络覆盖（三台都要做，关键）

**这一步不能跳过。** Ubuntu Server 24.04 默认启用 cloud-init，它会在每次启动时重新生成网络配置，把你手写的静态 IP 覆盖掉。表现是：配好后当时能用，重启虚拟机 IP 又变回 DHCP。

在每台虚拟机的终端执行：

```bash
sudo tee /etc/cloud/cloud.cfg.d/99-disable-network-config.cfg >/dev/null <<'EOF'
network: {config: disabled}
EOF
```

看到无报错即可。

---

## 第 2 步：写入静态 IP 配置（三台分别做）

下面命令会**删除现有 netplan 配置并写入新配置**，整段复制粘贴到终端，一次回车执行完。

### 在 master 上执行

```bash
sudo rm -f /etc/netplan/*.yaml
sudo tee /etc/netplan/00-static.yaml >/dev/null <<'EOF'
network:
  version: 2
  ethernets:
    ens33:
      dhcp4: false
      addresses: [192.168.88.10/24]
      routes:
        - to: default
          via: 192.168.88.2
      nameservers:
        addresses: [8.8.8.8, 114.114.114.114]
EOF
sudo chmod 600 /etc/netplan/00-static.yaml
sudo netplan apply
```

### 在 node1 上执行

```bash
sudo rm -f /etc/netplan/*.yaml
sudo tee /etc/netplan/00-static.yaml >/dev/null <<'EOF'
network:
  version: 2
  ethernets:
    ens33:
      dhcp4: false
      addresses: [192.168.88.11/24]
      routes:
        - to: default
          via: 192.168.88.2
      nameservers:
        addresses: [8.8.8.8, 114.114.114.114]
EOF
sudo chmod 600 /etc/netplan/00-static.yaml
sudo netplan apply
```

### 在 node2 上执行

```bash
sudo rm -f /etc/netplan/*.yaml
sudo tee /etc/netplan/00-static.yaml >/dev/null <<'EOF'
network:
  version: 2
  ethernets:
    ens33:
      dhcp4: false
      addresses: [192.168.88.12/24]
      routes:
        - to: default
          via: 192.168.88.2
      nameservers:
        addresses: [8.8.8.8, 114.114.114.114]
EOF
sudo chmod 600 /etc/netplan/00-static.yaml
sudo netplan apply
```

> **注意**：`sudo netplan apply` 执行时网络会短暂中断（1–2 秒），SSH 连接可能断一下，属正常现象。如果执行后终端卡住，等几秒重新连即可。

---

## 第 3 步：验证静态 IP 生效

每台执行：

```bash
ip a | grep ens33
```

预期看到 `inet 192.168.88.10/24`（master）、`.11`（node1）、`.12`（node2）。

再验证网关和外网：

```bash
ip route | grep default
ping -c 3 8.8.8.8
```

三台都能 ping 通外网即成功。

---

## 第 4 步：配置 hosts（三台内容完全相同）

每台执行：

```bash
sudo tee -a /etc/hosts >/dev/null <<'EOF'

192.168.88.10  master
192.168.88.11  node1
192.168.88.12  node2
EOF
```

验证：

```bash
cat /etc/hosts
```

末尾应出现三行主机名映射。

---

## 第 5 步：验证三台互通（关键验收）

在 **master** 上执行：

```bash
ping -c 3 node1
ping -c 3 node2
```

在 **node1** 上执行：

```bash
ping -c 3 master
ping -c 3 node2
```

在 **node2** 上执行：

```bash
ping -c 3 master
ping -c 3 node1
```

**全部能通**才进入下一步。任何一台不通，先别往下走，把现象发我。

---

## 完成判定

- [ ] 三台 IP 分别是 `.10` / `.11` / `.12`
- [ ] 三台都能 ping 通外网
- [ ] 三台 `/etc/hosts` 都有主机名映射
- [ ] 三台互相 ping 全通
- [ ] cloud-init 网络覆盖已禁用

全部打勾后，告诉我，进入 STEP-02（SSH 免密）。

---

## 常见卡点

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `netplan apply` 报错 "Cannot find unique matching interface" | 网卡名写错 | `ip a` 重新确认网卡名，把 `ens33` 全部替换成实际名字 |
| 配完后重启 IP 又变回 DHCP | cloud-init 覆盖了配置 | 第 1 步没做，或没做全三台，补做后重新写入 |
| node2 ping node1 不通但反方向通 | node1 防火墙拦截 | 暂时 `sudo ufw disable` 后重试（集群内网的临时措施） |
| 三台互相都 ping 不通 | 网关填错或不在同一网段 | 把 `ip route` 和 `ip a` 输出发我 |
| `sudo tee` 提示权限不足 | 用户不是 hadoop 或不在 sudo 组 | 确认登录用户，`whoami` 应为 hadoop |
