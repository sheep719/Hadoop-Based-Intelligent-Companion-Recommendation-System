# 静态 IP 配置（保姆级）

> 把三台从 DHCP 自动获取改成固定 IP。这是 Hadoop 集群的硬性前提——所有配置都按主机名通信，IP 一旦变动整集群瘫痪。

> **VMware 没装 Tools，剪贴板不共享，长命令没法粘贴。** 所以本方案不需要粘贴：宿主机已起好临时文件服务，你在每台虚拟机里只敲**一条短命令**，脚本自动完成全部配置。

---

## 工作原理

```
宿主机 Windows (192.168.88.1)  ──HTTP 8000──>  虚拟机 (192.168.88.x)
        提供 master.sh / node1.sh / node2.sh          下载后本地执行
```

脚本自动完成（你不用管）：
- 探测真实网卡名（不写死 ens33）
- 探测真实网关（从当前路由自动拿，不用你确认）
- 禁用 cloud-init 网络覆盖（防止重启后 IP 变回 DHCP）
- 写 Netplan 静态 IP 配置 + 主机名 + 三台 hosts 映射
- `netplan apply` 生效

---

## 前置：宿主机服务状态

宿主机 HTTP 服务已在 `192.168.88.1:8000` 启动，提供三个脚本：

| 脚本 | 对应虚拟机 | 目标 IP |
| --- | --- | --- |
| `master.sh` | master | 192.168.88.10 |
| `node1.sh` | node1 | 192.168.88.11 |
| `node2.sh` | node2 | 192.168.88.12 |

**如果敲命令后报连接失败/超时**：Windows 防火墙拦了入站。用管理员权限运行 `scripts/bootstrap/allow-http-8000.ps1`（右键 → 以管理员身份运行 PowerShell，再执行脚本），然后重试。

---

## 操作顺序（重要）

**一次只开一台虚拟机。** node1/node2 现在都占着 `.129`，同时开会让 HTTP 回包发错机器。按这个顺序：

1. master（当前 `.128`，不冲突）→ 改完变 `.10` → 关机
2. node1（当前 `.129`）→ 改完变 `.11` → 关机
3. node2（当前 `.129`）→ 此时 node1 已关机不冲突 → 改完变 `.12`

---

## 第 1 步：每台虚拟机敲一条命令

登录虚拟机终端（`hadoop` 用户），逐台执行对应命令。**命令手敲，约 50 字符，不需要粘贴。**

### master 上敲

```bash
curl -O http://192.168.88.1:8000/master.sh && sudo bash master.sh
```

### node1 上敲

```bash
curl -O http://192.168.88.1:8000/node1.sh && sudo bash node1.sh
```

### node2 上敲

```bash
curl -O http://192.168.88.1:8000/node2.sh && sudo bash node2.sh
```

`sudo` 会提示输入 `hadoop` 用户密码，输入即可（密码不回显，正常）。

**预期输出**（以 master 为例）：

```
Detected NIC=ens33 GW=192.168.88.2 -> master (192.168.88.10)
DONE: master -> 192.168.88.10
master   inet 192.168.88.10/24 ...
```

第一行是脚本自动探测到的网卡和网关。**如果 GW 不是 `192.168.88.2`，把这一行发给我**——脚本用的是你环境的真实网关，通常没问题，但值得核对。

---

## 第 2 步：如果 curl 报 "command not found"

Ubuntu 最小化安装可能没装 curl。二选一（把命令里的 `master.sh` 换成 `node1.sh` / `node2.sh` 即可切换目标）：

用 wget：

```bash
wget -q http://192.168.88.1:8000/master.sh && sudo bash master.sh
```

用 Python3（Ubuntu Server 一般自带）：

```bash
python3 -c "import urllib.request;urllib.request.urlretrieve('http://192.168.88.1:8000/master.sh','master.sh')" && sudo bash master.sh
```

---

## 第 3 步：验证

每台执行：

```bash
ip -br a | grep ens33
```

预期：master `.10`、node1 `.11`、node2 `.12`。

验证外网：

```bash
ping -c 3 8.8.8.8
```

验证主机名解析（master 上）：

```bash
getent hosts master node1 node2
```

预期三行分别解析到 `.10` / `.11` / `.12`。

---

## 第 4 步：三台互通验收

三台都开机后，在 master 上执行：

```bash
ping -c 3 node1
ping -c 3 node2
```

全通即可。任何一台不通，把现象发我。

---

## 完成判定

- [ ] 三台 IP 分别是 `.10` / `.11` / `.12`
- [ ] 三台都能 ping 通外网
- [ ] `getent hosts` 三台解析正确
- [ ] 三台互相 ping 全通
- [ ] cloud-init 网络覆盖已禁用（脚本已处理）

全部打勾后告诉我，进入 STEP-02（SSH 免密）。

---

## 备选：手动配置（HTTP 服务不可用时）

如果 HTTP 方案彻底不通，退回手动方式——需手敲多行，只作为最后手段。

每台执行（以 master 为例，另两台把 IP 换成 `.11` / `.12`），网关先按第 0 步确认：

```bash
ip route | grep default
```

```
sudo rm -f /etc/netplan/*.yaml
sudo mkdir -p /etc/cloud/cloud.cfg.d
sudo sh -c 'echo "network: {config: disabled}" > /etc/cloud/cloud.cfg.d/99-disable-network-config.cfg'
sudo sh -c 'cat > /etc/netplan/00-static.yaml <<EOF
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
EOF'
sudo netplan apply
```

---

## 常见卡点

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 命令执行后直接回提示符、零输出 | curl 静默失败（常见于 DHCP 刚续租、链路未稳） | 命令里不要加 `-s`，重跑一次即可看到真实报错 |
| curl 连接失败/超时 | Windows 防火墙拦了 8000 端口 | 管理员运行 `allow-http-8000.ps1` 后重试 |
| `curl: command not found` | 最小化安装没 curl | 用第 2 步的 wget 或 Python3 方案 |
| `Detected NIC=` 为空 | 默认路由异常 | 把 `ip route` 输出发我 |
| 配完后重启 IP 又变回 DHCP | cloud-init 覆盖 | 脚本已处理；手动方案需确认禁用行执行成功 |
| node2 ping node1 不通但反向通 | 防火墙拦截 | 临时 `sudo ufw disable` 后重试 |
| 三台互相都 ping 不通 | 网关错或不同网段 | 把 `ip route` 和 `ip -br a` 输出发我 |
| 提示 "address already in use" | 静态 IP 和另一台 DHCP 撞车 | 确认按操作顺序逐台执行，重启该虚拟机 |
