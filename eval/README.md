# 抽取与问答评测

以下命令均从仓库根目录执行。常规开发先运行[自动化测试](../README.md#验证改动)。这里的在线脚本会请求实际后端，可能上传文件、写日志、消耗模型额度。请使用独立测试环境和合成数据。

## 图片抽取

1. 启动后端并注册测试账号。在 `eval/samples/` 放入按编号命名的 JPG、JPEG 或 PNG。默认 `mock` 只能检查流程，评估识别质量需配置真实视觉模型。
2. 执行批量抽取。脚本依赖 `curl`，默认端口是 `8081`，下例显式指向项目默认的 `8080`。测试账号参数请在本机设置。`--only` 可按编号分批，`--double-read` 可开启精读。
3. 首次标注时从原始输出生成 CSV 草稿。若已有人工标注，跳过生成草稿这一步，以免覆盖。
4. 逐行对照原图校正 `name`、`value`、`unit`、`refMin`、`refMax`。保留原始名称、比较符和原单位，补上漏行，删掉分组标题，缺失边界留空。
5. 用同一套人工标注比较不同版本。每次指定新的 `raw` 输出目录，核对失败样本是否缺失。

```powershell
python eval/extract_all.py --base http://localhost:8080 --user $env:SP_EVAL_USER --password $env:SP_EVAL_PASSWORD --out raw3 --only 01,02
python eval/make_draft.py --raw raw3 --out labels
# 暂停并校正 eval/labels 下的 CSV，完成后再运行下一行
python eval/run_eval.py --raw raw3 --labels labels --only 01,02
```

**批量脚本先上传图片，再调用 `/api/parse/report`。** 图片会留在测试后端。Web 默认调用的 `/api/parse/report-image` 不创建上传记录。请同时管理服务端测试文件和本地结果。原图、标注、`raw*/`、`report.md` 等通过 [.gitignore](.gitignore) 排除，切勿提交。

### 如何读抽取报告

结果写入 `eval/report.md`。召回率以标注行数为分母，数值准确率和归一化率以已匹配行数为分母，单位准确率只计已匹配且有单位标注的行。数值比较采用 0.5% 相对容差和最小绝对容差。误报表示抽取结果里没有对应标注的行。复核时还应检查小数位、带比较符的文本、单侧区间和单位换算。历史统计见[实验记录](../docs/BENCHMARKS.md)。

## 问答对照与回归

先[开启 Agent](../agent/README.md)并确认回答没有降级。下列脚本使用不同的账号与数据假设。`schema.sql` 不会创建演示用户，[演示 SQL](../db/demo_trend_data.sql) 也不会自动满足各题的记录 ID 和数值要求。未准备对应样例时，结果无法与历史基线直接比较。

| 入口 | 准备与输出 |
|---|---|
| [30 题模式对照](run_agent_eval.py) | 传入 `--base http://localhost:8080`、`--user`、`--password`。先核实题目中指定的记录 ID 和预期数值。默认比较 `simple` 与 `agent`，写入 `eval/agent_eval.json` |
| [35 题回归](../agent/eval/run_eval.py) | 使用脚本内置的本地演示账号。设 `$env:SP_BASE = "http://localhost:8080"` 后运行 `python agent/eval/run_eval.py --delay 7 --out local-report.md`。结果写至 `agent/eval/local-report.md`，不要提交。默认输出会覆盖[历史报告](../agent/eval/report.md) |
| [并发测试](../agent/eval/load_test.py) | 仅限自有隔离环境。该脚本固定请求本机 `8081` 和内置演示账号，不读取 `SP_BASE`。核实端口和测试预算后运行 `python agent/eval/load_test.py --concurrency 2 --total 4` |

[回归题集](../agent/eval/cases.json)按题目分别检查能力分级、工具命中、知识来源和越界拦截。统计延迟时应区分工具耗时与端到端时间。HTTP 429 请按 `Retry-After` 等待，同时记录限流、服务错误和规则降级次数。
