# 官方 wnacg App 的限流设计（从 APK 提取）

> 全部结论来自 `office/wnacg.apk` → `assets/index.android.bundle`（Hermes HBC v98）。
> 每条都附**函数名 + 反编译行号 + 反汇编偏移**，可倒查。
> 复现方式见文末「附：如何复现」。

## 0. 结论速查

| 项 | 官方值 | 证据 |
|---|---|---|
| 阅读器图片并发 `img` | 默认 **3**，范围 **1–6** | `net_conc_v1` 存储 + `getImgConc` |
| 预读后续页 `pf` | 默认 **2**，范围 **0–6**（0 = 关闭） | 同上 + `getPfConc` |
| 下载并发 `dl` | 默认 **2**，范围 **1–3**。单位是**页**不是「本」 | `dl_conc_v1` 存储 + `getDlConc` + 下载设置页文案「排隊 · 同時 {n} 頁」 |
| 单页失败重试退避 | `min(30000, 2000 × 2^min(attempt-1, 4))` ms<br>= 2s, 4s, 8s, 16s, 30s, 30s… | `doPage`（Fn #22176） |
| 「大图稍候」提示阈值 | 已等待 **8 秒** 后切换文案 | Fn #14085 |
| API 线路切换 | 池内 **每线路各试一次**，无间隔，全失败才抛错 | `nextApi` + 调用点 |
| `Retry-After` / 限流响应头 | **完全没有读取** | 全 bundle 无命中 |
| 后台自动探测线路 | **没有**，仅用户手动触发 | `probeImg` / `probeImgLine` 无定时调用点 |

**一句话**：官方在图片侧非常保守——阅读时同时只开 **3 张**、预读 **2 张**，失败按 2/4/8/16/30 秒指数退避；并且**完全不解析服务端限流信号**，靠客户端自己踩刹车。

---

## 1. 并发控制

### 1.1 `net_conc_v1` 存的是一个 JSON，不是一个数字

这一点很容易搞错。存储键 `net_conc_v1` 里放的是：

```js
{"img": <图片并发>, "pf": <预读并发>}
```

常量定义（反编译 `office/work/wnacg.js` L797182 附近）：

```js
r7 = 'net_conc_v1';
r1 = 1;   _closure0_slot5 = r1;    // CONC_MIN = 1
r0 = 6;   _closure0_slot6 = r0;    // CONC_MAX = 6
r0 = 3;   _closure0_slot7 = r0;    // img 默认 3
r0 = 2;   _closure0_slot8 = r0;    // pf  默认 2
```

读取（`_fun14069`）：

```js
r5 = JSON.parse(stored || '{}');
if (parsed.img) { _closure0_slot7 = parsed.img; }                  // img = 存储值
if (typeof parsed.pf === 'bigint') { _closure0_slot8 = parsed.pf; } // pf = 存储值
```

写入（`setNetConc(a0, a1)`，L796818）：

```js
img = Math.max(CONC_MIN, Math.min(CONC_MAX, a0 | 0));   // 夹到 [1, 6]
pf  = Math.max(0,        Math.min(CONC_MAX, a1 | 0));   // 夹到 [0, 6]  ← 下限是 0
localStorage.setItem('net_conc_v1', JSON.stringify({img, pf}));
```

注意两点：
- `img` 下限是 `CONC_MIN = 1`，**不能关**；
- `pf` 下限是 **0**，**可以关**（UI 显示为「關閉」而不是「0 張」）。

`setNetConc` 写完之后还会**立刻排空预读队列**：`while (inflight < pf && queue.length) { … }`——
说明 `pf` 就是一个独立的预读并发闸门。

### 1.2 UI 上这两个值叫什么（反编译 L795140–L795260）

```
icon: 'layers-outline'        label: 同時載入      value: {n} 張      ← img
icon: 'cloud-download-outline' label: 預讀後續頁    value: {n} 張 / 關閉 ← pf
```

两者都是 `SegTabs`，选项来自 `CONC_MIN..CONC_MAX`（1..6）。

### 1.3 下载并发 `dl_conc_v1`

与 `net_conc_v1` 不同，这个是**纯数字字符串**存储（反编译 L671552 附近）：

```js
r7 = 'dl_conc_v1';
r0 = 1;  _closure0_slot28 = r0;   // DLCONC_MIN = 1
r0 = 3;  _closure0_slot29 = r0;   // DLCONC_MAX = 3
r0 = 2;  _closure0_slot30 = r0;   // 默认 2
```

读取走 `parseInt(v, 10)`，写入 `setDlConc` 夹到 `[1, 3]` 后 `String(v)` 存回。
UI 文案：「排隊 · 同時 {n} 頁」（下载设置页，L739443）。

> ⚠️ **单位是「页」不是「本」。** 上面那句 UI 文案是唯一的直接证据，而它很关键：
> 官方是「同时下 2 **页**」，不是「同时下 2 本」。本项目是「同时下 1 本、本内逐页串行」，
> 所以实际是 1 页并发 —— 见第 6 节「下载那三行的来由」。
> 至于不同作品之间是否共用这个门（比如 A 书 1 页 + B 书 1 页算不算「同时 2 页」），
> 从提取到的代码里看不出来。

### 1.4 阅读器订阅设置的变化有 120ms 防抖

Fn #14052 里，`getImgConc` / `getPfConc` / `getLqRead` / `getVolNav` 被包在一个
`setTimeout(…, 120)` 里（L794445 附近）。拖动滑杆不会每一格都触发重载。

---

## 2. 失败重试与退避

### 2.1 单页退避公式（核心）

`doPage`（**Fn #22176**）反汇编，偏移 `0x00000d16`–`0x00000d5f`：

```
d16: LoadFromEnvironment  r60, r1, 2      ; 取计数
d1a: LoadFromEnvironment  r61, r6, 1
d1e: AddN                 r61, r61, r5    ; +1
d22: StoreNPToEnvironment r6, 1, r61      ; 存回
d26: TryGetById           r63, r52, 26, 'Math'
d2c: GetByIdShort         r62, r63, 27, 'min'
d31: TryGetById           r65, r52, 26, 'Math'
d37: GetByIdShort         r64, r65, 28, 'pow'
d3c: TryGetById           r67, r52, 26, 'Math'
d42: GetByIdShort         r66, r67, 27, 'min'
d47: LoadFromEnvironment  r61, r6, 1
d4b: SubN                 r61, r61, r5    ; -1
d4f: Call3                r61, r66, r67, r61, r55   ; Math.min(attempt-1, 4)
d55: Call3                r61, r64, r65, r4,  r61   ; Math.pow(2, …)
d5b: Mul                  r61, r51, r61             ; 2000 * …
d5f: Call3                r61, r62, r63, r50, r61   ; Math.min(30000, …)
```

常量来源：`r51 = 2000`、`r50 = 30000`、`r55 = 4` 在函数序言一次性载入（偏移 `0x0000001d`–`0x0000002f`）。

`Math.pow` 的底数是寄存器 `r4`。**已核实**：整个 `doPage` 函数里对 `Reg8: 4` 的写入只有
一次 —— 偏移 `0x0000000a` 的 `LoadConstUInt8: Reg8 4, UInt8 2`，此后从未被覆盖。
所以底数确定为 **2**。

于是：

```js
delay = Math.min(30000, 2000 * Math.pow(2, Math.min(attempt - 1, 4)))
```

| 第几次重试 | 等待 |
|---|---|
| 1 | 2 s |
| 2 | 4 s |
| 3 | 8 s |
| 4 | 16 s |
| 5 | 30 s（32 s 被截断） |
| 6+ | 30 s |

调度用 `{attempt, until}` 记录在按页索引的 Map 里，`until = Date.now() + delay`；
倒计时用 `Math.ceil(until - Date.now()) / 1000` 换算成秒。
等待本身由 `sleepCancellable` 实现（可被取消）。

**没有找到尝试次数上限**——退避到 30 s 之后会一直以 30 s 间隔重试，直到成功或被取消。

### 2.2 「大图稍候」的 8 秒阈值

Fn #14085（L805748 附近）：

```js
r1 = 8;
if (!(!(r23 >= r1))) { … }          // r23 = 已等待秒数
case 1687: r30 = '圖片較大請稍候';                  // < 8s
case 1698: r32 = '已等待 {s} 秒,較大圖片需要更久';   // >= 8s
```

### 2.3 重试中的文案（说明状态机确实存在）

```
第 {n} 頁連線失敗,{s} 秒後重試(第 {attempt} 次)
第 {n} 頁重試中(第 {attempt} 次)…
,另 {m} 頁等待中
切換線路重試中({n})
```

---

## 3. 线路切换

### 3.1 API 线路池：轮询一遍就放弃

`nextApi()`（L599594，模块 `_fun12053`）：

```js
if (idx < pool.length - 1) { idx++; return true; }   // 还有下一条
idx = 0; return false;                               // 绕回，说明已试完
```

调用点（Fn #20696，L635062 附近）：

```js
if (attemptIdx < apiPoolSize() - 1) {
    nextApi();        // 换下一条线路
    resetToken();     // 重置签名 token
    attemptIdx++;
    // → 重试
} else {
    throw lastError;  // 全试过，抛错
}
```

即：**每条线路各试一次，顺序轮询，两条之间没有 sleep**。
没有找到「失败后等待再换线路」的逻辑——等待只发生在**页面下载**层（2.1 的退避），
不在 API 层。

### 3.2 图片线路池

`getImgPool` / `getImgBase` / `getImgPool` 与 API 池是**两套独立**的索引
（`_closure0_slot9` = API 索引，`_closure0_slot10` = 图片索引），但 `nextImg()` 的
轮询语义与 `nextApi()` 完全一致。

### 3.3 没有后台自动探测

`probeImg`（L733294）、`probeImgLine`（L817157）、`LineCheck`（L750486）在整个 bundle 里
**只有定义、没有周期性调用点**；调用链来自线路检测页的用户操作。
全 bundle 也没有 app 层的定时探测（`setInterval` 的命中全部是 RN / polyfill 内部实现）。

这一点值得强调：**官方不做后台测速**，所以不存在「静默的持续请求」。
真正的请求量全部来自阅读时的图片加载。

---

## 4. 官方自己写给用户的限流建议

阅读器设置页原文（L795550，繁体原文）：

> 網絡差時不要調太高 —— 連接數越多越互相搶帶寬，反而每張都下不完。
> 卡頓或經常載入失敗時請往下調。

另一处（L795550 之外的 i18n 文案）：

> 自動測試各線路的連通性、延遲與速率；點擊某條線路可手動切換，切換後長期生效

也就是说：**并发越高越容易失败**，这是官方明确写在 UI 里的因果，不是推测。

---

## 5. 边界：APK 证明不了什么

必须说清楚，避免又一次「拿客户端设计当服务端规则」：

- **服务端的真实阈值（多少请求 / 多少秒触发封禁）不在 APK 里。** APK 只能给出客户端
  自己的节奏。
- 官方**完全不读** `Retry-After` 或任何限流响应头（全 bundle 无命中）。
  所以「服务端如何告知客户端被限流」这件事，从这个 APK 里**看不出来**。
- 本项目此前记录的 `RATE_LIMITED_CODE = 429` 是**本项目的实现**，不是从这里提取的；
  本次也没有在官方代码里找到对 `429` 的判断。

---

## 6. 与本项目的差异（已对齐）

提取完成后已按上表逐条对齐，见 [`changes/rate-limit-alignment.md`](./changes/rate-limit-alignment.md)。

| 项 | 本项目 | 官方 | 状态 |
|---|---|---|---|
| API | 200 ms 间隔 / 4 并发 | 无并发限制；失败轮询线路池一遍 | 更保守，保留 |
| 图片并发 | **3** | **3**（值域 1–6） | ✅ 已对齐 |
| 图片同域间隔 | 无 | 无（靠逐页退避） | ✅ 一致 |
| 图片缓存 key | 去域名 + 去 query | 去域名 + 去 query | ✅ 已对齐 |
| 页面失败退避 | 公式同官方，但**只用得到前 3 档**（见下） | 2/4/8/16/30 s | 公式已对齐，档位少两档 |
| 失败后换图片域名 | **不换**（`nextImg()` 无调用点） | **不换** | ✅ 已对齐 |
| 等待提示（8 秒切文案） | 有 | 有 | ✅ 已对齐 |
| **下载并发** | **1 页**（同时只下 1 本，本内逐页串行） | **2 页**（`dl_conc_v1` 默认 2） | ❌ **保守一半** |
| **下载同域间隔** | **200 ms**（沿用 API 那套，**不是提取值**） | 无证据 | ❌ **自加** |
| **下载单页尝试上限** | **4 次** | **无上限** | ❌ **刻意偏离** |
| 下载前查缓存 | 查 Coil 磁盘缓存 | `getCachePathAsync` | ✅ 已对齐 |
| 预读 | 前后各 1 页（共 2） | 往后 2 页 | 总量一致，方向不同 |
| 429 / 冷却 | 仅 `LineManager.probe` 里识别，无状态 | 不识别 | ✅ 一致 |

**改动前**最大的差异是图片侧：本项目是 4 并发、**零间隔、零退避**，
而真正致命的不是并发数，是**缓存 key 每 6 小时全量失效**与**两条无节制的域名回退链**。

### 下载那三行的来由

2026-09-18 复核过一次，结论是**不动代码、只把文档改成实话** —— 三条都有理由：

1. **并发 1 页不是「少配了」。** `dl_conc_v1` 的单位是**页**（官方下载设置页的文案是
   「排隊 · 同時 {n} 頁」），所以官方是「同时下 2 页」；本项目的模型是「同时下 1 本」，
   而 `DownloadWorker` 的页循环是 `while` 串行，一本内一次只发一页。
   合起来就是**实际 1 页并发**。
   ⚠️ 「同时 1 本」是**产品语义**（队列就该一条一条过，`DownloadScheduler.MAX_CONCURRENT = 1`），
   不是照着官方配的，见 [`changes/download-queue-redesign.md`](./changes/download-queue-redesign.md)。

2. **那 200 ms 从来不是提取来的。** 上表 API 那行已经写明它是本项目的保守选择（「保留」），
   下载沿用了同一个 `ThrottleInterceptor`。所以严格说它属于「自造机制」，
   只是方向偏保守、不至于触发风控。真要对齐官方就得给 download client 传 `0L`。

3. **单页 4 次上限是有意的，且知道代价。** 官方退到 30 s 之后会一直重试；
   本项目的理由是「签名过期时原地重试永远不会成功，不如把状态及时落到 FAILED 交给用户」
   （`DownloadRepo.MAX_PAGE_ATTEMPTS` 的注释）。
   次生效果是：`for (attempt in 0 until 4)` 里只有 `attempt > 0` 才 `delay`，
   所以实际等待是 **2/4/8 s**，**16 s 和 30 s 那两档永远到不了** ——
   上面那行「公式已对齐，档位少两档」说的就是这个。
   阅读器侧 `ReaderPageImage.MAX_ATTEMPTS` 也是 4，同样只用到前三档。

> 2026-09-18 之前这里写的是「| 下载 | 200 ms / 2 并发 | 2 并发（1–3）| ✅ 一致 |」——
> 那个判定只对了并发**数字**，漏了上面三条，会让人以为下载侧已经和官方一致了。

> 对齐前的对比与推理过程保留在 git 历史里；当前值以本节为准。

---

## 7. 边界：APK 不能给出的东西

- **服务端真正的阈值**（多少请求 / 多少秒触发封禁）**不在 APK 里**。
  上面的每一条都只是客户端自己的节奏。
- 官方**完全不读** `Retry-After` 或任何限流响应头，所以「服务端如何告知客户端被限流」
  从这个 APK 里看不出来。
- 本项目 `RATE_LIMITED_CODE = 429` 来自**本项目自己的实测**（服务端恒返回 HTTP 200、
  错误写在 body 的 `code` 里），不是从 APK 提取的；官方代码里没有对 `429` 的判断。

---

## 附：如何复现

产物目录 `office/work/` 已被 `.gitignore` 忽略。以下行号对应本次生成的
`office/work/wnacg.js` / `office/work/wnacg.hasm`。

```bash
S="C:/Users/宫城楠木/AppData/Local/Programs/Python/Python312/Scripts"
B=office/work/apk/assets/index.android.bundle
"$S/hbc-disassembler.exe" "$B" office/work/wnacg.hasm   # 57 MB
"$S/hbc-decompiler.exe"   "$B" office/work/wnacg.js     # 33 MB
```

需要 `hermes-dec >= 0.1.7`（0.1.3 起支持 HBC 97–99 反汇编，0.1.5 起支持 v98 反编译）。

定位技巧：
- 反编译输出里搜 `// Original name: <函数名>` 直接跳到函数；
- 反汇编输出里搜 `=> [Function #<编号> "<函数名>"`，按编号定位更快；
- **i18n 的 key 是繁体中文**，搜「排隊」「秒後重試」「同時載入」比搜英文有效。

判定某个函数是不是 app 自己的逻辑时**务必看归属**：本次过程中
`coolDownAsync` 就是 `expo-web-browser` 的 API、`Throttled` 是 React Native 内部字符串，
两个都是在字符串表里出现、但和限流无关的假线索。
