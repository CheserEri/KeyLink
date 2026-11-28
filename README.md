# KeyLink

把一台 Android 手机变成**蓝牙键盘 + 触控板**，用它直接控制另一台设备（平板 / 电脑 / 手机）。

不装驱动、不需要 Win/Mac 端软件、不走局域网中转——手机自己就是标准 HID 设备，配对后系统和物理键盘鼠标一视同仁。

```
手机（KeyLink）──蓝牙 HID──▶ 平板 / 电脑 / 手机
                 键盘 + 鼠标两个通道
```

## 功能

- **87 键全屏键盘**：磨砂玻璃视觉、明暗主题、按键气泡反馈、长按连发
- **触控板模式**：一键切换，拖动移动指针、双指滚动、轻点左键、独立左右键条
- **复合 HID 设备**：同一台手机同时被识别成键盘和鼠标（Report ID 1 = 键盘，2 = 鼠标）
- **实时直发**：每次按键独立发送，不做整段文本缓冲
- **组合键**：Shift / Ctrl / Alt / Win 按住后接下键，或单独点按（550ms 判定窗口）
- **连接管理**：首页可允许被发现、跳转系统蓝牙、一键连接已配对设备、断开
- **断线重连**：记住上次连接的设备，服务重启后自动重连

## 使用

1. 手机打开 KeyLink，首页点「允许被发现」
2. 在**被控设备**的蓝牙设置里配对这台手机（首次配对会交换 HID 描述符）
3. 回到 KeyLink 首页，点「蓝牙键盘」卡片里那台设备
4. 状态显示「已连接 XXX」后，点「进入键盘」开始输入
5. 点右上角触控板按钮切到触控板模式：拖动移指针、双指滚动、轻点左键

> 首次使用如果对方只认出键盘、没有鼠标，或键位异常：在被控设备上删除这台手机的配对记录，重新配对一次。HID 描述符是在配对时交换的，旧配对里没有新描述。

## 兼容性

| 系统 | 键盘 | 鼠标 | 备注 |
| --- | --- | --- | --- |
| Android | ✅ | ✅ | 已验证 Xiaomi Pad 5 Pro 12.4 |
| Windows | ✅ | ✅ | 需重新配对后才能识别鼠标 |
| iPadOS / macOS | 理论支持 | 理论支持 | 未实测 |

- 需要 **Android 9（API 28）** 及以上，且系统支持 `BluetoothHidDevice`（绝大多数带蓝牙的设备都支持）
- Android 12 及以上首次启动需要授予「附近的设备」权限（`BLUETOOTH_CONNECT` / `BLUETOOTH_ADVERTISE`），拒绝会无法注册键盘
- 中文输入不经过手机：HID 只输入英文字符，中文由被控设备自己的输入法选词
- 滚轮按 1 = 一档发送（Android / iPadOS 语义）；部分 Windows 应用可能需要更大步进

## 构建

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

- AGP 8.5.2 / Gradle 8.7 / JDK 17
- compileSdk 34，minSdk 28，targetSdk 30
- 发布包暂用调试签名（`signingConfigs.debug`），便于覆盖安装

## 代码结构

```
app/src/main/java/com/keylink/
  MainActivity.java     首页：状态、进入键盘、蓝牙连接面板
  KeyboardActivity.java 键盘页容器（WebView + 边缘到边缘适配）
  HidService.java       前台服务：注册 HID、连接/重连、按键与鼠标报文
  Keys.java             字符 → HID usage/mods 映射
  HidKeys.java          按键 id → HID usage 映射
  HidUi.java            蓝牙连接面板（首页内嵌 + 键盘页弹窗共用）
  Ui.java               日志统一出口
app/src/main/assets/
  keyboard.html         87 键键盘 + 触控板（磨砂玻璃 UI，含全部交互）
```

## 已知限制

- HID 注册同一时刻只能被一个 App 持有，装了多个同类应用时注意冲突
- 蓝牙空闲后会进入省电模式，键盘页通过每 1.2 秒一条空报文保活，避免首次操作有唤醒延迟
- 仅支持相对坐标指针，暂不支持绝对坐标（点哪指哪）
