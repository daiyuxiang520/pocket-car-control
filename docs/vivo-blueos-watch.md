# vivo / iQOO 蓝河手表（BlueOS）蓝牙直连适配

本分支为搭载**蓝河操作系统（BlueOS）**的手表（如 vivo WATCH 3、vivo WATCH GT / GT 2 系列、vivo WATCH 5、vivo WATCH 6 及同系统 iQOO WATCH 系列）新增原生 BLE GATT 直连支持：

- **零厂商鉴权、不挑手机品牌**：不依赖 vivo 开放平台企业密钥（`appid` / `encryStr`）与官方 `interconnect` 桥接，运行时也不依赖 `vivo 运动健康` 或安装器后台；任意 Android 9+ 手机安装配套「口袋车控」APK 即可与已配对的蓝河手表直连。
- **完整复用既有车控与安全门禁**：走标准 `BandMessage` v1 协议（默认 20 字节 ATT 分片 + CRC-16 校验），支持全部 4 个内置品牌与 9 个在线品牌包、四槽车况与车控方向识别、手表端全屏二次确认（及手机弹窗确认联动）、取消令牌回收、手动刷新与离线车况缓存。
- **短会话防卡顿与零额外待机耗电**：未绑定蓝河手表时手机端 `BlueOsWatchLink` 完全休眠；手表退出页面时主动发送 `0xBF`（`BYE`）通知手机立即释放 `BluetoothGatt`，避免长时间持有空闲 GATT 连接引起 BlueOS 固件卡顿。

## 1. 构建手机 APK 与手表 RPK

1. **构建手机 APK**：
   - 在本地运行 `.\scripts\prepare.ps1`，随后在 `android` 目录执行：
     ```powershell
     .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
     ```
   - 或直接使用本分支 GitHub Actions `Build and test` 工作流产出的 `pocket-car-control-phone-apk`。
2. **构建蓝河手表 RPK**：
   - 在 Windows / macOS 安装官方免费的 [BlueOS Studio](https://blueos.vivo.com/develop)，在仓库根目录执行：
     ```powershell
     .\scripts\build-vivo-watch.ps1
     ```
   - 圆表（如 vivo WATCH 3 / 5 / 6）与方表（如 vivo WATCH GT / iQOO WATCH GT）均自适应 `466px` 基准布局；若目标机型侧载器要求细分设备包，可加 `-DeviceType watch-round` 或 `-DeviceType watch-square`。输出位于 `artifacts\vivo\wrist-car-control-vivo-0.1.0.rpk`。

## 2. 车友安装与真机联调步骤

1. **无线侧载手表 RPK**：
   - 将手表与安卓手机正常蓝牙配对。
   - 在安卓手机使用社区免费工具 **OrbitV** 连接手表蓝牙，选择 `wrist-car-control-vivo-0.1.0.rpk` 无线推送安装到手表（安装完成后即可关闭或强行停止 OrbitV，运行期无需保留）。
2. **手机端绑定并连接**：
   - 安装本分支手机端「口袋车控」APK，确认首页已绑定官方车控桌面小组件且能正常读出车况。
   - **先在手表应用列表打开「腕上车控」并保持亮屏**（首次打开时在手表系统弹窗允许蓝牙权限）。
   - 在手机端「口袋车控」滑到「穿戴设备」卡片 → 点击 **「蓝河手表直连（vivo / iQOO）」** → 选择带 `★` 标记的已配对手表（若穿戴通信尚未启动会自动引导启动）。
3. **验证清单**：
   - 核对手表顶部状态胶囊变为 `已连接`，显示车名、续航、油电进度条、车辆状态及最多 4 个车控按钮。
   - 点击手表卡片「刷新」，确认更新时间与手机端官方组件同步。
   - 开启手机端「允许车控」后，测试点击车控按钮弹出全屏二次确认页，分别验证「取消」和「确认执行」回执。
   - 按手表物理键退出「腕上车控」，确认手机端状态变为「蓝河手表已退出应用」并自动释放 GATT 连接；重新抬腕打开手表「腕上车控」，测试低功耗广播自动重连或手机菜单「立即重连手表」。

## 3. 常见排障：提示「未发现蓝河车控服务」

Android 系统会按**已配对蓝牙设备**持久化缓存 GATT 服务目录。如果在手表尚未安装或未打开「腕上车控」时手机先做过一次 BLE 服务发现，部分 ROM 可能缓存不含 `c7a45200-6b3e-4d91-a812-5f0e9c3d4b10` 的旧服务表（仅开关蓝牙不会清除该缓存）：

1. 先确保手表已打开「腕上车控」停留在前台，再在手机点击「蓝河手表 → 立即重连手表」。
2. 若仍提示未发现服务，在手机系统蓝牙设置（或 vivo 运动健康）中对该手表**取消配对并重新配对一次**，保持手表「腕上车控」处于打开状态再连即可刷新服务缓存。

## 4. 自动化回归验证

- **手表端协议、GATT 状态机、车控控制器与蓝河运行时禁用全局守卫**：
  ```bash
  cd vivo/watch && node --test test/*.test.mjs
  ```
- **手机端跨语言字节向量对照与穿戴状态融合单测**：
  ```powershell
  cd android && .\gradlew.bat :app:testDebugUnitTest --tests "com.otrong.carcontrol.phone.BlueOs*"
  ```
