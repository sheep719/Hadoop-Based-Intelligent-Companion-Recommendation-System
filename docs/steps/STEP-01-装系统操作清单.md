# STEP-01 装系统操作清单（照着点即可）

> 配套：[STEP-01 完整文档](./STEP-01-虚拟机与网络基线.md) · ISO 路径见下方。
>
> 目标：装出三台 Ubuntu Server 24.04.5，用户 `hadoop`，网络 NAT，每台打快照。

---

## 0. 准备

- **VMware**：`D:\VMware\VMware workstrtion\vmware.exe`（双击打开）
- **ISO**：`D:\VM_ISO\ubuntu-24.04.5-live-server-amd64.iso`（约 3.8 GB）
- **不要动**已有的 `D:\Sorfware\6.x kernel_All\my_node1`，那是别的机器

> 如果 VMware 提示" Ether0/VMnet 不可用"或要管理员权限，右键以管理员身份运行。

## 1. 创建第一台虚拟机（master）

在 VMware 里：`文件 → 新建虚拟机`：

| 步骤 | 选择 |
| --- | --- |
| 配置类型 | 典型（推荐） |
| 安装来源 | 安装程序光盘映像文件 → 浏览选上面的 ISO |
| 客户机 OS | Linux → Ubuntu 64 位 |
| 虚拟机名称 | `master`，位置建议 `D:\VMware_VMs\master` |
| 磁盘容量 | 40 GB，**选"将虚拟磁盘拆分成多个文件"** |
| 硬件配置 | 完成后点"自定义硬件"：内存 4096 MB、处理器 2 核、网络适配器 NAT |

确认后开机。

## 2. 安装 Ubuntu（三台都走一遍）

启动后进入安装界面：

1. 语言选 `English`（避免中文路径乱码）
2. 键盘 `USA`
3. 安装类型选 **`Ubuntu Server`**（默认项，不要选 minimized 除非你确定需要）
4. 网络：默认 DHCP 即可，装完再改静态 IP
5. 代理地址留空
6. 镜像地址留空（默认即可）
7. 磁盘：选 `Use entire disk`（整块盘），确认分区表，选 `/` 挂载点， Done → Confirm
8. **用户信息页面**：
   - Your name: `Hadoop User`
   - Your username: **`hadoop`**（重要，全项目统一）
   - Password: 自己设一个，三台**用同一个**
   - 勾选 `Require password to log in as administrator`（让 hadoop 有 sudo）
9. **不装 OpenSSH**（装完系统后再按文档装，避免版本问题）——如果安装界面有 SSH Setup 页面，直接跳过不选
10. 等待安装完成 → `Reboot Now`

> 重启时如果提示"请移除安装介质"，直接回车即可，VMware 通常会自动弹出 ISO。

## 3. 克隆出 node1 和 node2（省时间）

装完 master 后：

1. 在 VMware 左侧列表右键 `master` → `管理` → `克隆`
2. 克隆来源选"虚拟机当前状态"，克隆类型选 **"创建完整克隆"**
3. 名称填 `node1`，位置 `D:\VMware_VMs\node1`
4. 重复一次，名称 `node2`，位置 `D:\VMware_VMs\node2`

> **关键**：克隆后三台机器的 SSH 主机密钥相同，但 IP/主机名不同，这不影响 Hadoop。不要在克隆前装/配置 SSH 密钥。

## 4. 每台打快照

克隆完成后，分别对三台执行：`右键 → 快照 → 拍摄快照`，名称 `Clean-Baseline`。

## 5. 装完后的验证（在每台虚拟机控制台）

```bash
whoami                    # 应输出 hadoop
hostname                  # 此时还是安装时的名字，后面 STEP-01 会改
ip a                      # 记下网卡名（ens33/ens160/ens192 等），后面 Netplan 要用
```

**把三台的网卡名和当前 IP 记下来发给我**，我据此给你精确的 Netplan 配置（模板里的 `ens33` 只是示例，必须按实际网卡名改）。

## 6. 完成判定

三台 Ubuntu 装好、用户都是 hadoop、快照已打、网卡名已记录 → 继续 STEP-01 的网络配置部分。
