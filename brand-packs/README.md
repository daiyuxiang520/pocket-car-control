# 理想汽车只读适配包试验

口袋车控在品牌选择器通过「导入适配包」加载签名文件。手机 APK 包含通用读取逻辑，理想的包名、组件类名和字段映射由 lixiang.brandpack 提供。试验包绑定理想汽车 App 8.28.3（7020）的签名和版本。官方 App 更新后，需要先校验布局，再签发较高版本的适配包。

## 试装

1. 在测试手机或模拟器上安装本分支构建的手机 APK，以及理想汽车官方 App 8.28.3。
2. 在口袋车控的品牌选择器导入 lixiang.brandpack，点击「添加理想汽车中号小组件」，在系统对话框授权。
3. 手机和穿戴显示官方卡片提供的只读车况。穿戴状态请求读取手机已收到的卡片内容，刷新提示引导用户到官方 App。当前品牌的控制列表为空。

## 验证记录

- Android 36.1 模拟器通过系统界面授权，系统 AppWidget 服务记录了口袋车控宿主和理想官方 SimpleWidgetProvider 的绑定。手机 APK 的编译产物 Manifest 只有通用 APPWIDGET_UPDATE 查询，没有理想包名或 QUERY_ALL_PACKAGES 权限。该结论适用于此次验证的系统与官方 App 版本。
- 手机 instrumentation 使用已绑定的官方布局，注入 123 km 纯电续航、456 km 燃油续航和 71% 电量，覆盖签名篡改拒绝、只读回复和退出登录后清空车况。
- Watch APK 在模拟器回放手机生成的状态回复。Vela 完整版和 Lite 在已编译应用中回放同一回复。模拟数据验证了读取和展示路径，真实车辆登录、官方 App 推送及实体穿戴通信待验证。

复测时，在已绑定的测试安装上运行手机 instrumentation runner，传入 -e brandPack true。它输出一行 WIRE=，值为 Base64 编码的车况回复。Watch runner 使用 -e brandPackWire <值>，Vela 和 Lite 测试使用环境变量 POCKET_BRAND_PACK_WIRE。无需真实车辆数据。

本分支采用本地文件分发和试验签名。签发脚本 scripts/sign-brand-pack.ps1 接受规则文件和外部私钥路径。
