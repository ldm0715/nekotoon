# 获取 Expo 热更新（OTA）代码

> 2026-12-06。官方 1.2.5 APK 内置 bundle 里没有「AI 上色」，但它存在于
> 2026-12-04 的 OTA 更新里。记录一次完整的获取 + 反编译流程，省得下次重查。

## 为什么不能直接 adb 拿

- Expo Updates 把 OTA 放在 App 私有目录：
  `/data/user/0/<包名>/files/.expo-internal/<launchAsset.key>`。
- Android 12+ 对 `targetSdk >= 31` 的应用，`adb backup` **主动排除应用数据**，
  除非包是 `debuggable`。绅士漫画 `targetSdk=36`，`adb backup` / `bu` 只会得到
  47~549 字节的空包（空 tar）。
- `run-as` 对 release 包无效；FileProvider 全部 `exported=false`。
- 结论：**非 root 不在设备上取**，改从 OTA 服务器取。

## 已知参数

从 APK 的 `app.config` / `assets/app.manifest` 和 OTA manifest 读取：

```
updateUrl        = https://ota.wnapp.date/
channel          = production
runtimeVersion   = 1.2.5          (policy = appVersion)
sdkVersion       = 57.0.0
package          = com.wnacg.app
```

## 第一步：拉 manifest

Expo Updates 协议（v1）：

```bash
curl -sS --proxy http://127.0.0.1:7890 -m 30 -D ota_headers.txt \
  -H 'expo-platform: android' \
  -H 'expo-runtime-version: 1.2.5' \
  -H 'expo-channel-name: production' \
  -H 'expo-protocol-version: 1' \
  -H 'expo-sfv-version: 0' \
  -H 'accept: application/expo+json, application/json' \
  -A 'okhttp/4.12.0' \
  https://ota.wnapp.date/ -o ota_manifest.bin
```

要点：

- `expo-platform` / `expo-runtime-version` / `expo-channel-name` 必填；channel 来自
  `app.config` 的 `updates.requestHeaders["expo-channel-name"]`。
- 2026-12 的服务器接受 `expo-protocol-version: 1`；若返回 406，再试 `0`。
- 响应是 `multipart/mixed`，不是纯 JSON。manifest 在
  `Content-Disposition: form-data; name="manifest"` 那一段。

解析：

```bash
python - <<'PY'
import re, json
raw = open('ota_manifest.bin', 'rb').read()
m = re.search(rb'name="manifest"\r\ncontent-type: application/json; charset=utf-8\r\n\r\n(\{.*?\})\r\n--', raw, re.S)
data = json.loads(m.group(1))
json.dump(data, open('ota_manifest.json', 'w'), ensure_ascii=False, indent=2)
print(data['id'], data['createdAt'], data['runtimeVersion'])
print(data['launchAsset'])
PY
```

manifest 关键字段：

```jsonc
{
  "id": "b0040eba-dfa1-48ab-95f4-cd068b7c85d9",
  "createdAt": "2026-12-04T17:14:57.640Z",
  "runtimeVersion": "1.2.5",
  "launchAsset": {
    "hash": "x-31csheno75T4y1z8j-pAr5XKRgwvcFChpoUDci8Ic",
    "key": "623ee72759c48ba878bf1aa4221d8f70",
    "contentType": "application/javascript",
    "fileExtension": ".bundle",
    "url": "https://ota.wnapp.date/assets/623ee72759c48ba878bf1aa4221d8f70"
  },
  "assets": [ /* 49 个字体 / 图片，省略 */ ]
}
```

- `launchAsset.key` 就是 bundle 的 MD5，也是设备上的文件名。
- `assets[]` 是字体 / 图片，不用下（除非要完整还原资源）。

## 第二步：下载 bundle

```bash
URL=$(python -c "import json; print(json.load(open('ota_manifest.json'))['launchAsset']['url'])")
curl -sS --proxy http://127.0.0.1:7890 -m 120 -A 'okhttp/4.12.0' \
  "$URL" -o ota_bundle.bundle
md5sum ota_bundle.bundle   # 应等于 launchAsset.key
xxd -l 8 ota_bundle.bundle # c61fbc03 = Hermes HBC
```

- 文件没有扩展名要求，叫 `.bundle` 即可。
- 头 4 字节 `c6 1f bc 03` = Hermes 字节码；纯 JS 则是 `var` / `!function` 开头。
- 如果 `expo-expect-signature` / 代码签名开启，manifest 会多一个签名头；
  只做静态分析时不影响下载。

## 第三步：反编译

```bash
S="C:/Users/宫城楠木/AppData/Local/Programs/Python/Python312/Scripts"
"$S/hbc-decompiler.exe" ota_bundle.bundle ota_bundle.js
```

- `hermes-dec` **0.1.7** 可直接解 v98/v99；只有一条 `not formally supported` warning。
- 反编译后搜 `// Original name:` 定位函数；中文功能名直接搜字符串（如「上色」）。
- 本次 OTA 里 AI 上色的入口函数：
  `rMcolorStatus` / `rMcolorRequest` / `rMcolorResult` / `rMcolorExchange` /
  `rAiCenterSummary` / `rAiMyTasks` / `rAiHall` / `rAiCrowd` / `rAiCrowdContrib` /
  `rAiHallWatch` / `rAiBatchStatus`。

## 注意事项

1. **OTA 服务器和内容 API 是两套域名**：OTA 是 `ota.wnapp.date`，内容接口是
   `api.wnacgapp*.date` / `wnapi*.cfd`。取 OTA 不会碰内容接口，但仍是同一运营方，
   会看到 IP；敏感时走代理（本机 `127.0.0.1:7890`）。
2. **只取 manifest + launchAsset**，不要再顺手请求 `assets[]` 或内容接口。
3. **runtimeVersion 必须匹配**：1.2.5 的 OTA 只能被 runtime 1.2.5 的客户端接受；
   换 APK 版本后要重新看 `app.config`。
4. **OTA 可能比 APK 新**：先看 manifest 的 `createdAt`。本次 1.2.5 APK 内置包
   （2026-12-06 解包）不含 AI 上色，2026-12-04 的 OTA 才含。
5. **设备上的 OTA 路径**（有 root 时）：
   `/data/user/0/com.wnacg.app/files/.expo-internal/<launchAsset.key>`；
   `databases/` 下的 Expo Updates DB 负责把 update id 映射到 launch asset。
6. Android 12+ 的 `adb backup` / `bu` 对 `targetSdk >= 31` 的生产包只会产出空 tar，
   不要再在这条路上浪费时间；本项目自己的 `com.nekotoon.app` 做对照也是空包。

## 参考

- [Expo Updates v1 协议](https://docs.expo.dev/technical-specs/expo-updates-1/)
- [Expo DatabaseLauncher](https://github.com/expo/expo/blob/main/packages/expo-updates/android/src/main/java/expo/modules/updates/launcher/DatabaseLauncher.kt)
- [Expo examples：`.expo-internal`](https://cdn.jsdelivr.net/npm/expo-updates@58.0.18/guides/examples.md)
- [OWASP MASTG：adb backup 在 Android 12+ 的限制](https://mas.owasp.org/MASTG/techniques/android/MASTG-TECH-0128/)
- [Android 12–16 adb backup 说明](https://rottenwifi.com/create-and-restore-app-data-backup-via-adb-commands-android-12-16-guide/)
