# STEP-01 装系统操作清单（保姆级 · 全程截图级描述）

> 配套：[STEP-01 完整命令文档](./STEP-01-虚拟机与网络基线.md)
>
> 目标：装出三台 Ubuntu Server 24.04.5，用户名统一 `hadoop`，网络 NAT，每台打快照。
>
> **全程约 1–1.5 小时**。只装一次 master，另外两台用克隆，不用装三遍。

---

## 0. 开工前准备

### 0.1 确认三样东西

| 东西                 | 位置                                               | 状态               |
| ------------------ | ------------------------------------------------ | ---------------- |
| VMware Workstation | `D:\VMware\VMware workstrtion\vmware.exe`        | 已装（25.0.1）       |
| Ubuntu 24.04.5 ISO | `D:\VM_ISO\ubuntu-24.04.5-live-server-amd64.iso` | 约 3.8 GB，下载完成后再用 |
| 一个记事本              | 随便，记密码、网卡名、IP                                    | 准备着              |

### 0.2 两个提醒

1. **不要动** VMware 里已有的 `my_node1`，那是别的机器。
2. 下面会让你设一个密码，**三台必须完全相同**，记在记事本里。建议用简单但非空的，比如 `hadoop123`（本机实验环境可用，别用生产密码）。

### 0.3 打开 VMware

双击 `D:\VMware\VMware workstrtion\vmware.exe`。如果弹 UAC 管理员确认框，点 **"是"**。

打开后界面：左侧是"库"（虚拟机列表），中间是欢迎页，右侧是"新建虚拟机"等快捷入口。

> 如果提示 `VMware Workstation 无法连接到 VMnet...` 或类似网络组件错误，点"是/确定"让它自动修复，或右键以管理员身份重开。不影响后续。

---

## 1. 创建 master 虚拟机（VMware 部分）

### 1.1 打开新建向导

菜单 **文件 → 新建虚拟机**（快捷键 `Ctrl+N`）。弹出"新建虚拟机向导"。

### 1.2 第 1 页：配置类型

看到两个选项：

- 典型（推荐）
- 自定义（高级）

**选「典型（推荐）」** → 点 **下一步**。

### 1.3 第 2 页：安装来源

看到三个选项：

- **安装程序光盘映像文件（iso）** ← 选这个
- 安装程序光盘
- 稍后安装操作系统

选中 first 后下方有个文本框和"浏览..."按钮：

1. 点 **浏览...**
2. 在弹出的文件选择框顶部地址栏输入 `D:\VM_ISO` 回车
3. 选中 `ubuntu-24.04.5-live-server-amd64.iso`
4. 点 **打开**

文本框里应显示完整 ISO 路径。点 **下一步**。

> 如果 VMware 提示"无法检测操作系统"或"该 ISO 包含多个版本"，不用管，继续下一步手动选。

### 1.4 第 3 页：客户机操作系统

两个选项：

- Microsoft Windows
- **Linux** ← 选这个

版本下拉框选 **Ubuntu 64 位**（Ubuntu 24.04 是 64 位，别选 32 位）。点 **下一步**。

### 1.5 第 4 页：虚拟机名称

| 字段    | 填什么                    |
| ----- | ---------------------- |
| 虚拟机名称 | `master`               |
| 位置    | `D:\VMware_VMs\master` |

位置默认可能在 `C:\Users\21998\Documents\Virtual Machines`，**建议改成 D 盘**，C 盘空间通常更紧张。

直接把文本框里的内容替换成 `D:\VMware_VMs\master` 即可，VMware 会自动创建目录。点 **下一步**。

### 1.6 第 5 页：磁盘容量

| 字段                 | 填什么                  |
| ------------------ | -------------------- |
| 最大磁盘大小             | `40` （GB，默认可能 20，要改） |
| 虚拟磁盘拆分成多个文件 / 单个文件 | **选"将虚拟磁盘拆分成多个文件"**  |

"拆分成多个文件"的好处是克隆和快照更稳、移动虚拟机方便。点 **下一步**。

### 1.7 第 6 页：准备完成

列出刚才的配置摘要。**先不要点完成**，点左下角 **「自定义硬件」** 按钮，改三处：

| 硬件    | 改成                               |
| ----- | -------------------------------- |
| 内存    | `4096` MB（4 GB）                  |
| 处理器   | 处理器数量 `1`，每处理器内核数 `2`（共 2 核）     |
| 网络适配器 | 网络连接选 **"使用 NAT 模式"**（默认就是，确认一下） |

其余（声卡、USB 控制器、打印机等）不用动。点 **关闭** 回到摘要页。

点 **完成**。

### 1.8 开机

左侧库里出现 `master`。选中它，点上方绿色 **▶ 启动虚拟机**（或右键 → 电源 → 启动客户机）。

首次启动会看到 Ubuntu 的启动菜单（黑底白字，有 `Try or Install Ubuntu Server` 等选项）。**不用选，等几秒**它会自动进入安装程序；如果停在菜单，选第一项 `Try or Install Ubuntu Server` 回车。

---

## 2. Ubuntu 安装程序（文字界面，全键盘操作）

> Ubuntu Server 安装器是**蓝色文字界面**，没有鼠标点击，全程用 **↑↓ 选行、Enter 确认、空格勾选、Tab 切换焦点**。下方有功能键提示（如 `Enter` = 继续、`Space` = 选中）。

### 2.1 语言（Welcome）

看到语言列表（English、中文...）。**选 `English`** → `Enter`。

> 用英文是为了避免中文路径和日志乱码，命令行输出也更好排查。

### 2.2 键盘布局（Keyboard configuration）

- Keyboard layout 选 `English (US)`
- 下面一行 `The default is generally fine` 保持默认

选 **Done** → `Enter`。

### 2.3 安装类型（Choose install type）

看到三个选项：

- `Ubuntu Server` ← 选这个（默认高亮）
- `Ubuntu Server (minimized)`
- `Ubuntu Desktop`（某些镜像没有）

选 **`Ubuntu Server`** → 光标移到 **Done** → `Enter`。

> 不要选 minimized，它连常用工具都不带，后面装 Hadoop 会缺东西。

### 2.4 网络（Configure network）

看到网卡列表（如 `ens33`、`ens160`），状态显示 `DHCP (auto)`。

**什么都不用改**，直接 **Done** → `Enter`。

> 装完后我们会改成静态 IP，现在用 DHCP 先能联网就行。
>
> **重要**：这一步看清网卡名字（比如 `ens33`），记在记事本里！后面配静态 IP 要用。三台网卡名可能不同，各自记各自的。

### 2.5 代理（Configure proxy）

一栏输入框，留空。**直接 Done → Enter**。

### 2.6 镜像地址（Configure Ubuntu archive mirror）

显示 `http://archive.ubuntu.com/ubuntu`（默认官方源）。

**建议改成国内镜像以加速后续 apt 安装**：把光标移到输入框，清空，输入

```
https://mirrors.tuna.tsinghua.edu.cn/ubuntu
```

然后 **Done → Enter**。

> 如果这里改不了或报错，用默认官方源也行，只是 `apt update` 会慢一些。

### 2.7 磁盘分区（Guided storage configuration）

看到选项，保持默认 **`Use an entire disk`**（使用整块盘）→ `Enter`。

下一页会列出磁盘（如 `/dev/sda  40 GB`），选中它 → `Enter`。

下一页是分区确认，显示类似：

```
[ ]  /dev/sda1  ...  /boot/efi
[ ]  /dev/sda2  ...  /
```

保持默认，选 **Done** → `Enter`。

弹出确认框 **`Confirm destructive action`**，选 **Continue** → `Enter`。

> 这是确认"我要清空这块虚拟盘"，虚拟机里是空盘，放心继续。

### 2.8 用户信息（Profile setup）— 最关键

依次填写（用 Tab 或 ↑↓ 在各字段间切换）：

| 字段               | 填什么           | 说明                   |
| ---------------- | ------------- | -------------------- |
| Your name        | `Hadoop User` | 显示名，随便               |
| Your username    | **`hadoop`**  | **必须是这个，全项目统一路径依赖它** |
| Password         | 你记在记事本的那个     | 输两遍，第二遍确认            |
| Confirm password | 同上            |                      |

最后一个选项 **`Require password to log in as administrator`** → 按 **空格勾选**。

> 这个勾选让 `hadoop` 用户能用 sudo，后面装 JDK/Hadoop 全靠它。

填完检查一遍 username 确实是 `hadoop`，选 **Done** → `Enter`。

### 2.9 SSH 设置（SSH Setup）

如果看到这一页：

- 有 `Install OpenSSH server` 选项，**不要勾选**（保持空）
- 直接 **Done → Enter**

> 我们会在 STEP-02 手动安装 openssh-server，版本更可控。

如果没看到这页，直接跳到下一步。

### 2.10 特色软件（Featured Server Snaps）

一堆可选软件列表（Docker、Postgresql 等），**一个都不选**，直接 **Done → Enter**。

> 装多了拖慢安装且占空间，我们用不上。

### 2.11 安装进行中

屏幕开始滚动日志，最后出现 **`Installation complete!`** 和 **`Reboot Now`** 按钮。

选 **Reboot Now** → `Enter`。

> 如果提示 `Please remove the installation medium, then press ENTER`，直接按 **Enter**。VMware 通常会自动断开 ISO，不会真让你去拔盘。

### 2.12 首次登录

重启后出现登录提示：

```
Ubuntu 24.04.5 LTS master tty1
master login:
```

- 用户名输入 `hadoop` → Enter
- 密码输入你设的那个 → Enter（**输入时屏幕不显示任何字符，是正常的**，输完直接回车）

出现 `hadoop@master:~$` 提示符即登录成功。

**先关掉这台机器再克隆**：在 VMware 菜单 **虚拟机 → 电源 → 关闭客户机**（或控制台里 `sudo poweroff`）。等状态变成"已关闭"再往下做。

---

## 3. 克隆出 node1 和 node2

> 只装了一次系统，另外两台从 master 完整克隆，内容一模一样，省 1 小时。

### 3.1 克隆 node1

1. VMware 左侧右键 `master` → **管理** → **克隆**
2. 克隆向导第 1 页：**下一步**
3. 第 2 页"克隆来源"：选 **"虚拟机中的当前状态"** → 下一步
4. 第 3 页"克隆类型"：选 **"创建完整克隆"**（不要选链接克隆，链接克隆依赖原盘，删了 master 就废了）→ 下一步
5. 第 4 页"新虚拟机名称"：
   - 名称 `node1`
   - 位置 `D:\VMware_VMs\node1`
6. 点 **完成**，等克隆进度条走完（几分钟）

### 3.2 克隆 node2

重复 3.1，名称 `node2`，位置 `D:\VMware_VMs\node2`。

### 3.3 为什么克隆前不配 SSH/网络

克隆会复制 master 的全部磁盘内容。如果先在 master 里生成了 SSH 密钥、改了静态 IP，克隆出的两台会拿到**相同的 IP 和密钥**，反而要额外清理。所以现在克隆最干净。

---

## 4. 每台打快照（防翻车）

对 `master`、`node1`、`node2` 各做一次：

1. 右键虚拟机 → **快照** → **拍摄快照**
2. 名称填 `Clean-Baseline`，描述可写"系统刚装完，未配置 Hadoop"
3. 点 **拍摄快照**

> 后面配网络、装 JDK 如果搞崩了，右键 → 快照 → 恢复到 `Clean-Baseline`，几秒回到干净状态，比重装系统快得多。

---

## 5. 记录信息（这一步别跳过）

依次**启动三台虚拟机**（可以三台同时开着），在每个控制台登录（用户名 `hadoop` + 你设的密码），执行：

```bash
whoami             # 必须输出 hadoop
ip a               # 找网卡名和当前 IP
```

`ip a` 输出里找这样的行：

```
2: ens33: <BROADCAST,MULTICAST,UP,LOWER_UP> ...
    inet 192.168.88.128/24 ...
```

- `ens33` 就是网卡名（也可能是 ens160、ens192，以实际为准）
- `192.168.88.128` 是 DHCP 分配的当前 IP

**本次实际采集结果**（2026-12-16）：

```
master: 网卡 ens33, 当前IP 192.168.88.128
node1:  网卡 ens33, 当前IP 192.168.88.129
node2:  网卡 ens33, 当前IP 192.168.88.129
```

> **注意 node1 / node2 撞 IP**：克隆后 guest 系统内的 DHCP 租约残留，两台拿到同一个地址。这一步不需要修复——紧接着配置静态 IP（.11 / .12）后冲突自然消失。若配置后 node2 提示 "address already in use"，重启 node2 即可。

确认网关（三台任意一台执行，VMnet8 NAT 网关通常是 .2，但必须实测）：

```bash
ip route | grep default
# 输出类似：default via 192.168.88.2 dev ens33 proto dhcp src 192.168.88.128 metric 100
# 其中 192.168.88.2 就是网关
```

`conf/netplan/` 下三份配置已按实际网段（192.168.88.0/24）改好，网卡名 `ens33` 与实际一致。**网关若不是 .2，把实际值告诉我，我改完再给你。**

---

## 6. 常见卡点

| 卡在哪         | 现象                  | 怎么办                                                |
| ----------- | ------------------- | -------------------------------------------------- |
| 虚拟机开机黑屏     | 一直黑屏无输出             | 确认 ISO 路径正确；VMware 菜单 虚拟机 → 电源 → 重新启动客户机           |
| 安装界面出不来     | 停在 grub 菜单          | 选 `Try or Install Ubuntu Server` 回车                |
| 键盘操作没反应     | 按 Enter 没反应         | 先点一下虚拟机窗口内部，让它获得焦点；或 VMware 菜单 虚拟机 → 客户机电源 检查是否在运行 |
| 提示 ISO 占用   | 重启时提示 remove medium | 直接按 Enter，VMware 一般会自动弹出                           |
| 忘记用户名       | 登录时不知道填什么           | 必须是 `hadoop`，密码是你自己设的那个                            |
| 克隆后两台 IP 冲突 | 网络异常                | 正常，下一节马上改成静态 IP；现在先别管                              |
| 快照拍不了       | 提示虚拟机有快照不能克隆        | 先拍完快照，再从 master 克隆；顺序反过来即可                         |

---

## 7. 完成判定

- [ ] 三台 Ubuntu 装好，用户名都是 `hadoop`，密码一致
- [ ] 三台都打了 `Clean-Baseline` 快照
- [ ] 三台网卡名和当前 IP 已记录并发给我

满足后 → 我给你精确的 Netplan 配置，继续 [STEP-01 完整文档](./STEP-01-虚拟机与网络基线.md) 的 2.2 节"设置静态 IP"。
