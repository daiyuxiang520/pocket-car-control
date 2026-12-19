# 汽车品牌外置适配包试装

当前推荐目录使用 schema 2 签名包（理想、长安最低手机版本为 0.6.7 / 175，长城汽车、蔚来、乐道、岚图与比亚迪 v1 最低手机版本为 0.6.12 / 180，深蓝汽车 v4 最低手机版本为 0.6.14 / 182，奇瑞汽车 v1 最低手机版本为 0.6.16 / 184，阿维塔、小鹏汽车、MG、小米汽车、长安启源 v1 最低手机版本为 0.6.17 / 185，沃尔沃 v1 最低手机版本为 0.6.18 / 186）。构建脚本会将下列签名文件与安装包一起写入产物目录和 SHA256SUMS.txt；官网品牌资源中心从同一批规则和图标生成：

- [理想汽车 v3](lixiang-v3.brandpack)
- [深蓝汽车 v4](deepal-v4.brandpack)
- [长安引力域 v2](changan-v2.brandpack)
- [长城汽车 v1](gwm-v1.brandpack)
- [蔚来 v1](nio-v1.brandpack)
- [乐道 v1](onvo-v1.brandpack)
- [岚图 v1](voyah-v1.brandpack)
- [比亚迪 v1](byd-v1.brandpack)
- [奇瑞汽车 v1](chery-v1.brandpack)
- [阿维塔 v1](avatr-v1.brandpack)
- [小鹏汽车 v1](xpeng-v1.brandpack)
- [MG v1](mg-v1.brandpack)
- [小米汽车 v1](xiaomi-v1.brandpack)
- [长安启源 v1](qiyuan-v1.brandpack)
- [沃尔沃 v1](volvo-v1.brandpack)

旧的 `lixiang.brandpack`、`deepal-v2.brandpack`、`deepal-v3.brandpack`、`changan.brandpack` 仅用于旧版兼容和升级测试，不再进入官网推荐目录。页面和手机品牌资源中心均将上述外置适配包标注为「试用」：模拟卡片验证不能替代登录后的官方回读、实体穿戴通信和车主在安全环境下的实车确认。

## 导入方式

手机升级到 0.6.7（175）后，在「品牌资源中心」查看在线品牌目录，或设置 `-PbrandPreviewPort=<端口>` 指向本地预览站点联调。也可以从官网 `https://otrong.com/import/brand/<品牌 ID>` 打开确认页，或在应用内点击「导入本地适配包」选择签名文件。取消不会写入资源、切换品牌或改变授权；切换品牌前会撤销原车控授权。

目录地址为 `https://otrong.com/brands/catalog.json`。官网 `/.well-known/assetlinks.json` 当前使用试验签名证书指纹 `7F:E3:06:83:87:96:30:A0:93:90:49:E4:2E:8B:0A:88:64:C2:90:60:C0:4F:ED:96:9F:30:0E:97:73:EA:14:3D`，正式上线前必须按正式发布证书核对，并在实际域名上验证 App Links。

## 理想汽车 v3

官方 App 8.28.3（7020），中号小组件。v3 在 v2 规则上补充 schema 2 图标摘要和官网资源字段，继续支持车况、车控、语音和快捷磁贴；手机内置处理理想小组件确认流程。部分动作需要官方二次确认，在三秒内收到官方小组件显示的「再次点击」提示后仍需点击确认。

## 深蓝汽车 v4

官方 App 1.10.7（1919，`deepal.com.cn.app`），4×2 中号小组件（`CarAppWidgetMedium`）。v4 在 v3 基础上补齐中号卡片「后备箱」（开/关状态图标）、纯闪灯「寻车」（`icon_widget_car_light*`）与「哨兵模式」（开/关状态图标）识别，修复槽位配置后备箱时显示「待识别」的问题（天窗因 48×48 矢量轮廓与后备箱高度重合且穿戴端未映射，以及无钥匙驾驶/快捷跳转入口，均保持排除以防误判）；同时采用预乘 Alpha 像素距离优化深色模式半透明圆底图标的近似匹配分离度。深蓝卡片无车辆名称，车控目标按卡片 revision 与图标方向签名防串卡，每次确认后只点击一次官方按钮。支持米家语音（`DEEPAL_EXTERNAL`：连接测试、切换车锁、上锁、解锁、空调、后备箱、寻车、切换车窗、哨兵模式）、OPPO 小布确认页以及带手机弹窗确认的系统控制中心快捷磁贴（车锁、空调、后备箱、寻车、哨兵模式）。从 v2/v3 升级到 v4 会保留原小组件绑定，但控制规则变化后需重新开启车控授权。

## 长安（引力域）v2

官方 App 3.3.0（321），仅支持官方 4x2 小组件 `com.changan.uni.widget.CarWidget4x2`（布局 `widget_trad_car_4x2`）。请先在官方 App 打开并登录，再在口袋车控绑定该小组件；不要绑定 2x2（无车控）或 4x4（无更新时间字段）。v2 继续使用 `icon_buttons` 配置，按官方图标资源名识别按钮：闭锁、解锁、空调、寻车/鸣笛；变灰 `_dis` 图标不映射为可点动作，不支持车窗或文字标签按钮，也没有理想式「再次点击」。支持同步纯电续航、燃油续航、电量、车辆名称和分钟精度更新时间。v2 补充语音指令：连接测试、闭锁、解锁、空调、寻车/鸣笛；空调为切换命令，外部品牌指令需在手机确认。

长安官方 App 签名证书 SHA-256 为 `d8e4296eade7685be5a0cd0a4f0cae172b4bc160094fc71eb1bf42f06eb4d178`。手机 Manifest 保持通用 `APPWIDGET_UPDATE` 查询，不写死品牌包名。APK 经加固，登录后的官方按钮是否可点击、点击目标是容器还是图标、闭锁/解锁/空调/鸣笛资源语义、真实刷新与车况回读、实体穿戴通信和实车动作均待车主在安全条件下验证。

## 长城汽车 v1

官方 App 2.2.5（2250，`com.gwm.fusion`，兼容哈弗、魏牌、坦克、欧拉、长城炮共用客户端），仅支持官方 4x2 中号小组件 `com.gwm.widgets.MiddleAppWidgetProvider`（布局 `widget_layout_layout_middle`）。请先在长城汽车 App 登录并选择车辆，再在口袋车控绑定 4x2 中号小组件；不要绑定 2x2 小号（无车控按钮）或 4x4 大号小组件。

支持插混/增程（总可续航、纯电续航与电量条、燃油续航与油量条）、纯电（电量百分比与进度条）、纯燃油（排除「总里程」表显里程误当续航）及双油箱车型（主副油箱续航累加），自动过滤未刷新的 XML 模板占位数据（`05-12 12:45`），支持分钟精度刷新与车辆图片同步。四槽 `icon_buttons` 按官方 `widget_ic_control_*` 图标识别六项动作：闭锁、解锁、空调（按高亮态区分开关方向）、切换车窗（自动跳过带「未学习」防夹角标的槽位）、寻车（含闪灯鸣笛/鸣笛/闪灯变体）、尾门（按高亮态区分开关方向）；中号卡片无车名文本，车控令牌绑定卡片 revision 与车型图哈希防串卡，且每次执行前先触发官方刷新核对。发动机启停、天窗、车门、前机舱盖等需 PIN 码或高风险机械动作未纳入映射。支持米家语音（`GWM_EXTERNAL`：测试、闭锁、解锁、空调、切换车窗、尾门、寻车）、OPPO 小布确认页与系统快捷磁贴（车锁、空调、尾门、寻车），外置品牌指令均需确认。

长城汽车官方 App 签名证书 SHA-256 为 `3f22fc746f95bb0eab0dec0fb49fe71b7f8a7dc9d7e19feab1e36e20adf99267`。APK 经加固，登录后的官方小组件真实回读、按钮可点击性与高亮态语义、穿戴通信及实车动作仍待车主在安全环境下验证。

## 蔚来 v1

官方 App 6.11.1（61101，`cn.com.weilaihui3`），支持官方 4x2 中号小组件 `com.kcube.app.widget.AppWidgetProviderA`（布局 `appwidget_layout_a`）。请先在蔚来 App 登录并绑定车辆，再在口袋车控添加 4x2 中号小组件；不要绑定 2x2 小号（无车控按钮）或 4x4 大号小组件。

支持纯电续航、电量百分比与多主题电量进度条、车辆状态提示与中英文/相对更新时间（含「更新于 HH:mm」「Updated on HH:mm」「刚刚」「N 分钟前」「昨天 HH:mm」）回读，自动过滤初始占位符（`--`）与车辆占位剪影图，并兼容官方刷新进度条在空闲态保留静态圆形刷新箭头的机制。四槽 `icon_buttons` 支持双层开关视图（`id_cmd_btn_0..3` 与 `id_cmd_btn_on_0..3`）及昼夜主题着色 `VectorDrawable` 48×48 透明轮廓匹配，识别六项车控：车锁（按闭锁/开锁锁钩形态区分解锁与上锁方向）、空调（按开关槽位与高亮色区分开关方向）、尾门、车窗、寻车、一键除雪；直线召唤、车辆守卫、遥控泊出等跳转入口与一键备车未纳入映射。支持米家语音（`NIO_EXTERNAL`：测试、切换车锁、上锁、解锁、空调、尾门、切换车窗、开窗、关窗、寻车、除霜除雾）、OPPO 小布确认页与系统快捷磁贴（车锁、空调、尾门、车窗、寻车、除霜除雾），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。

蔚来官方 App 签名证书 SHA-256 为 `c0a6c95c1f3ae60e8e20bec7574d110a62e602a194f48da57c0a60a6ceedb86d`。APK 经加固，登录后的官方小组件真实回读、双层按钮点击与着色渲染、穿戴通信及实车动作仍待车主在安全环境下验证。

## 乐道 v1

官方 App 2.11.1（21101，`com.nio.alps`），支持官方 4x2 中号小组件 `com.nio.rb.app.widget.RbAppWidgetProvider2x4`（布局 `rb_aw_widget_layout_2x4`）。请先在乐道汽车 App 登录并绑定车辆，再在口袋车控添加 4x2 中号小组件；不要绑定 2x2 纯车况或 2x2 纯车控小组件。

支持纯电续航、电量百分比、车辆状态双行提示与中英文/相对更新时间（含「HH:mm 更新」「Updated on HH:mm」「刚刚」「N 分钟前」「昨天 HH:mm」）回读，自动过滤初始占位符（`--`）、未登录引导页（「开启乐道之旅」）及「当前车辆不支持」提示。四槽 `icon_buttons` 复用双层开关槽位（`id_cmd_btn_0..3` 与 `id_cmd_btn_on_0..3`）及 `VectorDrawable` 48×48 透明轮廓匹配，识别六项车控：车锁（区分解锁与上锁方向）、空调、后备箱、车窗、寻车、车辆守卫（映射 `sentry` 哨兵模式开关）；车辆召唤深链入口与一键备车未纳入映射。支持米家语音（`ONVO_EXTERNAL`：测试、切换车锁、上锁、解锁、空调、后备箱、切换车窗、开窗、关窗、寻车、哨兵模式）、OPPO 小布确认页与系统快捷磁贴（车锁、空调、尾门、车窗、寻车、哨兵模式），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。

乐道汽车官方 App 签名证书 SHA-256 为 `6bc59b73394f7271b92ce3116723179283abdc393b2daa4878775abefd117cd9`。APK 经加固，登录后的官方小组件真实回读、双层按钮点击与着色渲染、穿戴通信及实车动作仍待车主在安全环境下验证。

## 零跑 v1（已从在线推荐目录与发布包下架）

> **下架说明**：车友反馈零跑小组件点击会跳转官方 App，无法在口袋车控内直接后台控车。检查 `com.dahua.leapmotor` `1.23.07`（445）Manifest 发现存在透明/桥接 Activity（`WidgetBridgeActivity`、`CarWidgetBridgeActivity`、`LpCarWidgetClickActivity`），且 `classes.dex` 经 360 加固无法静态确认 `PendingIntent` 类型。现已从官网推荐目录与新版本发布清单移出；签名文件与 `LEAPMOTOR_EXTERNAL` 命名空间暂作历史兼容保留，供已装包用户平滑过渡与后续真机复核。

官方 App 1.23.07（445，`com.dahua.leapmotor`），支持官方 4x2 大号小组件 `com.dahua.leapmotor.widget.AlphaWidgetProvider` 的已登录车主布局 `lpcar_widget_big`（未登录时官方默认展示 `alpha_widget_layout`「今日热门」资讯卡片，车端关闭数据分享时展示 `lpcar_widget_big_cannot_control`，两者均会被自动识别并拦截）。请先在零跑 App 登录绑定车辆并开启车端数据分享，再在口袋车控添加 4x2 大号小组件；不要绑定 2x2/1x1 `BetaWidgetProvider` 小组件（车主态仅展示车况无车控按钮）。

支持车辆名称、纯电与增程燃油双续航、三态（正常/偏低/告警）电量与油量进度条、充电/车辆状态及相对更新时间（含「刚刚更新」「更新于N分钟前」「更新于N小时前」「更新于N天前」）回读，并识别时间栏「正在刷新」加载态及车型模型加载失败占位提示。四槽 `icon_buttons` 识别固定四项车控：独立解锁按钮（`ivWidgetBigUnlock`）、独立闭锁按钮（`ivWidgetBigLock`）、空调（按灰/绿图标区分开关方向）、后备箱（按灰/绿图标区分开关方向）。支持米家语音（`LEAPMOTOR_EXTERNAL`：测试、上锁、解锁、空调、后备箱）、OPPO 小布确认页与系统快捷磁贴（车锁、空调、尾门），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。

零跑官方 App 签名证书 SHA-256 为 `c228b407680fa3071521debb79d1e2ce7027f480c0ef9ace7d4cca3898989829`。APK 经 360 加固，登录后的官方车主组件真实回读、刷新点击目标、穿戴通信及实车动作仍待车主在安全环境下验证。

## 岚图 v1

官方 App 6.3.0（20261125，`com.voyah.fassistant`），支持官方新版 4x2 小组件 `com.voyah.fassistant.widget.BigCarWidgetProviderNewStyle`（布局 `layout_widget_car_newstyle`）。请先在岚图汽车 App 登录并绑定车辆，再在口袋车控添加新版 4x2 小组件；不要绑定旧版动态容器 4x2（`BigCarWidgetProvider`）、2x2 小组件或 4x4 大组件。

支持综合续航、纯电/插混双续航、电量百分比与进度条、充电时长及双通道更新时间（自动兼容纯电态 `tv_widget_refresh_time` 与增程/插混态 `tv_widget_range_refresh_time`）回读，并在未登录覆盖层（`ll_default_view`）可见时拦截车况。四槽 `icon_buttons` 识别车锁（`car_clock_n` 闭锁 / `car_clock_s` 解锁状态）、车窗（`car_windos_n` / `car_windos_s`）、寻车（`car_search_n` / `car_search_s`）及可选空调图标，每槽均绑定官方槽位加载进度条，默认第四槽「扫一扫」跳转入口自动跳过。支持米家语音（`VOYAH_EXTERNAL`：测试、切换车锁、上锁、解锁、切换车窗、开窗、关窗、寻车、空调）、OPPO 小布确认页与系统快捷磁贴（车锁、车窗、寻车、空调），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。

岚图汽车官方 App 签名证书 SHA-256 为 `b8f9aa9d4185045fd56381376844de6639c4de79a850d84f48ff348b781587ea`。APK 经加固，登录后的官方小组件真实回读、刷新点击与按钮响应、穿戴通信及实车动作仍待车主在安全环境下验证。

## 比亚迪 v1

官方 App 9.18.1（581，`com.byd.aeri.caranywhere`），支持官方标准 4x2 车控小组件 `com.byd.aeri.module_widget.WidgetProvider`（布局 `layout_widget`，对应官方配置页 `WidgetSetActivity`）。请使用手机端 `0.6.15`（`183`）及以上版本：先在比亚迪 App 登录并绑定车辆，再在口袋车控添加标准 4x2 小组件，在自动弹出的比亚迪配置页（或点击首页「配置小组件」）中选择目标车辆、卡片样式与四个快捷车控槽位；不要绑定 2x2 仅看状态小组件（`WidgetProviderSmall`）或仅部分车型支持的组合开关组件（`ThirdWidgetProvider`）。

支持纯电与 DM 混动综合续航（`tv_km`）、电量百分比与进度条（`tv_elc_unit` / `pb_ev_per`）、油量百分比与进度条（`tv_oil_unit` / `pb_oil_per`，纯电车型隐藏油量区自动按纯电处理）、充电剩余提示（`tv_charge_tip`）与更新时间（`tv_refresh_time`）回读，自动过滤默认 `--%` 占位进度条，并在未登录（`tv_no_login`）、无车（`tv_no_card`）及维修中（`widget_ll_modify_mode`）覆盖层可见时拦截车况。四槽 `icon_buttons` 同时兼容浅色与深色背景图标（普通与 `_white` 变体），识别解锁（`widget_open_door`）、闭锁（`widget_close_door`）、空调（`widget_open_air` 开启 / `widget_sutdown_air` 关闭）、后备箱（`widget_open_backdoor` 开启 / `widget_close_backdoor` 关闭）、关窗（`widget_close_window`）与寻车/闪灯鸣笛（`widget_bb` / `widget_open_light`），每槽绑定独立进度条（`item_pb1..4`），遥控驾驶、熄火与切换车辆等非远控动作自动跳过。支持米家语音（`BYD_EXTERNAL`：测试、上锁、解锁、空调、后备箱、切换车窗、关窗、寻车）、OPPO 小布确认页与系统快捷磁贴（闭锁、空调、后备箱、车窗、寻车），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。

比亚迪官方 App 签名证书 SHA-256 为 `635f87782e9eee0cae4e7c8806237ce7a0829c5a5a13e47f01f0af8263293b48`。注意该版本 `AndroidManifest.xml` 中 `WidgetProvider` 声明了 `android:exported="false"`（由系统 `AppWidgetService` 托管派发并通过配置页 `WidgetSetActivity` 完成初始化），且 APK 经梆梆加固；真机系统枚举绑定、配置页回执、登录后的官方小组件真实回读、穿戴通信及实车动作仍待车主在安全环境下验证。

## 奇瑞汽车 v1

官方 App 3.8.8（26113001，`com.digitalmall.chery`），支持官方 4×2「快捷车控」中号小组件 `com.digitalmall.chery.MyWidgetProviderM`，同时兼容标准 Android 布局（`my_widget_layout_m`）与小米 / HyperOS 昼夜 MIUI 布局（`my_widget_layout_miui_m`）。请使用手机端 `0.6.16`（`184`）及以上版本：先在奇瑞汽车 App 登录并绑定车辆，再在口袋车控添加 4×2 快捷车控小组件，可通过卡片右上角设置齿轮（`car_setting`，唤起官方 `WidgetSettingActivity`「编辑小组件」）或首页「配置小组件」自定义四个快捷车控槽位；不要绑定 2×2 小号（`MyWidgetProviderS`，无车控按钮）或 4×4 大号小组件（`MyWidgetProviderL`）。

支持车辆名称（`car_name`）、综合续航（`car_number` + `car_unit`）、C-DM 混动 / 纯电 / 燃油车型的电量与油量百分比或分项续航（`car_electric`、`car_oil`）、充电提示（`charging`）、车辆告警状态（`car_warning`，如「车窗未关」）及更新时间（`car_time`，兼容 `MM/dd HH:mm更新` 与 `HH:mm更新`）回读，并在未绑车覆盖层（`ll_nocar`）或空占位（`--`）可见时拦截车况。四槽 `icon_buttons`（`car_action1..4`）按官方灰底关闭态（`*_off`）与蓝底开启态（`*_on`）圆角图标识别七项车控：车锁（`lock_off` 已锁待解锁 / `lock_on` 已解锁待上锁）、空调（`air_off` / `air_on`）、发动机（`engine_off` / `engine_on`）、后备箱（`tailgate_off` / `tailgate_on`）、车窗（`window_off` / `window_on`）、天窗（`sunroof_off` / `sunroof_on`）与寻车（`find_car_off` / `find_car_on`），每槽绑定匿名 `FrameLayout` 内的同级进度条（`car_pb1..4`），且未初始化 XML 模板静态占位图（`engineer`、`lock`、`air`、`state`）保持排除以防误授权；同步穿戴控件图标时自动保留浅底深色前景双色角标的日间内部对比度。支持米家语音（`CHERY_EXTERNAL`：测试、切换车锁、上锁、解锁、空调、发动机、后备箱、切换车窗、开窗、关窗、天窗、寻车）、OPPO 小布确认页与系统控制中心快捷磁贴（车锁、空调、发动机、后备箱、车窗、天窗、寻车），所有外置品牌车控均需确认并在执行前先触发官方刷新核对。穿戴端 Watch APK `0.6.7` 已内置全部七项动作标签与图标；已发布 Vela RPK `0.6.7` 现可直接展示车锁、空调、后备箱、车窗、寻车五项动作，Vela 源码已同步补齐发动机与天窗开关支持供后续穿戴版本更新。

奇瑞汽车官方 App 签名证书 SHA-256 为 `70b10e925619c61534ca4ca8e71e6008b7e8208885b72a1cb920c8c9635fdac6`（仅校验包名与厂商签名证书，不硬性限制官方 App 版本号）。APK 含 native 壳保护，登录后的官方小组件真实回读、卡内设置页配置回执、穿戴通信及实车动作仍待车主在安全环境下验证。

## 阿维塔 v1

官方 App 4.9.3（129，`com.avatar.buyer.client`），支持官方 4×2 车控小组件 `com.avatar.car.ui.widget.CarWidgetProvider`（布局 `widget_car`）；不要绑定 2×2 纯展示小组件（`CarWidgetSmallProvider`）。支持综合续航（`tv_drive_km` + `tv_drive_p_km`）、纯电/增程分项续航（`tv_electric_drivekm` / `tv_oil_drivekm`）、电量百分比（`tv_power_percent`）、驻车/哨兵/车控提示与更新时间回读，并在未登录层（`rl_no_login`）可见时拦截车况。四槽 `icon_buttons`（`iv_control_1..4` + 同级进度条 `loadingPb1..4`）识别车锁、空调、车窗、后备箱、前备厢、寻车六项车控（电动平开门因 48×48 轮廓与车窗过近且语义非侧滑门保持排除，蓝牙钥匙、电动尾翼、充电口盖保持排除），兼容无显式刷新按钮卡片在 120 秒新鲜车况窗口内的控车校验。官方签名证书 SHA-256 为 `2378587d71f6feb44575567889367c16d34112844d6cb52b62ffefb10197b596`。

## 小鹏汽车 v1

官方 App 5.25.0（10885，`com.xiaopeng.mycarinfo`），支持新版 4×2 车控小组件 `com.xiaopeng.common.car.widget.provider.WidgetProviderWideV2`（同时兼容 `widget_wide_v2`、`widget_wide_v2_light`、`widget_wide_v2_night` 三套昼夜布局）；不要绑定旧版 V1 4×2（`WidgetProviderWide`）或 2×2 小组件。支持车牌/车名（`plate_number`）、纯电及鲲鹏超级增程综合与油电分项续航（`odometer_info`、`tv_super_charge`、`tv_super_fuel`）、电量百分比与进度条（`charge_soc` / `charge_seekbar`）及更新时间（`calender`）回读，自动过滤车型图加载失败占位控件（`img_reload`）及未登录/无车层。四槽 `icon_buttons`（`ic_widget_1..4`）识别车锁、空调、极速降温、极速升温、智能除味、车窗、后备箱、哨兵模式、寻车九项车控（家充桩/能耗报告跳转入口、侧滑门及需卡内二次点击的远程启动/临停锁车保持排除；注意后备箱若官方触发「请确认周边安全后再次点击」提示请以实车测试为准）。官方签名证书 SHA-256 为 `162fb40e0725bcfcc0932a4d6bcd9606973b6443ebe1d2fa84ae735867286ee7`。

## MG v1

官方 App 2.3.1（153，`com.saicmotor.mg`，MG Live），支持官方 4×2 中号小组件 `com.saic.modulewidget.MiddleAppWidget`（布局 `middle_app_widget`，绑定后自动拉起官方 `WidgetConfigureActivity` 配置页）；不要绑定 2×2 小号组件（`SmallAppWidget`）。支持车型标题（`tv_middle_widget_title`）、综合续航（`tv_middle_widget_mileage`）、电量百分比（`tv_middle_widget_battery_level`）与新增 `fields.fuelPercent` 油量百分比（`tv_middle_widget_fuel_level`，避免纯数字油量被误解析为公里）及更新时间回读，自动拦截未登录层与「车型适配中 待开放」（`ll_middle_widget_vehicle_g25`）状态。四槽 `icon_buttons`（`rl_middle_widget_control1..4` / `iv_middle_widget_control1..4`）兼容 `middlewidget_*` 与 `appwidget_icon_*` 两套矢量/位图资源并自动隔离 `*_disable` 灰态不可用图标，识别车锁、空调、后备箱、车窗、方向盘加热、寻车六项车控。官方签名证书 SHA-256 为 `fbba64c01fc3727f4861ded7ab0796f2dcf05b87bdda8799c897ec9e168e32db`。

## 小米汽车 v1

官方 App 2.11.2（26120810，`com.mi.car.mobile`），支持官方 4×2 中号小组件 `com.mi.car.mobile.homewidget.HomeWidgetMiddleProvider`（同时兼容标准 `home_widget_middle_layout` 与小米系统 `home_widget_middle_layout_mi` 布局）；不要绑定 2×2 小号组件（`HomeWidgetSmallProvider`）。支持主读数在「续航里程（`km`）」与「电量百分比（`%`）」两种官方显示模式间自动切换解析，同时支持增程纯电/燃油分项续航（`tv_car_ev_mile` / `tv_car_fuel_mile`）、挡位/车位状态（`tv_car_status`）、充电提示与中英文相对时间（含 `Updated just now`）回读，并在未登录层（`fl_no_login`）、维修保养信息层（`ll_car_info_maintenance`）或未初始化四把静态锁模板态下自动拦截。四槽 `icon_buttons`（`fl_car_control_first..fourth`）识别车锁、空调、后备箱、前备厢、除霜、哨兵模式、车窗通风、车窗、寻车九项细线条矢量图标（自动隔离 `*_disable` 灰态图标；充电口与远程启动保持排除，前/后备箱若官方触发安全二次点击提示请以实车测试为准）。官方签名证书 SHA-256 为 `b66337476ba58a70c33841fbc652c67e6a385c3d166b8ae4c9142109245b6504`。

## 长安启源 v1

官方 App 4.1.0（41000，`com.changan.oushangCos1`），支持官方 4×2 中号车控小组件 `com.changan.qiyuan.widget.CarMediumWidgetProvider`（布局 `carin_call_medium_widget`）；不要绑定 2×2 小号或 4×4 大号小组件。支持车名（`tv_car_name`）、纯电与数智插混/增程综合续航（`tv_remaining_distance`）、油电分项续航（`tv_remaining_power` / `tv_remaining_fuel`）、电量百分比与进度条（`tv_power_percent` / `pb_power_percent`）、车况告警（`widget_tv_state`，如「车锁未关」）及点号/斜杠更新时间（`tv_update`）回读，并在未登录（`layout_login`）或无车引导层（`layout_without_car`）可见时拦截车况。四槽 `icon_buttons`（`widget_bt1..4_container`）基于 `ProviderUtils` 实测图标表识别车锁、空调、寻车、车窗、后备箱、天窗、除霜除雾、空气净化、极速降温、极速升温、哨塔模式十一项车控（编辑页专用 `*_selected` 灰态图标与主副驾座椅加热/通风保持排除）。官方签名证书 SHA-256 为 `09bd0c258f8d24b0e07930a6018f35d939f63edb97970bb30ba03e81c52b6520`。

## 沃尔沃 v1

官方 App 5.71.0（2609224，`cn.volvo.vcc`），支持官方 4×2「我的爱车状态」小组件 `cn.volvo.vcc.volvo_widgets.provider.CarAppWidgetMediumSizeProvider`（布局 `car_app_widget_card_size42`）；2×2 小号（`CarAppWidgetSmallSizeProvider`）、4×4 大号（`CarAppWidgetLargeSizeProvider`）与家充桩卡片（`MyWidgetProvider`）暂不作为默认绑定目标。支持车名（`carNameTv`）、油电双续航（`fuelDistanceTv` / `batteryDistanceTv`）、油电百分比（`fuelPercentTv` / `batteryPercentTv`）、车辆位置（`addressTv`）及更新时间（`updateTsTv`）回读，并在异常/未绑定层（`abnormalStateLayout`）可见时拦截车况。六槽 `icon_buttons`（`rcLockLayout`、`rcUnlockLayout`、`rcStartLayout`、`rcClimateLayout`、`rcAirPurifierLayout`、`rcMapLayout`）识别闭锁、解锁、发动机、空调、空气净化、车辆位置六项车控（充电口槽位 `rcChargeBtn` 暂未映射）。注意该版本 `AndroidManifest.xml` 中三个爱车小组件 Provider 声明了 `android:exported="false"`（由系统 `AppWidgetService` 托管派发），且 APK 经梆梆安全（`com.secneo.apkwrapper`）加固；真机系统枚举绑定、按钮点击 `PendingIntent` 行为、登录后的官方小组件真实回读、穿戴通信及实车动作仍待车主在安全环境下验证。官方签名证书 SHA-256 为 `79dac1c5424a1d74212b687f427997f49729000cdab636c1ea41b4b9ac2df73b`。

## 五菱汽车 v1（待签发）

官方 App V8.2.25（1933，`com.cloudy.linglingbang`，五菱汽车 / 原菱菱邦），支持官方 4×2 车控小组件 `com.cloudy.linglingbang.app.widget.provider.CarWidgetControl4x2`（布局 `layout_car_widget_control_4x2`）；2×2、4×5 等其他尺寸暂不作为默认绑定目标。请先在五菱汽车 App 登录并绑定车辆，再在口袋车控添加 4×2 车控小组件。

支持车辆名称（`tv_car_name`）、剩余电量百分比与进度条（`tv_battery` + `tv_battery_suffix`、`bar_battery`）、更新时间（`tv_time`，兼容「下午 2:45」这类中文时段 12 小时制，解析器已补充支持）回读，并在无数据层（`ly_control_no_data` / `tv_control_no_data`）可见时拦截车况；该卡片没有独立状态/充电文案字段，`fields.motion` 留空（解析器同步改为可选）。四槽 `icon_buttons`（`ly_control_item_0..3` / `iv_control_icon_0..3`，`iconPrefix=ic_travel_car_control_`）按官方车控图标识别：车锁（`lock_normal` 已上锁 / `lock_doing` 未上锁）、后备箱（`daildoor_normal` 关 / `daildoor_doing` 开）、车窗（`window_normal` 关 / `window_doing` 开）、空调（`air_normal` 关 / `air_doing` 开）、寻车（`find_normal`）、极速升温（`heat_normal` / `heat_doing`）。

注意：官方 APK 经梆梆加固（`com.secneo.apkwrapper` 等），本适配基于 `V8.2.25` 资源表、组件布局与官方预览图静态分析整理；图标状态方向、登录后车况回读、按钮可点击性与刷新行为均待真机验证，因此先以「待签发」提交规则与资源，需维护者用 EC 私钥签发 `wuling-v1.brandpack` 后再进入推荐目录。官方签名证书 SHA-256 为 `1fcbb1295ae1575f1463dfd3d35d14e52b8556265a95eab90f9b297aa0ef5b3f`。

## 暂缓接入品牌说明（埃安、极狐）

- **埃安**（`com.gacne.www` 3.9.26 / 236）：全部三个 `AppWidgetProvider`（`MiddleAppWidget`、`NormalAppWidget`、`SmallAppWidget`）均声明 `android:exported="false"` 且无 `android:configure` 配置入口；其 4×2 车控区采用 `GridView`（`@id/gv_feature`）+ `RemoteViewsService`（`ActionButtonListService`）集合视图渲染，所有按钮复用同一子项 ID（`fl_btn_bg` / `iv_img`）并通过 `PendingIntentTemplate` 派发，不兼容第三方 `AppWidgetHost` 静态槽位指纹与点击绑定。
- **极狐**（`com.bjev.arcfox` 3.4.37 / 334）：唯一车控小组件 `com.arcfox.widget.RemoteControlWidgetProvider`（`control_vehicle_widget`）布局中无任何更新时间 `TextView`，无法满足口袋车控强制的 120 秒新鲜车况与防重放时间校验；且点击按钮需在卡内覆盖层（`@id/layout_confirm_overlay`）二次确认，外置 `.brandpack` 规则暂不支持。

## 签发与资源校验

1. 规则位于 `brand-packs/<品牌>.json`，图标与预览图位于 `brand-packs/assets/<品牌>/v<版本>/`（单图不超过 128 KiB，图标为 256×256 WebP/PNG，手机端校验真实格式、尺寸和 SHA-256）。
2. 使用仓库外部私钥运行 `scripts/sign-brand-pack.ps1 -Rules <规则> -Key <私钥> -Output brand-packs/<文件> -AssetsRoot brand-packs/assets` 签发；私钥不得入库或进入网站、安装包和日志。
3. 运行 `scripts/build-brand-center.ps1 -Key <私钥>` 生成 `artifacts/brand-center/` 的 `brands/catalog.json`、版本目录和 `.well-known/assetlinks.json`；加上 `-WebsiteRoot <官网仓库>` 会直接同步到官网 `public/`。不带 `-Key` 时复用现有签名包，仅重新复制资源和生成目录/App Links。
4. 官网构建前后运行 `scripts/verify-brands.mjs`，校验目录结构、签名包 payload 与目录字段、图标摘要、预览图和 App Links。手机单元测试 `BrandCenterTest` 覆盖 schema 2 解析、图标校验、目录严格解析、深链解析以及深蓝/长安语音命令。

## 验证边界

- 手机、Watch、Vela 与 Lite 的既有模拟器/协议测试覆盖签名校验、车况读取、按钮识别、确认目标失效、防重放和穿戴回执。新增品牌资源中心与语音路由由单元测试覆盖；官网通过本地构建和预览路由验证。
- 以上均不等于真实账号登录后的官方小组件回读、云端刷新、实体穿戴通信或实车动作结果；这些项目仍需车主在安全条件下逐项确认。