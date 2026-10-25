# 接口签名（官方 App 1.2.4 起）

> 2026-10-25。官方 App **1.2.4** 给接口加了签名校验，本项目全部接口从「匿名可调」变成
> 「必须先握手换 token，再给每个请求签名」。协议从 1.2.4 的 Hermes bundle 还原
> （`handshake` / `ensureToken` / `signHeaders` 三个函数），实现见 `data/net/ApiSigner.kt`。
>
> ✅ **同日真机验证通过**：安装 debug 包后首页正常加载（握手 + 签名均生效）。

## 现象

未签名请求仍是 HTTP 200，但 body 变成：

```json
{"code": 403, "msg": "簽名校驗失敗"}
```

首页、分类、排行、搜索、详情、阅读器全部打不开。**不是网络问题，也不是限速**——
`429` 是另一条路（见 `rate-limit-alignment.md`）。

## 协议

### 1. 握手

```
POST {origin}/?ctl=api&act=handshake
Content-Type: application/x-www-form-urlencoded

device=<deviceId>&ts=<秒>&nonce=<10位36进制随机>&sign=<HMAC>
```

```
sign = HMAC-SHA256("wnacg_b7e2f9a1c83d6045e9f2a7c4b8d13e60",
                   device + "|" + ts + "|" + nonce)
```

⚠️ 签名里的 `device` 是**原始值**，body 里的才 `encodeURIComponent`。
`ts` 是**秒**（`floor(Date.now()/1000)`）。固定密钥来自官方包里的字符串常量
（`wnacg_b7e2…3e60`，`api.md` 早先只记为「疑似密钥」）。

响应：

```json
{"code": 0, "data": { "token": "…", "session_key": "…", "expires": 7200 }}
```

`expires` 单位是秒，缺省 7200；token **只在内存里**，官方也不持久化。

### 2. 每个请求的头

```
X-Token: <token>
X-Ts:    <秒>
X-Sign:  HMAC-SHA256(session_key, act + "|" + ts + "|" + token)
```

⚠️ **只签 `act`，不签参数、不签完整 URL。** 所以 `detail&aid=1` 和 `detail&aid=2`
的签名完全一样（同一秒内）。服务端的校验口径就是按 act 下发。

### 3. 设备号

持久化在 `api_device_id_v1`（沿用官方 key），形如：

```
d + Date.now().toString(36) + Math.random().toString(36).slice(2, 12)
```

**必须落盘**：每次冷启动换一个的话，服务端看到的是一台新设备。

### 4. 生命周期

- 提前 **60 秒**刷新（同官方 `ensureToken`）。
- token 按**线路 origin** 缓存；官方换线路时也会 `resetToken()`，说明不跨线路通用。
- 握手失败时这一次请求照发（不带签名）—— 交给 403 暴露，而不是把异常抛给 UI。

## 实现

| 位置 | 职责 |
|---|---|
| `data/net/ApiSigner.kt` | 握手、token 缓存、签名头；`ApiSigningInterceptor` 按 URL 里的 `act` 加头 |
| `data/net/HttpClients.kt` | `api()` / `probe()` 挂签名拦截器；新增 `auth()` —— **握手专用、不挂拦截器** |
| `di/AppContainer.kt` | 接线；设备号懒加载并落盘 |
| `data/prefs/SettingsStore.kt` | `api_device_id_v1` 读写 |
| `data/net/LineManager.kt` | 测速前 `warmUp()`；`withLine` 遇 403 重签一次；探测遇 403 判为不可用 |

**为什么放在 OkHttp 拦截器里**：`WnacgService`（Retrofit，10 个 action）与
`LineManager` 里两处裸 OkHttp 的 `app_config` 是两条路，只有拦截器能一处盖全。
Repo 层手写 header 会漏掉探测那条路。

**为什么握手单独一个 client**：签名拦截器如果挂在握手自己身上，`headersFor` →
`token()` → `handshake()` 会无限递归。`auth()` 还刻意不挂 `ThrottleInterceptor`——
它一小时最多发一两次，不该去抢 API 那 4 个并发 permit。

**403 的重试**：`LineManager.withLine` 捕获 `ApiException(code=403)` → `invalidate(base)`
→ 原 block 再跑一次。**只重签，不换线路**——「失败自动换线」是 `line-selection-model.md`
明确删掉的请求放大器，不能借这次加回来。

**测速**：`probe()` 在 `System.nanoTime()` 之前先 `signer.warmUp(base)`。否则第一条
线路的 RTT 会把一次握手往返算进去，测速结果失真。

## 别踩回去

1. **别把签名改成覆盖完整 URL 或参数**。官方只签 act，改宽了服务端不认。
2. **`ts` 是秒**，不是毫秒。时钟偏差同样会导致 403。
3. **握手 body 的 `device` 是编码后的，HMAC 里的是原始值**，两者不能混。
4. **`auth` client 绝不能挂 `ApiSigningInterceptor`** —— 无限递归。
5. **`probeClient` 也必须挂签名**：`app_config` 同样要签。漏了的表现是「测速很快、
   但拿不到配置」，`LineManager` 现在把 body `403` 判为不可用，别再退回「只看 HTTP 状态」。
6. **token 只用内存**（官方同款）。持久化会引入「过期时间 vs 墙钟被改」的分支，
   而重新握手的成本只有一次请求。
7. **设备号必须落盘**，别每次冷启动重新生成。

## 验收清单

通过的样子：

- 冷启动进首页，`logcat -s ReqCount` 先出现一条 tag `auth` 的握手，随后才是 `api` 请求；
  2 小时内再进其他页面不再出现 `auth`。
- 首页 / 分类 / 排行 / 搜索 / 详情 / 阅读器正常加载。
- 设置 → 切换线路 → 重新探测：每条线路首次多一条 `auth`，之后正常报延迟；
  不应出现「所有线路都很快但拉不到内容」。
- 杀进程再启动：`auth` 再出现一次（token 不落盘），`api_device_id_v1` 不变。

失败的样子：

- 仍见 `code=403 簽名校驗失敗` → 先核对设备时间（秒级时间戳），再看 `X-Sign` 是否按
  `act|ts|token` 计算；若只有部分 action 失败，检查 act 是否带上了 `ctl=api` 之外的参数。
- 每翻一页都出现 `auth` → token 没缓存住（origin 不一致，如带默认端口 vs 不带）。
- 测速第一条线路明显偏慢、后面正常 → `warmUp` 被挪到计时之后了。
- 测速页面「全部很快」但首页打不开 → `probeClient` 没挂签名，或 403 被当成成功。
