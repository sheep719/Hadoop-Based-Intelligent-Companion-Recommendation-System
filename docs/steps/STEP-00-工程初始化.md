# STEP-00 · 工程初始化

| 项 | 值 |
| --- | --- |
| 目标 | 把本地目录变成规范、干净、可提交的工程仓库 |
| 前置条件 | 仓库已从 GitHub 创建；本地目录 `D:\github_projects\Hadoop-Based-Intelligent-Companion-Recommendation-System` 存在 |
| 预计耗时 | 20–30 分钟 |
| 产出 | `.gitignore`、`README.md`、`conf/` 配置模板、干净的 git 状态 |

---

## 1. 为什么先做这一步

集群配置会散落在虚拟机上，代码会散落在 IDE 里。若不先定好仓库规则，后面会出现：日志被提交、大文件进仓库、配置泄漏本机路径、提交信息混乱。这一步一次性立规矩。

## 2. 操作步骤

### 2.1 确认仓库状态

```bash
# Windows（Git Bash）
cd /d/github_projects/Hadoop-Based-Intelligent-Companion-Recommendation-System
git status -sb
git remote -v
```

预期：`No commits yet`，`origin` 指向 `https://github.com/sheep719/Hadoop-Based-Intelligent-Companion-Recommendation-System.git`。若 remote 缺失，执行：

```bash
git remote add origin https://github.com/sheep719/Hadoop-Based-Intelligent-Companion-Recommendation-System.git
```

### 2.2 建立忽略规则

创建仓库根目录 `.gitignore`，内容见下一节「3. 关键文件」。规则要点：忽略 `logs/`、`data/raw/`、`data/clean/`、`*.log`、本地 IDE 文件、Java 构建产物，但**保留** `data/sample/` 小样本。

### 2.3 建立配置模板

`conf/app.properties`（应用参数）与 `conf/cluster.properties`（集群地址）按模板填写，文件中的占位值保持通用，**不写本机绝对路径、不写凭据**。

### 2.4 建立根 README

写清四块：项目简介、目录结构、快速开始（指向 `docs/README.md`）、技术栈。保持工程化表述，不写与系统实现无关的说明。

### 2.5 首次提交（仅本地）

```bash
git add .gitignore README.md conf/ docs/
git commit -m "chore: initialize repository with engineering layout and docs"
git status -sb
```

> 提交信息格式：`type(Mx): description`。type 取 `feat`/`fix`/`docs`/`test`/`refactor`/`chore`。**不执行 push**——推送发生在整体验收通过后。

---

## 3. 关键文件

### `.gitignore`（模板）

```
# 运行日志与临时数据
logs/
*.log
tmp/
data/raw/
data/clean/
data/aggregate/
data/profile/
data/recommend/

# 构建产物
target/
*.class
*.jar
!data/sample/*.jar

# IDE 与系统
.idea/
.vscode/
*.iml
.DS_Store
Thumbs.db

# 敏感配置
conf/local.properties
*.pem
```

### `conf/cluster.properties`（模板）

```properties
fs.defaultFS=hdfs://master:9000
yarn.resourcemanager.hostname=master
namenode.web=http://master:9870
resourcemanager.web=http://master:8088
secondary.web=http://node1:9868
hdfs.root=/companion
```

### `conf/app.properties`（模板）

```properties
batch.date=2026-12-16
event.count=20000
dirty.ratio=0.02
random.seed=20261216
top.n=5
alpha.cf=0.5
beta.content=0.3
gamma.popularity=0.2
```

---

## 4. 验收清单

- [ ] `git status -sb` 无未跟踪的日志/临时文件
- [ ] `.gitignore` 生效：`echo test > logs/x.log && git status --short` 不显示该文件
- [ ] `git remote -v` 有两个 origin（fetch/push）
- [ ] 已有 1 条本地提交，提交信息符合格式
- [ ] 全仓 grep 无非工程化表述

## 5. 排查

| 症状 | 处理 |
| --- | --- |
| `git add` 提示路径不存在 | 检查是否用了 Git Bash 的 `/d/` 前缀而非 `D:\` |
| 忽略规则不生效 | 文件已被跟踪时需 `git rm --cached <file>` |

## 6. 完成判定

满足全部验收项 → 进入 [STEP-01](./STEP-01-虚拟机与网络基线.md)。
