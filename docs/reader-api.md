# 官方阅读器接口文档

> **面向实现**。只包含一个无广告阅读器所需的接口，不涉及账号系统、不涉及网页抓取。
>
> 逆向来源与完整考古见 [`api.md`](./api.md)。
> 接口契约于 **2026-09-17 实盘验证**；**2026-10-25** 按官方 1.2.4 的 Hermes bundle
> 补入签名协议（见 §1.5），并已在本项目真机上验证通过。
>
> **新接口**（推荐 / 章节 / 分页 / 搜索筛选）在 1.2.4 时只存在于 OTA 下发的更新 bundle；
> **1.2.5 已全部并入内置 bundle**（2026-12-06 解包）。其中 `also_read` / `tag_rec` /
> `user_albums` 已于 **2026-10-25 真机验证**；其余（`chapters` / `read_mark` /
> `paged` / 搜索 facets）仍未实盘验证 —— 见 [§3.8](#38-分页模式新客户端)、
> [§4.4](#44-actchapters--章节列表新客户端)、[§4.5](#45-推荐接口新客户端)。
>
> **核心结论：全部走私有 API，不需要 HTML 解析。** 官方 **1.2.4** 起所有 `ctl=api`
> 请求都需要签名，未签名返回 body `code=403` / `簽名校驗失敗` —— 见 [§1.5](#15-接口签名官方-124-起)。
> AI 翻譯 / AI 上色属于增值服务（阅读器可选用），接口见
> [`api.md` §2.13](./api.md#213-ai-翻译mtr-125-新增) / [§2.18](./api.md#218-ai-上色mcolor-ota-2026-12-04-新增)。

---

## 1. 总览

### 1.1 架构

```
⓪ POST {base}/?ctl=api&act=handshake      → token + session_key（1.2.4 起，见 §1.5）
① GET  {base}/?ctl=api&act=app_config     → 线路列表 + 图片域名池
② GET  {base}/?ctl=api&act=home           → 首页内容
③ GET  {base}/?ctl=api&act=detail&aid=    → 相册元数据
④ GET  {base}/?ctl=api&act=pages&aid=     → 页图列表（含 verify 签名）
⑤ 并行下载图片（域名需替换，见 §5；图片 CDN 不验请求签名）
```

**需要请求签名（1.2.4 起，见 §1.5）/ 不需要登录 / 不需要解析 HTML。**

### 1.2 请求约定

| 项 | 值 |
|---|---|
| 方法 | 除 `handshake` 为 `POST` 外，全部 `GET` |
| 路径 | `/?ctl=api&act={action}` |
| 认证 | **签名头 `X-Token` / `X-Ts` / `X-Sign`**（1.2.4 起，见 §1.5）；无需登录 |
| 编码 | UTF-8；query 参数需 URL 编码 |
| 响应 | JSON |

### 1.3 线路（base）

7 条可用线路，全部在 Cloudflare 后，**可直连（不需要代理）**：

```
https://api.wnacgapp1.date
https://api.wnacgapp2.date
https://api.wnapi1.cfd
https://api.wnapi2.cfd
https://api.wnapi3.cfd      ← 仅服务端下发
https://api.wnapi4.cfd      ← 仅服务端下发
https://api.wnapi5.cfd      ← 仅服务端下发
```

**用法**：

1. 启动时从 `app_config` 取服务端下发的线路列表
2. 与本地的 4 条种子**合并**（两组重叠但不等价，实测全部可用）
3. 并发探测延迟，选最快的
4. 请求失败切下一条

> ⚠️ 不要只用本地写死的域名 —— 服务端下发的列表会轮换。
> 也不要只用服务端列表 —— 首次启动时它是空的（拿它本身就需要先连上一条线路）。

**建议的冷启动顺序**：

```
本地种子(4条，写死) → 探测 → 连上 → 调 app_config → 得到服务端列表
  → 合并去重 → 重新探测 → 持久化
```

### 1.4 域名可达性（实测）

| 域名 | 状态 |
|---|---|
| `api.wnacg*.date` / `api.wnapi*.cfd` | ✅ 直连可用 |
| `qy0.ru` | ✅ 直连可用 |
| `*.wnacg.download` | ❌ **DNS 污染**，不可用 |
| `www.wnacg.com` | ❌ DNS 污染（阅读器用不到，仅备查） |

> **客户端应内置 DoH 解析**（如 `https://1.1.1.1/dns-query`）绕开本地 DNS 污染。
> 这是「线路不需要代理」能成立的前提。

### 1.5 接口签名（官方 1.2.4 起）

> 来源：官方 1.2.4 的 Hermes bundle（`handshake` / `ensureToken` / `signHeaders`），
> ✅ **2026-10-25 已真机验证**（按此协议实现后首页正常加载）。实现见
> `data/net/ApiSigner.kt`，决策与坑见 [`changes/api-signing.md`](./changes/api-signing.md)。

未签名请求仍是 HTTP 200，但 body 是 `{"code":403,"msg":"簽名校驗失敗"}`。

#### 1.5.1 握手

```
POST {origin}/?ctl=api&act=handshake
Content-Type: application/x-www-form-urlencoded

device=<设备号>&ts=<秒>&nonce=<10位36进制随机>&sign=<HMAC>
```

```
sign = HMAC-SHA256("wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60",
                   device + "|" + ts + "|" + nonce)
```

⚠️ HMAC 里的 `device` 是**原始值**，body 里的才 `encodeURIComponent`；`ts` 是**秒**。
固定密钥就是官方包里那个早先只记为「疑似密钥」的 `wnacg_b7e2…3e60`。

响应：

```jsonc
{ "code": 0, "data": { "token": "…", "session_key": "…", "expires": 7200 } }
```

`expires` 单位是**秒**，缺省 7200。token **只放内存**（官方也不持久化）。

#### 1.5.2 每个请求的头

```
X-Token: <token>
X-Ts:    <秒级时间戳>
X-Sign:  HMAC-SHA256(session_key, act + "|" + ts + "|" + token)
```

⚠️ **只签 `act`，不签参数、不签完整 URL。** 同一秒内 `detail&aid=1` 与
`detail&aid=2` 的签名完全相同。

#### 1.5.3 设备号与生命周期

| 项 | 规则 |
|---|---|
| 设备号 | 持久化（官方 key `api_device_id_v1`），形如 `d` + 时间戳36进制 + 10 位随机 |
| 刷新 | token 提前 **60 秒**更换（同官方 `ensureToken`） |
| 缓存粒度 | 按**线路 origin**；换线路要重新握手（官方换线路时 `resetToken()`） |
| 失败处理 | 握手失败时该次请求不带签名照发；收到 `code=403` 作废 token 重签**一次** |

⚠️ 签名带秒级时间戳，**设备时钟偏差会直接导致 403**。

#### 1.5.4 `app_config` 响应验签（官方 1.2.5 起）

`app_config` 的 `data` 是 `{ payload: "<JSON 字符串>", sig: "<128 hex>" }`：

- `sig` 是 **Ed25519** 签名（64 字节）。
- 验签对象是 **`payload` 字符串的 UTF-8 字节**。
- 内置公钥（十六进制，32 字节）：

  ```
  166fbc338d0c6a7cb2ca4ba7bd19a05b206dcb79fccf0c53e67889124b8be7bd
  ```

官方 1.2.5 **强制验签**：验不过或 `payload.env` 与当前环境不匹配就换线路，
不会采用未验签配置。只走 HTTPS 不验签是 1.2.4 的行为。完整说明见
[`api.md` §3.5](./api.md#35-响应签名--已还原1252026-12-06)。

---

## 2. 启动接口

### 2.1 `act=app_config` — 应用配置

```
GET {base}/?ctl=api&act=app_config
```

无业务参数。⚠️ **1.2.4 起同样需要签名头（§1.5）** —— 它不再是匿名开放接口，
线路探测也必须先握手。响应：

```jsonc
{
  "code": 0,
  "data": {
    "payload": "<JSON 字符串，需二次解析>",
    "sig": "fdb03cdb…8e10df3202"       // 64 字节签名，可忽略（见 §8）
  }
}
```

`payload` 解析后：

```jsonc
{
  "version": {
    "name": "1.2.2",
    "code": 122,
    "apk_url": "https://app.wnapp.date/android/1.2.0/122/wnacg.apk",
    "force": 0,                        // 是否强制更新
    "log": "122版本更新\n…"             // 更新日志
  },
  "ota_enabled": 0,
  "domains": {
    "api": [ "https://api.wnacgapp2.date", "https://api.wnapi3.cfd",
             "https://api.wnapi4.cfd", "https://api.wnapi5.cfd" ],
    "img": [ "qy0.ru", "wnimg2.cfd", "wnimg1.cfd",
             "wnimg3.cfd", "wnimg4.cfd", "wnimg5.cfd" ],
    "ota": []
  },
  "env": "prod",
  "ts": 1789619693
}
```

**注意**：

- `domains.api` **带** `https://` 前缀
- `domains.img` 是**裸域名**，拼接时需自行补 `https://`
- `domains.img` 用于替换图片 URL 的 host，见 §5

---

## 3. 浏览接口

> 共同点：返回的 `list[]` 元素结构一致，见 §3.6

### 3.1 `act=home` — 首页

```
GET {base}/?ctl=api&act=home
```

```jsonc
{
  "code": 0,
  "data": {
    "sections": [
      {
        "title": "最新更新",
        "parent": "全部分類",
        "cate_id": 0,
        "items": [ { /* 相册条目，见 §3.6 */ } ]
      }
    ]
  }
}
```

### 3.2 `act=category_tree` — 分类树

```
GET {base}/?ctl=api&act=category_tree
```

```jsonc
{ "code": 0, "data": { "tree": [
  { "id": 0,  "name": "全部分類", "subs": [] },
  { "id": 5,  "name": "同人誌",   "subs": [
      { "id": 12, "name": "日語" }, { "id": 16, "name": "English" },
      { "id": 1,  "name": "漢化" }, { "id": 2,  "name": "CG畫集" } ] },
  …
]}}
```

**完整分类 ID 表**（实测）：

| 顶级 | 子分类 |
|---|---|
| `0` 全部分類 | — |
| `5` 同人誌 | `12` 日語 · `16` English · `1` 漢化 · `2` CG畫集 |
| `6` 單行本 | `13` 日語 · `17` English · `9` 漢化 |
| `7` 雜誌&短篇 | `14` 日語 · `18` English · `10` 漢化 |
| `3` 寫真&Cosplay | — |
| `19` 韓漫 | `21` 生肉 · `20` 漢化 |
| `22` 3D&漫畫 | `23` 漢化 · `24` 其他 |
| `37` AI圖集 | — |

> 建议**动态取树**而不是写死 —— 分类可能增减。

### 3.3 `act=albums` — 相册列表

```
GET {base}/?ctl=api&act=albums&cate_id={cid}&page={n}
```

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `cate_id` | int | 否 | 分类 ID，`0` 或省略 = 全部。**顶级与子类 id 都有效** |
| `page` | int | 否 | 页码，从 `1` 开始 |
| `limit` | int | 否 | 每页条数；分页模式默认 24 |
| `paged` | int | 否 | **新客户端**传 `1` 启用分页模式，见 §3.8 |

> ⚠️ **参数名是 `cate_id`，不是 `cate`**（2026-09-18 实测更正）。
> 服务端静默忽略未知参数：`cate=5` 与 `cate=0` 返回同一份全量列表，不报错。
> 见 `docs/api.md` §2.10.5。

```jsonc
{
  "code": 0,
  "data": {
    "list": [ { /* §3.6 */ } ],
    "total": 298840,     // 条目总数
    "pages": 24904,      // 总页数
    "page": 1            // 当前页
  }
}
```

⚠️ **不支持排序**（✅ 已核实）。固定按最新优先（id 倒序）。
测试了 8 个参数名（`sort=` / `s=` / `order=` / `sortby=`）全部无效，详见 [§9.2](#92-albums-的排序--已核实--不支持)。
网站侧的排序是前端行为，API 没有对应能力。

### 3.4 `act=search` — 搜索

```
GET {base}/?ctl=api&act=search&kw={关键词}&page={n}
```

| 参数 | 必填 | 说明 |
|---|---|---|
| `kw` | 是 | 关键词（URL 编码） |
| `page` | 否 | 页码 |
| `sort` | 否 | **新客户端**：`new`（最新）/ `hot`（最热）；筛选面板另有 `heat_day` / `heat_week` / `heat_month` / `heat_year` |
| `cate` / `xcate` | 否 | 分类 id，包含 / 排除；数组用**逗号**连接 |
| `u` / `xu` | 否 | 只看 / 屏蔽投稿者，填完整昵称或用户 ID，多项用英文逗号分隔 |
| `tag` / `xtag` | 否 | 只看 / 屏蔽标签。多个完整标签用英文逗号分隔，`tag` 要求同时匹配，`xtag` 也排除标题及同义词匹配 |
| `ai` | 否 | 2026-12-23 OTA 支持 AI 翻译 `mtr`、AI 上色 `mcolor`。双选传 `mtr,mcolor`，不筛选时省略 |

> ⚠️⚠️ **参数名是 `kw`，不是 `q`。**
> 用 `q=` 会返回 openresty 的 HTTP 404。
> 但响应体里有个**误导性字段** `"q":""` —— 别被它带偏。

```jsonc
{ "code": 0, "data": { "list": [ /* §3.6 */ ], "count": 0, "page": 1, "q": "" } }
```

**新客户端**的响应还带游标与 facet（每页 24 条）：

```jsonc
{ "code": 0, "data": {
  "list": [ … ],
  "next": "<游标>",
  "ended": false,
  "count": 1234,
  "facets": { "1": 80, "12": 40 }
}}
```

### 3.5 `act=suggest` — 搜索词补全

```
GET {base}/?ctl=api&act=suggest&kw={词}
```

同样是 `kw`。

```jsonc
{ "code": 0, "data": {
  "list": ["nursery", "nurse cosplay", "nurse ai", "nurses", …],
  "kw": "nurse"
}}
```

`list` 是字符串数组，适合做搜索框联想。

### 3.6 相册条目结构（`list[]` 元素）

```jsonc
{
  "id": 385414,
  "title": "[みかか (榎本ひでひら)] 囲みぶっかけ！…",
  "cover": "//t4.wnacg.download/data/t/3854/14/1789580958058801.webp",
  "cate_id": 1,
  "category": "同人誌／漢化",
  "pages": 67,
  "comments": 0,
  "time": "2026-09-17"
}
```

**`rank` 接口的元素多两个字段**：

```jsonc
{ …, "favs": 2734, "rank": 1 }
```

> ⚠️ `cover` 的域名是 `*.wnacg.download`（**不可达**），需要替换 host，见 §5。

### 3.7 `act=ranking` — 排行榜

```
GET {base}/?ctl=api&act=ranking&type=week&page={n}
```

| 参数 | 说明 |
|---|---|
| `type` | `day` / `week` / `month` / `year` / `all` —— **全部有效**（✅ 已核实）。传错值会**静默回退**到默认榜 |
| `page` | 页码 |
| `paged` | **新客户端**传 `1` 启用分页模式，见 §3.8 |

每页 20 条，结构比 `list[]` 多 `favs` 和 `rank` 两个字段，见 [§3.6](#36-相册条目结构list-元素)。

#### 3.7.1 同一接口的**随机抽样**模式（详情页「热门推荐」用）

> ✅ **2026-10-25 真机验证**：匿名可调，参数 `rand` / `pool` / `limit` / `cate_id`
> 均被接受。响应里额外带 `"nextCursor":0,"ended":1` —— `ended` 在这里是**整数 0/1**
> （`user_albums` 那边是布尔），客户端两种形状都要吃。

官方 App 详情页的「热门推荐」走的是同一个 `act=ranking`，但参数集不同 ——
**不带 `type`**，另带三个在别处从未出现过的参数：

```
GET {base}/?ctl=api&act=ranking&pool=200&limit=12&rand={n}&cate_id={id}
```

| 参数 | 官方取值 | 说明 |
|---|---|---|
| `pool` | `200` | 候选池大小，「从 200 本的热门池里抽」 |
| `limit` | `12` | 抽样条数。官方传 12，过滤掉当前作品后 `slice(0, 12)` 显示 —— **最多 12 张** |
| `rand` | `1` | 随机化用。官方传 `rand=1`；**语义未确证**：可能是随机种子 / 抽样偏移 / 开关真值 |
| `cate_id` | 当前分类 | 官方带上当前作品的分类 |

> 本项目 `RECOMMEND_LIMIT = 12`，已与官方对齐；`rand` 取 `1..(pool − limit)`。

佐证：全包的字符串表里 `pool` / `rand` 各自**只出现在这一处调用**，不是通用排行榜代码。

按本项目已有的两次实证（`cate` vs `cate_id`、`q` vs `kw`），**服务端静默忽略未知参数** ——
不报错、也不返回空，只是照常给一份普通榜单。所以这里最坏的下限是「退化成默认榜（周榜）」，
不会坏。判据：两本不同分类的作品拿到的推荐是不是两组不同作品。

### 3.8 分页模式（新客户端）

> 取自 OTA 2026-10-23 的 bundle，**未实盘验证**。不是新 action —— 都是原 action 加 `paged=1`。

| Action | 参数 | 响应 |
|---|---|---|
| `albums` | `cate_id`, `page`, `limit`（默认 24）, `paged=1` | `{list, pages}` |
| `albums` | `tag`, `page`, `limit`（默认 24）, `paged=1` | `{list, pages}` |
| `ranking` | `type`, `page`, `paged=1`（可带 `cate_id`） | `{list, pages}`，条目多 `favs` / `rank` |
| `favorites` | `page`, `favcid`（需登录） | `{list, pages}` |

- `pages` 缺省时客户端按 `ceil(total / limit)` 计算。
- ⚠️ **不是** `act=albums_paged` / `ranking_paged` / `tag_paged`（那些 action 名不存在）。

---

## 4. 阅读接口

### 4.1 `act=detail&aid={aid}` — 相册详情

```
GET {base}/?ctl=api&act=detail&aid=385414
```

```jsonc
{
  "code": 0,
  "data": {
    "id": 385414,
    "title": "[みかか (榎本ひでひら)] 囲みぶっかけ！ にっこりナース マリアン [中国翻訳] [機翻]",
    "cover": "//t4.wnacg.download/data/t/3854/14/1789580958058801.webp",
    "cate_id": 1,
    "category": "同人誌／漢化",
    "pages": 67,
    "comments": 0,
    "time": "2026-09-17",
    "desc": "",
    "tags": [],
    "author": "飞鸟",
    "author_avatar": "userpic/b0794f25422e2034d981c0b05f6956a1.jpg",
    "author_tougao": 159575,      // 作者投稿数
    "uid": 3,
    "faved": 0,                   // 当前用户是否已收藏（匿名恒 0）
    "following": 0,               // 是否已关注作者（匿名恒 0）
    // ↓ 新客户端（OTA 2026-10-23）新增，未实盘验证
    "is_series": 1,               // 0/1
    "series_status": 0,
    "chapters_total": 12,
    "series": {
      "id": "…", "title": "…", "idx": 3, "total": 12,
      "prev_aid": "…", "next_aid": "…"   // 可空
    }
  }
}
```

**错误**：相册不存在时返回

```jsonc
{ "code": 404, "msg": "作品不存在" }
```

> 不同相册的 `tags` 可能为空数组，也可能有值（实测 `aid=384990` 返回
> `["巨乳","ken-1","Cior","辣妹","中出","口交","整合"]`）。`desc` 同理。
> `author_avatar` 也可能是空串。

### 4.2 `act=pages&aid={aid}` ★ 页图列表

```
GET {base}/?ctl=api&act=pages&aid=385414
```

**这是阅读器的核心接口**，一次返回全部页图。

```jsonc
{
  "code": 0,
  "data": {
    "pages": [
      {
        "url": "//img5.wnacg.download/data/3854/14/0001.webp?verify=1789603200-uFsujBVZBMtWaBte_oC-AmFDcb8El8ttePIRPOGzFjc",
        "lq":  "//webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=1789603200-qQ5zHDDS_mYrPaMwVIbR_4FmvDnnfAw0oQT6-WQiBww",
        "w": 1600,
        "h": 1200
      }
      // …共 67 条
    ],
    "count": 67,
    "seamless": 0        // ❓ 含义未知，实测为 0
  }
}
```

**字段说明**：

| 字段 | 说明 |
|---|---|
| `url` | 原图 URL，**已含 verify 签名** |
| `lq` | **低画质版**（`*.w1280.webp`），用于「高速模式」；省流量、加载快 |
| `w` / `h` | 图片原始宽高，**建议用它在加载前占位**，避免滚动跳动 |

**错误**：

```jsonc
{ "code": 404, "msg": "作品不存在" }
```

> ⚠️ **页号位数不固定** —— 不要用正则从 URL 里提取页号。
>
> ```
> aid=385414 → /data/3854/14/0001.webp    ← 4 位
> aid=384990 → /data/3849/90/001.webp     ← 3 位
> ```
>
> 需要页号时用**数组下标**（`index + 1`），URL 用 API 原样返回的值。

> **多章节作品：1.2.2 时 API 无章节概念，已被新客户端推翻。**
> 当时用 495 页样本（`aid=384990`）验证过：495 页一次性平铺、`detail` 无章节字段、
> `chapters` 404。官方 OTA 2026-10-23 起新增了 `act=chapters` 与 `detail.series`，见 [§4.4](#44-actchapters--章节列表新客户端)。

### 4.3 `act=comments&aid={aid}&page={n}` — 评论（可选）

```
GET {base}/?ctl=api&act=comments&aid=385414&page=1
```

```jsonc
{ "code": 0, "data": { "list": [], "count": 0, "page": 1, "has_more": 0 } }
```

`has_more` 用于判断是否还有下一页。

### 4.4 `act=chapters` — 章节列表（新客户端）

> 取自 OTA 2026-10-23 的 bundle，**未实盘验证**。

```
GET {base}/?ctl=api&act=chapters&sid={aid}&page={n}&limit={n}&order=asc
```

| 参数 | 默认 | 说明 |
|---|---|---|
| `sid` | — | 当前作品 id（详情页直接传当前 `aid`） |
| `page` | 1 | 页码 |
| `limit` | 100 | 条数；详情页首屏传 12 |
| `order` | `asc` | `asc` / `desc` |

```jsonc
{
  "code": 0,
  "data": {
    "list": [ { "id": "…", "title": "…", "cover": "…", "idx": 1, "pages": 32, "time": "…" } ],
    "total": 12
  }
}
```

只有 `detail.is_series` 为真时才有意义；`series.prev_aid` / `next_aid` 可直接做上一章 / 下一章。

### 4.5 推荐接口（新客户端）

> 取自 OTA 2026-10-23 的 bundle。✅ **2026-10-25 真机验证**：匿名可调，
> 与「热门推荐」同页渲染正常。详情页的两个新推荐区块。

```
GET {base}/?ctl=api&act=also_read&aid={aid}&limit=12
GET {base}/?ctl=api&act=tag_rec&aid={aid}&limit=12
```

| Action | 标题 | 响应 |
|---|---|---|
| `also_read` | 看過這本的人也看了 | `{ "list": [ /* §3.6 */ ] }` |
| `tag_rec` | 相似標籤推薦 | 同上 |

- 客户端默认 / 详情页实际都传 `limit=12`，最多显示 12 张。
- 返回**少于 3 条**时整块不显示。
- 渲染位置在**熱門推薦之前**（评论之后）。

---

## 5. 图片加载 ★ 关键

### 5.1 问题

`pages` 返回的图片域名是 `img5.wnacg.download` / `webp.wnacg.download` ——
**该域名在多数网络下被 DNS 污染，不可用**。

### 5.2 解决：替换 host

同一张图的 **verify 签名在不同域名下通用**。实测：

```
//img5.wnacg.download/data/3854/14/0001.webp?verify=…   → DNS 失败 ❌
https://img5.qy0.ru/data/3854/14/0001.webp?verify=…     → HTTP 200, image/webp ✅
```

**做法**：把 `pages[].url` / `lq` 的 host 段替换成 `app_config.domains.img` 里的域名。

```
原始:  //img5.wnacg.download/data/3854/14/0001.webp?verify=xxx
       └──── 替换这一段 ────┘
保留:                    /data/3854/14/0001.webp?verify=xxx
       └────────── 路径 + 签名，原样保留 ──────────┘

结果:  https://img5.qy0.ru/data/3854/14/0001.webp?verify=xxx
                    └─ 从 domains.img 里选一个可用的 ─┘
```

> 注意 `domains.img` 是**裸域名**，需要补 `https://`。

### 5.3 verify 签名

```
verify=1789603200-uFsujBVZBMtWaBte_oC-AmFDcb8El8ttePIRPOGzFjc
       └───┬────┘└──────────┬──────────┘
        时间戳          64 位十六进制 = 32 字节签名
```

| 事实 | 说明 |
|---|---|
| 是否需要自己算 | **不需要** —— API 直接下发，照抄 |
| 是否强制 | **强制**。去掉 `?verify=…` 返回 **HTTP 403** |
| 时效 | ⚠️ **实际有效期只有 0～6 小时**，见下 |
| 绑定 IP？ | **否** ✅ 实测直连（不同出口 IP）同样 200 |
| 绑定 UA？ | **否** ✅ 实测换 UA 同样 200，字节数完全一致 |

> ⚠️⚠️ **2026-09-17 修正：原先写的「时间戳 = 当天 UTC 零点，按天轮换」是错的。**
>
> 实测同一天内两次拉取，时间戳就变了：
>
> | 拉取时刻 | `verify` 时间戳 | 换算 |
> |---|---|---|
> | 更早（写本文档时） | `1789603200` | 2026-09-17 **00:00 UTC** |
> | 08:5x UTC | `1789624800` | 2026-09-17 **06:00 UTC** |
>
> 两个值**都是 6 小时的整数倍**。也就是说时间戳被截断到 **6 小时 UTC 网格**上，
> 单个 URL 的有效期是 **0～6 小时**（最坏情况签发后几分钟就过期）。
>
> 对客户端的硬性约束：
>
> 1. **图片 URL 永不落库** —— Room / DataStore 里只存页索引，绝不存 URL。
> 2. 每次进阅读器都重拉 `act=pages`。
> 3. **下载任务必须「启动时重拉 + 中途 403 时重拉续跑」**，不能把 URL 存下来下次接着用。
>
> 详见 [§9.5](#95-verify-签名绑定--已核实--仅时效)。

⚠️ **不要长期缓存图片 URL**。每次进入阅读器都应重新拉 `act=pages`。
图片文件本身可以缓存。

### 5.4 加载策略建议

```
1. 用 w/h 预分配占位（避免布局跳动）
2. 按设置选择 url（原图）或 lq（高速模式）
3. 并发下载，限制并发数（如 3~5）
4. 失败重试；域名失败时切换到 domains.img 里的下一个域名
5. 预加载当前页的前后各 1~2 页
```

---

## 6. 数据模型（Kotlin）

```kotlin
@Serializable
data class ApiEnvelope<T>(
    val code: Int,
    val msg: String? = null,
    val data: T? = null,
)

@Serializable
data class AppConfigPayload(
    val version: VersionInfo? = null,
    val ota_enabled: Int = 0,
    val domains: Domains,
    val env: String = "prod",
    val ts: Long = 0,
)

@Serializable
data class Domains(
    val api: List<String> = emptyList(),
    val img: List<String> = emptyList(),   // 裸域名，需补 https://
    val ota: List<String> = emptyList(),
)

@Serializable
data class AlbumBrief(
    val id: Long,
    val title: String,
    val cover: String,          // host 需替换
    val cate_id: Int,
    val category: String,
    val pages: Int,
    val comments: Int = 0,
    val time: String,
    val favs: Int? = null,      // 仅 ranking
    val rank: Int? = null,      // 仅 ranking
)

@Serializable
data class AlbumDetail(
    val id: Long,
    val title: String,
    val cover: String,
    val cate_id: Int,
    val category: String,
    val pages: Int,
    val comments: Int = 0,
    val time: String,
    val desc: String = "",
    val tags: List<String> = emptyList(),
    val author: String = "",
    val author_avatar: String = "",
    val author_tougao: Int = 0,
    val uid: Long = 0,
    val faved: Int = 0,
    val following: Int = 0,
    // 新客户端（OTA 2026-10-23）新增
    val is_series: Int = 0,
    val series_status: Int = 0,
    val chapters_total: Int = 0,
    val series: SeriesInfo? = null,
)

@Serializable
data class SeriesInfo(
    val id: String = "",
    val title: String = "",
    val idx: Int = 0,
    val total: Int = 0,
    val prev_aid: String? = null,
    val next_aid: String? = null,
)

@Serializable
data class Chapter(
    val id: String = "",
    val title: String = "",
    val cover: String = "",
    val idx: Int = 0,
    val pages: Int = 0,
    val time: String = "",
)

@Serializable
data class ChaptersData(
    val list: List<Chapter> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class PageImage(
    val url: String,   // 原图（含 verify）
    val lq: String,    // 低画质（含 verify）
    val w: Int,
    val h: Int,
)

@Serializable
data class PagesData(
    val pages: List<PageImage>,
    val count: Int,
    val seamless: Int = 0,
)

@Serializable
data class Paged<T>(
    val list: List<T>,
    val total: Int? = null,
    val pages: Int? = null,
    val page: Int = 1,
    val count: Int? = null,
    val has_more: Int? = null,
)
```

---

## 7. 错误处理

**所有响应都是 HTTP 200**，错误信息在 body 的 `code` 字段里。
**不要只看 HTTP 状态码。**

| code | msg | 含义 |
|---|---|---|
| `0` | — | 成功 |
| `1` | `參數錯誤` | 参数错误 |
| `401` | `未登入` / `請先登入` | 需要登录（阅读器接口不会出现） |
| `403` | `簽名校驗失敗` | **请求签名不对**（1.2.4 起）：token 过期 / 未握手 / 时钟偏差 |
| `404` | `作品不存在` | 相册 ID 不存在 |

**HTTP 层的错误**：

| 现象 | 含义 |
|---|---|
| HTTP 404 + openresty HTML | **action 不存在** —— 通常是参数名写错（如用 `q` 而非 `kw`） |
| HTTP 000 / 超时 | 域名被墙或线路故障 → 切换到下一条线路 |

---

## 8. 明确不需要做的事

| 项 | 说明 |
|---|---|
| **签名计算** | ⚠️ **1.2.4 起必须做**，见 §1.5（固定密钥 + 一次握手，不需要还原服务端算法） |
| **HTML 解析** | 完全不解析网页。全部数据来自 JSON API |
| **Ad 接口** | **不要调用 `act=app_ads`**。广告完全由服务端下发，不调就没有 |
| **响应验签** | `app_config` 的 `sig` 可忽略（HTTPS 已足够） |
| **账号系统** | 第一版不需要 `login`（`handshake` 现在只用于接口签名，不是登录） |
| **`read_mark`** | 服务端阅读进度，**仅登录用户**会调用（POST `aid` / `page`）；匿名客户端不需要 |
| **章节** | 不做章节也能读；要做就按 §4.4 读 `detail.is_series` + `act=chapters` |
| **「同作者推荐」** | ⛔ **这套 API 做不出来，别试。** 接口里没有「原作者」这个维度 —— `detail` 只给 `uid`（**投稿者**，往往是汉化组/搬运号）和一个纯展示用的 `author` 字符串。`act=user_albums`（参数 `uid`/`limit`/`cursor`，已从反编译读出）拉的是**同一个上传者**的作品，不是同一个画师。用 `act=search&kw={author}` 绕也不行 —— 那是标题/关键词的模糊匹配。详见 [`api.md` §2.10.5](./api.md) |

---

## 9. 核实结果

> 2026-09-17 逐条实测。**以下是结论，不是待办。**
>
> ✅ **§1.5 的签名协议**同样已核实：协议来自 2026-10-25 对官方 1.2.4 的反编译，
> 并在同一天用本项目真机跑通（首页正常加载）。
>
> ⚠️ **§3.8 / §4.4 / §4.5 的新接口除外**：它们取自官方 OTA 2026-10-23 的 bundle，
> 尚未用真实请求验证；APK 内置的 1.2.4 bundle 里也没有。

### 9.1 `ranking` 的 `type` ✅ 已核实

| 值 | 结果 |
|---|---|
| `day` | ✅ 有效（榜单内容与 week 不同） |
| `week` | ✅ 有效 |
| `month` | ✅ 有效 |
| `year` | ✅ 有效 |
| `all` | ✅ 有效 |
| 省略 / 未知值（如 `bogus`） | ⚠️ **静默回退**到默认榜，不报错 |

实测每榜返回 20 条。`all`（或省略）的榜单里榜首 `favs` 可达 1 万+。

> **注意**：`type` 传错**不会报错**，会静默返回默认榜 —— 客户端别指望通过报错发现问题。

### 9.2 `albums` 的排序 ✅ 已核实 —— **不支持**

**结论：API 的 `albums` 不支持排序**，固定按最新优先（id 倒序）。

测试了 8 个参数名，返回顺序**完全一致**：

```
sort=p_desc / sort=ut_desc / sort=ct_asc
s=p_desc / s=ut_desc / s=create_time_DESC
order=p_desc / sortby=p_desc        → 全部无效
```

> 网站侧的排序（`ct_asc` / `ut_desc` / `p_desc`）是**前端行为**，API 没有对应能力。
> **客户端无法实现「按图片数排序」这类功能** —— 如果产品需要，只能自行拉多页后本地排序。

### 9.3 章节概念 ⚠️ 1.2.2 时没有，新客户端已新增

> **2026-10-25 更正**：本节结论（API 没有章节模型）**只对 1.2.2 成立**。
> 官方 OTA 2026-10-23 起新增了 `act=chapters` 与 `detail.series`，见 [§4.4](#44-actchapters--章节列表新客户端)。
> 下面是当时（1.2.2）的验证记录，保留作历史。

> 当时的结论：**官方没有章节模型**，一个作品 = 一个平铺的图片列表。

**验证一：API 侧**

用一个 **495 页**的真实样本（`aid=384990`，`[Cior (Ken-1)] 夏日 1-12`）：

```jsonc
// GET act=pages&aid=384990
{ "pages": [ /* …495 条平铺… */ ], "count": 495, "seamless": 0 }
```

- 495 页也是一次性平铺返回，**没有任何分组**
- `detail` 响应里没有章节字段
- 无任何章节相关 action（`chapters` / `series` / `volume` / `chapter_list` 全部 404）

**验证二：网站侧那几个 `chapter_*` 字段是恒定值**

网页的 `/photos-item-aid-{aid}.html` 里确实有 `chapter_num` / `next_chap_id` 等字段，
但**两个样本返回完全相同的值**：

| 样本 | `chapter_num` | `chapter_true_type` | `next_chap_id` |
|---|---|---|---|
| `aid=384990`（495 页合集） | `1` | `1` | `0` |
| `aid=385414`（67 页单篇） | `1` | `1` | `0` |

→ **这些字段从不变化，是遗留字段**，不构成章节模型。

**佐证**（1.2.2 时期）：官方 App 里有「超長漫畫自動分章」文案 ——
当时正因为服务端没有章节，客户端才需要自己分。⚠️ 新客户端已有 `act=chapters`，
这段不再适用于系列作品；「自动分章」只对**单篇章内页数过多**的情况还有意义。

> **实现建议**（2026-10-25 更新）：
> - 可以先按**单章节**实现，`act=pages` 返回什么就顺序显示什么
> - 要做真章节：读 `detail.is_series`，为真时拉 `act=chapters`（§4.4），
>   用 `series.prev_aid` / `next_aid` 做上下章
> - 页数很大时（如 > 200）仍可做**客户端虚拟分章**，纯 UI 行为，不涉及任何接口

### 9.4 `pages.seamless` ⚠️ 仍未知

实测三个样本（67 / 269 / 495 页）**均为 `0`**，找不到 `>0` 的样本。

推测是「长条图无缝拼接」之类的标记。**实测为 0 时不影响任何逻辑**，
客户端可以先忽略该字段。

### 9.5 verify 签名绑定 ✅ 已核实 —— **仅时效**

同一张图、同一个 verify token，三种方式请求：

| 条件 | 结果 |
|---|---|
| 经代理 + curl UA | ✅ 200，572,788 字节 |
| 经代理 + 不同的 UA | ✅ 200，**字节数完全一致** |
| **直连（不同出口 IP）** | ✅ 200，**字节数完全一致** |

**结论：`verify` 不绑定 IP、不绑定 UA**，是纯时效签名。

> ⚠️ **时效是「6 小时 UTC 网格」而不是「一天」—— 2026-09-17 实测修正，详见 §5.3。**
>
> 对客户端的意义：
> - UA 可以随便设
> - 可以经代理访问，也可以直连
> - **URL 的有效期只有 0～6 小时**，任何形式的 URL 缓存（内存 / Room / DataStore）都不可接受
> - 长时间下载（比如 495 页那种）会中途撞上过期 —— 必须能识别 **HTTP 403** 并**重拉 `act=pages` 续跑**，
>   而不是原地重试（重试对过期签名没用）

### 9.6 页号位数 ✅ 已核实 —— **不固定**

**这会导致解析 bug，务必注意。**

```
aid=385414 → /data/3854/14/0001.webp    ← 4 位
aid=384990 → /data/3849/90/001.webp     ← 3 位
```

**不要用正则从 URL 里提取页号**（如 `/(\d{4})\.webp` 会失配）。
直接用 API 返回的完整 URL 即可；需要页号时用数组下标（`index + 1`）。

### 9.7 API 速率限制 ⚠️ 未测（有意不测）

不做压力测试。**保守实现**（见 §10）。

---

## 10. 限速建议

上游在 Cloudflare 后面，**没有验证过速率限制**。建议保守实现：

- 全局并发 ≤ 4
- 同一域名请求间隔 ≥ 200ms
- 图片下载并发 ≤ 3~5
- 遇到 429/403 指数退避，不要重试风暴

> **实现备注（2026-09-18）**：本项目把「前台阅读」和「后台下载」拆成两个独立的 client，
> 各自的并发额度**不共享**：
>
> | 用途 | 并发 | 同域名间隔 |
> |---|---|---|
> | API（`HttpClients.api`） | 4 | 200ms |
> | 图片 / 前台阅读（`HttpClients.image`） | **3** | 无 |
> | 后台下载（`HttpClients.download`） | 2 | 200ms |
> | 线路探测（`HttpClients.probe`） | 无限 | 无，且**不复用连接** |
>
> **图片并发 4→3**：对齐官方 `net_conc_v1` 里 `img` 的默认值。官方的值域是 1–6，
> 同一份配置里还有 `pf`（预读并发，默认 2）。官方 UI 上写得很直白：
> 「網絡差時不要調太高 —— 連接數越多越互相搶帶寬，反而每張都下不完。」
>
> **图片为什么没有同域间隔**：官方也没有 —— 它靠**逐页退避**
> （`min(30000, 2000×2^min(attempt-1,4))`，即 2/4/8/16/30s）给失败重试节流。
> 本项目由 [`RetryBackoff`](../app/src/main/java/com/wnacgreader/app/data/net/RetryBackoff.kt)
> 承载同一公式，阅读器与下载两条路径共用。
>
> ⚠️ 注意 `ThrottleInterceptor` 的同域间隔是**按 host 记**的。域名回退链每次换 host，
> 所以那条间隔对回退链**完全不生效** —— 回退的节流只能靠 `RetryBackoff`。
> 这是「一个失败页打 6 个请求」的根因，2026-09-18 修掉。
>
> **为什么下载要单独一个 client**：如果和阅读器共用一个 `imageClient`，后台下载会长期占满
> 它的 permit，阅读器每翻一页都得排在若干个 60s 超时的下载请求后面 —— 阅读体验直接崩。
> 代价是理论峰值变成 5（阅读 3 + 下载 2），略高于上面建议的「全局 ≤ 4」；
> 但那条本身是未经压测的保守估计，且下载是用户主动触发、并发只有 2。
>
> **探测为什么要单独一个 client**：探测必须**并发**发起才有横向可比性。挂在带限速的
> client 上时，7 条线路抢 4 个 permit，后 3 条会把**排队时间**算进 RTT，
> 测出来的「最快线路」就成了随机的。此外探测要关掉连接复用，否则第二次探测省掉 TLS 握手，
> RTT 会明显偏低。
>
> **官方参数全貌**见 [`rate-limit.md`](./rate-limit.md)。
