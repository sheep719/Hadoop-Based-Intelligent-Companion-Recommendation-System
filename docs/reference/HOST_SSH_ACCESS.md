# 宿主机直连运维（推荐操作方式）

## 为什么推荐

VMware 文本控制台与宿主机剪贴板共享依赖 `open-vm-tools` 且常不稳定，手敲长命令容易出错。宿主机通过 VMware NAT 的 VMnet8（`192.168.88.0/24`）可以直连三台虚拟机的 SSH 端口，Windows Terminal / PowerShell 原生支持 `Ctrl+C` / `Ctrl+V`、多标签与命令历史。

## 前置条件

- 三台静态 IP：`master=192.168.88.10`、`node1=192.168.88.11`、`node2=192.168.88.12`
- 三台已安装并启动 `openssh-server`（STEP-02）
- 宿主机 Windows OpenSSH 客户端可用（`ssh -V`）

## 别名配置

宿主机 `C:\Users\21998\.ssh\config`（仅别名与地址，不含凭据）：

```sshconfig
Host master
    HostName 192.168.88.10
    User hadoop
    Port 22

Host node1
    HostName 192.168.88.11
    User hadoop
    Port 22

Host node2
    HostName 192.168.88.12
    User hadoop
    Port 22
```

验证解析：`ssh -G master | grep -E '^(hostname|user|port) '`

## 常用操作

打开 Windows Terminal（或 PowerShell），直接粘贴：

```powershell
ssh master          # 登录后输 hadoop 用户密码
ssh node1
ssh node2
```

远程单条执行（非交互式 shell 需显式加载环境变量）：

```powershell
ssh master "source /home/hadoop/.bashrc && hdfs dfsadmin -report"
ssh node1 "source /home/hadoop/.bashrc && jps"
```

## 与 VMware 控制台的关系

- 日常命令、配置核对、作业提交 → 宿主机 SSH
- 虚拟机开机/关机/快照/网络故障排查 → VMware Workstation GUI
- `open-vm-tools`（`vmtoolsd`）仍建议保留，用于时间同步与优雅关机；但它不是复制粘贴的必要条件
