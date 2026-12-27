# SuperPatient API 文档

> **Base URL**：`http://localhost:8080`
> **认证**：除登录、注册外，所有接口都需要请求头 `token: <JWT>`
> 普通请求与响应使用 `application/json`。文件上传与直接识别使用 `multipart/form-data`。文件读取及 Excel 下载返回二进制数据，流式问答使用 `text/event-stream`。

## 统一响应

```json
{ "code": 1, "msg": "success", "data": {} }
```

| code | 含义 |
|------|------|
| 1 | 成功 |
| 0 | 业务失败，`msg` 可直接展示给用户 |

分页响应的 `data` 为 `{ "total": 50, "rows": [...] }`。

鉴权失败返回 HTTP 401。业务错误通常返回 `code=0`，文件读取、工作簿下载与流式请求还需检查 HTTP 状态和响应类型。示例 ID 与数值仅演示格式，请使用当前账号实际可访问的资源。

---

## 一、认证

### 1.1 登录

`POST /api/auth/login`

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| username | String | 是 | 用户名 |
| password | String | 是 | 明文密码，服务端 BCrypt 校验 |

```json
{ "username": "demo", "password": "demo1234" }
```

> 用户名不存在与密码错误统一返回 `用户名或密码错误`，不暴露账号是否存在。

### 1.2 注册

`POST /api/auth/register`

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| username | String | 是 | 3-32 位，字母/数字/下划线/中文 |
| password | String | 是 | 至少 6 位 |
| nickname | String | 否 | 不填则与用户名相同 |
| gender | Integer | 是 | 0=女 1=男，用于匹配参考区间 |

注册成功直接返回 Token：

```json
{
  "code": 1,
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9...",
    "expireIn": 43200,
    "userInfo": {
      "id": 1, "username": "demo", "nickname": "示例用户",
      "gender": 1, "genderText": "男",
      "birthDate": "1985-06-12", "age": 41,
      "avatarUrl": null, "phone": null, "notes": null
    }
  },
  "msg": "success"
}
```

### 1.3 获取个人信息

`GET /api/auth/profile`

返回结构同上面的 `userInfo`。`gender` / `birthDate` 用于参考区间匹配，缺少某项时跳过依赖该信息的规则。

### 1.4 更新个人信息

`PUT /api/auth/profile`

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| nickname | String | 否 | 昵称 |
| avatarUrl | String | 否 | 头像地址 |
| phone | String | 否 | 手机号 |
| gender | Integer | 否 | 0=女 1=男 |
| birthDate | String | 否 | `yyyy-MM-dd` |
| notes | String | 否 | 既往病史、过敏史等 |

> 全量覆盖：未传的字段会被置空，前端应始终提交完整表单。

### 1.5 登出

`POST /api/auth/logout`

JWT 无状态，服务端不维护会话，此接口仅用于前端统一调用；实际登出是删除本地 Token。

### 1.6 统计信息

`GET /api/auth/statistics`

```json
{ "code": 1, "data": { "recordCount": 12, "indicatorCount": 9 }, "msg": "success" }
```

### 1.7 全部记录概览

`GET /api/statistics/overview`

返回本人的 `totalRecords`、`firstDate`、`lastDate`、`totalValues`、`abnormalValues`、分类计数 `categories` 和异常频次靠前的指标 `topAbnormal`。

---

## 二、检查分类

### 2.1 分类列表（含指标）

`GET /api/categories`

```json
{
  "code": 1,
  "data": [
    {
      "id": 1, "name": "抽血", "icon": "blood", "sortOrder": 1,
      "indicators": [
        { "id": 1, "name": "血红蛋白", "unit": "g/L", "valueType": "number",
          "normalMin": 120, "normalMax": 160 }
      ]
    }
  ],
  "msg": "success"
}
```

### 2.2 新增 / 更新 / 删除

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/categories` | 新增分类（`name`、`icon`、`sortOrder`） |
| PUT | `/api/categories/{id}` | 更新分类 |
| DELETE | `/api/categories/{id}` | 删除分类（级联删除其下指标） |

---

## 三、指标

### 3.1 指标列表

`GET /api/indicators?categoryId={id}`

`categoryId` 可选，不传返回全部启用指标。**只返回当前用户可见的指标**：公共指标（`ownerId = 0`）加上自己的私有指标。

返回每项的 `id / categoryId / ownerId / name / aliases / unit / valueType / normalMin / normalMax / sortOrder / status`。

> `ownerId = 0` 表示系统公共指标，其他值表示该指标只对创建者可见。别名（`aliases`）用于抽取归一，逗号分隔，可在指标表单里直接编辑。
>
> 维护类接口会校验归属：别人的私有指标一律返回「指标不存在或无权修改」。

### 3.2 新增 / 更新 / 启停 / 删除

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/indicators` | 新增指标，**归属当前登录用户**（私有） |
| PUT | `/api/indicators/{id}` | 更新指标，仅限自己的 |
| PUT | `/api/indicators/{id}/status` | 启用/禁用，body：`{ "status": 0 }`，仅限自己的 |
| DELETE | `/api/indicators/{id}` | 物理删除，仅限自己的且无历史数据 |

公共指标（`ownerId = 0`）由系统维护，以上四个接口对它的写入一律返回「指标不存在或无权修改」。
同分类下不允许重名：新建或改名时与公共库或自己的指标撞名，返回「该分类下已有同名指标」。

已有历史值的私有指标不能更改分类、单位或值类型。停用后不能再用该指标写入新值，已有数值趋势仍可查看。启停时同步刷新相关随访。

---

## 四、参考区间规则

参考规则按检查日期计算年龄。详情或趋势中已有快照时以快照为准，新写入数值按如下顺序选取区间。

```
报告自带区间或显式提供的非默认快照
        ↓ 没有
性别/年龄规则命中（reference_range）
        ↓ 没有
指标默认值（exam_indicator.normal_*）
```

### 4.1 查询某指标的规则

`GET /api/indicators/{indicatorId}/reference-ranges`

```json
{
  "code": 1,
  "data": [
    { "id": 1, "indicatorId": 1, "gender": 1, "ageMin": 18, "ageMax": null,
      "refMin": 130, "refMax": 175, "refText": "130-175",
      "source": "成人男性参考区间", "priority": 10 },
    { "id": 3, "indicatorId": 1, "gender": null, "ageMin": 0, "ageMax": 17,
      "refMin": 110, "refMax": 160, "refText": "110-160",
      "source": "儿童参考区间", "priority": 10 }
  ],
  "msg": "success"
}
```

### 4.2 新增 / 更新 / 删除

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/reference-ranges` | 新增规则 |
| PUT | `/api/reference-ranges/{id}` | 全量更新 |
| DELETE | `/api/reference-ranges/{id}` | 删除规则 |

请求体：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| indicatorId | Integer | 是 | 指标 ID（仅新增时） |
| gender | Integer | 否 | null=不限，0=女，1=男 |
| ageMin / ageMax | Integer | 否 | 年龄区间，含端点，null 表示不限 |
| refMin / refMax | BigDecimal | 否 | 至少填一个 |
| refText | String | 否 | 区间原文 |
| source | String | 否 | 来源说明 |
| priority | Integer | 否 | 越大越优先，默认 0 |

**匹配规则**：性别与年龄需同时命中；按 `priority` 加权评分，限定性别加 100 分，限定任一年龄边界加 50 分，取最高分。用户未填出生日期时，限定年龄的规则会被跳过。

---

## 四之二、关注指标

用户把自己长期关心的指标标星，录入页默认展开、趋势页可一键过滤。

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/focus-indicators` | 我关注的指标（返回指标详情数组） |
| POST | `/api/focus-indicators/{indicatorId}` | 关注（幂等，重复调用不报错） |
| DELETE | `/api/focus-indicators/{indicatorId}` | 取消关注 |

---

## 五、检查记录

记录直接挂在用户上，无需传 `userId`，服务端从 Token 取。

### 5.1 我的检查记录列表

`GET /api/records`

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| categoryId | Integer | 否 | 按分类筛选 |
| startDate | String | 否 | `yyyy-MM-dd` |
| endDate | String | 否 | `yyyy-MM-dd`，含截止日全天，查询上界为次日零点之前 |
| page | Integer | 否 | 默认 1 |
| pageSize | Integer | 否 | 默认 20 |

```json
{
  "code": 1,
  "data": {
    "total": 4,
    "rows": [
      { "id": 10, "categoryId": 1, "categoryName": "抽血",
        "examDate": "2026-08-01T09:00:00", "hospital": "市第一人民医院",
        "doctor": "王医生", "imageUrl": "/api/files/3",
        "totalIndicators": 2, "abnormalCount": 1 }
    ]
  },
  "msg": "success"
}
```

`imageUrl` 表示首图。前端跨页选中两条记录后读取各自详情，用 `indicatorId` 对齐并按检查时间比较。缺项或单位不同不计算差值。

### 5.2 检查记录详情

`GET /api/records/{id}`

```json
{
  "code": 1,
  "data": {
    "id": 10, "userId": 1, "categoryId": 1, "categoryName": "抽血",
    "examDate": "2026-08-01T09:00", "hospital": "市第一人民医院",
    "doctor": "王医生", "notes": null, "imageUrl": "/api/files/3",
    "imageUrls": ["/api/files/3", "/api/files/4"],
    "values": [
      {
        "id": 41, "indicatorId": 1, "indicatorName": "血红蛋白",
        "unit": "g/L", "valueType": "number",
        "valueDecimal": 128.0, "valueText": null,
        "normalMin": 130.0, "normalMax": 175.0,
        "refMin": 130.0, "refMax": 175.0, "refText": null,
        "refSource": "rule", "rawName": null, "rawUnit": null,
        "isAbnormal": 2, "abnormalText": "偏低"
      }
    ]
  },
  "msg": "success"
}
```

`imageUrls` 按保存顺序返回，旧版 `imageUrl` 保留首图。以下字段属于 `values` 中的每一项。

| 字段 | 说明 |
|------|------|
| normalMin / normalMax | **生效**的参考区间 |
| refMin / refMax / refText | 报告或规则的数值快照以及区间原文。默认值不冻结，原文可为空 |
| refSource | `report` 表示报告，`rule` 或具体来源名表示规则，`default` 表示指标默认值 |
| rawName / rawUnit | 抽取得到的报告原文，用于回溯 |
| isAbnormal | 1 偏高，2 偏低，0 未标记。文本值或无可用边界时也可能为 0，不能据此推断正常 |

### 5.3 新增检查记录

`POST /api/records`

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| categoryId | Integer | 是 | 检查分类 |
| examDate | String | 是 | 本地日期时间，如 `2026-03-28T09:30`，日期不能晚于今天 |
| hospital | String | 否 | 检查医院 |
| doctor | String | 否 | 开单/主治医生 |
| notes | String | 否 | 备注 |
| imageUrls | String[] | 否 | 最多 6 个本人上传的 `/api/files/{id}` 路径，顺序保留，优先于单图字段 |
| imageUrl | String | 否 | 兼容单图，`imageUrls` 未提供时使用 |
| values | Array | 否 | 指标值列表，省略或空数组时不写入指标值 |

`values` 每项：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| indicatorId | Integer | 是 | 指标 ID |
| valueDecimal | BigDecimal | 否 | 数值型 |
| valueText | String | 否 | 文本型 |
| refMin / refMax | BigDecimal | 否 | 目标单位下的区间，可只提供一侧。下限不得大于上限 |
| refSource | String | 否 | 有数值边界且未标来源时按 `report` 处理，`default` 不冻结边界 |
| refText | String | 否 | 区间原文 |
| rawName / rawUnit | String | 否 | 报告原文（抽取溯源） |

每项必须且只能提供一个 `valueDecimal` 或非空白 `valueText`，零是有效数值。`<0.04` 等限定结果用 `valueText` 保存。指标须存在、启用、本人可用且属于记录分类，同一次检查不得重复。数值按指标目标单位提交，`rawUnit` 只用于溯源与兼容性检查，保存接口不会再做数值换算。任一项校验失败会回滚整条记录。

```json
{
  "categoryId": 1,
  "examDate": "2026-08-01T09:00:00",
  "hospital": "市第一人民医院",
  "imageUrls": ["/api/files/3", "/api/files/4"],
  "values": [
    { "indicatorId": 1, "valueDecimal": 132, "rawName": "HGB", "rawUnit": "g/dL" },
    { "indicatorId": 18, "valueText": "<0.04" }
  ]
}
```

响应返回 `id`、`abnormalCount` 与每项判定结果。

> 若只提供一侧报告边界，仅用该侧判断。若两侧都未提供，或来源为 `default`，则按检查当天适用的规则、指标默认值依次回退。校对后发送新值时，请清空由抽取预览推算的非报告边界，以便服务端按最终检查日选取规则。

### 5.4 更新检查记录

`PUT /api/records/{id}`

分类不能更改。以下两组字段分别处理。

| 提交内容 | 保存行为 |
|---|---|
| 省略 `values` 或传 `null` | 保留原指标值和快照。仅改检查日期不会重写这些值 |
| `values: []` | 清空全部指标值 |
| 非空 `values` | 全量替换，需一并提交要保留的项 |
| 两个图片字段均省略或为 `null` | 保留已有照片引用 |
| `imageUrls: []` | 清空引用，不删除已上传文件 |
| 非空 `imageUrls` 或兼容的 `imageUrl` | 按提交顺序替换，需包含仍要保留的旧图 |

### 5.5 删除检查记录

`DELETE /api/records/{id}`

级联删除记录下的指标值，并更新受影响指标的随访。

### 5.6 导出工作簿

`GET /api/records/{id}/workbook`

请求携带 `token`。成功后按 `Content-Disposition` 下载 XLSX 二进制内容，类型为 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`。记录不存在返回 HTTP 404。客户端应先判断响应类型，避免将业务错误当成工作簿。PDF 由浏览器打印功能生成。

---

## 六、趋势

### 6.1 指标趋势

`GET /api/trends?indicatorId={id}`

可选 `startDate` 和 `endDate`，均为 `yyyy-MM-dd`，包含截止日全天。一次查询一个指标，只返回数值点。前端多图分别请求，不按数组下标对齐不同指标。

```json
{
  "code": 1,
  "data": {
    "indicator": { "id": 2, "name": "白细胞计数", "unit": "10^9/L",
                   "normalMin": 4.0, "normalMax": 10.0 },
    "points": [
      { "recordId": 4, "examDate": "2025-09-15", "value": 6.8,
          "isAbnormal": 0, "refMin": 4.0, "refMax": 10.0, "refText": "4.0-10.0", "refSource": "report" },
      { "recordId": 5, "examDate": "2025-10-20", "value": 5.4,
          "isAbnormal": 0, "refMin": 3.5, "refMax": 9.5, "refText": "3.5-9.5", "refSource": "report" }
    ]
  },
  "msg": "success"
}
```

> `points[].refMin/refMax` 是该点生效的区间，`refSource` 标记来源。优先采用快照，缺失时按当次检查日匹配规则，再使用指标默认值。只有一侧的边界不会用另一来源补全。

### 6.2 可查趋势的指标

`GET /api/trendable-indicators`

返回当前用户有数值记录的指标，含 `indicatorId / indicatorName / unit / categoryId / recordCount`。

---

## 七、文件

### 7.1 上传报告照片

`POST /api/files/upload`（`multipart/form-data`）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| file | File | 是 | jpg / png，最大 10MB |
| type | String | 否 | `report`（默认）/ `avatar` |

```json
{ "code": 1, "data": { "url": "/api/files/12", "fileName": "report_20260801_a1b2c3d4.png", "fileSize": 1024000 }, "msg": "success" }
```

### 7.2 读取报告照片

`GET /api/files/{id}`

- 仅上传者本人可读
- 鉴权支持 `token` 请求头或 `?token=xxx`（`<img>` 无法带请求头）
- 非本人或不存在返回 **404**，不泄露文件是否存在

---

## 八、化验单抽取

### 8.1 识别已上传的单张图片

`POST /api/parse/report`

把图片交给多模态模型抽取指标，**只返回候选值，不落库**。前端在校对页确认后再调 `POST /api/records`。

```json
{ "imageUrl": "/api/files/12", "categoryId": 1, "doubleRead": false }
```

`doubleRead=true` 启用精读。系统对同一图片识别两次，比较候选并对可仲裁的冲突尝试再次读取。比较符限定的文本结果不能用单个数字覆盖。省略时使用 `DOUBLE_READ` 配置，默认关闭。

冲突行在候选里多一个 `conflict` 字段：

```json
{ "conflict": {
  "first": 34, "second": 340, "resolved": 340,
  "reason": "参考区间 316-354，34 少一位",
  "agreement": false, "missingInOneRead": false
} }
```

`resolved` 为空表示没有确定的仲裁数值，需回到原图核对。下例为抽取接口响应。

```json
{
  "code": 1,
  "data": {
    "categoryId": 1,
    "examDate": "2026-03-28",
    "hospital": "市第一人民医院",
    "engine": "mock",
    "candidates": [
      {
        "rawName": "WBC", "indicatorId": 2, "indicatorName": "白细胞计数",
        "unit": "10^9/L", "rawUnit": "10^9/L",
        "valueDecimal": 3.2, "valueText": null,
        "refMin": 4.0, "refMax": 10.0, "refText": "4.0-10.0", "refSource": "report",
        "isAbnormal": 2, "matchType": "alias", "confidence": 0.95, "warning": null
      }
    ],
    "unmatched": [
      { "rawName": "嗜酸性粒细胞百分比", "rawValue": "2.1", "rawUnit": "%", "refText": "0.4-8.0" }
    ]
  },
  "msg": "success"
}
```

| 字段 | 说明 |
|------|------|
| matchType | `exact` 规范名精确 / `alias` 别名 / `contains` 包含匹配 |
| confidence | 匹配置信度，前端可弱化低置信项 |
| unmatched | 指标库里没有的项，需用户手动指定或丢弃 |
| warning | 单位换算、数值超出合理范围等提示 |

`app.llm.provider` 支持 `mock`（默认固定样本）、`qwen` 和 `openai`。真实模型必须支持图像输入。抽取会按支持的单位关系换算数值和报告区间，规则与指标默认边界已经使用目标单位。请检查 `warning`、`rawUnit`、`valueText` 和 `refSource` 后再保存。

---

### 8.2 直接识别单张图片

`POST /api/parse/report-image`（multipart/form-data）

| 字段 | 说明 |
|---|---|
| file | jpg/png，≤10MB |
| categoryId | 检查分类 |
| doubleRead | 可选，true 走精读 |

此接口不创建 `upload_file` 记录或持久保存报告原图，响应结构与 `/api/parse/report` 一致。Web 每次最多选 6 张，逐张调用本接口，再合并校对。识别出的检查日期不一致时需分开录入，每个指标只能选一行。选择保留新增照片时，点击保存才逐张调用 `/api/files/upload` 并将路径写入 `imageUrls`。两种识别入口共享限流，每张图单独请求。若 HTTP 429 携带 1 到 60 秒的整数 `Retry-After`，Web 等待后只重试当前页一次。离开表单会取消等待和在途请求，网络超时不自动重试。

## 九、随访提醒

服务端依据用户的历史间隔生成待办。模型可在后台补充 `note`，不参与到期日或优先级计算。

规则（全部确定性）：

1. 最新结果有异常标记且存在有效历史间隔时产生提醒，无需等到到期。
2. 最多取最近 6 次记录，相邻日期的正间隔参与中位数计算。同日间隔为零，不参与计算。
3. 连续 2 次异常 → 间隔减半，标记高优先级
4. 指标有了更新的检查、或最新结果恢复正常 → 旧待办自动关闭

`overdueDays > 0` 表示已超过建议日期；`< 0` 表示还剩多少天（界面显示「还有 N 天」）。

### 9.1 待复查列表

`GET /api/follow-ups`

每个服务实例首次读取该用户时核对历史记录，之后在记录新增、修改、删除或指标启停时更新受影响项。列表返回 `pending` 项，按优先级、到期日排序。`note` 可能暂时为空，界面可先展示 `reason`。

```json
{
  "code": 1,
  "data": [
    {
      "id": 12,
      "indicatorId": 2,
      "indicatorName": "白细胞计数",
      "unit": "10^9/L",
      "lastExamDate": "2026-06-01",
      "intervalDays": 33,
      "dueDate": "2026-07-04",
      "overdueDays": 113,
      "priority": 0,
      "reason": "近 3 次里有 1 次偏高；你既往的复查间隔中位是 33 天",
      "status": "pending"
    }
  ]
}
```

`overdueDays` 为负数表示还没到期。

### 9.2 标记完成 / 忽略

`PUT /api/follow-ups/{id}`

```json
{ "status": "dismissed" }
```

`done` 表示完成，`dismissed` 表示忽略，`pending` 可恢复待办。后续检查会触发重新核对。

---

## 十、报告解读（Agent）

记录详情与全局助手共用解读接口。Java 负责鉴权、数据范围、日志、免责声明和降级。Python 可查询记录、趋势、规则和知识条目，也可通过专用工具读写用户记忆。完整工具列表见 [Agent 指南](agent/README.md)。

### 10.1 提问

`POST /api/insights/report`

```json
{
  "recordId": 1,
  "question": "那最近一次检查是什么时候？",
  "mode": "agent",
  "history": [
    { "role": "user", "content": "这次有哪几项超出参考区间？" },
    { "role": "assistant", "content": "本次检查中，空腹血糖和总胆固醇两项超出参考区间。" }
  ]
}
```

| 字段 | 说明 |
|---|---|
| `mode` | `agent` 默认使用工具。`simple` 对单条记录的证据包做一次生成，也依赖模型服务 |
| `history` | 取最近 8 条消息，每条截取前 600 个字符。使用 `user` 或 `assistant` 角色，省略表示不带对话上下文 |
| `recordId` | 可选。带上是「针对这一次检查」（记录详情页）；不传则范围是当前用户全部记录（侧栏 AI 助手） |

响应：

```json
{
  "code": 1,
  "data": {
    "mode": "agent",
    "summary": "最近一次检查是2026年06月15日，在市第一人民医院做的CT检查。",
    "highlights": [{ "indicator": "CT", "text": "…", "basis": "list_records" }],
    "warnings": [],
    "offTopic": false,
    "suggestions": [],
    "capability": "L1",
    "outOfScope": false,
    "scopeNote": "",
    "sources": { "45": "2026-06-15" },
    "turns": 2,
    "trace": [{ "tool": "list_records", "args": { "limit": 10 }, "ms": 14, "ok": true }],
    "usage": { "total_tokens": 2103 },
    "degraded": false,
    "disclaimer": "以上内容仅是本系统对历史数据的描述，不构成医疗建议；如有疑问请咨询医生。"
  }
}
```

`offTopic=true` 表示问题与检查数据无关（天气、写诗、编程等），此时不调用模型、不返回数值，`suggestions` 给出可点的示例问题。

`outOfScope=true` 表示用户问的是病因、危害、要不要治疗这类医学判断，此时只返回与问题相关的事实数据，`scopeNote` 说明系统能提供什么。

`capability` 是规则层在调用模型之前给出的能力上限，模型只能在上限内作答：

| 取值 | 含义 | 系统行为 |
|---|---|---|
| `L0` | 数据查询（数值、次数、时间） | 只报事实，不解释 |
| `L1` | 数据解释（与区间比、与过去比） | 描述数据与变化，不下结论 |
| `L2` | 医学判断（病因、危害、用药、复查） | 强制 `outOfScope=true`，正文替换为范围说明 |
| `L3` | 服务代办（挂号、预约、问诊） | 不调模型，直接返回可看的引导与示例问题 |
| `OFF_TOPIC` | 与检查数据无关 | 不调模型，返回示例问题 |

`degraded=true` 表示已降级为规则摘要，`mode` 会是 `rule`，`warnings[0]` 给出原因。`disclaimer` 由服务端拼接，不接受模型生成。

### 10.2 调用留痕

`GET /api/insights/logs?limit=50`

返回本人最近的调用：`mode / question / category / turns / toolCalls / tokens / elapsedMs / degraded / summary / traceJson`。

### 10.3 按题型统计

`GET /api/insights/stats`

按题型（异常概览、趋势对比、跨记录、单指标取值、总体概括、越界提问）聚合条数、平均轮数、平均工具次数、平均 token、平均耗时与降级次数。

### 10.4 流式提问

`POST /api/insights/report/stream`

请求体与 10.1 相同。使用支持 POST 的流式客户端，例如 `fetch`。携带 `token`、`Content-Type: application/json` 和 `Accept: text/event-stream`。先检查 HTTP 状态，401 或 429 可能在流建立前返回。

成功建立后按 SSE 空行分隔事件，将每个 `data` 的内容按 JSON 解析。`progress` 给出步骤文案，`result` 直接给出 10.1 的 `data` 对象，不含外层 `code`。下例省略部分结果字段。

```text
event: progress
data: "正在核对检查范围"

event: result
data: {"mode":"agent","summary":"已读取最近一次检查。","sources":{"45":"2026-06-15"},"degraded":false}

```

若流内失败，`error` 事件携带 JSON 字符串。客户端收到 `result` 或 `error` 即可结束等待。规则降级仍可返回 `result`，检查 `degraded` 与 `warnings`。流中传输查询进度和最终回答，不逐字输出。

`sources` 的键为记录 ID 字符串，值为日期或日期时间，可用 `/records/45` 之类的前端路由回看原记录。该集合记录查过的报告，不表示每句话都有独立引用。知识出处见 `knowledge.hits`。

---

## 限流

超出限额时返回 **HTTP 429**，并带 `Retry-After`（秒）：

```json
{ "code": 0, "msg": "操作过于频繁，请 60 秒后再试" }
```

| 接口 | 维度 | 限额 |
|---|---|---|
| POST /api/auth/login | IP | 10 次 / 分钟 |
| POST /api/auth/login | 账号 | 5 次 / 10 分钟（成功清零） |
| POST /api/auth/register | IP | 3 次 / 小时 |
| POST /api/parse/report 与 /api/parse/report-image | 用户，共享 | 20 次 / 天、3 次 / 分钟 |
| POST /api/insights/report 与 /api/insights/report/stream | 用户，共享 | 100 次 / 天、10 次 / 分钟 |
| POST /api/files/upload | 用户 | 30 次 / 天 |

## 接口汇总

| 方法 | 路径 | 说明 | 认证 |
|------|------|------|------|
| POST | `/api/auth/login` | 登录 | 否 |
| POST | `/api/auth/register` | 注册 | 否 |
| GET | `/api/auth/profile` | 个人信息 | 是 |
| PUT | `/api/auth/profile` | 更新个人信息 | 是 |
| POST | `/api/auth/logout` | 登出 | 是 |
| GET | `/api/auth/statistics` | 统计信息 | 是 |
| GET | `/api/statistics/overview` | 全部记录概览 | 是 |
| GET | `/api/categories` | 分类列表 | 是 |
| POST | `/api/categories` | 新增分类 | 是 |
| PUT | `/api/categories/{id}` | 更新分类 | 是 |
| DELETE | `/api/categories/{id}` | 删除分类 | 是 |
| GET | `/api/indicators` | 指标列表 | 是 |
| POST | `/api/indicators` | 新增指标 | 是 |
| PUT | `/api/indicators/{id}` | 更新指标 | 是 |
| PUT | `/api/indicators/{id}/status` | 启用/禁用指标 | 是 |
| DELETE | `/api/indicators/{id}` | 删除指标 | 是 |
| GET | `/api/indicators/{indicatorId}/reference-ranges` | 参考区间规则 | 是 |
| POST | `/api/reference-ranges` | 新增规则 | 是 |
| PUT | `/api/reference-ranges/{id}` | 更新规则 | 是 |
| DELETE | `/api/reference-ranges/{id}` | 删除规则 | 是 |
| GET | `/api/focus-indicators` | 我关注的指标 | 是 |
| POST | `/api/focus-indicators/{indicatorId}` | 关注指标 | 是 |
| DELETE | `/api/focus-indicators/{indicatorId}` | 取消关注 | 是 |
| GET | `/api/records` | 记录列表 | 是 |
| GET | `/api/records/{id}` | 记录详情 | 是 |
| GET | `/api/records/{id}/workbook` | 导出 XLSX | 是 |
| POST | `/api/records` | 新增记录 | 是 |
| PUT | `/api/records/{id}` | 更新记录 | 是 |
| DELETE | `/api/records/{id}` | 删除记录 | 是 |
| GET | `/api/trends` | 指标趋势 | 是 |
| GET | `/api/trendable-indicators` | 可查趋势指标 | 是 |
| POST | `/api/files/upload` | 上传图片 | 是 |
| GET | `/api/files/{id}` | 读取图片（仅上传者） | 是 |
| POST | `/api/parse/report` | 识别已上传图片 | 是 |
| POST | `/api/parse/report-image` | 直接识别单图 | 是 |
| GET | `/api/follow-ups` | 待复查列表 | 是 |
| PUT | `/api/follow-ups/{id}` | 更新提醒状态 | 是 |
| POST | `/api/insights/report` | JSON 解读 | 是 |
| POST | `/api/insights/report/stream` | SSE 解读 | 是 |
| GET | `/api/insights/logs` | 本人调用日志 | 是 |
| GET | `/api/insights/stats` | 按题型统计 | 是 |
| GET | `/api/hospitals` | 医院白名单 | 是 |
| GET | `/api/knowledge` | 知识条目 | 是 |
| GET | `/api/memory` | 读取记忆 | 是 |
| POST | `/api/memory` | 保存记忆 | 是 |
| DELETE | `/api/memory/{id}` | 删除一条记忆 | 是 |
| DELETE | `/api/memory` | 清空记忆 | 是 |

---

## 十一、医院白名单（导诊）

只读，数据来自本地白名单表；未人工核对的条目会返回 `verified=false`。

### 11.1 按城市与科室查询

```
GET /api/hospitals?city=杭州&department=肾内科&limit=5
```

| 参数 | 必填 | 说明 |
|---|---|---|
| city | 否 | 城市，当前白名单只有杭州 |
| department | 否 | 科室名，与导诊输出一致（如 内分泌科 / 肾内科 / 消化内科） |
| limit | 否 | 最多返回条数，上限 10 |

```
{
  "code": 1,
  "data": [
    {
      "hospitalId": 12,
      "name": "浙江大学医学院附属第一医院",
      "city": "杭州",
      "level": "三甲",
      "hospitalType": "综合",
      "department": "肾内科",
      "specialtyLevel": null,
      "bookingUrl": null,
      "sourceUrl": "https://wsjkw.zj.gov.cn/...",
      "verified": true,
      "departmentVerified": false
    }
  ]
}
```

`verified` 表示**医院等级**有官方文件来源；`departmentVerified` 表示**该科室资质**已核对。两者分开，避免把「三甲」当成「这个科很强」。

---

## 十二、知识条目（RAG 语料）

### 12.1 全量已核对条目

```
GET /api/knowledge
```

只返回 `verified_at` 非空的条目，未核对的不进检索索引。Agent 侧首次调用时拉取全量，进程内建索引并缓存 5 分钟。

```
{
  "code": 1,
  "data": [
    {
      "id": 21,
      "indicatorId": null,
      "indicatorName": null,
      "field": "prep",
      "text": "空腹要求至少禁食 8 小时，以 12～14 小时为宜，但不宜超过 16 小时…",
      "sourceId": "WST661-2020",
      "sourceTitle": "静脉血液标本采集指南",
      "originLevel": "A",
      "locator": "4.1"
    }
  ]
}
```

`field` 取值：`definition` / `why_vary` / `prep` / `compare` / `interference` / `unit_note` / `report_note`。
`originLevel`：A=国标/行标，B=指南共识，C=教材表述，D=项目自述。

---

## 十三、长期记忆

`kind` 只允许 `preference` 和 `fact`，用于保存用户表达偏好和自述事实。记忆不能用作检查数据。Web 会话按用户和记录范围隔离在当前标签页，删除会话或退出登录不清除服务端长期记忆和调用日志。

### 13.1 我的记忆

```
GET /api/memory
```

### 13.2 记住一条

```
POST /api/memory
{"kind": "preference", "key": "unit", "value": "习惯看 mg/dL"}
```

`kind` 传 `inference` 等其它值会返回业务错误「只支持记录偏好或用户自述事实」。

### 13.3 删除

```
DELETE /api/memory/{id}    删除一条
DELETE /api/memory         清空全部（软删）
```

---

## 十四、解读接口的扩展字段

JSON 解读的 `data` 与 SSE 的 `result` 使用相同的字段。客户端应兼容空值和缺省字段。

| 字段 | 何时出现 | 说明 |
|---|---|---|
| sources | 有记录来源时 | 记录 ID 到日期的映射，可为空对象 |
| capability | 有能力分级时 | L0 数据查询 / L1 数据解释 / L2 医学判断 / L3 服务代办 / OFF_TOPIC 无关问题 |
| triage | 调用了 suggest_departments | `{departments:[{name,score,reasons}], based_on:[…], note}` |
| hospitals | 调用了 find_hospitals | `{hospitals:[…], note}` |
| knowledge | 调用了 search_knowledge | `{hits:[{text,source_title,source_id,locator}], note}` |

三类结构化结果与 `summary` 物理隔离：`summary` 只能写工具查到的事实，知识条目必须带出处。
