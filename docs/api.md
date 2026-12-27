# 官方私有 API 逆向文档

> **本文档是完整逆向汇总**（含考古过程、错误更正、网站备用方案、APK 字符串分析）。
>
> 👉 **要动手实现阅读器，请直接看 [`reader-api.md`](./reader-api.md)** ——
> 那是从中提取的、实现所需的精简接口文档。

> 逆向对象：`office/wnacg.apk` — `com.wnacg.app` **v1.2.2** (versionCode 122)；
> 签名协议取自 `office/紳士漫畫_1.2.4.apk` (2026-10-25)；
> **1.2.5 全量接口**取自 `office/紳士漫畫_1.2.5.apk`（versionCode 125，2026-12-06 解包，
> `assets/index.android.bundle`）；
> **AI 上色**取自官方 OTA bundle（`id=b0040eba-dfa1-48ab-95f4-cd068b7c85d9`，
> `createdAt=2026-12-04T17:14:57Z`，runtimeVersion `1.2.5`，2026-12-06 通过 OTA manifest 获取）；
> **2026-12-26 最新 OTA**：`id=f14ed850-7804-40cd-872d-d474d3e33c48`，
> `createdAt=2026-12-23T03:33:41.834Z`，runtimeVersion `1.2.5`（新增 AI 有聲漫、单页上色修复、
> 标签/标题纠错、拉黑用户、多风格上色），见 §2.18.6、§2.20 ~ §2.22；均为**静态还原，未发实盘请求**；
> 逆向方式：静态分析 Hermes 字节码（见 [附录 A](#附录-a逆向方法与复现)）+ **2026-09-17 实盘请求验证**
> 状态：**阅读器所需信息已全部确证**（线路系统 + 内容接口 + 图片签名机制）；
> **1.2.4 起新增的请求签名已还原**，见 [§3.2](#32-handshake-与请求签名--已还原2026-10-25)；
> **1.2.5 新增接口已还原**，见 [§2.13](#213-ai-翻译mtr-125-新增) ~ [§2.18](#218-ai-上色mcolor-ota-2026-12-04-新增)。
>
> **⚠️ 2026-12-06 更新**：官方 **1.2.5** 把 1.2.4 通过 OTA 下发的接口全部并入内置 bundle，
> 并新增 **AI 翻译（MTR）**、**增值服务商城（`pay_*`）**、**中国直连加速（`cn_direct_*`）**、
> **滑块验证码 / 邮箱验证码（`slider_*` / `send_regcode`）**，同时更换了线路域名并给
> `app_config` 加了 **Ed25519 强制验签**。
> **AI 上色不在 1.2.5 APK 内置包里**，是 2026-12-04 的 OTA 才加入的，见 [§2.18](#218-ai-上色mcolor-ota-2026-12-04-新增)。
> 本版新增内容均为**静态还原，未发实盘请求**；已有内容接口的实盘结论仍然有效。
>
> **⚠️ 2026-10-25 重要变更**：官方 **1.2.4** 给所有 `ctl=api` 请求加了签名校验，
> 未签名一律返回 body `code=403` / `簽名校驗失敗`。本文 2026-09 记录的
> 「签名不是全局强制」「`app_config` 匿名可调」等结论**只对 1.2.2 成立，已作废**。
> 实现与坑见 [`changes/api-signing.md`](./changes/api-signing.md)。
>
> **⚠️ 重要更正（2026-09-17）**：本文档早期版本断言「内容浏览不走私有 API、需抓取网站」。
> **该结论错误**，已更正。私有 API **提供完整的内容接口**（`detail` / `pages` /
> `albums` / `search` / `ranking` / `home` / …），见 [§2.10](#210-内容接口阅读器核心已实盘确证)。
> 网站抓取已降级为备用方案，见 [§2.11](#211-网站接口--备用方案非首选)。
>
> **本次实盘验证共发出约 45 个低频请求**（无凭据、无签名、间隔 ≥2.5s）：
> - 直连 `api.wnacgapp*.date` / `wnapi*.cfd`（DNS 未被污染，可直连）
> - 经本地代理（`127.0.0.1:7890`）访问 `www.wnacg.com` 与图床
>
> `www.wnacg.com` 与 `*.wnacg.download` 在本机为 **DNS 污染状态**
> （解析到 `222.201.54.123` 等虚假地址），需代理；`qy0.ru` 与全部 API 线路
> 解析到真实 Cloudflare IP，可直连。

标注约定：

- ✅ **已确证** — 直接来自 APK 字符串／配置，或已实盘请求验证
- ⚠️ **推测** — 基于命名惯例与相邻证据的合理推断，**未经运行时验证**
- ❓ **未知** — 尚未还原

---

## 0. 概览

### 0.1 应用架构

这个 App **不是原生安卓应用**，而是 Expo / React Native 套壳：

| 层 | 内容 |
|---|---|
| 原生壳 | Android + Expo SDK 57 / React Native |
| 业务逻辑 | 全部在 `assets/index.android.bundle`（**Hermes 字节码 v98**） |
| 原生 DEX | 只有 RN/Expo 运行时，无业务代码 |

**因此：接口逻辑无法从 DEX 侧分析，只能从 Hermes bundle 逆向。**

### 0.2 请求形态 ✅

所有私有接口都是 PHP 风格的 query 路由：

```
{base}/?ctl=api&act=<action>
```

带 `id` 的接口把 id 直接拼在 act 后面：

```
{base}/?ctl=api&act=ticket_reply&id=<id>
```

### 0.3 公共查询参数

从字符串表中直接提取到以下参数片段：

| 参数 | 字符串证据 | 含义 |
|---|---|---|
| `ts` | `&ts=` | 时间戳 |
| `nonce` | `&nonce=` | 随机数（防重放） |
| `sign` | `&sign=` | 签名 |
| `size` | `&size=` | 大小 |
| `args[]` | `&args[]=` / `?args[]=` | 业务参数数组 |

同时存在自定义请求头（✅ 字符串确证）：

```
X-Sign          签名
X-Token         令牌
X-Ts            时间戳
X-Request-URL
```

**⚠️ 2026-09-17 实测（1.2.2）：并非所有接口都需要签名。**

| 接口 | 无签名请求结果（1.2.2） | 1.2.4 / 1.2.5 |
|---|---|---|
| `act=app_config` | HTTP 200，正常返回数据 —— 开放 | **需要签名**（官方 `bootstrapConfig` 带签名头）；1.2.5 还要求响应 `sig` 通过 Ed25519 验签（§3.5） |
| `act=app_ads` | HTTP 200，正常返回数据 —— 开放 | **需要签名**（官方 `refresh()` 带签名头） |
| `act=handshake` | HTTP 200，`{"code":1,"msg":"參數錯誤"}` —— 开放但需要参数 | 仍开放（它本身不带签名头） |
| `act=me` | HTTP 200，`{"code":401,"msg":"未登入"}` —— 需要登录态 | 仍需登录 |

> **2026-10-25 更正**：1.2.2 的结论「签名不是全局强制的」**已作废**。
> 官方 **1.2.4** 起**所有 `ctl=api` 请求**都要带签名头，未签名一律 body `code=403` /
> `簽名校驗失敗`。协议见 [§3.2](#32-handshake-与请求签名--已还原2026-10-25)。

### 0.4 响应信封与错误码 ✅ 已实盘确证

**所有响应都是 HTTP 200**，错误信息放在 body 里 —— **客户端必须读 `code` 字段，不能只看 HTTP 状态码**。

成功（`app_config` / `app_ads`）：

```jsonc
{ "code": 0, "data": { … } }
```

失败：

```jsonc
{ "code": 1,   "msg": "參數錯誤" }    // 参数错误 —— 实测于 handshake 缺参
{ "code": 401, "msg": "未登入" }      // 未登录 —— 实测于 act=me
```

| code | msg | 含义 |
|---|---|---|
| `0` | — | 成功 |
| `1` | `參數錯誤` | 参数错误 ✅ 实测 |
| `401` | `未登入` | 未登录 ✅ 实测 |

> 注意 msg 是**繁体中文**。其余错误码 ❓ 未知。
> 根路径 `/` 返回 openresty 的 **HTTP 404 HTML**（非 JSON），说明 API 必须带 `?ctl=`。

### 0.5 域名清单

**API 线路**（1.2.2 / 1.2.4 实测 7 条；1.2.5 新增 2 条种子，共 9 条）：

```
https://api.wnacgapp1.date      ← 1.2.4 app.config / 1.2.5 内嵌兜底
https://api.wnacgapp2.date      ← 两组都有
https://api.wnapi1.cfd          ← 1.2.4 app.config / 1.2.5 内嵌兜底
https://api.wnapi2.cfd          ← 1.2.4 app.config / 1.2.5 内嵌兜底
https://api.wnapi3.cfd          ← 服务端下发
https://api.wnapi4.cfd          ← 服务端下发
https://api.wnapi5.cfd          ← 服务端下发
https://api.wnfun1.buzz         ← 1.2.5 app.config
https://api.wnfun1.site         ← 1.2.5 app.config
```

**测试 / 控制线路**（1.2.5 bundle 字面量，仅 `test` 环境使用）：

```
https://tapi1.quarrynode.net
https://tapi2.quarrynode.net
https://test.wnacg.ru
```

**控制面 / 配置自救线路**（1.2.5 新增，`getControlOrigins()`；正常 API 全线失败后，
客户端用它们各自握手并拉 `app_config`）：

```
生产：https://beacon.flintmetric.com      https://gateway.quarrynode.net
测试：https://devnode.quarrynode.net      https://devsync.flintmetric.com
      https://collect.flintmetric.com     https://relay.quarrynode.net
```

> ⚠️ 这些域名看起来像统计 / 开发域名，实际承担的是**暗线配置拉取**（日志 tag
> `rescue_ok` / `rescue_fail`，界面提示「暗線自救成功 / 全敗」），不是遥测。
> 域名会轮换，不要写死；以 bundle 里的 `getControlOrigins` 为准。

**图片/资源线路**：

```
qy0.ru                 ← 服务端下发（裸域名）
wnimg1.cfd ~ wnimg6.cfd ← 1.2.5 图片池（生产：1/2/3/4/6；测试：2/3/4/5）
t4.qy0.ru              ← JS bundle 中的静态字面量，路径前缀 /data/t/
t4.wnacg.download      ← 实测于 app_ads 响应中的广告图 URL
```

**OTA**：

```
https://ota.wnapp.date                    ← app.config updates.url
https://wnacg-ota.wnacg.workers.dev       ← 测试包内置 OTA 源
https://res.kestrelsync.com               ← OTA 远端池
https://edge.anvilmesh.net                ← OTA 远端池
```

**其他**：

```
www.wnacg.com          ← 官网（内容来源，见 §2.10）
app.wnapp.date         ← APK 更新源（实测于 app_config 的 apk_url）
api4.ipify.org / api6.ipify.org   ← 公网 IP 探测
1.1.1.1                ← DoH + trace（见 §1.4）
www.gstatic.com/generate_204      ← 连通性探测
```

> `www.wnacg.com` 在本机 **DNS 被污染**（解析到 `222.201.54.123` 等虚假地址），需代理。
> 而全部 API 线路解析到真实 Cloudflare IP，**可直连** —— 这正是「线路不需要代理」的实现方式。

---

## 1. 线路系统

> 这是 App 的「线路」功能。结论：**4 条静态线路 + 服务端下发的动态线路列表，按 RTT 测速选最快，失败自动切换，结果持久化。图片域名独立于 API 域名但共用同一套线路池机制。**

### 1.1 静态线路（编译期写死）✅

唯一出处：`assets/app.config` → `expo.extra`

```jsonc
{
  "extra": {
    "apiSeed":  "https://api.wnacgapp1.date",   // 主线路
    "apiSeeds": [                                // 全部线路
      "https://api.wnacgapp1.date",
      "https://api.wnacgapp2.date",
      "https://api.wnapi1.cfd",
      "https://api.wnapi2.cfd"
    ]
  }
}
```

**已逐文件扫描整个 APK 确认**：除 `app.config` 外，3 个 DEX、全部 native `.so`、全部 assets 均不含其他官方 API 域名。

JS bundle 里只出现 `https://api.wnacgapp1.date` 一处兜底；`wnacgapp2` / `wnapi1` / `wnapi2` 在 bundle 中 **0 命中**。说明 4 条线路是运行时经 `expo-constants` 读取 `extra.apiSeeds` 注入的。

**1.2.5 的 `app.config`**（2026-12-06 解包）已换成：

```jsonc
{
  "extra": {
    "apiSeed":  "https://api.wnfun1.buzz",
    "apiSeeds": [
      "https://api.wnfun1.buzz",
      "https://api.wnfun1.site",
      "https://api.wnapi3.cfd",
      "https://api.wnapi4.cfd",
      "https://api.wnapi5.cfd"
    ]
  }
}
```

同时 bundle 内仍保留一组**硬编码兜底种子**：`api.wnacgapp1.date` / `api.wnacgapp2.date` /
`api.wnapi1.cfd` / `api.wnapi2.cfd`。最终线路池 = 内嵌兜底 ∪ `apiSeeds` ∪（测试环境时）测试线路，
再去重。`apiSeeds` 里出现 `test` / `tapi` 或包名是 `com.wnacg.t1` / `com.wnacg.t2` 时，
客户端判定为 `test` 环境；否则为 `prod`。

> 4 条域名分属 `.date` 与 `.cfd` 两个非主流 TLD，均为免备案、低成本、不易被墙的选型 —— 与「不需要代理即可访问」一致。

### 1.2 动态线路列表（运行时下发）✅ 已实盘确证

**确证方式**：匿名 `GET https://api.wnacgapp1.date/?ctl=api&act=app_config` 返回 HTTP 200。

响应中的 `data.payload` 是一个 **JSON 字符串**（注意：是字符串，需要二次 `JSON.parse`），其中 `domains` 字段就是线路列表：

```jsonc
{
  "code": 0,
  "data": {
    "payload": "{\"version\":{…},\"ota_enabled\":0,\"domains\":{…},\"env\":\"prod\",\"ts\":1789619693}",
    "sig": "fdb03cdb…8e10df3202"        // 128 hex = 64 字节签名，见 §3.5
  }
}
```

解开 `payload` 后的 `domains`（**2026-09-17 实测值**）：

```jsonc
"domains": {
  "api": [                                  // API 线路，4 条
    "https://api.wnacgapp2.date",
    "https://api.wnapi3.cfd",
    "https://api.wnapi4.cfd",
    "https://api.wnapi5.cfd"
  ],
  "img": [                                  // 图片线路，6 条（无 scheme，裸域名）
    "qy0.ru", "wnimg2.cfd", "wnimg1.cfd",
    "wnimg3.cfd", "wnimg4.cfd", "wnimg5.cfd"
  ],
  "ota": [],                                // OTA 线路，当前为空
  "env": "prod"
}
```

**关键结论（实测得出）**：

1. **服务端下发的 API 线路与 `app.config` 里的不是同一组**。`app.config` 是
   `{app1.date, app2.date, wnapi1.cfd, wnapi2.cfd}`，服务端给的是
   `{app2.date, wnapi3.cfd, wnapi4.cfd, wnapi5.cfd}` —— 两组**重叠但不等价**。
2. **两组线路当前全部可用**。实测 7 条（并集）全部 HTTP 200，响应体大小一致（1572 字节），
   全部位于 Cloudflare（`104.21.x` / `172.67.x`）。
   → 正确策略是**服务端列表 ∪ 本地种子**，而不是二选一。
3. `img` 列表是**裸域名**（`qy0.ru`），而 `api` 列表**带 `https://` 前缀** ——
   拼接时注意格式差异。
4. 响应 `ts: 1789619693` = 2026-09-17，说明 `app_config` 是实时下发的。

完整的 7 条线路（`app.config` 4 条 + 服务端新增 3 条）：

```
https://api.wnacgapp1.date     ← app.config
https://api.wnacgapp2.date     ← 两组都有
https://api.wnapi1.cfd         ← app.config
https://api.wnapi2.cfd         ← app.config
https://api.wnapi3.cfd         ← 服务端下发
https://api.wnapi4.cfd         ← 服务端下发
https://api.wnapi5.cfd         ← 服务端下发
```

> ⚠️ 服务端列表会随版本轮换。历史先例：`lanyeeee/wnacg-downloader` 曾报过
> 「网址从 03 改到 05」导致客户端失效。**必须以 `app_config` 的返回值为准。**

### 1.2.1 `app_config` 的签名 ⚠️ 1.2.2 开放，1.2.4 起必须签

2026-09-17 在 1.2.2 上实测：请求**未带任何 `sign` / `ts` / `nonce`**，直接拿到 HTTP 200。
**该结论已作废** —— 1.2.4 起 `app_config` 同样要求 `X-Token` / `X-Ts` / `X-Sign`
（官方自己的 `bootstrapConfig` 也调 `signHeaders('app_config')`）。
客户端启动流程因此变成「**先握手拿 token，再拉配置**」，线路探测也不例外。

**1.2.5 起配置改为强制验签**：`bootstrapConfig` 拿到响应后必须先
`JSON.parse(data.payload)`、再用内置 Ed25519 公钥校验 `data.sig`，**验不过就换下一条线路**，
不会采用未验签的配置。校验失败/`env` 不匹配都会触发 `nextApi()` + `resetToken()`。
公钥与校验细节见 [§3.5](#35-响应签名--已还原1252026-12-06)。

### 1.3 选路算法 ✅（函数名确证）

字符串表中直接提取到完整的选路函数族：

| 函数/变量 | 推断作用 |
|---|---|
| `apiPoolSize` | 线路池大小 |
| `apiTimeout` | 单线路超时 |
| `getApiPool()` | 取线路池 |
| `getApiIdx()` | 取当前选中线路的索引 |
| `getApiBase()` | 取当前 base URL |
| `pickApi()` | 从池中挑一条 |
| `selectApi()` | 选中某条线路 |
| `nextApi()` | 切到下一条 |
| `isApi()` | 判定某 URL 是否属于当前 API |

配套的持久化键：

```
api_rtt_v1        # 各线路的 RTT（往返延迟）测量结果
api_root_pref_v1  # 用户偏好/当前选中的线路
api_device_id_v1  # 设备 ID
```

**推断的选路流程**（⚠️ 算法细节未还原，但机制由命名强约束）：

```
1. 取线路池 = app_lines_v1(服务端下发) ∪ apiSeeds(app.config 兜底)
2. 对每条线路测 RTT → 结果存 api_rtt_v1
3. pickApi() 选 RTT 最低者；用户手动选择时走 selectApi() → api_root_pref_v1
4. 请求失败 → nextApi() 切下一条重试
5. 探测公网 IP 用 https://api4.ipify.org/ 与 https://api6.ipify.org/
```

### 1.4 图片线路 ✅ 已确证

**图片有独立于 API 的线路池**，由 `app_config` 的 `domains.img` 下发（6 条，裸域名）：

```
qy0.ru  wnimg1.cfd  wnimg2.cfd  wnimg3.cfd  wnimg4.cfd  wnimg5.cfd
```

配套的持久化键：

```
img_root_pref_v1    # 图片域名偏好
```

**探测逻辑独立于 API 线路**（函数名确证）：

```
probeImg       探测图片线路
probeImgLine   单条图片线路探测
getImgPool     取图片线路池
getImgBase     取当前图片 base
getImgIdx      取当前图片线路索引
getImgGen      图片 URL 生成器（推测用于 cache-busting）
getImgConc     图片并发数
```

UI 上也是**独立分组**的，中文文案直接可证：

```
接口线路        ← API 线路
图片线路        ← 图片线路
```

图片 URL 的实际形态（实测于 `app_ads` 响应）：

```
//t4.wnacg.download/data/t/3370/28/17666028909263.gif
  └─ 域名 ────────┘└─ 路径 ──┘└─ aid ─┘└n┘└─ 时间戳 ─┘
```

> 路径 `/data/t/{aid}/{n}/{timestamp}.{ext}` 与 JS bundle 里的静态字面量
> `https://t4.qy0.ru/data/t/` 吻合 —— `qy0.ru` 与 `wnimg*.cfd` 是同一套 CDN 的不同域名。

#### 图片 CDN 实测 ✅ 不需要签名，但域名封锁状态不一

2026-09-17 实测（无签名 / 无 Referer / 无凭据）：

```
t4.qy0.ru         + /data/t/3370/28/17666028909263.gif
  → HTTP 200, Content-Type: image/gif, 84519 bytes, magic 47494638 ("GIF8")   ✅ 可用

t4.wnacg.download + 同一路径
  → DNS 解析失败（getaddrinfo failed）                                        ❌ 被污染
```

**两个结论：**

1. **图片 CDN 完全开放** —— 不需要任何签名或 Referer 校验，直接 GET 即可。
   阅读器取图不需要走任何鉴权流程。
2. **同一套 CDN 的不同域名被封锁状态不同** —— `qy0.ru` 通，`wnacg.download` 不通。
   这正是服务端下发 6 个图片域名的原因。
   → **客户端必须做图片域名轮换 + 失败切换，不能只用一个域名。**

### 1.5 线路检测机制 ✅ 已确证

App 内有专门的线路检测页：路由 `/line-check`。UI 文案（繁体原样）：

```
线路检测
接口线路 / 图片线路
自动测试各线路的连通性、延迟与速率;…
自动测试各线路的连通性与延迟;点击某…
切换线路重试
提示: 本次API可连但配置仍…
将清除已保存的线路设置,重新从…        ← 会重新从服务端拉取
```

**检测函数族**（全部来自字符串表，确证）：

| 函数 | 作用 |
|---|---|
| `probeConn` | 连通性探测 |
| `probeGet` | 发起探测请求 |
| `probeTrace` | 走 trace 端点探测 |
| `probeImg` / `probeImgLine` | 图片线路探测 |
| `speed` | 速率测量 |
| `ping` | 延迟测量 |
| `resetLines` | 重置线路（对应「清除已保存的线路设置」） |

**探测用的外部端点**（字符串确证）：

```
https://1.1.1.1/dns-query?name=          ← DoH（DNS over HTTPS）
https://1.1.1.1/cdn-cgi/trace            ← Cloudflare trace，取出口 IP/位置
https://www.gstatic.com/generate_204     ← 标准连通性探测（204 无内容）
https://api4.ipify.org/                  ← 公网 IP 探测
https://api6.ipify.org/
```

> **重要发现：App 用 DoH（`1.1.1.1/dns-query`）解析域名**。
> 这正是「线路不需要代理就能访问」的关键实现 —— 绕开本地 DNS 污染直接拿真实 IP。
> 另有 `dohNote` / `dohA` 函数与 `manifest.json` 的存在，推测内置了 DoH 服务器列表与降级策略。
>
> **客户端应当照做**：用 DoH 解析 API/图片域名，而不是依赖系统 DNS。
> 否则在污染网络下域名会解析到假 IP 而连接失败。

### 1.6 客户端选路伪代码 ⚠️（算法细节未还原，机制已确证）

```kotlin
// 候选线路 = 服务端下发 ∪ 本地种子（实测两组不等价，必须合并）
val apiLines: List<String> =
    (remoteConfig.domains.api + Constants.extra.apiSeeds).distinct()

// 1) 首次启动：并发探测，缓存 RTT —— 对应 api_rtt_v1
val rtt: Map<String, Long> = apiLines.associateWith { probeRtt(it) }

// 2) 选路：最快优先，失败切下一条 —— 对应 pickApi / nextApi
suspend fun call(action: String, args: Map<String, String>): Response {
    for (base in apiLines.sortedBy { rtt[it] ?: Long.MAX_VALUE }) {
        runCatching {
            return http.get("$base/?ctl=api&act=$action", args)
        }.onFailure { /* nextApi() */ }
    }
    throw NoLineAvailable()
}

// 3) 图片同理，用 domains.img（注意是裸域名，需自行补 https://）
val imgBase = "https://" + pickImgLine()   // 对应 getImgBase / getImgPool
```

> 建议**不要**试图复刻 `pickApi` 的确切权重（RTT / 速率 / 随机），
> 只要做到「并发探测 + 最快优先 + 失败切换 + 持久化」即可，行为上等价。

---

## 2. 接口清单

从字符串表中提取到 **21 条**完整 URL 模板。以下按功能分组。

### 2.1 配置与广告

#### `act=app_config` ✅ 已实盘确证

```
GET {base}/?ctl=api&act=app_config
```

**1.2.4 起需要请求签名**（§3.2），不需要登录。返回应用配置 + 线路列表 + 版本信息。

响应结构（`payload` 是 **JSON 字符串**，需二次解析）：

```jsonc
{
  "code": 0,
  "data": {
    "payload": "<JSON 字符串>",
    "sig": "fdb03cdb…8e10df3202"      // 64 字节签名，见 §3.5
  }
}
```

`payload` 解析后的完整结构（2026-09-17 实测）：

```jsonc
{
  "version": {
    "name": "1.2.2",
    "code": 122,
    "apk_url": "https://app.wnapp.date/android/1.2.0/122/wnacg.apk",
    "force": 0,                        // 是否强制更新
    "log": "122版本更新\n【新功能】…"   // 更新日志（繁体中文）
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

> **这是客户端启动时必须调的第一个接口** —— 线路列表、图片线路、版本更新全在这里。
> 详细分析见 [§1.2](#12-动态线路列表运行时下发--已实盘确证)。

#### `act=app_ads` ✅ 已实盘确证

```
GET {base}/?ctl=api&act=app_ads
```

**1.2.4 起需要请求签名**（§3.2），不需要登录。返回广告位配置。

响应结构（实测片段）：

```jsonc
{
  "code": 0,
  "data": {
    "slots": {
      "detail_action": [                          // 广告位名称
        {
          "type": 1,                              // 1 = 图片（推测）
          "src": "//t4.wnacg.download/data/t/3370/28/17666028909263.gif",
          "title": "",
          "link": "https://ent.gbekw.shop/?n=1202hyx",   // 点击跳转（第三方广告联盟）
          "open": 1                               // 是否启用（推测）
        }
      ]
    }
  }
}
```

观察：

- 广告图 URL 是**协议相对**的（`//t4.wnacg.download/...`），路径形如 `/data/t/{aid}/{n}/{timestamp}.{ext}`
- 落地点是第三方域名 `ent.gbekw.shop`（广告联盟），非官方自有
- 广告位按名称组织（`slots.<位置名>[]`），实测到的位置名只有 `detail_action` ❓ 其余位置名未知
- 持久化键 `app_ads_cache_v1` 对应此响应的缓存

> **对本项目（无广告客户端）的意义**：广告完全由服务端下发，**只要客户端不调用这个接口、不渲染 `slots`，就没有任何广告**。不需要任何"去广告"逻辑，也不存在本地内置的广告 SDK。

### 2.2 握手与账号

| Action | 模板 | 说明 |
|---|---|---|
| `handshake` | `/?ctl=api&act=handshake` | 密钥协商，所有加密请求的前置 |
| `me` | `/?ctl=api&act=me` | 当前用户信息 |
| `logout` | `/?ctl=api&act=logout` | 登出 |

### 2.3 收藏夹分类

| Action | 模板 |
|---|---|
| `favclass_add` | `/?ctl=api&act=favclass_add` |
| `favclass_del` | `/?ctl=api&act=favclass_del` |
| `favclass_edit` | `/?ctl=api&act=favclass_edit` |

### 2.4 收藏与关注

| Action | 模板 |
|---|---|
| `fav_add` | `/?ctl=api&act=fav_add` |
| `fav_del` | `/?ctl=api&act=fav_del` |
| `follow_add` | `/?ctl=api&act=follow_add` |
| `follow_del` | `/?ctl=api&act=follow_del` |

#### 2.4.1 官方书架的收藏与同步

2026-12-23 OTA（`f14ed850-7804-40cd-872d-d474d3e33c48`）与 2026-12-04 OTA 的收藏写入路径和字段一致。以下结论来自客户端静态分析，未使用线上账号写入。

以下请求均需登录，路径为 `/?ctl=api&act=<action>`。POST 使用 `application/x-www-form-urlencoded`。

| 操作 | 方法与 action | 参数 | 响应处理 |
|---|---|---|---|
| 查询作品归属 | GET `favclass` | `aid`，传 0 只查分类 | `data.list` 是分类列表，指定作品时还读取 `data.faved` 和 `data.favcid` |
| 收藏或移动分类 | POST `fav_add` | `aid`、`favcid` | 官方弹窗 `doFav` 调用 `rFavTo`，以顶层 `code == 0` 判断成功，不读取 `data` |
| 取消收藏 | POST `fav_del` | `aid` | 官方弹窗调用 `favDel` |
| 分页查看 | GET `favorites` | `page`、`favcid` | 分类下的作品列表，另见 §2.12.3 |
| 同步书架 | GET `fav_sync` | 全量传 `page`，增量加 `since`、`ids=1` | 读取 `list`、`total`、`now`、`has_more`，增量还会读取 `ids` |

**快捷收藏的参数。** 包内还导出了只传 `aid` 的 `favAdd`，但在详情页和阅读器的收藏弹窗里，选中官方分类后走的是 `rFavTo(aid, favcid)`。本地书架使用独立分支，内部标记 `-1` 不发给服务端。NekoToon 将未分组映射为 `favcid=0`。静态代码无法确认服务端是否要求该字段，也不能证明省略它与传 0 等价。

**收藏标记。** 12 月 23 日版新增 `markFavId`、`useIsFaved` 等客户端状态管理。官方弹窗收藏成功后更新作品标记，并使书架同步缓存失效。详情返回 `faved` 为真时也会补记。匿名详情里的 0 不能作为删除账号收藏的依据。

**增量同步。** 两版 OTA 都使用 `shelf_sync_v3` 缓存。增量请求从上次服务端时间往前回退 60 秒，按 `has_more` 翻页。客户端按作品 ID 合并变更，用 `ids` 中的 `[aid, favcid]` 对账，移除已取消的作品并更新分类。

### 2.5 浏览历史

| Action | 模板 |
|---|---|
| `history_del` | `/?ctl=api&act=history_del` |
| `history_clear` | `/?ctl=api&act=history_clear` |

### 2.6 评论（独立控制器）

| Action | 模板 |
|---|---|
| `post` | `/?ctl=comment&act=post` |
| `vote` | `/?ctl=comment&act=vote` |

> 注意是 `ctl=comment`，不是 `ctl=api`。

### 2.7 工单

| Action | 模板 |
|---|---|
| `ticket_create` | `/?ctl=api&act=ticket_create` |
| `ticket_reply` | `/?ctl=api&act=ticket_reply&id=<id>` |
| `ticket_close` | `/?ctl=api&act=ticket_close&id=<id>` |

### 2.8 私信

| Action | 模板 |
|---|---|
| `sixin_send` | `/?ctl=api&act=sixin_send` |

> 「sixin」= 私信。

### 2.9 通用模板

```
/?ctl=api&act=      # 基础模板，action 由运行时拼接
```

### 2.10 内容接口（阅读器核心）✅ 已实盘确证

> **⚠️ 本节曾写错，2026-09-17 已更正。**
> 原结论是「内容浏览不走私有 API」，**错误**。错因：app 把 URL 拼成
> `base + "/?ctl=api&act=" + action`，**部分 action 名是独立字符串**，不在
> `act=` 模板里。当时只搜索了含 `act=` 的完整模板，漏掉了这类。
> 后用「拿一个确定不存在的 action 做对照」的方法探测，才发现了真实接口。

**对照实验（关键方法）：**

```
act=zzz_not_a_real_action   → HTTP 404 (openresty)            ← 未知 action
act=album_list              → HTTP 404 (openresty)            ← 不存在
act=detail                  → HTTP 200 {"code":404,"msg":"作品不存在"}   ← 存在
act=search                  → HTTP 200 {"code":0,"data":{...}}           ← 存在
```

**结论：内容浏览完全走私有 API，不需要抓取网站。**

#### 2.10.1 全部已确证 action

| Action | 存在 | 说明 |
|---|---|---|
| `detail` | ✅ | 相册详情（参数 `aid`） |
| `pages` | ✅ | **页图列表（参数 `aid`）★ 阅读器核心** |
| `albums` | ✅ | 相册列表（参数 **`cate_id`** / `page`；新版另有 `paged=1`，见 §2.12.3） |
| `search` | ✅ | 搜索（参数 **`kw`** / `page`；新版另有 `sort` + 筛选参数，见 §2.12.3） |
| `suggest` | ✅ | 搜索词补全（参数 **`kw`**） |
| `ranking` | ✅ | 排行榜（参数 `type` / `page`） |
| `category_tree` | ✅ | 分类树 |
| `home` | ✅ | 首页各版块 |
| `comments` | ✅ | 评论（参数 `aid` / `page`） |
| `user_albums` | ✅ | 某用户的投稿（参数 `uid` / `limit` / `cursor`，见 §2.10.5） |
| `dl_check` | ✅ | 下载许可检查（需登录） |
| `favorites` `history` `block_get` | ✅ | 需登录 |
| `albums_paged` `ranking_paged` `tag` `tag_paged` `category` `banner` | ❌ | action 名不存在（分页靠 `paged=1`，见 §2.12.3） |
| `also_read` `tag_rec` `chapters` `read_mark` | ✅ 新版 | 新客户端（OTA 2026-10-23）新增，见 §2.12 |

> **注意参数名是 `kw` 不是 `q`**。用 `q=` 会返回 openresty 404。
> 但 `search` 的响应体里有个误导性的 `"q":""` 字段 —— 别被它带偏。

#### 2.10.2 `act=detail&aid={aid}` — 相册详情

实测 `aid=385414`，474 字节：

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
    "author_tougao": 159575,
    "uid": 3,
    "faved": 0,          // 当前用户是否已收藏
    "following": 0       // 是否已关注作者
  }
}
```

#### 2.10.3 `act=pages&aid={aid}` ★ 页图列表

实测 `aid=385414`，**18,277 字节**，67 张：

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
    ]
  }
}
```

**这个接口比抓网页强得多：**

| 字段 | 说明 | 抓网页能拿到吗 |
|---|---|---|
| `url` | 原图，含 verify 签名 | ✅ 能（HTML 里也有） |
| **`lq`** | **低画质版**（`.w1280.webp`），对应 app 的「高速模式」 | ❌ **拿不到** |
| **`w` / `h`** | **图片宽高** —— 可预分配布局、避免跳动 | ❌ **拿不到** |

#### 2.10.4 图片域名替换 ★ 重要

`pages` 返回的域名是 `*.wnacg.download`（`img5.` / `webp.`），
**而该域名在部分网络下被 DNS 污染**（本机实测 `t4.wnacg.download` 解析失败）。

对照实验：

```
img5.qy0.ru/data/3854/14/0001.webp?verify=…          → HTTP 200, image/webp ✅
t4.wnacg.download/data/t/3370/28/…gif                → DNS 解析失败 ❌
```

而**同一张图的 verify 签名在两个域名下通用**。

**所以 app 的这套机制到此完全解释清楚了：**

```
getImgPool()  ← app_config 的 domains.img（qy0.ru / wnimg1~5.cfd，裸域名）
getImgBase()  ← 当前选中的图片域名
getImgIdx()   ← 索引
img_root_pref_v1 ← 用户偏好（持久化）
正则 ^(https?:)?\/\/((?:t|img)\d+)\.[^/]+(\/.*)?$  ← 提取并替换 host
```

**客户端必须做的**：拿到 `pages[].url` / `lq` 后，**把 host 段替换成
`app_config.domains.img` 里可用的域名**，而不是直接用 API 返回的域名。

#### 2.10.5 其余内容接口

**`act=albums&cate_id={cid}&page={n}`** — 相册列表。实测响应含分页字段：

```jsonc
{
  "code": 0,
  "data": {
    "list": [ { "id", "title", "cover", "cate_id",
                "category", "pages", "comments", "time" } ],
    "total": 298840,     // 总数
    "pages": 24904,      // 总页数
    "page": 900          // 当前页
  }
}
```

`cate_id=0`（或省略）表示全部分类。

> ⚠️ **参数名是 `cate_id`，不是 `cate`。** 实测（2026-09-18）：
> 不带参数 / `cate=0` / `cate=5` / `cate=19` 返回**完全相同**的列表（`pages=24910`），
> `cate_id=5` 才是 17590。服务端**静默忽略未知参数** —— 不报错、不返回空，
> 照常给全量列表。写错参数名的症状是「点任何分类列表都不变」，没有任何报错可循。
>
> **顶级 id 和子类 id 都有效**：`cate_id=5`（同人誌）返回其全部子类的作品，
> 不必先降到叶子分类。

**`act=search&kw={关键词}&page={n}`** — 搜索。响应结构与 `albums` 类似。
实测 `kw=nurse` 返回正常结果。

**`act=suggest&kw={词}`** — 搜索词补全：

```jsonc
{ "code": 0, "data": { "list": ["nursery","nurse cosplay","nurse ai", …], "kw": "nurse" } }
```

**`act=ranking&type={week}&page={n}`** — 排行榜。比 `albums` 多两个字段：

```jsonc
{ "id", "title", "cover", "cate_id", "category", "pages", "comments",
  "favs": 2734,      // 收藏数 ★
  "rank": 1,         // 排名 ★
  "time" }
```

`type` 取值（来自网站侧 URL）：`week` / `day` / `month` / `year`（⚠️ API 侧仅实测 `week`）。

**同一个 action 还有一套「随机抽样」参数**（官方 App 详情页的「热门推荐」用的）：

```
act=ranking&pool=200&limit=12&rand={随机值}       ← 注意：不带 type
```

| 参数 | 官方取值 | 语义 |
|---|---|---|
| `pool` | `200` | 候选池大小 |
| `limit` | `12` | 抽样条数 |
| `rand` | 变量 | 随机化。**语义未确证**：种子 / 偏移 / 开关真值都有可能 |

> **2026-10-25 真机验证**：详情页「热门推荐」可以匿名拉取，`rand` / `pool=200` /
> `limit=12` / `cate_id` 均被接受。响应里额外带 `"nextCursor":0,"ended":1` ——
> ⚠️ 这里的 `ended` 是**整数 0/1**，而 `user_albums` 那边是布尔 `false`，两处形状不同。
>
> `rand` 的真实语义仍**未确证**（种子 / 偏移 / 开关真值都有可能）。来源是官方 APK
> 反编译产物里 `api('ranking', {rand, pool: 200, limit: 12})` 这一处调用形态；
> `pool` 和 `rand` **在全包里各自只出现这一次**，不是通用排行榜代码。

**`act=category_tree`** — 分类树：

```jsonc
{ "code": 0, "data": { "tree": [
  { "id": 0,  "name": "全部分類", "subs": [] },
  { "id": 5,  "name": "同人誌",   "subs": [ {"id":12,"name":"日語"}, {"id":16,"name":"English"}, … ] }
]}}
```

**`act=home`** — 首页版块：

```jsonc
{ "code": 0, "data": { "sections": [
  { "title": "最新更新", "parent": "全部分類", "cate_id": 0, "items": [ … ] }
]}}
```

**`act=comments&aid={aid}&page={n}`**：

```jsonc
{ "code": 0, "data": { "list": [], "count": 0, "page": 1, "has_more": 0 } }
```

**`act=dl_check`**（未登录）：

```jsonc
{ "code": 0, "data": { "allowed": false, "msg": "請先登入後再下載" } }
```

**`act=user_albums`** — 某个投稿者的作品。

**参数格式已从反编译产物读出**，不再需要「试参」（`wnacg.js:636563`）：

```js
// 首页
r9 = { 'uid': …, 'limit': … };
// 翻页（走到带 cursor 的分支时才多带一个）
r7 = { 'uid': …, 'cursor': …, 'limit': … };
api('user_albums', params);
```

| 参数 | 说明 |
|---|---|
| `uid` | 投稿者 id，来自 `act=detail` 响应的 `uid` |
| `limit` | 条数 |
| `cursor` | **翻页游标**。⚠️ 这个接口**不是 `page` 翻页**，是 cursor —— 首页不传 |

响应（**2026-10-25 真机验证**，匿名可调）：

```jsonc
{
  "code": 0,
  "data": {
    "user": {
      "id": 3,
      "name": "飞鸟",
      "avatar": "userpic/b0794f25422e2034d981c0b05f6956a1.jpg",
      "tougao": 164286          // 投稿总数
    },
    "list": [ /* 作品卡，字段同 §2.10.5 的 albums；额外带 is_series / series_status / sort_time */ ],
    "nextCursor": 398645,       // 数字；首页为 0
    "ended": false              // ⚠️ 本接口是布尔，ranking 那边是整数 0/1，见下
  }
}
```

实测要点：

- `limit=24` 可显式传；首页**不带** `cursor`，之后传上一条的 `nextCursor`，直到 `ended`。
- `avatar` 是**相对路径**，官方 detail 映射器的规则是拼在当前 **API base** 后面
  （`http…` 原样、`//` 补 `https:`、`/` 开头直接拼），**不走 `domains.img`**。
- ⚠️ **`ended` 跨接口形状不一致**：本接口给 `false`，`ranking` 的推荐位给 `1`。
  客户端必须两种都吃，按单一类型建模会让整个响应解码失败。

> ⚠️ **这个接口不要用来做「同作者作品」，两个原因：**
>
> 1. **`uid` 是「投稿者」，不是「原作者」。** 样本 `aid=385414`：`uid=3`、`author="飞鸟"`、
>    `author_tougao=159575` —— 这种量级的账号是**汉化组 / 搬运号**，不是画师本人。
>    按 `uid` 拉会拿到同一个上传者搬的全部东西，和「同一个画师的作品」是两回事。
> 2. **接口里根本没有「原作者」这个维度。** `detail` 只给 `uid`（投稿者）和一个纯展示用的
>    `author` 字符串，没有任何地方能反推真正的原作者。所以「同作者推荐」这个功能
>    **在这套 API 上做不出来**，不要试图用 `act=search&kw={author}` 绕 —— 那是按标题/关键词
>    的模糊匹配，`author` 字符串本身也不是稳定标识（同名、改名、汉化组前缀都会飘）。
>
> 另：**匿名能不能调没实测过。** 只验证过这个 action **存在**（用不存在的 action 做对照，
> 它不返回 404）。`dl_check` / `favorites` / `history` 是明确标「需登录」的，它不在其中 ——
> 但这只是推断。

#### 2.10.6 阅读器的完整调用链

```
⓪ act=handshake                     → 换 token + session_key（1.2.4 起）
① act=app_config                    → 线路列表 + 图片域名池（要签名）
② act=home / albums / search / ranking / category_tree   → 找漫画
③ act=detail&aid={aid}              → 相册元数据
④ act=pages&aid={aid}               → 67 张页图（url + lq + w/h）
   ↓ 把 host 换成 domains.img 里可用的域名
⑤ 并行下载（原图或 lq，取决于清晰度设置）—— 图片 CDN 仍不验签
```

**1.2.4 起 ⓪①~④ 都要签名（§3.2）；网页抓取仍然不需要。图片 CDN 与 `verify` 不变。**

### 2.11 网站接口（⚠️ 备用方案，非首选）

> **2026-09-17 更正**：本节原为「阅读器核心」，现已降级。
> 因为 [§2.10](#210-内容接口阅读器核心已实盘确证) 已确证**私有 API 提供全部内容接口**。
>
> **首选私有 API**，理由：结构化 JSON、字段更全（含 `lq` 低画质版与 `w`/`h` 尺寸）、
> 不受网站改版影响、不需要 HTML 解析。
>
> 本节保留的价值：
> - API 若某天出现内容缺口时的兜底
> - `aid` / `verify` / CDN 域名的**静态结构参考**（两套体系完全一致）
> - 网页调试时对照用
>
> 以下内容均为 2026-09-17 的实测记录，仍然准确。

网站是**服务端渲染的 PHP 站**（`<meta name="generator" content="MeiuPic 2.2.0">`），
HTML 完整、无需执行 JS 即可解析。

**`robots.txt` 检查**：`User-agent: *` → `Allow: /`，通用 UA 全站允许（仅屏蔽 Googlebot）。

#### 2.11.1 完整阅读流程只有 2 个请求

```
① GET /photos-index-aid-{aid}.html      → 相册元数据（标题/页数/标签/封面）
② GET /photos-item-aid-{aid}.html       → 全部页图 URL（含 verify 签名）
     ↓
   并行下载 page_url[] 里的每一张图
```

**不需要自己计算任何签名** —— 签名 token 由 ① ② 的响应直接给出。

#### 2.11.2 URL 一览

| 路径 | 用途 |
|---|---|
| `/photos-index-aid-{aid}.html` | **相册详情**（元数据 + 缩略图分页） |
| `/photos-index-page-{n}-aid-{aid}.html` | 详情页的第 n 页缩略图（每页 12 张） |
| `/photos-item-aid-{aid}.html` | **全部页图 URL**（阅读器数据源）★ |
| `/photos-slide-aid-{aid}.html` | 滑动阅读器页面（HTML 外壳，内部加载上一条） |
| `/photos-view-id-{pid}.html` | 单张图查看页（含该张的全图 URL） |
| `/albums-index-cate-{cid}.html` | 分类列表 |
| `/albums-index-cate-{cid}-page-{n}.html` | 分类列表分页 ⚠️ 推测 |
| `/albums-favorite_ranking.html` | 收藏排行榜 |
| `/albums.html` | 全部分类入口 |
| `/feed-index-aid-{aid}.html` | 该相册 RSS |
| `/feed.html` | 全站 RSS |
| `/users-login.html` / `/users-reg.html` | 登录 / 注册 |

`{aid}` = 相册 ID，`{pid}` = 单张图的图片 ID，`{cid}` = 分类 ID。

#### 2.11.3 `GET /photos-index-aid-{aid}.html` 详情页

实测样本：`aid=385414`，HTTP 200，28,913 字节。

**可提取字段：**

| 字段 | 提取方式 | 实测值 |
|---|---|---|
| 标题 | `<div id="bodywrap" class="userwrap"><h2>…</h2>` | `[みかか (榎本ひでひら)] 囲みぶっかけ！…` |
| 页数 | `頁數：{n}P` | `67P` |
| 分享编号 | `編號：wnacg{aid}` | `wnacg385414` |
| 上传时间 | `上傳於{date}` | `2026-09-17` |
| 分类路径 | 面包屑里的 `/albums-index-cate-{cid}.html` 链 | `同人誌 > 漢化` |
| 封面/缩略图 | `<img src="//{imgDomain}/data/t/{aid}/{n}/{ts}.webp">` | 见下 |
| 阅读器入口 | `<a id="reader-btn" href="/photos-slide-aid-{aid}.html">` | — |

> `編號：wnacg{aid}` 正是 APK 中正则 `^wnacg(\d{1,9})$` 的来源 —— 用于分享码解析。

**缩略图 URL 格式**（`t` = thumbnail）：

```
//t4.qy0.ru/data/t/{aid}/{n}/{timestamp}.webp
    └─┬──┘└──┬──┘└aid┘└n┘└──── 时间戳 ────┘
   t{N} 子域名  固定路径段
```

注意是**协议相对 URL**（`//` 开头），客户端需自行补 `https:`。

#### 2.11.4 `GET /photos-item-aid-{aid}.html` ★ 页图列表

实测样本：`aid=385414`，HTTP 200，7,513 字节。**这是阅读器的关键接口** ——
一次拿到全部页图。

响应是一段 JS（不是 JSON，需要正则提取 `mReader.initData({...})` 的参数）：

```javascript
$(document).ready(function(){
    mReader.initData({
      "page_url": [
        "http://img5.qy0.ru/data/3854/14/0001.webp?verify=1789603200-uFsujBVZBMtWaBte_oC-AmFDcb8El8ttePIRPOGzFjc",
        "http://img5.qy0.ru/data/3854/14/0002.webp?verify=1789603200-EYUG-lfZoJXGJ867d6eD3cCwYV00c-ZlfnhMmWRJi44",
        // …共 67 条，页号 0001→0067 连续
      ],
      "chapter_type": 0,
      "chaptertype": 0,
      "chapter_true_type": 1,
      "chapter_num": 1,          // 章节数
      "updatetime": 0,
      "sum_pages": 0,
      "sns_tag": 1,
      "uid": 0,
      "username": "",
      "translatorid": "0",
      "translator": "",          // 汉化组
      "link": "",
      "message": "",
      "download": "",
      "hidden": 0,
      "direction": 0,            // 阅读方向
      "filesize": 0,
      "high_file_size": 0,
      "picnum": 0,
      "hit": 0,
      "next_chap_id": 0,         // 下一章（多章节作品）
      "comment_count": 0
    });
});
```

> **解析提示**：JSON 里最后一个数组元素后有**多余逗号**（`"…",]`），
> 标准 JSON 解析器会报错。Python 直接用 `json.loads` 会失败
> （实测 `Expecting value: line 1 column 7116`）—— 需先做容错处理。
>
> 实测样本中除 `page_url` 外的字段大多为 0/空串，推测在多章节作品或登录态下才有值。
> `chapter_num` / `chapter_true_type` / `next_chap_id` 对应 App 里的
> 「超长漫画自动分章」功能。

#### 2.11.5 图片 URL 与 verify 签名 ★★

**全尺寸图 URL 格式**：

```
http://img5.qy0.ru/data/3854/14/0001.webp?verify=1789603200-uFsujBVZBMtWaBte_oC-AmFDcb8El8ttePIRPOGzFjc
       └──┬───┘└─ 路径 ─┘└页号┘└─┬─┘└──────────┬──────────┘
       img{N}         无 t/ 段   时间戳      43 位 base64url 签名
```

与缩略图的区别：

| | 缩略图 | 全尺寸图 |
|---|---|---|
| 子域名 | `t{N}.qy0.ru` | `img{N}.qy0.ru` |
| 路径 | `/data/t/{aid}/{n}/…` | `/data/{aid}/{n}/…`（**无 `t/`**） |
| 文件名 | `{时间戳}.webp` | `{页号:04d}.webp` |
| 需要 verify？ | **否** ✅ | **是** ⚠️ |

**verify 是否强制 —— 已实测：**

```
带 verify    → HTTP 200, image/webp, 246,900 bytes, magic 52494646 ("RIFF")  ✅
不带 verify  → HTTP 403  ❌
```

**结论：全尺寸图签名是强制的，缩略图不需要。**

**但客户端不需要实现签名算法**，原因：

1. `verify` 由 `/photos-item-aid-{aid}.html` **直接下发**，客户端照抄即可
2. 时间戳部分 `1789603200` 恰好是**当天 UTC 零点**（`20713 × 86400`），
   说明签名密钥**按天轮换**
3. 同一相册内所有页共享同一时间戳，但**每页签名不同**（含页号）

> **这大大降低了实现难度**：不需要还原 HMAC/Ed25519 算法，也不需要内置密钥，
> 只要把服务端给的 URL 原样使用即可。
>
> ⚠️ 但要注意：签名可能**绑定时效**（按天）。客户端**不应长期缓存图片 URL**，
> 每次进入阅读器都应重新拉 `/photos-item-aid-`。图片文件本身可以缓存。

#### 2.11.6 内容接口实测汇总

| # | 请求 | 结果 |
|---|---|---|
| 1 | `GET /robots.txt` | 200，`User-agent: *` → `Allow: /` |
| 2 | `GET /` | 200，67,391 字节，服务端渲染 HTML |
| 3 | `GET /photos-index-aid-385414.html` | 200，28,913 字节 |
| 4 | `GET /photos-view-id-33107645.html` | 200，23,619 字节 |
| 5 | `GET /photos-slide-aid-385414.html` | 200，8,473 字节（JS 外壳） |
| 6 | `GET /photos-item-aid-385414.html` | 200，7,513 字节，**67 条图片 URL** |
| 7 | `GET img5.qy0.ru/…0001.webp?verify=…` | 200，246,900 字节 webp ✅ |
| 8 | `GET img5.qy0.ru/…0001.webp`（无 verify） | **403** ❌ |

### 2.12 新客户端新增接口（1.2.4 OTA → 1.2.5 内置）

> **来源**：1.2.4 时期由官方 OTA 下发的 JS bundle（manifest `id=c7b01dbb-b050-4096-8bf2-3aa22a16ed85`，
> `createdAt` 2026-10-23T15:32:42Z），**1.2.5 已全部并入内置 bundle**（2026-12-06 解包）。
> 1.2.4 的内置 bundle 里没有这些 action / 字段。
>
> **2026-10-25 真机验证**：`also_read` / `tag_rec` / `user_albums` 已通（匿名可调）。
> 其余（`chapters` / `read_mark` / `paged` / 搜索 facets）**仍未发请求验证**。
>
> **1.2.5 新增的接口**（AI 翻译 / 商城 / 直连加速 / 验证码）见 §2.13 ~ §2.17。

#### 2.12.1 `act=also_read` / `act=tag_rec` — 详情页两个新推荐（2026-10-25 已验证）

```
GET {base}/?ctl=api&act=also_read&aid=<aid>&limit=<n>
GET {base}/?ctl=api&act=tag_rec&aid=<aid>&limit=<n>
```

| 参数 | 说明 |
|---|---|
| `aid` | 当前作品 id |
| `limit` | 条数；客户端默认 **12**，详情页显式传 **12** |

响应：

```jsonc
{ "code": 0, "data": { "list": [ /* 作品卡，字段同 §2.10.5 的 albums */ ] } }
```

客户端行为：

- 标题分别是「看過這本的人也看了」「相似標籤推薦」
- 返回 **少于 3 条**时整块不渲染（客户端把结果置空）
- 两个区块的渲染位置在**熱門推薦之前**（评论之后）—— 代码顺序如此，不是「热门推荐下方」

#### 2.12.2 `act=chapters` — 章节列表

```
GET {base}/?ctl=api&act=chapters&sid=<aid>&page=<n>&limit=<n>&order=asc|desc
```

| 参数 | 默认 | 说明 |
|---|---|---|
| `sid` | — | 当前作品 id（详情页直接传当前 `aid`） |
| `page` | 1 | 页码 |
| `limit` | 100 | 条数；详情页首屏传 **12** |
| `order` | `asc` | `asc` / `desc` |

响应：

```jsonc
{
  "code": 0,
  "data": {
    "list": [
      { "id": "…", "title": "…", "cover": "…", "idx": 1, "pages": 32, "time": "…" }
    ],
    "total": 12
  }
}
```

> 2026-12-23 OTA 起，章节项新增 AI 标记（客户端映射为 camelCase）：
> `has_mtr` / `has_mcolor` → `hasMtr` / `hasMcolor`（0/1）、`mcolor_style` → `mcolorStyle`、
> `mcolor_styles` → `mcolorStyles`（`string[]`，去空去重）。

> ⚠️ 这**推翻**了旧结论「API 没有章节概念」（§5.2.1）—— 那是 1.2.2 时期。
> 新客户端只在 `detail.is_series` 为真时拉这个接口。

#### 2.12.3 分页模式 —— 同一个 action 加 `paged=1`（1.2.5 另有游标模式）

| Action | 参数 | 响应 |
|---|---|---|
| `albums` | `cate_id`, `page`, `limit`（默认 24）, `paged=1` | `{list, pages}` |
| `albums` | `tag`, `page`, `limit`（默认 24）, `paged=1` | `{list, pages}` |
| `ranking` | `type`, `page`, `paged=1`（可带 `cate_id`） | `{list, pages}`，列表项多 `favs` / `rank` |
| `favorites` | `page`, `favcid`（需登录） | `{list, pages}` |

- `pages` 服务端没给时，客户端按 `ceil(total / limit)` 算（`total` 来自响应）。
- ⚠️ **不是** `act=albums_paged` / `ranking_paged` / `tag_paged` —— 那些 action 名依然不存在。

**1.2.5 的无限滚动模式 = 同一批 action 改传游标**（客户端列表视图可在「分页 / 無限捲動」间切换）：

| Action | 分页模式参数 | 游标模式参数 |
|---|---|---|
| `albums`（分类） | `cate_id`, `page`, `limit`（默认 24）, `paged=1` | 首页 `cate_id,page,limit`；后续 `cate_id,limit,cursor` |
| `albums`（标签） | `tag`, `page`, `limit`（默认 24）, `paged=1` | 首页 `tag,page,limit`；后续 `tag,limit,cursor` |
| `ranking` | `type`（+`cate_id`）, `page`, `limit`（默认 20）, `paged=1` | `type`（+`cate_id`）, `cursor`, `limit=20` |
| `search` | `kw`, `page`, `sort`, 筛选参数 | `kw`, `sort`, 筛选参数, `cursor`, `limit`（默认 24） |

游标响应（`albums` / `albums`+tag / `ranking`）：

```jsonc
{ "code": 0, "data": { "list": [ … ], "nextCursor": 12345, "ended": false } }
```

- `nextCursor` 可能是数字也可能是字符串，客户端统一 `Number()` 后回传；`0` 视为没有下一页。
- 2026-12-26 真机排查时，周榜第 2 页（`type=week&page=2`）返回 HTTP 200，包含 `"total":""`、`"nextCursor":0`、`"ended":1`。空串表示未提供总数，解析为 `null`，保留数值 `0`。游标翻页无需依赖 `total`。
- `ended` 缺失时按 `list.length < limit` 推断。
- 搜索的游标响应仍带 `next` / `prev` / `count` / `facets`（见 §2.12.4）。

#### 2.12.4 `act=search` 的新参数与响应

```
GET {base}/?ctl=api&act=search&kw=<kw>&page=<n>&sort=<new|hot>
    &cate=&xcate=&u=&xu=&tag=&xtag=&ai=
```

| 参数 | 说明 |
|---|---|
| `sort` | `new`（最新）/ `hot`（最热）；筛选面板另有 `heat_day` / `heat_week` / `heat_month` / `heat_year` |
| `cate` / `xcate` | 分类 id，包含 / 排除；数组用**逗号**连接 |
| `u` / `xu` | 只看 / 屏蔽投稿者，支持完整昵称或用户 ID，多项用英文逗号分隔 |
| `tag` / `xtag` | 只看 / 屏蔽标签，多项用英文逗号分隔。`tag` 要求同时包含各个完整标签，`xtag` 排除标题、标签及同义词匹配 |
| `ai` | AI 翻译用 `mtr`，AI 上色用 `mcolor`。双选传 `mtr,mcolor`，未选时省略 |

2026-12-23 OTA 的 `FilterPanel`、`ActiveFilters` 和 `rSearchPaged` 确认了这些字段的输入提示和拼接方式。空列表省略，游标翻页保留全部条件。投稿者和标签的匹配说明来自官方界面，尚未在线验证。AI 双选的匹配规则由服务端决定。

NekoToon 只将本次新增的屏蔽项通过 `xu` 和 `xtag` 提交，翻页和刷新保留，重新搜索时清空。切换关键词时重置全部搜索条件。面板中带锁的条目来自账号屏蔽名单，见 §2.19。

响应新增字段：

```jsonc
{
  "code": 0,
  "data": {
    "list": [ … ],
    "next": "<游标>",        // 下一页游标
    "ended": false,          // 是否到底
    "count": 1234,           // 命中总数
    "facets": { "1": 80, "12": 40 }
  }
}
```

- 每页 **24** 条（`ended` 缺省时按 `list.length < 24` 推断）。
- `facets` 按分类 ID 返回计数。搜索面板结合分类树计算类型和语言的篇数。缺少统计或草稿改变了统计范围时，只展示分类选项。

#### 2.12.5 `act=detail` 新增字段

```jsonc
{
  "is_series": 1,                    // 0/1
  "series_status": 0,
  "chapters_total": 12,
  "series": {
    "id": "…",
    "title": "…",
    "idx": 3,                        // 当前是第几章
    "total": 12,
    "prev_aid": "…",                 // 上一章，可空
    "next_aid": "…"                  // 下一章，可空
  }
}
```

**2026-12-23 OTA 新增字段**（详情原始响应 → 客户端 `toManga()` 映射）：

| 原始字段 | 客户端字段 | 含义 |
|---|---|---|
| `can_tag_edit` | `canTagEdit` | 0/1，当前账号能否在详情页增改标签（1 时显示标签编辑入口） |
| `is_tag_priv` | `isTagPriv` | 0/1，站务/投稿者权限（提交标签直接生效） |
| `author_blocked` | `authorBlocked` | 0/1，当前账号是否已屏蔽该投稿者 |
| `blocked_tags` | `blockedTags` | `string[]`，当前账号已屏蔽的标签名 |
| `mcolor_style` | `mcolorStyle` | 已有，默认/当前上色风格 |
| `mcolor_styles` | `mcolorStyles` | `string[]`，已完成的全部上色风格；缺省回退为 `[mcolor_style]` |
| `drama` | `drama` | 0/1，是否已有有聲漫成品 / 可播放 |
| `has_drama` | `hasDrama` | 0/1，是否已申请或制作过有聲漫（详情页入口判定） |

列表类作品卡（`albums` / `search` / `ranking` / `also_read` / `tag_rec` 等走同一 `toManga()`）同样带
`drama` / `hasDrama` / `mcolorStyles`。⚠️ `drama` 与 `has_drama` 的具体取值组合未实盘核对。

#### 2.12.6 `act=read_mark` — 服务端阅读进度（需登录）

```
POST {base}/?ctl=api&act=read_mark
Content-Type: application/x-www-form-urlencoded

aid=<aid>&page=<page>
```

- **只有登录用户**才会调用（客户端先查 `getUser()`）。
- 触发时机：首次打开（`page=0`）、阅读中页码变化 **≥10 页或间隔 ≥30 秒**、切到后台时补发。
- 响应不参与任何映射。

---

### 2.13 AI 翻译（MTR）— 1.2.5 新增

> **来源**：1.2.5 内置 bundle 的 `rMtrStatus` / `rMtrRequest` / `rMtrResult` / `MtrPanel` /
> `MtrOverlay` / `layoutBox`。**未发实盘请求**，以下字段名全部来自客户端读取代码。
>
> MTR = **Machine TRanslation**（不是流量包）。翻译结果**不是新图片**，而是
> 「原图 + 中文文字框叠加」：客户端用 `mtr_result` 返回的 `boxes` 在原文页面上逐框绘制译文。
> **AI 上色是另一套独立接口**（`mcolor_*`），见 [§2.18](#218-ai-上色mcolor-ota-2026-12-04-新增)。

**调用流程**（客户端 `mtrPoll` / `mtrRequest` / `loadResult`）：

1. 打开作品 → `mtr_status`（GET），看有没有现成任务 / 额度。
2. 用户点「開始翻譯」→ `mtr_request`（POST）。
3. 轮询 `mtr_status`，客户端间隔 **6 秒**；失败按 `network|timeout|abort|failed to fetch|request failed`
   区分网络错误（继续重试）和业务错误（置 `unavailable`）。
4. `state == "done"` → `mtr_result`（GET）拉页面文字框，按原图 URL 的 path 匹配。

#### 2.13.1 `act=mtr_status`

```
GET {base}/?ctl=api&act=mtr_status&aid=<aid>
```

| 参数 | 说明 |
|---|---|
| `aid` | 作品 id |

响应 `data`：

```jsonc
{
  "state": "none",      // none | queued | running | pool | done | unavailable
  "ahead": 0,           // 排队前方任务数
  "eta": 0,             // 预计剩余秒数
  "progress": "",       // 进度文本，例如 "12/48"
  "msg": "",            // 服务端提示
  "need": 0,            // 凑额度：还差多少页
  "got": 0,             // 凑额度：已凑到多少页
  "days": 0,            // 凑额度剩余天数
  "mine": 0,            // 我贡献的页数
  "quota": null,        // 我的可用额度（页）；null = 不限 / 未知
  "limit": null,        // 额度上限（页）
  "pages": 0,           // 本作总页数
  "refill": 0,          // 每日恢复页数
  "vip": 0,             // AI 翻譯月卡：0 / 1
  "vip_until": 0        // 月卡到期时间（秒）
}
```

⚠️ **只有 `vip_until` 是 snake_case**，其余字段都是 camelCase —— 与客户端 `apply()` 的读取一致。

| `state` | 含义 |
|---|---|
| `none` | 本作还没有翻译任务 |
| `queued` | 已入队 |
| `running` | 正在翻译 |
| `pool` | 额度不足，正在「湊額度」（其他会员一起凑页数） |
| `done` | 翻译完成，可拉 `mtr_result` |
| `unavailable` | 服务不可用 / 网络错误 |

客户端判定「需要发起凑额度」：`state == "pool"` **或**
（`quota != null && pages > 0 && quota < pages`）。此时 `mtr_request` 的 `pool` 传 `1`。

#### 2.13.2 `act=mtr_request`

```
POST {base}/?ctl=api&act=mtr_request
Content-Type: application/x-www-form-urlencoded

aid=<aid>&pool=<0|1>
```

| 参数 | 说明 |
|---|---|
| `aid` | 作品 id |
| `pool` | `1` = 同时发起「湊額度」；`0` = 普通排队 |

- 成功：`data` 按 `mtr_status` 的同形字段覆盖状态（缺字段用默认值）。
- 失败：用 body 的 `msg` 作提示；客户端默认文案「送出失敗」。
- 客户端有 `busy` 防重入，请求中不会重复提交。

#### 2.13.3 `act=mtr_result`

```
GET {base}/?ctl=api&act=mtr_result&aid=<aid>
```

`aid` 会被 `encodeURIComponent`。客户端对 **404 不切线路**（视为「还没准备好」直接返回），
其余失败会自动换 API 线路重试。

响应：

```jsonc
{
  "code": 0,
  "data": {
    "pages": [
      {
        "path": "/data/3854/14/0001.webp",   // 原图 URL 去掉 scheme+host 后
        "w": 1280,
        "h": 1810,
        "boxes": [
          {
            "x": 120, "y": 340, "w": 420, "h": 96,
            "zh": "繁體中文譯文",   // lang != "sc" 时使用
            "zs": "简体中文译文",   // lang == "sc" 时使用
            "pt": [ … ],            // 繁体断行标点位置
            "ps": [ … ],            // 简体断行标点位置
            "tk": [ … ],            // 繁体断词位置
            "tks": [ … ],           // 简体断词位置
            "v": 0,                 // 1 = 竖排
            "c": "#000",            // 文字颜色
            "skip": 0               // 1 = 该框不绘制
          }
        ]
      }
    ]
  }
}
```

- `path` 的归一化：去掉 `scheme://host`、查询串与 hash，只留 `/data/...`；
  客户端再把当前页的 `url` 用同样规则归一化来匹配（`pageKey`）。
- `pt` / `ps` / `tk` / `tks` 是**断行 / 断词辅助数组**（繁体、简体各一份），由客户端
  `layoutBox` 换算字号与折行，不是正文。语义为静态推断，标注为 ⚠️。
- `boxes` 里的 `x/y/w/h` 是**原图像素坐标**；客户端按当前显示尺寸等比缩放。
- 缺 `pages` 或为空 → 客户端显示「譯文讀取失敗,請重新打開」。

> 翻译显示选项（开关 / 语言 / 字体 / 底色 / 字号）是**本地偏好** `mtr_cfg`，
> 不是接口参数：`{on, lang, font, bg, scale}`，`lang` 默认 `tw`。

---

### 2.14 增值服务商城（`pay_*`）— 1.2.5 新增

> **来源**：1.2.5 的 `ShopScreen` / `rPayPlans` / `rPayCreate` / `rPayStatus` / `rPayOrders`。
> **未发实盘请求**。商城卖的是两类月卡：**AI 翻譯**（`mtr_700`）、**中國直連加速**
> （`cnd_200g`），以及两者的**合購**（`combo_50`），全部 30 天有效。

#### 2.14.1 `act=pay_plans`

```
GET {base}/?ctl=api&act=pay_plans
```

无参数。推测匿名可调（客户端在未登录时也会先拉套餐列表，创建订单前才检查登录）⚠️。

响应 `data.products[]`：

```jsonc
{
  "code": 0,
  "data": {
    "products": [
      {
        "code": "mtr_700",        // mtr_700 | cnd_200g | combo_50
        "title": "AI 翻譯月卡",
        "price_fen": 3000,        // 单位：分
        "price_yuan": 30,         // 可选；客户端创建订单时会回退用它
        "can_buy": 1,             // 0 = 暂停开放 / 不可购买
        "active_owned": 0,        // 1 = 该套餐当前生效中（客户端禁用重复购买）
        "low_stock": 0,           // >0 时显示「僅剩 N 席」
        "channels": [
          {
            "pt_id": 1,             // 1=支付寶 2=微信 5=USDT/其他
            "code": "1023",
            "name": "支付寶",
            "min_amount": 0,        // 分
            "max_amount": 99999999  // 分
          }
        ]
      }
    ]
  }
}
```

产品编码与权益（来自 1.2.5 UI 文案）：

| `code` | 价格 | 权益 |
|---|---|---|
| `mtr_700` | ¥30 / 30 天 | AI 翻譯 **700 页/日**，晚高峰优先插队 |
| `cnd_200g` | ¥30 / 30 天 | 中國直連加速 **200 GB** 专用额度 |
| `combo_50` | ¥50 / 30 天 | 上面两项合购（原价 ¥60） |

`channels` 缺失时客户端回退为单条支付宝：`{code:"1023", name:"支付寶", pt_id:1, min_amount:0, max_amount:99999999}`。
`pt_id` 映射：`1` 支付宝、`2` 微信、`5` USDT / 其他加密货币收银台。

#### 2.14.2 `act=pay_create`

```
POST {base}/?ctl=api&act=pay_create
Content-Type: application/x-www-form-urlencoded

product=<code>&channel_code=<channel.code>
```

- `product`：`pay_plans` 里的 `products[].code`
- `channel_code`：所选 `channels[].code`，缺省 `"1023"`（支付宝）
- **必须登录**，未登录客户端直接弹「需要登入 / 請先登入會員帳號後再購買增值服務」。

响应 `data`：

```jsonc
{
  "order_no": "20261206…",
  "title": "AI 翻譯月卡",
  "pay_url": "https://…",   // 也兼容字段 payurl（小写连写）
  "pt_id": 1,
  "amount_yuan": 30         // 缺省时回退到产品 price_yuan
}
```

客户端拿到 `order_no` 后开始每 **3 秒**轮询 `pay_status`，并打开 `pay_url`。

#### 2.14.3 `act=pay_status`

```
GET {base}/?ctl=api&act=pay_status&orderno=<order_no>
```

响应 `data`：

```jsonc
{ "status": 1, "delivered": 1 }
```

客户端判定：

| `status` | `delivered` | 客户端表现 |
|---|---|---|
| `1` | `1` | 支付成功，显示「付款成功，會員權益已自動開通！」 |
| `1` | `≠1` | 继续等待「尚未收到入帳通知，完成支付後約 1~3 秒自動到帳」 |
| `2` | — | 「實付金額存在浮動待系統核對，請稍候或聯繫客服」 |
| `3` | — | 「此訂單已關閉」 |
| 其他 | — | 视为等待中 |

#### 2.14.4 `act=pay_orders`

```
GET {base}/?ctl=api&act=pay_orders
```

需登录。响应 `data.orders[]`，客户端用到的字段：

```jsonc
{
  "orders": [
    {
      "order_no": "…",
      "title": "AI 翻譯月卡",
      "amount_yuan": 30,
      "pay_url": "https://…",
      "pt_id": 1,
      "status": 1
    }
  ]
}
```

用于「最近訂單紀錄」；未支付且还有 `pay_url` 的订单可以继续付款。

---

### 2.15 中国直连加速（`cn_direct_*`）— 1.2.5 新增

> **来源**：1.2.5 的 `CnDirectScreen` / `rCnDirectStatus` / `rCnDirectClaim` /
> `probeCnDirectGeo` / `runCnDirectSpeedProbe` / `resolveDirectOfflineUrl`。
> **未发实盘请求**。这是给**中国大陆网络**用的图片直连加速通道：购买后由专用 host
> 代理图片流量，按额度扣减。

**计费倍率**（UI 文案 + 客户端判定）：

| 类型 | 倍率 |
|---|---|
| 缩略图 / 阅读器「高速低画质」 | **1×** |
| 阅读器「默认原档」/ 离线下载（含离线原档） | **2×**（封顶 2×，不叠加） |

额度不足、切换代理或非大陆直连环境时，客户端自动退回普通线路，不中断阅读。

#### 2.15.1 `act=cn_direct_status`

```
GET {base}/?ctl=api&act=cn_direct_status
```

无参数；未登录也会返回（`logged_in: 0`）。

响应 `data`（**全部 snake_case**）：

```jsonc
{
  "on": 0,                 // 直连开关 / 服务状态
  "logged_in": 0,
  "has_pkg": 0,            // 是否已购直连包
  "claimed": 0,            // 是否领过体验包
  "expired": 0,            // 是否已过期
  "region_ok": 0,          // 当前网络是否在大陆直连环境
  "exhausted": 0,          // 流量是否已用完
  "expire_at": 0,          // 到期时间（秒）
  "expire_date": "",       // 到期日期文本
  "quota_bytes": 0,        // 总额度（字节）
  "used_bytes": 0,         // 已用（字节）
  "remain_bytes": 0,       // 剩余（字节）
  "tier": 0,
  "tier_key": "none",      // 套餐档位标识；无包时为 "none"
  "host": "",              // 直连网关 host（图片改写用）
  "probe_host": "",        // 测速 host（可能是 host 的备用域名）
  "vt": "",                // 直连校验 token，拼在图片 URL / 测速 URL 上
  "stats": {
    "reg_days": 0, "uploads": 0, "active_days": 0, "fav_count": 0
  }
}
```

客户端状态派生：`hasPkg = has_pkg ?? claimed`；`expired` 还会结合 `expire_at` 与
`vtExp` 判断；`host` / `probe_host` 会做去尾斜杠与 `https://` 校验后才使用。

#### 2.15.2 `act=cn_direct_claim`

```
POST {base}/?ctl=api&act=cn_direct_claim
Content-Type: application/x-www-form-urlencoded

(空 body)
```

需登录（推测：客户端只在已登录时展示领取入口）⚠️。用于领取**免费体验包**（客户端文案「領取」「本期名額已滿」「領取失敗」）。

- 成功：`code = 0`，客户端不读 `data`。
- 失败：用 `msg` 展示；缺省文案「領取失敗」。

#### 2.15.3 直连测速 / 地区探测（非 `ctl=api`）

这两个请求直接打到 `cn_direct_status` 返回的 `host`：

```
GET {host}/geo?_t=<毫秒时间戳>
→ { "cn": 1 }                        // 1 = 中国大陆网络

GET {host}/__probe?vt=<urlencode(vt)>&_t=<毫秒时间戳>
```

- `geo` 超时 **3.5s**，`cache: no-store`。用于判断是否处于大陆直连环境。
- `__probe` 用 `XMLHttpRequest` 测速，客户端按下载字节数 / 耗时算 `kbps`；
  失败或非大陆环境返回 `{ok:false, ...}`。
- 两个请求都**不带** `X-Token` / `X-Ts` / `X-Sign`（不是 `ctl=api`）。

#### 2.15.4 图片 URL 改写

只对匹配 `^(?:https?:)?//(?:t|img)[1-5]\.[^/]+(/data/.*)$` 或 `//webp.…` 的原图/缩略图 URL 生效：

```
在线：  {host}/{kind}{path}{?|&}vt=<urlencode(vt)>
离线：  {host}/dl/{kind}{path}{?|&}vt=<urlencode(vt)>
测速：  {host}/{kind}{path}{?|&}_lc=<毫秒>&vt=<urlencode(vt)>
```

- `kind` 取原 host 的前缀：`t1..t5` / `img1..5` / `webp`。
- `?` / `&` 按原 URL 是否已有查询串（`verify=…`）选择；原有查询串保留。
- `_lc=<毫秒>` 只加在**测速探针** URL 上（`buildDirectProbeUrl`），用于击穿缓存；普通在线图不加。
- 在线图在 `vtExp` 剩余 **≤15 秒**时会先刷新 `cn_direct_status`；
  离线 `/dl/` 的刷新阈值是「剩余 <300 秒且距上次刷新 >45 秒」。
- 客户端本地偏好：`cn_direct_v2`（状态快照）、`cn_direct_pref_v2`（各项开关），不走接口。

---

### 2.16 登录 / 注册辅助接口 — 1.2.5 新增

> **来源**：1.2.5 的 `SliderCaptcha` / `login` / `sendRegcode` / `regConfig`。
> **未发实盘请求**。这些接口只在登录 / 注册流程使用，本项目当前不做登录，列出备查。

#### 2.16.1 `reg_config`（配置项，不是独立 action）

客户端从缓存的 `app_config.payload` 里读 `reg_config`：

```jsonc
{ "regmail": 1, "slider_login_app": 0 }
```

| 字段 | 含义 |
|---|---|
| `regmail` | `1` = 开放邮箱验证码注册 |
| `slider_login_app` | `1` = App 登录需要滑块验证 |

#### 2.16.2 `act=slider_create`

```
GET {base}/?ctl=api&act=slider_create
```

无参数。响应 `data` 是滑块挑战：

```jsonc
{
  "token": "…",
  "w": 320, "h": 180,      // 背景图尺寸
  "s": 64,                 // 拼图块尺寸
  "y": 70,                 // 拼图块在背景中的 y
  "bg": "https://…",       // 背景图 URL / 路径
  "piece": "https://…"     // 拼图块 URL / 路径
}
```

#### 2.16.3 `act=slider_verify`

```
GET {base}/?ctl=api&act=slider_verify&token=<token>&x=<x>&track=<JSON>
```

| 参数 | 说明 |
|---|---|
| `token` | `slider_create` 返回的 token |
| `x` | 滑块最终位置（按挑战图宽度还原，取整到 0.1） |
| `track` | **JSON 字符串**（会被 `encodeURIComponent`），拖动轨迹点数组 |

响应 `data.pass`：通过后拿到的凭证，后续作为 `slider_pass` 传给 `login` / `send_regcode`。
校验失败抛错，客户端提示「驗證失敗,請重試」。

#### 2.16.4 `act=send_regcode`

```
GET {base}/?ctl=api&act=send_regcode&email=<email>&slider_pass=<pass>
```

发送邮箱验证码（10 分钟有效）。`slider_pass` 为滑块验证通过后的凭证。
客户端提示「驗證碼已寄出,10 分鐘內有效;沒收到請看垃圾郵件匣」。

#### 2.16.5 `login` 新增可选参数

```
GET {base}/?ctl=api&act=login&account=<u>&password=<p>[&slider_pass=<pass>]
```

`slider_login_app = 1` 时客户端会带上 `slider_pass`；否则不传该字段。

---

### 2.17 `act=me` 新增字段

`GET {base}/?ctl=api&act=me`（需登录）。1.2.5 在原有用户资料之外增加了增值服务权益，
商城页直接读取：

```jsonc
{
  "is_cn": 0,                       // 1 = 当前账号处于中国大陆环境
  "entitlements": {
    "mtr": {
      "vip": 1,
      "vip_until": 1798675200,
      "vip_until_str": "2026-12-31",
      "avail": 700,                 // 今日剩余可翻译页数
      "daily_limit": 700            // 每日额度
    },
    "cn_direct": {
      "has_pkg": 1,
      "expired": 0,
      "remain_bytes": 0,
      "expire_date": "2026-12-31",
      "tier": 200
    }
  }
}
```

- `entitlements.mtr` 与 `mtr_status` 同族字段；`entitlements.cn_direct` 与
  `cn_direct_status` 同族字段。
- 商城判断「是否已购 / 能否续费」时会同时看 `entitlements` 与
  `pay_plans.products[].active_owned`，并用 `is_cn` + `cn_direct.has_pkg` 判断
  「当前是否允许购买直连包」。
- 其余资料字段（`id` / `name` / `avatar` / `tougao` 等）沿用旧版。

---

### 2.18 AI 上色（Mcolor）— OTA 2026-12-04 新增

> **来源**：官方 OTA bundle `id=b0040eba-dfa1-48ab-95f4-cd068b7c85d9`
> （`createdAt=2026-12-04T17:14:57Z`，runtimeVersion `1.2.5`）。
> 1.2.5 APK 内置 bundle **没有**这组接口；它是 OTA 热更新才加入的。
> 反编译函数：`rMcolorStatus` / `rMcolorRequest` / `rMcolorResult` / `rMcolorExchange` /
> `rAiCenterSummary` / `rAiMyTasks` / `rAiHall` / `rAiCrowd` / `rAiCrowdContrib` /
> `rAiHallWatch` / `rAiBatchStatus`。**未发实盘请求**，字段名来自客户端读取代码。
> 获取 OTA bundle 的完整步骤见 [`changes/ota-hot-update.md`](./changes/ota-hot-update.md)。
>
> **Mcolor = AI 上色**：对黑白页生成彩色版本，返回「原页 path → 上色图 URL」的映射；
> 与 AI 翻譯（MTR）是**两套独立额度**。

**计费与队列规则**（客户端默认值 + 截图 UI 文案）：

| 项 | 值 |
|---|---|
| 每日免费额度 | **2 页 / 日**，00:00 清零，不累积；新注册账号次日开放 |
| 月卡兑换 | **1 天 AI 翻譯月卡 = 10 页上色额度** |
| 兑换额度有效期 | **7 天** |
| 众筹期限 | **3 天**，集满自动进入上色队列 |
| 优先队列 | 消耗兑换额度或月卡会员发起/参投的任务标记为「優先」 |
| 自动跳页 | 检测为彩色页或纯文字页时跳过，**不退还额度** |

#### 2.18.1 `act=mcolor_status` — 作品的上色任务 / 额度

```
GET {base}/?ctl=api&act=mcolor_status&aid=<aid>
```

响应 `data`（**全部 snake_case**）：

```jsonc
{
  "state": "none",          // none | queued | running | pool | done | unavailable
  "done_pages": 0,          // 已完成页数
  "colored_pages": 0,       // 实际上色页数
  "skip_pages": 0,          // 自动跳过页数（彩色页 / 纯文字页）
  "pages": 0,               // 本作总页数
  "need_pages": 0,          // 本作需要上色的页数
  "ahead": 0,               // 排队前方任务数
  "eta": 0,                 // 预计剩余秒数
  "prio": 0,                // 1 = 优先队列
  "progress": "",           // 进度文本
  "msg": "",                // 服务端提示
  "err_msg": "",            // 错误提示（msg 缺失时读取）
  "maint": 0,               // 1 = AI 上色维护中
  "maint_msg": "",          // 维护提示
  "need": 0,                // 众筹：还差多少页
  "got": 0,                 // 众筹：已凑到多少页
  "days": 0,                // 众筹剩余天数
  "mine": 0,                // 我贡献的页数
  "has_paid": 0,            // 是否使用过付费额度
  "free": 0,                // 当前免费额度（页）
  "paid": 0,                // 当前付费/兑换额度（页）
  "total": 0,               // 可用总额度（页）
  "eligible": 0,            // 当前账号是否有资格发起
  "new_account_wait": 0,    // 新账号等待天数 / 标志
  "daily_gift": 2,          // 每日免费额度，默认 2
  "vip_active": 0,          // AI 翻譯月卡是否生效
  "vip_days": 0,            // 月卡剩余天数
  "vip_until": 0,           // 月卡到期时间（秒）
  "vip_day_rate": 10,       // 1 天月卡可兑换的上色页数，默认 10
  "paid_expire": 0,         // 兑换额度到期时间（秒）
  "paid_expire_date": "",   // 兑换额度到期日期
  "paid_days_left": 0,      // 兑换额度剩余天数
  "exchange_valid_days": 7, // 兑换额度有效期，默认 7 天
  "pool_days": 3,           // 众筹期限，默认 3 天
  "style": "default",       // 当前上色风格
  "styles": [ … ],          // 可选风格列表
  "result_ver": 0           // 结果版本号，用于判断缓存是否过期
}
```

| `state` | 含义 |
|---|---|
| `none` | 本作还没有上色任务 |
| `queued` | 已入队 |
| `running` | 正在上色 |
| `pool` | 额度不足，正在「眾籌上色」 |
| `done` | 上色完成，可拉 `mcolor_result` |
| `unavailable` | 服务不可用 / 网络错误 |

客户端判定「需要发起众筹」：`state == "pool"` **或**
（`total < need_pages`）。此时 `mcolor_request` 的 `pool` 传 `1`。

#### 2.18.2 `act=mcolor_request` — 发起 / 参投上色任务

```
POST {base}/?ctl=api&act=mcolor_request
Content-Type: application/x-www-form-urlencoded

aid=<aid>&pool=<0|1>&contrib=<0|1>[&style=<style>]
```

| 参数 | 说明 |
|---|---|
| `aid` | 作品 id |
| `pool` | `1` = 同时发起 / 参与「眾籌上色」；`0` = 普通排队 |
| `contrib` | `1` = 参投已有众筹任务；`0` = 发起新任务 |
| `style` | 可选，取 `mcolor_status.styles[]`；缺省用当前 `style` |

- 成功：`data` 按 `mcolor_status` 同形字段覆盖；`state == "pool"` 时客户端会打开上色开关。
- 提示文案：`已加入 AI 上色佇列` / `已湊滿額度，加入 AI 上色佇列` / `已投入眾籌上色額度`。
- 失败：`msg`，缺省 `送出失敗`。`maint = 1` 时客户端直接显示维护提示，不发起。

#### 2.18.3 `act=mcolor_result` — 上色结果

```
GET {base}/?ctl=api&act=mcolor_result&aid=<aid>
```

响应 `data`：

```jsonc
{
  "pages": {
    "/data/3854/14/0001.webp": "https://img….cfd/data/3854/14/0001.color.webp"
  },
  "done_pages": 48,
  "colored_pages": 45,
  "skip_pages": 3,
  "style": "default",
  "ver": 7
}
```

- `pages` 是**对象映射**（不是数组）：key 是原页 path，value 是上色图 URL / 路径。
- URL 归一化（`resolveColorUrl`）：`//` 开头补 `https:`；`/` 开头拼当前 API base；
  其余原样返回。
- `ver` 用作 `result_ver`；客户端缓存结果并按版本号判断是否重新拉取。
- `done_pages` / `colored_pages` / `skip_pages` 缺省时按 `pages` 的条目数推断。
- 下载到本地时，客户端把上色图放在独立目录；下载设置里有「附帶 AI 上色圖片」开关，
  默认关闭（约增加 1 倍占用；上色图走直连线下载，无直连环境会较慢）。

#### 2.18.4 `act=mcolor_exchange` — 月卡天数兑换上色额度

```
POST {base}/?ctl=api&act=mcolor_exchange
Content-Type: application/x-www-form-urlencoded

days=<天数>
```

- 需登录，且 `vip_active = 1`（有 AI 翻譯月卡）。
- 兑换比例 `vip_day_rate`（默认 1 天 = 10 页），兑换额度 `exchange_valid_days` 天有效。
- 响应 `data`：

```jsonc
{
  "quota": {
    "free": 0, "paid": 20, "total": 20,
    "eligible": 1, "daily_gift": 2,
    "vip_active": 1, "vip_days": 6, "vip_until": 1798675200,
    "vip_day_rate": 10, "paid_expire": 0, "paid_expire_date": "",
    "paid_days_left": 7, "exchange_valid_days": 7, "pool_days": 3
  },
  "msg": "兌換成功"
}
```

客户端确认框文案：`將扣除 {d} 天 AI 翻譯月卡效期，獲得 {p} 頁 AI 上色兌換額度
（自兌換日起 {v} 天內有效，享付費優先排隊）`。

#### 2.18.5 AI 功能中心 / 任务大厅

`AiCenterScreen` 有四个 tab：`pay`（額度與兌換）、`my`（我的任務）、
`hall`（任務大廳）、`crowd`（眾籌上色）；`mod` 取 `mtr` 或 `mcolor`。

| Action | 方法 | 参数 | 响应 |
|---|---|---|---|
| `ai_center_summary` | GET | `mod` | `{mtr_quota, color_quota, mtr_maint, color_maint, mtr_summary, color_summary, pay_enabled, early_renew_days}` |
| `ai_my_tasks` | GET | `mod`, `tab`, `page` | `{summary?, rows[], page, pages}` |
| `ai_hall` | GET | `mod`, `view`（`queue` / `done`）, `page` | `{summary?, rows[], page, pages}` |
| `ai_crowd` | GET | `mod`, `sort`（`near` / `new` / `expiring`）, `page` | `{summary?, rows[], page, pages}` |
| `ai_crowd_contrib` | POST | `mod`, `aid`, `pages` | 同状态 / 结果 |
| `ai_hall_watch` | POST | `mod`, `aid` | 关注 / 取消关注任务 |
| `ai_batch_status` | POST | `aids`（逗号分隔） | `{mtr: {…}, mcolor: {…}}` |

- `mtr_quota` / `color_quota` 的字段与 `mcolor_status` 的额度字段同族
  （`free` / `paid` / `total` / `eligible` / `daily_gift` / `vip_*` / `paid_*`）。
- `mtr_maint` / `color_maint`：`{maint, msg}`。
- `mtr_summary` / `color_summary`：任务汇总，客户端读取 `vip_active` / `vip_days` /
  `vip_day_rate` / `exchange_valid_days` 等。
- `ai_batch_status` 的 `aids` 由客户端把 id 数组 `map(String).filter(Boolean).join(",")`；
  响应按 `mtr` / `mcolor` 两组返回，用于下载页批量检测「哪些书可补下 AI 翻译 / 上色」。
- `rows` 是任务行，字段以服务端为准；客户端按任务卡片读取 `aid` / `title` / `cover` /
  `status` / `progress` / `need` / `got` / `mine` / `prio` 等。⚠️ 具体字段未逐一确证。
- 2026-12-23 OTA 起，`ai_center_summary` 响应增加 **`drama_on`**（AI 有聲漫功能开关）；
  客户端在其存在时用它决定 AI 中心是否显示有聲漫入口，`mod` 也可传 `drama`（⚠️ 其余 `ai_*` 对 `drama` 的支持未逐一确证）。

> 所有 `mcolor_*` / `ai_*` 接口沿用统一签名：GET 走 query，POST 走
> `application/x-www-form-urlencoded`，请求头仍是 `X-Token` / `X-Ts` / `X-Sign`
> （只签 act）。POST 的是 `mcolor_request` / `mcolor_exchange` / `ai_batch_status` /
> `ai_crowd_contrib` / `ai_hall_watch`；其余为 GET。
> `mcolor_status` / `mcolor_result` / `ai_*` 推测需要登录（客户端只在登录后进入 AI 功能页）⚠️；
> `mcolor_request` / `mcolor_exchange` / `ai_crowd_contrib` / `ai_hall_watch` 必然需要登录。

#### 2.18.6 多风格上色（2026-12-23 OTA 新增）⚠️

OTA `f14ed850…` 把 AI 上色扩成**多风格**，同一作品可同时存在多套风格结果：

| 变化 | 说明 |
|---|---|
| `mcolor_status` | 新增可选 query `style`（不传用当前/默认风格）；响应新增 `style`、`styles`、`completed_styles`（已完成风格 key 数组）、`style_states`（`{styleKey: 单风格状态}`）、`is_paid_user` |
| `mcolor_result` | 新增可选 query `style`，结果可带 `style`、`ver` 和 `completed_styles` |
| `mcolor_request` | 原有 `style` 参数保留；成功后响应可带 `finished` 标志 |

`style_states[styleKey]` 的单风格对象字段（客户端 `parseStyleStates` 读取）：

```jsonc
{
  "state": "none",            // 同 mcolor_status.state
  "style": "default",
  "result_ver": 0,
  "done_pages": 0,
  "colored_pages": 0,
  "skip_pages": 0,
  "need_pages": 0,
  "ahead": 0, "eta": 0, "prio": 0, "progress": "", "msg": "",
  "need": 0, "got": 0, "days": 0, "mine": 0,
  "has_paid": 0,
  "has_other_style": 0,       // 该作品是否已有其他风格的成品
  "can_request": 1            // 当前账号/额度下能否为该风格发起任务
}
```

- `mcolor_status` 顶层仍保留单风格时期全部额度字段；有 `style_states` 时客户端按所选风格取状态，回退顶层。
- 响应里未见 `style_states` 时客户端用顶层字段、`completed_styles` 统一视为 `[]`。
- 作品详情/章节卡的 `mcolor_styles`（见 §2.12.5 / §2.12.2）与这里的风格 key 对应。

**官方阅读器的风格切换与权限判断**

以下行为来自 2026-12-23 OTA 的静态分析，尚未使用线上账号验证。

- `MtrPanel` 和 `mcolorRequest` 都按所选风格判断。仅当 `has_other_style` 为真、`can_request` 为假且状态为 `none`、`failed` 或 `pool` 时，显示追加风格限制并阻止提交。官方提示追加风格、重试和参与众筹需要 AI 翻译月卡或兑换额度。能否提交还要看维护状态和可用额度。
- `parseStyleStates` 在 `can_request` 缺失时默认允许请求，缺少 `has_other_style` 时默认没有其他风格。顶层 `is_paid_user` 不用于锁定已完成风格的浏览。
- `pickInitialStyleFrom` 优先选择已有本地图片、已完成或任务进行中的偏好风格，其次选择可读成品，再考虑生成中、排队或众筹中的风格。
- `mcolorSelectStyle` 保存偏好并切换当前页表。已完成或已有部分结果的风格可以读取图片。缓存缺失、进度增加或结果版本变化时才需更新。迟到的其他风格响应不能覆盖当前页图。
- `rMcolorStatus` 和 `rMcolorResult` 在风格为空时只发送 `aid`，指定风格时额外传 `style`。切换查看不会调用 `mcolor_request`。

**NekoToon 离线行为**

阅读器内可按风格单独保存或移除已完成的上色图。保存需要完整原图，额外图片存放在应用私有空间。新下载的原图元数据仅记录归一化页路径，旧下载缺少路径时按需联网获取原始页序。没有上色结果的页沿用原图。

---

### 2.19 账号内容屏蔽与拉黑（含 2026-12-23 OTA 更新）

官方 1.2.5 及 OTA 版使用同一套账号级屏蔽/拉黑接口，设置与网页版同步。登录后通过 `?ctl=api&act=...` 调用，写操作使用 `application/x-www-form-urlencoded` 表单。

| act | 方法 | 参数 | 行为 |
|---|---|---|---|
| `block_get` | GET | 无 | 读取账号的屏蔽投稿者 / 屏蔽标签 / 拉黑用户名单 |
| `block_add_user` | POST | `name`；有 UID 时传 `uid` + `name` | 屏蔽投稿者（按完整昵称或 UID），最多 10 位 |
| `block_del_user` | POST | `uid` | 解除屏蔽投稿者 |
| `block_add_tag` | POST | `tag` | 添加单个屏蔽标签，最多 20 个 |
| `block_del_tag` | POST | `tag` | 按原标签名解除屏蔽 |
| `mute_add` | POST | `uid` + `name`；UID ≤ 0 时仅 `name` | 拉黑用户（评论/私信互不可见） |
| `mute_del` | POST | `uid` | 解除拉黑 |

**`block_get` 响应 `data`**：

```jsonc
{
  "uploaders": [ { "uid": 123, "name": "投稿者昵称" } ],
  "tags": ["标签A", "标签B"],
  "muted": [ { "uid": 456, "name": "用户昵称" } ]
}
```

- 所有写接口成功（`code=0`）后同样在 `data` 返回**更新后的完整名单**（`uploaders` / `tags` / `muted` 同形）；客户端直接以其替换本地状态，缺失字段按空数组处理。
- HTTP 200 仍需检查业务码；失败时保留旧名单并显示服务端 `msg`（缺省「操作失敗」）。

**两种名单的语义不同**：

- **屏蔽投稿者 / 标签**（`block_*`）：首页、分类、搜索、排行榜不再出现对应投稿者或标签的作品；与关注联动（取消屏蔽后恢复；屏蔽投稿者会自动取消关注）。详情页 `detail.author_blocked` / `detail.blocked_tags` 反映当前账号的屏蔽状态（见 §2.12.5）。
- **拉黑用户**（`mute_*`）：评论区双方互不可见、无法互发私信；不隐藏作品。设置页「已拉黑用戶」列表显示 `muted` 的 `name`（缺失时回退 `UID {uid}`）。

同一账号在设置页与搜索筛选中共享内存名单。首次打开或手动刷新时查询；新增投稿者缺少匹配 UID 时先展示昵称，再用 `block_get` 补查一次（只按昵称填充缺失 UID，保留期间其他修改）。切换账号时清空缓存。后台多次变更时，回到对应页面后只刷新一次。

依据为 OTA `f14ed850…` 的 `rBlockGet` / `blockPost` / `rBlockAddUser` / `rBlockDelUser` / `rBlockAddTag` / `rBlockDelTag` / `rMuteAdd` / `rMuteDel`；请求格式仅做过本地模拟，**尚未对线上账号读写验证**。

---

### 2.20 单页上色修复（`mcolor_repair_*`）— 2026-12-23 OTA 新增

> **NekoToon 状态为未上线。** 阅读器长按菜单保留灰色入口，不发起修复请求。以下记录官方 OTA 行为及预接入流程。
>
> **来源**：OTA `f14ed850-7804-40cd-872d-d474d3e33c48`（`createdAt=2026-12-23T03:33:41.834Z`）的
> `rMcolorRepairList` / `rMcolorRepairCheck` / `rMcolorRepairCreate` / `rMcolorRepairDetail` /
> `rMcolorRepairApply`、`AiRepairScreen`、阅读器 `startSingleRepair`。**未发实盘请求**。
>
> 功能：针对某一页的 AI 上色效果发起单页修复，一次生成 3 张候选图供试看对比（含「原上色 / 黑白原图」），
> 选定后替换该页正式上色图。阅读器 AI 面板发起，历史与详情在 `/ai-repair/[id]`。

| act | 方法 | 参数 | 说明 |
|---|---|---|---|
| `mcolor_repair_list` | GET | `page`（默认 1）、`size`（默认 30） | 当前账号的修复记录，响应 `data.list[]` |
| `mcolor_repair_check` | GET | `aid`、`style`、`page` | 检查该页能否发起修复 / 是否已有修复任务 |
| `mcolor_repair_create` | POST | `id?`、`aid?`、`style?`、`page?`、`hair?`、`skin?` | 创建修复任务或对已有任务再生成 3 张候选 |
| `mcolor_repair_detail` | GET | `id` | 修复任务详情与候选版本 |
| `mcolor_repair_apply` | POST | `id`、`ver` | 将某候选版本替换为该页正式上色图 |

所有请求仍需统一签名（`X-Token` / `X-Ts` / `X-Sign`，只签 act）。

#### 2.20.1 `act=mcolor_repair_check`

```
GET {base}/?ctl=api&act=mcolor_repair_check&aid=<aid>&style=<style>&page=<page>
```

响应 `data`（阅读器从同一对象读取以下字段）：

```jsonc
{
  "can_repair": 1,          // 0 = 当前不可发起（额度/维护/条件不满足）
  "repair_id": 0,           // >0 = 已存在修复任务，可直接进详情
  "cost_pages": 3,          // 本次修复消耗的 AI 上色额度（页）
  "batch_size": 3,          // 一次生成的候选张数
  "status": 0,              // 任务状态，见 2.20.3
  "ver_count": 0,           // 现有候选版本数
  "keep_days": 7,           // 候选图保留天数
  "remain_days": 0,         // 剩余保留天数
  "batch_done": 0,          // 已生成候选数
  "batch_total": 3          // 候选总数
}
```

#### 2.20.2 `act=mcolor_repair_create`

```
POST {base}/?ctl=api&act=mcolor_repair_create
Content-Type: application/x-www-form-urlencoded

aid=<aid>&style=<style>&page=<page>[&hair=<hair>][&skin=<skin>]
```

- **从阅读器发起**：传 `aid` / `style` / `page`。`page` 是从 1 开始的真实页码，双页阅读取长按命中的那一页。
- **从修复详情「再生成 3 张」**：传已有任务 `id`（可再带 `hair` / `skin`）。客户端只在字段为真值时才写入表单。
- `hair` 可选：`black` / `brown` / `blonde` / `pink` / `red` / `silver` / `blue`；`skin` 可选：`fair` / `tanned`；
  都可不传（不指定）。文案说明消耗 `cost_pages` 页额度，以三种策略并发生成新候选。
- 成功：`code = 0`，`data.id` 为修复任务 id（阅读器用它跳转/刷新详情）。
- 失败：用 `msg`，缺省「提交失敗」。

#### 2.20.3 `act=mcolor_repair_detail`

```
GET {base}/?ctl=api&act=mcolor_repair_detail&id=<id>
```

响应 `data`（读取字段）：

```jsonc
{
  "id": 12,
  "status": 0,              // 0/1 = 生成中；3 = 已替换；4 = 失败；5 = 已过期；其余且 expired=0 = 待試看選圖
  "expired": 0,             // 1 = 候选已超过保留期被清除
  "keep_days": 7,
  "remain_days": 6,
  "quota": 20,              // 剩余上色额度（页）
  "cost_pages": 3,          // 再生成一次的消耗
  "can_regen": 1,           // 允许再生成，官方 AiRepairScreen 读取
  "batch_done": 2,
  "batch_total": 3,
  "page_num": 14,           // 第几页
  "style_label": "默认风格", // 风格显示名
  "title": "作品标题",
  "orig_url": "…",          // 黑白原图（或相对路径）
  "current_url": "…",       // 当前正式上色图
  "applied_ver": 0,         // 已替换的候选版本号（与 versions[].ver 对应）
  "versions": [
    {
      "ver": 1,
      "url": "…",           // 候选图 URL / 相对路径（客户端 absUrl 归一化）
      "mode_label": "…",    // 生成策略显示名
      "applied": 0          // 1 = 该版本已替换为正式图
    }
  ]
}
```

- `status` 为 0/1 时客户端每 **3 秒** 重新拉一次 `detail`；其余状态停止轮询。
- 读取 `url` 时客户端按 `absUrl` 补全；`versions` 缺失/非数组按空数组，`applied_ver` 缺失时在 `versions` 中选 `applied=1` 或最后一版。
- `style_label`、`mode_label` 是服务端给的展示文案（直接显示）。

#### 2.20.4 `act=mcolor_repair_apply`

```
POST {base}/?ctl=api&act=mcolor_repair_apply
Content-Type: application/x-www-form-urlencoded

id=<repair_id>&ver=<ver>
```

- 成功：`code = 0`；`data.msg` 可选（缺省客户端显示「已更新為候選版本 v{ver}」），随后重新拉取 `detail`。
- 失败：用 `msg`，缺省「替換失敗」。

官方 OTA 的 `doApply` 确认文案说明替换后全站立即显示该版本。NekoToon 将生成候选和替换正式图分别确认，预览、切换、缩放均不会发起写入。

启用 `PAGE_REPAIR_AVAILABLE` 后，可在阅读器开启 AI 上色，长按页图进入「AI 上色修复」。当前风格完成后才查询该页资格。面板内可查看修复记录，生成中的任务在面板可见时每 3 秒查询一次。接口和状态流转已通过本地模拟测试，尚未验证线上服务。

#### 2.20.5 修复记录列表字段（`data.list[]`）

客户端卡片读取：

```jsonc
{
  "id": 12, "status": 0, "expired": 0, "applied_ver": 0,
  "batch_done": 0, "batch_total": 3,
  "thumb": "…", "cover": "…",   // 缩略图后补；缺省用 cover
  "style_label": "…", "page_num": 14, "title": "…",
  "ver_count": 0, "remain_days": 6
}
```

状态标签由 `status` / `expired` / `applied_ver` 本地派生：
`0/1` →「生成中 (done/total)」；`3` →「已替換 vN」；`4` →「失敗」；`5` 或 `expired=1` →「已過期」；
其余未过期 →「待試看選圖」。⚠️ 字段与状态码均来自客户端读取代码，未实盘验证。

---

### 2.21 AI 有聲漫（`drama_*` + `dramaaudio`）— 2026-12-23 OTA 新增

> **来源**：OTA `f14ed850…` 的 `dramaAccount` / `sendDramaReport` / `rDramaExchange`、`Drama` 状态机、
> `DramaScreen` / `DramaPlayer` / `DramaCenterView`。**未发实盘请求**。
>
> 功能：把漫画做成「自动分格运镜 + 角色配音 + 三轨混音（对白 / 配乐 / 音效）」的**有聲漫**；
> 入口在阅读器「AI → AI 有聲漫」（发起申请 / 追踪任务），成品在 `/drama/[id]` 与 AI 中心有聲漫作品库播放。
> 申请与兑换需要登录；已上架成品可免费试读/播放（客户端文案）。
> 功能开关来自 `ai_center_summary` 响应的 `drama_on`（见 §2.18.5）。

#### 2.21.1 `act=drama_status` — 状态 / 任务 / 作品库 / 流水

```
GET {base}/?ctl=api&act=drama_status
    [&aid=<aid>][&page=<n>][&ledger=<0|1>]
    [&tab=<library|mine|hall|history>][&view=<queue|done>]
    [&ids=<aid1,aid2,…>][&filter=<…>]
```

| 参数 | 说明 |
|---|---|
| `aid` | 作品 id；传入时响应带该作的 `job` 与 `media`（阅读器使用） |
| `page` | 页码，默认 `1` |
| `ledger` | 传 `1` 时返回额度流水（`data.items`）；阅读器与申请流程都传 `ledger=1`、`page=1` |
| `tab` | AI 中心 tab：`library`（作品库）/ `mine`（我的任務）/ `hall`（任務大廳）/ `history` |
| `view` | 仅 `tab=hall`：`queue`（排队/制作中）/ `done`（已完成） |
| `ids` | 逗号分隔的作品 id，批量查任务 |
| `filter` | 状态筛选；客户端计数键为 `all` / `active` / `done` / `failed`（⚠️ 传值未完全确证） |

响应 `data`（客户端读取的字段）：

```jsonc
{
  "uid": 0,                    // 当前登录用户 id；未登录为 0
  "wallet": { "available": 0 },// 有聲漫可用额度（页）
  "cfg": { },                  // 功能配置（页面可阅读/申请规则等，⚠️ 字段未逐一还原）
  "summary": { },              // 汇总信息（⚠️）
  "counts": { "all": 0, "active": 0, "done": 0, "failed": 0 },
  "items": [ ],                // tab=hall/mine/library 时的列表；tab 为 ledger 时是流水行
  "more": false,               // 是否还有下一页
  "job": {                     // 有申请/成品时的任务对象（阅读器与详情使用）
    "aid": 0,
    "state": "new",            // new|ready|pending|queued|running|review|failed|blocked|declined
    "pages": 0,                // 申请页数
    "quote": 0,                // 预估消耗额度（页）
    "limit": 1000,             // 单本页数上限（缺省 1000）
    "mine": 0,                 // 1 = 当前账号自己的任务
    "version": "20261223-033341-1a2b3c4d", // 成品版本，分钟级时间戳 + 8 位 hex
    "mediaPass": "",           // 媒体访问 pass（拼进 dramaaudio URL）
    "reportMode": "off",       // off|text|category：播放异常回報模式
    "palette": {               // 上色风格 / 每页上色图（job 内）
      "styles": [ { "key": "default", "pages": { "1": "…" } } ]
    },
    "mtrPages": { "1": { } }   // 已翻译页的覆盖数据（存在时优先于 media.masks）
  },
  "media": {
    "books": {
      "zh": {
        "aid": 0,
        "duration": 0,         // 总时长（秒），必须 > 0
        "pages": [
          {
            "page": 1,
            "img": "…",        // 页面图路径（dramaaudio file 参数）
            "w": 0, "h": 0,    // 原图尺寸（必须 > 0）
            "lines": [         // 台词/语音轨；非空
              { "id": 1, "start": 0, "zh": "中文台词", "ja": "日文台词" }
            ]
          }
        ]
      },
      "ja": { }                // 可选：日文版（有则提供日文配音）
    },
    "masks": { "1": "…" }      // 可选：按页号的译文/遮罩素材
  }
}
```

- `state` 客户端文案：`new` 尚未製作、`ready` 可播放、`pending` 待審核、`queued` 排隊中、
  `running` 製作中、`review` 待校對、`failed` 製作失敗、`blocked` 暫不開放製作、`declined` 未通過。
- 处于 `pending` / `queued` / `running` / `review` 时客户端每 **10 秒** 重拉状态。
- 校验规则（客户端硬校验，不满足直接显示「有聲漫載入失敗」）：`media.books.zh` 存在；每本 `aid`
  与请求一致、`pages` 非空、`duration > 0`；每页 `lines` 非空且 `w/h > 0`；`uid != 0` 时
  `job.mediaPass` 非空且 `job.version` 匹配 `^\d{8}-\d{6}-[a-f0-9]{8}$`。
- `uid=0`（未登录）可看作品库/试读，但申请、兑换、回報受登录约束。
- 流水行（`ledger=1` 或 `ledger` tab 的 `items[]`）：`{created, kind, delta, aid, note}`；
  `kind`：`grant` 贈送 / `reserve` 預扣 / `refund` 全額退回 / `settle` 上架結算退回；`delta` 为页数增减。
- 申请/任务卡（`items[]`，⚠️ 字段未逐一确证）客户端读取 `aid` / `title` / `cover` / `state` /
  `pages` / `quote` / `mine` / `version` 等。

#### 2.21.2 `act=drama_request` — 提交制作申请

```
POST {base}/?ctl=api&act=drama_request
Content-Type: application/x-www-form-urlencoded

aid=<aid>&pages=<pages>&quote=<quote>
```

- 阅读器在 `job` 不存在或处于 `new` / `failed` 时允许发起；申请会按 `quote` 预扣额度（失败全额退回）。
- 成功响应 `data` 为更新后的任务状态（同 `drama_status` 的 `job` / `wallet` 族字段，⚠️ 未完整确证）。
- 失败用 `msg`，缺省客户端提示「送出失敗，請稍後重試」。

#### 2.21.3 `act=drama_exchange` — 月卡天数兑换有聲漫额度

```
POST {base}/?ctl=api&act=drama_exchange
Content-Type: application/x-www-form-urlencoded

days=<天数>
```

- 需登录；把 AI 翻譯月卡剩余天数兑换成有聲漫页数额度。
- 客户端兑换文案：`1 天 AI 翻譯月卡 = {n} 頁有聲漫（{d} 天有效）`，其中 `n` / `d` 来自服务端配置。
  维护中（有聲漫维护提示）时禁用提交。
- 成功：`code = 0`；`data.msg` 可选，缺省「兌換成功」；随后重新拉取状态刷新额度。
- 失败：用 `msg`，缺省「兌換失敗」/「兌換失敗，請稍後再試」。

#### 2.21.4 `act=drama_report` — 播放异常回報

```
POST {base}/?ctl=api&act=drama_report
Content-Type: application/x-www-form-urlencoded

version=<job.version>&payload=<JSON 字符串>
```

`payload` 为 `JSON.stringify` 后的对象（字段）：

```jsonc
{
  "aid": 123,
  "page": 3,                // 当前页码
  "line": 2,                // 当前台词行 id
  "ms": 12345,              // 播放位置（毫秒，客户端四舍五入）
  "lang": "zh",             // 当前音轨语言
  "speed": "1",             // 播放倍速（转字符串）
  "sub": "off",             // 字幕：off|zh|ja|both
  "follow": 0,              // 是否跟随
  "music": 1, "fx": 1,      // 配乐 / 音效开关（来自音量 levels 是否 > 0）
  "translated": 1,          // 是否启用译文
  "levels": [100, 100, 100],// 三轨音量（对白 / 配乐 / 音效）
  "errors": [ [kind, page, ms, lang] ], // 本次播放最近 5 条异常
  "kind": "voice",          // voice|speech|order|frame|text|missing|sfx|volume|stall|other
  "note": ""                // 补充说明（仅 reportMode=text 时截取前 120 字，⚠️ 长度来自 UI 代码）
}
```

- `reportMode` 来自 `job.reportMode`：`off` 不上报；`category` 选类别；`text` 可附文字说明。
- 客户端限制：全站每分钟最多 30 条、每日最多 1,000 条（本地文案）。
- 成功：`code = 0`（`data` 同上送状态，客户端不消费）；失败抛错「回報未送達」带 `code`。
- `version` 直接取 `job.version`，是回報与当前成品版本的强绑定字段。

#### 2.21.5 `dramaaudio` 媒体接口（不是 `ctl=api`，无请求签名）

```
GET {origin}/index.php?ctl=dramaaudio&act=index&aid=<aid>&v=<version>&pass=<mediaPass>&file=<file>
```

| 参数 | 说明 |
|---|---|
| `origin` | 客户端 `setDramaOriginProvider(getApiBase)` 设为当前 API 线路；兜底 `https://api.wnacg.com` |
| `aid` | 作品 id（`job.aid`） |
| `v` | `job.version`（URL 编码） |
| `pass` | `job.mediaPass`（URL 编码；可为空串） |
| `file` | 资源相对路径 / 文件名，见下 |

`file` 取值：

- **页面图**：`page.img`
- **封面**：作品的 `cover`（相对路径且带 `version`/`mediaPass` 时走同一接口；`//` 开头补 `https:`，`http(s)` 原样）
- **音轨**：`<prefix><lang>.m4a`
  - 三轨独立模式：对白 `''`、配乐 `music-`、音效 `fx-`（即 `<lang>.m4a` / `music-<lang>.m4a` / `fx-<lang>.m4a`）
  - 兼容播放 / 单轨混音：`all-` / `bgm-` / `mix-`
  - `<lang>` 取当前书的 `zh` / `ja`（来自 `media.books` 的 key 或本地语言偏好）

错误处理：页图/封面加载失败记入 `pictureError`；音轨失败置 `broken` 并提示「音訊載入失敗」。
该接口是本项目唯一未带 `X-Token` / `X-Sign` 的媒体路径，仍应带常规 UA/Origin。

#### 2.21.6 本地状态（不落盘接口）

- `wn_drama_watch_<uid>`：该账号的有聲漫本地播放进度 map（按 `aid` 键）：
  `{time, lang, version, at, done, page}`；未登录（`uid=0`）不持久化。
- `wn_drama_picture_<aid>`：该作选中的上色风格 key（本地偏好，不写服务端）。
- `wn_drama_mixer_v1`：三轨音量/混音设置（与 `useSingleMix` / `levels` / `speed` / `sub` 等偏好一起本地保存，见 `savePrefs`；`prefLang` / `prefStyle` 也在其中）。
- 播放偏好（跟随、字幕、语速、译文、静音、音量）只属于本机，不随账号同步。

---

### 2.22 标签 / 标题纠错（`tag_*` / `title_suggest`）— 2026-12-23 OTA 新增

> **来源**：OTA `f14ed850…` 的 `rTagSuggest` / `rTagStatus` / `rTagSubmit` / `rTagReport` /
> `rTitleSuggest`、`TagEditModal`、`detail` 新增的 `can_tag_edit` / `is_tag_priv` 等字段。
> **未发实盘请求**。
>
> OTA 界面中，「添加标签」单独打开，入口由 `detail.can_tag_edit` 控制。「纠错与反馈」包含
> 「检举错误标签」和「申请重命名」两个页签。检举从当前作品的标签中单选，重命名预填当前标题并提交完整新标题。
> 屏蔽标签使用 §2.19 的 `block_add_tag` / `block_del_tag`。

| act | 方法 | 参数 | 说明 |
|---|---|---|---|
| `tag_suggest` | GET | `kw`（默认空串）、`limit`（默认 14） | 标签联想，响应 `data.list[]`（元素带 `name`） |
| `tag_status` | GET | `aid`（可选） | 账号标签/检举/重命名权限与 24h 剩余额度 |
| `tag_submit` | POST | `aid`、`tags`（逗号连接字符串）、`source=app` | 提交新增标签 |
| `tag_report` | POST | `aid`、`tag`、`reason_type`、`note` | 检举错误标签 |
| `title_suggest` | POST | `aid`、`title`、`reason`、`source=app` | 提交重命名申请（管理员人工审核） |

#### 2.22.1 `act=tag_suggest`

```
GET {base}/?ctl=api&act=tag_suggest&kw=<关键词>&limit=<n>
```

响应 `data.list` 为对象数组（客户端读取每项 `.name`；`kw` 为空时也可取热门标签）。客户端输入
防抖 260ms，或在打开面板时拉取默认列表。请求失败静默为空列表。

#### 2.22.2 `act=tag_status`

```
GET {base}/?ctl=api&act=tag_status[&aid=<aid>]
```

响应 `data`（全部字段均被 `TagEditModal` 读取）：

```jsonc
{
  "can_submit": 1,             // 0 时禁用提交并展示 block_reason
  "block_reason": "",          // 不能提交时的原因文案（如封禁/维护）
  "is_priv": 0,                // 1 = 站务/投稿者权限：标签/标题提交直接生效
  "max_per_submit": 5,         // 单次最多标签数；0 或缺省 = 不限（客户端缺省展示 10）
  "tag_left": 10, "tag_limit": 20,           // 近 24h 标签提交剩余/上限
  "new_tag_left": 5, "new_tag_limit": 10,    // 其中新标签剩余/上限
  "report_left": 5, "report_limit": 10,      // 近 24h 检举剩余/上限
  "title_left": 3, "title_limit": 5,         // 近 24h 重命名申请剩余/上限
  "title_pending": 0, "title_pending_limit": 3 // 待审中的申请数/上限
}
```

客户端文案：
- 非特权：`近 24h 剩餘額度：{tag_left}/{tag_limit}（含新標籤剩餘 {new_tag_left}/{new_tag_limit}）`
- 特权 `is_priv=1`：「站務／投稿者權限：提交標籤將直接生效」
- 检举页：`近 24h 剩餘檢舉次數：{report_left}/{report_limit}`
- 重命名页：`近 24h 剩餘申請：{title_left}/{title_limit}（待審中 {title_pending}/{title_pending_limit}）`

#### 2.22.3 `act=tag_submit`

```
POST {base}/?ctl=api&act=tag_submit
Content-Type: application/x-www-form-urlencoded

aid=<aid>&tags=<tag1,tag2,…>&source=app
```

- 客户端把输入按半角/全角逗号或空格切分，去掉开头 `#` / `＃`，忽略空串，按小写去重；受 `max_per_submit` 限制（0/缺省不限）；多个标签用半角逗号连接成 `tags` 字符串。
- 成功：`code = 0`；`data` 可能含：
  - `immediate`：1 = 特权/直接生效；
  - `tags`：直接生效后的该作完整标签数组（仅 `immediate` 为真时客户端采用并回调 `onTagsUpdated`）；
  - `msg`：服务端提示，缺省：
    - 直接生效「已提交」/「標籤將直接生效」；
    - 进入审核「已提交系統審核，通過後將自動顯示」。
- 失败：用 `msg`，缺省「提交失敗」/「操作失敗，請稍後重試」。
- 成功或失败后都重新拉 `tag_status` 刷新额度。

#### 2.22.4 `act=tag_report`

```
POST {base}/?ctl=api&act=tag_report
Content-Type: application/x-www-form-urlencoded

aid=<aid>&tag=<标签>&reason_type=<mismatch|ad|malicious>&note=<补充说明，可选>
```

| `reason_type` | 客户端文案 |
|---|---|
| `mismatch` | 與內容不符 |
| `ad` | 廣告或垃圾標籤 |
| `malicious` | 惡意亂貼 |

- `note` 来自输入框「補充說明（選填）」，客户端限长 **150**。
- 成功：`code = 0`；`data.msg` 可选，缺省「已收到檢舉，系統將盡快核查處理」；随后刷新 `tag_status`。
- 失败：用 `msg`，缺省「提交失敗」/「操作失敗，請稍後重試」。

#### 2.22.5 `act=title_suggest`

```
POST {base}/?ctl=api&act=title_suggest
Content-Type: application/x-www-form-urlencoded

aid=<aid>&title=<建议的新完整标题>&reason=<申请理由，可选>&source=app
```

- 客户端校验：标题去空白后非空、不能与当前标题相同；标题输入框限长 **200**，理由限长 **180**。
- 成功：`code = 0`；`data.msg` 可选，缺省「已提交重命名申請，將由管理員人工審核」；随后刷新 `tag_status`。
- 失败：用 `msg`，缺省「提交失敗」/「操作失敗，請稍後重試」。

#### 2.22.6 与 `detail` 的关系

`detail` 返回的 `can_tag_edit` / `is_tag_priv` / `author_blocked` / `blocked_tags`（见 §2.12.5）
决定入口是否显示与屏蔽状态；`tag_status` 只负责额度与权限（两者可能分别来自服务端缓存，以各自响应为准）。

> ⚠️ 上述 `tag_*` / `title_suggest` 的字段名、默认值与提示文案均来自 OTA 静态反编译；
> 请求方法（GET/POST）按客户端调用方式（`req` / `postRaw`）判定，尚未实盘请求。

---

## 3. 鉴权与加密

### 3.1 NaCl 已完整打包 ✅

字符串表含完整的 tweetnacl / libsodium 常量与函数，可确证其加密原语：

| 族 | 函数 | 用途 |
|---|---|---|
| 非对称 | `crypto_box`, `crypto_box_keypair`, `crypto_box_beforenm`, `crypto_box_afternm`, `crypto_box_open` | X25519 密钥协商 + 认证加密 |
| 对称 | `crypto_secretbox`, `crypto_secretbox_open` | XSalsa20-Poly1305 对称加密 |
| 标量乘 | `crypto_scalarmult`, `crypto_scalarmult_base` | 密钥交换核心 |
| 签名 | `crypto_sign`, `crypto_sign_keypair`, `crypto_sign_open` | Ed25519 |
| 杂凑 | `crypto_hash`, `crypto_onetimeauth` | SHA-512 / Poly1305 |
| 随机 | `randomBytes`, `randombytes` | nonce 生成 |
| 编码 | `binaryToBase64` | 传输编码 |

常量表齐全（`crypto_box_PUBLICKEYBYTES` 等全套），说明用的是完整实现而非裁剪版。

### 3.2 `handshake` 与请求签名 ✅ 已还原（2026-10-25）

> **来源**：官方 1.2.4 的 Hermes bundle（函数 `handshake` / `ensureToken` / `signHeaders`/
> `actFromUrl`）。实现见 `data/net/ApiSigner.kt`，决策与坑见
> [`changes/api-signing.md`](./changes/api-signing.md)。
> ✅ **2026-10-25 已真机验证**（本项目按此协议实现后首页正常加载）。
> 1.2.4 之前的确切行为见 §0.3（已作废）。

**① 握手（每个线路 origin 一次）**

```
POST {origin}/?ctl=api&act=handshake
Content-Type: application/x-www-form-urlencoded

device=<设备号>&ts=<秒>&nonce=<10位36进制随机>&sign=<HMAC>
```

```
sign = HMAC-SHA256("wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60",
                   device + "|" + ts + "|" + nonce)
```

- HMAC 里的 `device` 是**原始值**，body 里的才 `encodeURIComponent`
- `ts` = `floor(Date.now()/1000)`，**秒**
- `nonce` = `Math.random().toString(36).slice(2, 12)`
- 设备号：`d` + `Date.now().toString(36)` + 10 位随机，持久化在 `api_device_id_v1`

**响应**

```jsonc
{ "code": 0, "data": { "token": "…", "session_key": "…", "expires": 7200 } }
```

`expires` 单位**秒**，缺省 7200；`ensureToken` 提前 **60 秒**更换。
token **只在内存里**（官方不持久化），换线路时 `resetToken()`。

**② 后续每个 `ctl=api` 请求**

```
X-Token: <token>
X-Ts:    <秒>
X-Sign:  HMAC-SHA256(session_key, act + "|" + ts + "|" + token)
```

⚠️ **只签 `act`**，不签参数、不签完整 URL。
未签名 / 签名不对时服务端返回 **HTTP 200 + body `{"code":403,"msg":"簽名校驗失敗"}`**。

> 早先关于「`crypto_box_beforenm` 预计算共享密钥」的推测（§3.1）**与本路径无关**：
> 请求签名就是 HMAC-SHA256，固定密钥 + 一次握手即可，不需要 NaCl。

### 3.3 `sign` 算法 ✅ 已还原

`signHeaders(act)` 输出的是**请求头**而不是 query 参数：

```
X-Sign = HMAC-SHA256(session_key, act | ts | token)
```

拼接顺序是 `act + "|" + ts + "|" + token`（字符串），key 是握手返回的 `session_key`，
输出小写十六进制。`&ts=` / `&nonce=` / `&sign=` 那几个字符串属于**握手 body**，
不是普通接口的 query。

### 3.4 相关持久化键 ✅

```
auth_cred_v1        # 登录凭证
wnacg_cred_x9       # 凭证加密键（字符串表确证）
api_device_id_v1    # 设备 ID，参与握手签名（§3.2）
```

字符串表里那个 32 位十六进制串**用途已确定**：

```
wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60   # handshake body 的 HMAC 固定密钥
```

### 3.5 响应签名 ✅ 已还原（1.2.5，2026-12-06）

`app_config` 的响应带 `sig` 字段：

```jsonc
{ "code": 0, "data": { "payload": "<JSON 字符串>", "sig": "fdb03cdb…8e10df3202" } }
```

- `sig` 是 **128 个十六进制字符 = 64 字节**，即 **Ed25519 签名**。
- 客户端用 bundle 内置的 **32 字节 Ed25519 公钥**（十六进制）验签：

  ```
  166fbc338d0c6a7cb2ca4ba7bd19a05b206dcb79fccf0c53e67889124b8be7bd
  ```

- 验签对象是 **`payload` 字符串的 UTF-8 字节**（不是解开后的对象、也不做规范化）。
  实现为 `crypto_sign_open` / `nacl.sign.detached.verify(payloadBytes, sigBytes, pubkeyBytes)`。

**1.2.5 的行为（静态确证）**：

1. 拿到 `app_config` 后先验签；`sig` 不是 128 hex、或验签失败 → 换下一条 API 线路
   （`nextApi()` + `resetToken()`），**绝不采用未验签配置**。
2. 验签通过后 `JSON.parse(payload)`，再检查 `payload.env`：
   - `env` 缺失 → 放过；
   - `env` 存在 → 必须等于当前 App 环境（`prod` / `test`，由包名与 `apiSeeds` 推断，见 §1.1）。
3. 通过后才 `applyConfig`（`domains.api` / `domains.img` / `domains.ota` / `version`）
   并写入本地缓存。
4. 正常启动和「暗线自救」（`rescueApiPool`）走同一套验签。

> 对客户端的意义：若实现 1.2.5 的配置拉取，**必须内置同一把公钥并强制验签**，
> 否则无法区分「线路列表」是否被中间人替换。只走 HTTPS 不验签是 1.2.4 的行为，
> 与 1.2.5 不一致。

---

## 4. 全部持久化存储键

从字符串表提取到的完整 AsyncStorage 键清单（`*_v1` 命名规范）：

### 线路与网络

```
app_lines_v1        # 服务端下发的线路列表 / 完整配置缓存
api_root_pref_v1    # API 线路偏好
img_root_pref_v1    # 图片域名偏好
api_rtt_v1          # 各线路 RTT 测速结果
api_device_id_v1    # 设备 ID
net_conc_v1         # 网络并发数
cn_direct_v2        # 中国直连状态快照（1.2.5）
cn_direct_pref_v2   # 中国直连各项开关（1.2.5）
```

### 账号与内容

```
auth_cred_v1        # 登录凭证
local_fav_v1        # 本地收藏
local_history_v1    # 本地历史
read_progress_v1    # 阅读进度
reader_chap_v1      # 阅读器当前章节
```

### 设置

```
app_ads_cache_v1    # 广告缓存（本项目不使用）
app_lang_v1         # 语言
theme_mode_v1       # 主题
reader_set_v1       # 阅读器设置
low_quality_v1      # 低画质模式
volume_nav_v1       # 音量键翻页
dl_settings_v1      # 下载设置
dl_conc_v1          # 下载并发
dl_loc_v1           # 下载位置
cate_view_v1        # 分类页视图模式
rank_view_v1        # 排行页视图模式
search_view_v1      # 搜索页视图模式
shelf_view_v1       # 书架页视图模式
upload_view_v1      # 上传页视图模式
mtr_cfg             # AI 翻译显示偏好（1.2.5）
list_mode_v1        # 列表「分页 / 無限捲動」模式（1.2.5）
list_lastpage_v1    # 各列表上次浏览页（1.2.5）
search_filter_v1    # 搜索筛选条件（1.2.5）
shelf_sort_v1       # 书架排序（1.2.5）
shelf_sync_v2       # 书架同步状态（1.2.5）
series_last_v1      # 合集上次读到第几话（1.2.5）
err_box_v1          # 错误诊断缓存（1.2.5）
```

### App 路由（expo-router）

```
/login  /forgot  /password  /edit-profile  /settings
/search  /shelf  /favclass  /tickets  /tickets/[id]
/messages  /comments/[id]  /user/[id]  /block
/manga/[id]  /reader/[id]  /download/[id]
/reader-settings  /download-settings  /line-check
```

`/line-check` 是线路检测页。

---

## 5. 待验证清单（下一步）

### 5.1 已关闭的条目 ✅

| 原问题 | 结论 |
|---|---|
| `app_config` 的线路列表字段名 | `domains.api` / `domains.img` / `domains.ota`，见 §1.2 |
| **内容浏览走 API 还是网页** | **走私有 API** —— 之前写反了，见 §2.10 |
| 内容接口清单 | `detail` / `pages` / `albums` / `search` / `suggest` / `ranking` / `category_tree` / `home` / `comments`，见 §2.10.1 |
| 搜索的参数名 | **`kw`**（不是 `q`），见 §2.10.5 |
| 页图列表接口 | `act=pages&aid=`，返回 `url` + `lq` + `w`/`h`，见 §2.10.3 |
| 缩略图 URL 拼接规则 | `//t{N}./data/t/{aid}/{n}/{ts}.webp`，见 §1.4 |
| 图片域名为何可配置 | API 返回 `*.wnacg.download`（部分网络被污染），客户端需换成 `domains.img` 里的域名，见 §2.10.4 |
| 是否所有接口都需要签名 | ~~不是~~ → **1.2.4 起全部 `ctl=api` 都要**，见 §0.3 / §3.2 |
| 响应信封 | HTTP 恒 200，错误在 body 的 `code`，见 §0.4 |
| 线路是否可直连 | **是**，7 条全部解析到真实 Cloudflare IP，见 §0.5 |
| 全图签名是否强制 | **强制**（无 verify → 403），但**无需自行计算**，由 API 下发 |
| 阅读器是否需要复刻签名算法 | **不需要** —— token 直接照抄 API 响应 |

### 5.2 仍待确认 ⚠️

### 5.2.1 已核实（2026-09-17 补测）✅

| 项 | 结论 |
|---|---|
| `ranking` 的 `type` | `day` / `week` / `month` / `year` / `all` **全部有效**；未知值**静默回退**不报错 |
| `albums` 排序 | **不支持** —— 8 个参数名（`sort` / `s` / `order` / `sortby`）全部无效，固定最新优先 |
| 多章节作品 | **1.2.2 时无章节概念**（495 页样本平铺返回，`chapters` / `series` / `volume` 全 404）。⚠️ **已被新客户端推翻**：OTA 2026-10-23 起有 `act=chapters` 与 `detail.series`，见 §2.12.2 / §2.12.5 |
| `verify` 绑定维度 | **仅时效** —— 换 UA、换出口 IP（直连）均 200，字节数一致 |
| 页号位数 | **不固定**（`0001.webp` vs `001.webp`）—— 不要用正则从 URL 提页号 |
| `pages.seamless` | 实测 67 / 269 / 495 页样本**均为 0**，含义仍未知，可忽略 |

### 5.2.2 仍未确认 ⚠️

| # | 项 | 优先级 | 方法 |
|---|---|---|---|
| 1 | ~~`user_albums` 的参数格式~~ ✅ **已解决**（2026-09-19）—— 静态读出来了，`uid` / `limit` / `cursor`，见 §2.10.5。**但这个 action 没有使用价值**：`uid` 是投稿者不是原作者，接口里也没有原作者这个维度 | — | — |
| 2 | ~~`sign` / `handshake` 算法~~ ✅ **已解决**（2026-10-25）—— 1.2.4 起它是**全局必需**的请求签名，见 §3.2 | — | — |
| 3 | API 速率限制 | 中 | 观察，**勿压测** |
| 4 | `pages.seamless > 0` 的样本 | 低 | 继续找 |
| 5 | §2.12 的新接口（`also_read` / `tag_rec` / `chapters` / `read_mark` / `paged=1` / 搜索 facets）**只从 bundle 读出，未全部实盘验证**；1.2.5 已把它们并入内置包 | 中 | 真机跑通后回来改标注 |
| 6 | §2.13 AI 翻译（`mtr_status` / `mtr_request` / `mtr_result`）的响应字段与 `boxes` 语义 | 高 | 需登录账号 + 翻译额度；真机抓一次 |
| 7 | §2.14 商城（`pay_plans` / `pay_create` / `pay_status` / `pay_orders`）的 `products` / `orders` 完整字段 | 高 | 需登录；**不要真实下单** |
| 8 | §2.15 直连加速（`cn_direct_status` / `cn_direct_claim` / `geo` / `__probe`）的响应与计费扣减 | 高 | 需大陆网络 + 已购账号 |
| 9 | §2.16 滑块 / 邮箱验证码（`slider_create` / `slider_verify` / `send_regcode`）的失败码 | 低 | 注册页真机操作 |
| 10 | §3.5 配置验签：`sig` 的签名内容已静态确认为 `payload` UTF-8 字节，但仍需一次真机比对 | 中 | 抓一份真实 `app_config` 用公钥验一次 |
| 11 | §2.18 AI 上色（`mcolor_status` / `mcolor_request` / `mcolor_result` / `mcolor_exchange`）的响应字段与 `pages` 映射 | 高 | 需登录账号 + 上色额度；真机抓一次 |
| 12 | §2.18 AI 中心（`ai_center_summary` / `ai_my_tasks` / `ai_hall` / `ai_crowd` / `ai_crowd_contrib` / `ai_hall_watch` / `ai_batch_status`）的 `rows` 字段 | 中 | 需登录；任务大厅真机抓一次 |
| 13 | OTA bundle 来源已确认：2026-12-04 `id=b0040eba…`，launchAsset key `623ee727…`；**只拉取过 manifest 与 bundle，没有请求任何内容接口** | — | 已解决 |

### 5.3 下一步

**第一版（阅读器）已具备全部必要信息**，不需要 HTML 解析（网站接口 §2.11 降为备用）。

2026-10-25 补记：**请求签名已还原**（§3.2），所以 1.2.4 之后客户端仍不需要逆向
任何「加密算法」—— 只有固定密钥 + HMAC + 一次握手，已实现于 `data/net/ApiSigner.kt`。

剩余只有几个小参数待补（上表 3~10），各自 1~2 个请求即可。

**静态补充方案**：写一个 HBC v98 反汇编器（header 布局与函数头布局已完全解析清楚，见附录 A），可直接读字节码里的字符串引用，把 `fetch*` / `r*` 函数与 action 名的拼接逻辑对上 —— 这样不必再靠探测猜参数。

---

## 附录 A：逆向方法与复现

### A.1 为什么不能用现成工具

| 工具 | 结果 |
|---|---|
| `hbctool` 0.1.5 | 只支持 HBC 59 / 62 / 74 / 76 —— **不支持 v98** |
| `hermes-dec` **0.1.7** | ✅ **可反编译 v98**（0.1.3 起支持 97–99 反汇编，0.1.5 起支持 v98 反编译，0.1.7 修 ≥97 解码）。1.2.4 / 1.2.5 的 bundle 都用它解出，函数名与 `// Original name:` 完整。只有一条 `not formally supported` warning，不影响输出 |
| `jadx` / androguard | 无用 —— 业务逻辑不在 DEX 里 |

### A.2 自研字符串表解析器

`tools/hbc_dump.py` 可脱离 Hermes 工具链直接解析 HBC v98 的字符串表。

**文件布局**（全部经数值自校验）：

| 段 | 偏移 | 说明 |
|---|---|---|
| header | `0 .. 128` | `fileLength` 与实际文件大小逐字节吻合 |
| function headers | `128 .. 267176` | **12 字节/条** × 22254（v98 无 `flags` 字节，不同于 ≤76 的 16 字节） |
| string kinds | `267176 .. 267188` | 3 × uint32 |
| identifier hashes | `267188 .. 380304` | 28279 × uint32 |
| string table | `380304 .. 534804` | 38625 × uint32 |
| overflow table | `534804 .. 537460` | 332 × (uint32 offset, uint32 length) |
| string storage | `537460 .. 1296938` | 759478 字节 |

**`SmallStringTableEntry` 位域**（与 hbctool `structure.json` 中 HBC ≤76 的定义一致）：

```
isUTF16 : 1 bit   @ bit 0     ← 注意在 bit0，不在 bit31
offset  : 23 bits @ bit 1
length  : 8 bits  @ bit 24
```

`length == 255` 表示溢出串，此时 `offset` 是**溢出表索引**而非字节偏移。

**校验结果**（`python tools/hbc_dump.py <bundle> <out.json>`）：

```
version=98 functions=22254 identifiers=28279 strings=38625
tiling: OK (overflow=332 empty=1 literal=38292 coverage=759477/759478)
```

- 溢出标记 332 == header 的 `overflowStringCount` ✅
- 332 + 1 + 38292 == 38625 == header 的 `stringCount` ✅
- 存储区覆盖 759477/759478 字节（差 1 字节为尾部对齐填充）✅

> 注：Hermes 允许字符串复用**前一个字符串的后缀**（如 `'type'` 指向 `'$$typeof'` 内部），因此存储区存在重叠区间，这是 Hermes 的存储优化，不是解析错误。

#### ⚠️ 两个已修正的问题（2026-09-17）

**1. `strings()` 曾把 UTF-16 串腰斩。** 早期版本对 UTF-16 串按 `length` **字节**切片，
但 `length` 是**码元个数**，实际应读 `length * 2` 字节。后果是 `strings.json` 里
所有中文串只剩前一半（如 `登录后发表评论` → `登录后�`）。

之所以长期没被发现：`verify()` 里切片是对的，所以自校验始终报 `tiling: OK`。
**已修复**并重新导出；复核结论是本文中凡引用 bundle 中文串的地方
（如 `将清除已保存的线路设置,重新从…`）语义均未受影响，只是当年引用的是截断版。

**2. 「没有工具支持 HBC v98」是错的。** `hermes-dec` 自 **0.1.3** 起支持 97–99 反汇编、
**0.1.5** 起支持 v98 反编译、**0.1.7** 修 ≥97 解码。实测能完整解析本 bundle
（22254 个函数头 + debug info + 函数名全部还原）：

```bash
S=.../Python312/Scripts
"$S/hbc-disassembler.exe" index.android.bundle out.hasm   # 反汇编，带内联常量
"$S/hbc-decompiler.exe"   index.android.bundle out.js     # 反编译，带 // Original name:
```

`tools/hbc_dump.py` 因此**降级为无依赖的快速字符串表导出**，不再用于反汇编。
本次据此提取的限流设计见 [`rate-limit.md`](./rate-limit.md)。

### A.3 方法学警告：不要直接 grep 二进制

Hermes 把所有字符串**无分隔符**拼接在同一个 blob 里，直接 grep 会把相邻字符串粘在一起，产生**假 URL**。

实例：

```
grep 结果： https://api4.ipify.org/?ctl=api&act=history_delta
真实情况： 'https://api4.ipify.org/'  +  '/?ctl=api&act=history_del'  两个独立字符串
```

同类错误导致 action 名也错过一批：

| grep 得到的（错） | 真实值 |
|---|---|
| `app_ads_cache_v1` | `app_ads` |
| `app_configure` | `app_config` |
| `fav_deletions` | `fav_del` |
| `history_delta` | `history_del` |
| `favclass_delSelected` | `favclass_del` |
| `follow_addAnimatedValuesListen` | `follow_add` |

**必须用解析出的字符串边界，不能靠 grep。**
