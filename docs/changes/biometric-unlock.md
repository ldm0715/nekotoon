# 生物识别解锁（人脸接入）

## 背景

启动密码原来只有「指纹解锁」一个开关（`app-lock.md`）。这次接人脸，顺带把这一块
按实际情况重排：

- 设置页那一行从「指纹解锁」改成**「生物识别解锁」**，仍然只是一个开关
- 小字按设备**实际有的硬件**写：有指纹写指纹，只有人脸写人脸
- 设置页从**两组**变**三组**：总开关 / 主凭据（数字 · 手势）/ 生物识别
- 设备不支持时那一行**置灰并写明原因**（原来是不支持的设备上整行不出现）

⛔ **没有**做成「指纹解锁 / 人脸解锁」两个互斥开关。原因见下。

## ★ Android 没有「只用人脸」或「只用指纹」的 API

`BiometricPrompt` 只接受**安全等级**（`BIOMETRIC_STRONG` / `BIOMETRIC_WEAK` /
`DEVICE_CREDENTIAL`）与 `DEVICE_CREDENTIAL` 的组合，**没有任何模态开关**
（[安卓文档](https://developer.android.google.cn/identity/sign-in/biometric-auth)、
[OWASP MASTG](https://mas.owasp.org/MASTG/knowledge/android/MASVS-AUTH/MASTG-KNOW-0001/)）。
系统弹窗会列出设备上**所有已录入**的生物识别，同时录了指纹与人脸时用户还能在弹窗里自己换。
第三方库（`local_auth` / `capacitor-native-biometric` 之类）里那种 `BiometryType.faceId`
都是**提示不是过滤**，别信。

所以「二选一」只能是**应用层的称呼**。落点：

- **称呼（`BiometricKind`）由硬件特征推**：`PackageManager.FEATURE_FINGERPRINT` /
  `FEATURE_FACE`，**指纹优先**（两种都有的机器占绝大多数，按指纹说；
  只有人脸硬件的平板 / 折叠屏才说人脸；都认不出（虹膜等）回落成中性的「生物识别」）
- 它同时决定锁屏标题（`验证人脸以进入`）、分段控件标签与图标、弹窗副标题、设置页小字
- ⚠️ `FEATURE_FACE` 是 **API 29** 的常量，但它是 `static final String`、**编译期内联** ——
  minSdk 26 上用不着版本判断。**验过**：字节码里只有字符串字面量，没有字段引用

## ★ ColorOS：录了人脸，应用侧仍然拿不到（真机实测）

**这是本次最有价值的一条，别再查一遍。**

OPPO / OnePlus / realme 的 face HAL 向 system_server 上报的强度是 **4095**，
而 Android 的生物识别档位是 Class 1 = 4095 / Class 2 = 255 / Class 3 = 15。
第三方应用请求 `BIOMETRIC_WEAK`(255) 时强度判不过，**人脸被整个排除**，
`canAuthenticate` 落到 `BIOMETRIC_ERROR_NO_HARDWARE`(12)。

- **设备明明有人脸、系统自己的锁屏也能用**，只有第三方应用拿不到
- 绕过只能靠 root + LSPosed 在 `system_server` 里改 `Utils.isAtLeastStrength` /
  `PreAuthInfo.getStatusForBiometricAuthenticator`（社区模块 `FaceBiometricFix`）
- **应用层没有任何绕法**：`BiometricPrompt.authenticate()` 走同一套传感器判定，
  强制调用一样失败；`canAuthenticate` 换成 `BIOMETRIC_STRONG` 也一样

2026-10-16 在 OPD2101（OPPO Pad 2 / Android 14 / ColorOS 14）上实测：

```
adb shell dumpsys biometric   → oemStrength: 4095, modality 8    ← 就是它
adb shell dumpsys face        → prints: [{"id":0,"count":1}]      ← HAL 里确实录了 1 条
adb shell settings get secure key_face_templates_enrolled → 1
应用侧 canAuthenticate        → 12 (BIOMETRIC_ERROR_NO_HARDWARE)
```

**落地的影响是文案**：`NO_HARDWARE` 那句**不能写成「此设备没有生物识别硬件」** ——
用户刚录完人脸，这句话直接把他堵死。改成中性的「系统没有可用的生物识别」，
两种情形（真没硬件 / 有但不对应用开放）都成立。

## 别的几条

### 不可用的原因**不能揉成一句话**

`isAvailable()` 原来只返回布尔，四种原因（没硬件 / 没录入 / 硬件忙 / 拿不到宿主）
共用一句「此设备不支持生物识别」。新增 `BiometricUnlock.availability()` 返回
**原样返回码**，由 `biometricUnavailableText(code)` 分档成文案：

| 返回码 | 文案 |
|---|---|
| `BIOMETRIC_NO_HOST`（自定义 −100，宿主不是 `FragmentActivity`） | 此设备无法使用生物识别 |
| `NO_HARDWARE` (12) | 系统没有可用的生物识别 |
| `HW_UNAVAILABLE` (1) | 生物识别硬件暂时不可用 |
| `NONE_ENROLLED` (11) | 系统里还没有录入生物识别 |
| `SECURITY_UPDATE_REQUIRED` (15) | 需要先安装系统安全更新 |

这条正是 ColorOS 那个坑**第一次没被认出来**的原因 —— 一句含糊话把
「设备有人脸但平台不给」和「设备真没有」混成了一件。

### 设置页那一行**总是显示**，不支持时置灰

原来不支持时**整行不出现**，用户只会觉得"我这台机器好像少了点什么"。
现在恒显示，三种副标题按优先级：不可用 > 没设主凭据 > 可用（写称呼）。
⚠️ 顺序不能反：不可用时写「先设置数字密码或手势密码」是误导，设了也没用。

`checked` 取 `biometricEnabled && biometricAvailable` —— 不可用时**不显示成开着**：
锁屏那边已经回落成主凭据（`canUseBiometric`），显示成开着会与行为不符。

### 这一处的 `availability()` **不记忆化**

锁屏那边用 `remember` 是因为它决定 `mode`，跟着抖动会**反复弹窗**；
设置页这边**要能跟着系统设置里新录的指纹 / 人脸刷新** ——
用户很可能正是看到「不可用」才去录的，记死了得退出本页再进来才会变。

### 存储层**零改动**

仍然是原来那个 `biometric` 布尔键，没有新增 DataStore 键、没有迁移，
老用户的开关状态原样保留。人脸接入没有带来任何持久化状态。

## 别踩回去

1. **不要做「指纹 / 人脸」两个开关。** 系统层锁不住模态，两个开关只是两个
   骗人的界面元素（见上）。
2. **不要把 `NO_HARDWARE` 写成「此设备没有生物识别硬件」** —— ColorOS 上它是常态，
   而设备明明有人脸。
3. **不要在 ColorOS 上报障时重新查一遍** —— 先 `adb shell dumpsys biometric` 看
   `oemStrength` 是不是 4095，是就到此为止。
4. **不要试图"强制调用"绕过**：`authenticate()` 与 `canAuthenticate()` 走同一套判定。
5. **`BiometricKind` 只决定称呼与图标，别让它去决定"用哪种验证"** —— 它没有任何这个能力。
6. **设置页那一行的置灰不要改回"整行隐藏"**。

## 验收清单

**通过的样子：**

1. 有指纹的手机：设置 →「启动密码」→ 第三组「生物识别解锁」，小字写
   「使用设备录入的指纹」；锁屏标题「验证指纹以进入」、分段标签「指纹」、
   重试圆盘是 `Fingerprint` 图标。
2. OPPO / 一加 / realme 的人脸平板：小字写「系统没有可用的生物识别」，
   开关置灰点不动 —— **这是预期，不是 bug**（见上）。
3. 真无生物识别的设备：小字写「系统没有可用的生物识别」，置灰。
4. 没设主凭据时：置灰 + 「先设置数字密码或手势密码」。
5. 关掉总开关：后两组整块置灰。
6. 设置页是**三组**，不是两组；生物识别自成一组、单独一张卡。
7. 设好主凭据后开生物识别 → 冷启动锁屏默认停在生物识别那一栏并自动弹窗。

**失败的样子：**

- 人脸设备上小字写「此设备没有生物识别硬件」→ 文案回退成了一句话，或者
  `availability()` 又被收成了布尔。
- 指纹手机上小字写「人脸」→ `BiometricKind` 的优先级被写反（必须指纹优先）。
- 设置页那一行在无生物识别的设备上整行消失 → 改回了"整行隐藏"。
- 开生物识别后锁屏标题还是「验证生物识别以进入」→ `kind` 没传进 `LockScreen`。
- 冷启动时锁屏先闪一下密码再切到生物识别 → 读的是实时 Flow 而不是快照
  （见 `app-lock.md`，这条是既有不变量）。
