# 报告解读服务

Python 服务负责工具编排和生成回答，使用标准库，不直接连接数据库。Spring Boot 负责用户鉴权、数据访问、日志、免责声明和失败时的规则摘要。浏览器只请求 Java 接口。

## 启动与验证

在仓库根目录的第一个 PowerShell 终端启动 Python 3.12。

```powershell
python agent/server.py --port 8001
```

在第二个终端检查服务，然后从后端目录启动 Java。请先按[项目快速开始](../README.md#快速开始)准备数据库和凭据。

```powershell
Invoke-RestMethod http://127.0.0.1:8001/health
Set-Location backend
$env:AGENT_ENABLED = "true"
mvn spring-boot:run
```

Python 监听 `127.0.0.1`。端口占用时应检查已运行实例。健康检查只能验证进程可达。请再登录 Web，在记录详情发起一次查询，检查 `mode`、`degraded`、`trace` 与 `sources`。本人的调用记录可在 `/insight-logs` 查看。

### 后端进程的环境变量

| 名称 | 用途 |
|---|---|
| `AGENT_ENABLED` | 默认关闭。启用后才请求 Python 服务 |
| `AGENT_BASE_URL` | Python 地址，默认 `http://127.0.0.1:8001` |
| `AGENT_MODEL` | 问答模型，默认 `qwen-plus`。工具模式需支持工具调用 |
| `AGENT_API_KEY` | 问答密钥，未设时 Java 复用抽取密钥 |
| `AGENT_LLM_BASE_URL` | 兼容模型端点，与 Python 服务地址分开配置 |

请在启动 Java 前配置凭据，避免将密钥写进仓库、浏览器或截图。Java 会传递 `X-Llm-Key`、`X-Llm-Model` 和可选的 `X-Llm-Base`。端点未指定时，Python 依次读取自身的 `AGENT_LLM_BASE_URL`、`LLM_BASE_URL`，再使用内置的 DashScope 地址。工具查询使用 `X-User-Token` 和请求中的 `javaBase` 回调本机后端。请勿公开暴露内部服务。

## 请求如何流转

| 内部请求 | 行为 |
|---|---|
| `GET /health` | 进程健康检查 |
| `POST /agent/report-insight` | 默认 `agent` 模式，可带记录 ID、问题与上下文。未指定记录时在当前用户的记录范围内查询 |
| `POST /agent/summarize` | `simple` 模式使用 Java 为单条记录准备的证据包，一次生成，不调用工具 |
| `POST /agent/followup-note` | 为已有随访补充文案。提醒生成、到期日与优先级仍由 Java 规则计算 |

前端可向 `/api/insights/report` 请求完整 JSON，也可向 `/api/insights/report/stream` 发送 POST 获取 SSE。后者先报告查询步骤，再交付完整回答。Java 与 Python 之间在工具模式下使用 `stream=true` 和 NDJSON，每行是进度对象或包含 `ok` 的最终对象。两段传输格式不同，见[接口示例](../api.md#104-流式提问)。

`simple` 也需要 Python 和模型密钥。未启用服务、工具读取全部失败、调用超时或无法完成生成时，Java 可以返回 `degraded=true`、`mode=rule` 与原因。没有指定记录时无法生成单记录证据包。

## 工具与数据范围

| 工具 | 用途 |
|---|---|
| `find_indicator`、`get_reference_rules` | 查找指标与参考规则 |
| `overview`、`list_records` | 统计概览与最近记录 |
| `get_record`、`get_trend` | 读取报告详情和数值时间序列 |
| `suggest_departments`、`find_hospitals` | 查询科室匹配和医院白名单，不代办预约 |
| `search_knowledge` | 检索知识条目和来源位置 |
| `recall_memory` | 读取当前用户的表达偏好和自述事实 |
| `remember_memory` | 通过 `POST /api/memory` 写入偏好或自述事实，允许的类型为 `preference` 和 `fact` |

记录、趋势和规则工具只读。写入长期记忆不会修改检查结果，也不能用记忆代替检查证据。`list_records`、`get_record` 和 `get_trend` 会登记查过的记录，`sources` 将记录 ID 映射到日期，便于回看。知识出处单独存放在 `knowledge.hits`。来源列表不能保证每句话都已核实。

### 会话和回答边界

- Java 截取最近 8 条历史消息，每条最多 600 个字符。Web 会话按用户、记录范围在当前标签页隔离。新建会话可保留旧对话，删除会话不会清除服务端记忆或调用日志。
- 程序限制工具调用轮数，拦截相同参数的重复调用。无关问题、超出能力范围的请求与服务故障采用不同的返回字段，分别查看 `offTopic`、`outOfScope` 和 `degraded`。
- 记录中的比较符、缺失项和单位差异应回到原报告核对。请勿把模型输出当作诊断或治疗建议。

## 测试

在仓库根目录运行 `python -m unittest discover -s agent -p "test_*.py" -v`。真实模型回归与并发测试需要单独准备账号和测试数据，见[评测指南](../eval/README.md)。
