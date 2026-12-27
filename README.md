# SuperPatient

[![CI](https://github.com/Breuky/SuperPatient/actions/workflows/ci.yml/badge.svg)](https://github.com/Breuky/SuperPatient/actions/workflows/ci.yml)

SuperPatient 用于整理个人检查记录。可以手工录入，也可以从一组报告照片提取候选值，逐项校对后保存。选两次检查可以看出哪些指标发生变化，打开趋势图可以回看每次检查采用的参考区间。

[三分钟演示](docs/DEMO.md) · [接口文档](api.md) · [Agent 配置](agent/README.md) · [评测方法](eval/README.md) · [历史评测](docs/BENCHMARKS.md)

> 适合使用合成数据做本地开发和演示。异常标记只说明数值与已知区间的关系，提醒和 AI 摘要均不能代替医生判断。请勿将真实报告、访问凭据、数据库备份或解读日志提交到仓库。

## 快速开始

使用 JDK 21、Maven 3.9+、MySQL 8 和 Node.js 20。Java 后端使用 Spring Boot、MyBatis 和 JWT，Web 端使用 Vue 3、Element Plus、ECharts 和 Vite。Python 3.12 仅在启动 Agent 或运行相关测试时需要。

### 1. 初始化独立的开发数据库

**[schema.sql](schema.sql) 会删除并重建 `super_patient` 中的项目表。已有数据的环境请先备份并逐项核对 [db](db) 中的变更脚本，切勿直接重新初始化。** 新库包含公共分类、指标、参考规则、医院与知识条目。需要自行注册账号。

在仓库根目录运行 `mysql -u root -p --default-character-set=utf8mb4`，进入 MySQL 客户端后执行以下语句。

```sql
SOURCE schema.sql
```

[演示 SQL](db/demo_trend_data.sql) 只插入记录和指标值，写死了用户 ID 1 和记录 ID，且会暂时关闭外键检查。新库的首个注册用户未必是 ID 1。请优先按[演示步骤](docs/DEMO.md)手工录入两条记录，避免把样例关联到错误账号。

### 2. 启动后端

以下命令使用 PowerShell，各终端都从仓库根目录开始。在第一个终端准备配置。

```powershell
Set-Location backend
if (-not (Test-Path ./application-local.yml)) {
    Copy-Item ./application-local.yml.example ./application-local.yml
}
```

在 `backend/application-local.yml` 填入开发库的用户名与密码。后端从工作目录读取该文件，所以请在同一终端、同一目录继续运行。

```powershell
mvn spring-boot:run
```

后端默认监听 `8080`。也可以通过 `DB_USERNAME`、`DB_PASSWORD` 配置数据库凭据。请保留本地配置的忽略规则，在共享环境中设置独立的 `JWT_SECRET`，不要沿用开发默认值。

### 3. 启动 Web 端

```powershell
Set-Location frontend/Web
npm ci
npm run dev
```

在第二个终端启动后打开 [http://localhost:3000](http://localhost:3000)，注册并登录。如果后端使用其他端口，启动 Vite 前请将 `VITE_API_TARGET` 设置为相应的后端地址。登录后可直接手工录入并查看趋势，无需模型密钥。

### 4. 按需开启模型

| 目标 | 在后端启动前配置 | 如何验证 |
|---|---|---|
| 练习校对流程 | 默认 `LLM_PROVIDER=mock` | 返回固定候选，不能用来判断照片识别质量 |
| 识别真实图片内容 | `LLM_PROVIDER=qwen` 或 `openai`，配置 `LLM_API_KEY`、`LLM_MODEL` 和 `LLM_BASE_URL` | 选择支持图像输入的兼容端点，核对响应中的 `engine` 与候选值 |
| 通过工具查询历史 | 按 [Agent 指南](agent/README.md)启动 Python 并设置 `AGENT_ENABLED=true`、模型和凭据 | 检查回答中的 `mode`、`degraded`、`trace` 与 `sources` |

抽取密钥也可从 `DASHSCOPE_API_KEY` 读取。抽取和问答可以分别启用。关闭 Agent 或调用失败时，Java 可返回规则摘要。真实模型可能接收图片、问题、相关记录和对话上下文，启用前请核实服务端点和数据授权。默认不保留原图仅描述本应用的保存行为。

## 从报告到趋势

| 操作 | 校对要点 |
|---|---|
| 录入 | 先选分类。同一次检查最多选 6 张照片，前端逐张识别。识别出的日期互相冲突时分开录入，未识别出的日期需手工确认。重复指标只保留一行。 |
| 保存 | 勾选「保留新增照片」才会在保存时上传新图。详情按顺序展示，列表只用首图。旧版单图地址仍可读取，多图沿用 `exam_record.image_url`，无需为此加列。 |
| 比较 | 在首页跨页选两条记录。按时间先后、指标 ID 对齐，分别展示新增项和缺失项。仅对同单位、两次都有精确数值的项计算差值。 |
| 看趋势 | 主图之外最多添加三项。每张图保留独立的日期、单位和参考区间。 |
| 随访 | 首次读取核对历史数据，之后在记录变更时更新涉及的指标。规则说明先展示，可选的模型文案在后台生成。 |
| 导出 | 详情页可下载 Excel 工作簿，或通过浏览器打印并另存为 PDF。打印版不含原图和 AI 对话。导出文件包含个人数据，请妥善保管。 |

### 为什么两次检查的区间可能不同

- 先使用报告自身的参考上下限。缺少报告区间时，按检查当日年龄和性别匹配规则，再回退到指标默认区间。报告与规则区间保存快照，默认区间不冻结。只有一侧界限时只判断这一侧。
- 抽取时按支持的单位关系换算。例如 `13.2 g/dL` 可换为 `132 g/L`，报告自带的数值边界也随之换算。规则与指标默认区间已使用目标单位。无法换算时需要人工核对。
- `<0.04` 等带比较符的结果保留为文本，不把界限当作测量值画入趋势。没有异常标记也可能是缺少可比较的数值或区间。
- 保存时校验归属、分类、启用状态、重复项和数值格式。已有历史数据的私有指标不能改分类、单位或值类型。可停用旧指标并另建指标，保留原来的数值历史。

## 追问和查证

在记录详情提问时选定一份报告，在全局助手中可跨记录查询。流式接口按步骤显示进度，最终一次返回结构化答案。记录来源链接用于回看查过的报告，知识条目另列出处。可在 `/insight-logs` 查看本人的调用轨迹与统计。

会话按用户和记录范围保存在当前标签页，可新建、切换和删除。退出登录会清理本地会话。服务端调用日志与长期记忆单独管理，删除会话不会一并删除这些数据。更多细节见 [Agent 指南](agent/README.md)。

### 请求限制

限流默认开启。Redis 可用时共享滑动窗口，连接异常时可退回单实例计数。每张照片发起一次识别请求，两种识别接口共用每用户每分钟 3 次、每天 20 次的额度。选择 6 张并不保证能在一分钟内全部识别。若 HTTP 429 指定等待 1 到 60 秒，Web 会保留已识别的页，等待后只重试当前页一次。离开表单可取消等待。其它情况请查看错误提示，详见[接口限流](api.md#限流)。

## 验证改动

[GitHub Actions](.github/workflows/ci.yml) 在面向 `main` 的拉取请求和推送到 `main` 后执行四项检查。各命令在表中指定的目录运行。

| 检查 | 目录 | 命令 |
|---|---|---|
| Java 单元测试与应用上下文 | `backend` | `mvn -B test` |
| MySQL 记录与随访集成测试 | `backend` | `mvn -B -Dtest=RecordMysqlTest test` |
| Web 回归与生产构建 | `frontend/Web` | 依次执行 `npm ci`、`npm test`、`npm run build` |
| Agent 单元测试 | 仓库根目录 | `python -m unittest discover -s agent -p "test_*.py" -v` |

`RecordMysqlTest` 默认跳过。单独运行时请在独立的本机 MySQL 8 测试实例中初始化 `schema.sql`，在运行 Maven 的终端设置 `SP_TEST_PORT` 与 `SP_TEST_PASSWORD`。CI 使用临时实例。上述检查不衡量真实模型的识别准确率，相关实验见[历史评测](docs/BENCHMARKS.md)。

## 界面示例

以下是早期界面截图。新版多图校对、对比、移动端布局和导出步骤见[演示说明](docs/DEMO.md)与[截图清单](docs/screenshots/README.md)。

| 我的记录 | 新增检查 |
|---|---|
| ![记录列表](docs/screenshots/01-records.png) | ![新增检查表单](docs/screenshots/02-form.png) |
| **候选校对** | **指标趋势** |
| ![候选校对](docs/screenshots/03-review.png) | ![趋势图](docs/screenshots/04-trend.png) |
| **记录追问** | **调用轨迹** |
| ![报告问答](docs/screenshots/05-agent.png) | ![Agent 调试](docs/screenshots/06-debug.png) |
