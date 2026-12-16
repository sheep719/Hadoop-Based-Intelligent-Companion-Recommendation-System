# STEP-09 · 项目工程骨架

| 项 | 值 |
| --- | --- |
| 目标 | 建立可构建、可测试、可配置的 Java 工程骨架，让后续作业有统一基类 |
| 前置条件 | STEP-08 完成（集群可用）；本地有 JDK 17 与 Maven 3.8+ |
| 预计耗时 | 1.5 小时 |
| 产出 | 多模块 Maven 工程，可 `mvn package` 打出各作业 jar |

---

## 1. 为什么用多模块

四个 MapReduce 作业（clean/aggregate/profile/recommend）共享数据模型、配置读取、路径工具。把公共代码放 `common` 模块，各作业依赖它，避免四份重复代码和版本漂移。

## 2. 目录设计

```
jobs/
├── pom.xml                        # 父 POM，聚合四模块
├── common/
│   ├── pom.xml
│   └── src/main/java/com/companion/common/
│       ├── AppConfig.java         # 读取 conf/*.properties
│       ├── EventParser.java       # 事件行 → 结构化对象
│       ├── EventWritable.java     # 自定义 Writable
│       └── Paths.java             # HDFS 路径构造
├── clean/    ... CleanJob.java, CleanMapper.java, CleanReducer.java
├── aggregate/... AggregateJob.java, ...
├── profile/  ... ProfileJob.java, ...
└── recommend/... RecommendJob.java, ...
```

## 3. 操作步骤

### 3.1 父 POM（`jobs/pom.xml`）

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.companion</groupId>
  <artifactId>companion-parent</artifactId>
  <version>1.0.0-SNAPSHOT</version>
  <packaging>pom</packaging>

  <modules>
    <module>common</module>
    <module>clean</module>
    <module>aggregate</module>
    <module>profile</module>
    <module>recommend</module>
  </modules>

  <properties>
    <maven.compiler.release>17</maven.compiler.release>
    <hadoop.version>3.5.0</hadoop.version>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>

  <dependencies>
    <dependency>
      <groupId>org.apache.hadoop</groupId>
      <artifactId>hadoop-client</artifactId>
      <version>${hadoop.version}</version>
      <scope>provided</scope>
    </dependency>
    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <version>5.10.0</version>
      <scope>test</scope>
    </dependency>
  </dependencies>
</project>
```

> `hadoop-client` 设 `provided`：集群自带 Hadoop 依赖，不打进 jar，避免 jar 体积爆炸和版本冲突。

### 3.2 子模块 POM 模板（以 common 为例）

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>com.companion</groupId>
    <artifactId>companion-parent</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <relativePath>../pom.xml</relativePath>
  </parent>
  <artifactId>companion-common</artifactId>
</project>
```

其余模块把 `<artifactId>` 换成 `companion-clean` 等，并加入对 `companion-common` 的依赖。

### 3.3 公共类职责（先建空壳，STEP-11 填充）

| 类 | 职责 |
| --- | --- |
| `AppConfig` | 从 `conf/*.properties` 读参数；提供 `getInt/getDouble/get` 与默认值 |
| `EventParser` | 解析一行 JSON/TSV 事件，返回 `Event`；非法数据抛自定义异常 |
| `EventWritable` | 实现 `WritableComparable`，字段顺序 `readFields`/`write` 必须一致 |
| `Paths` | 按 `dt` 拼 `/companion/<stage>/dt=YYYY-MM-DD/`；统一输出路径构造 |

### 3.4 日志配置

在 `conf/log4j2.properties`（Hadoop 自带 log4j2）或各模块 `src/main/resources/log4j2.xml` 中定义：控制台 + 文件双输出，日志级别 INFO，文件写到 `$HADOOP_LOG_DIR`。

### 3.5 构建验证

```bash
cd jobs
mvn clean package -DskipTests
```

预期：每个模块 `target/` 下生成 jar，无编译错误。

### 3.6 交构建产物到集群

```bash
scp jobs/clean/target/companion-clean-1.0.0-SNAPSHOT.jar hadoop@master:/home/hadoop/jobs/
# 其余三个同理
```

## 4. 验收清单

- [ ] `mvn clean package` 成功，5 个模块均构建
- [ ] `hadoop-client` 为 provided 作用域
- [ ] 公共类已建且职责清晰
- [ ] 配置读取不硬编码路径与权重

## 5. 排查

| 症状 | 处理 |
| --- | --- |
| 依赖下载失败 | 检查 Maven 镜像源；代理环境下配 settings.xml |
| `release 17` 报错 | 确认本机 JDK ≥ 17 |
| 子模块找不到 parent | `relativePath` 写错，应为 `../pom.xml` |
| 运行时缺 Hadoop 类 | provided 作用域导致本地运行需 classpath；在集群上跑不受影响 |

## 6. 完成判定

工程可构建 → 进入 [STEP-10](./STEP-10-数据契约与生成器.md)。
