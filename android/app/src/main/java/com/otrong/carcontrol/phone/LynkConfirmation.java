package com.otrong.carcontrol.phone;

/** Matches the official prompt to an already authorized, explicitly identified action. */
enum LynkConfirmation {
    LOCK("上锁车门", "确认上锁车辆", "确认锁车", "确认锁定车辆", "确认上锁车门", "确认上锁", "确认闭锁车辆", "确认闭锁"),
    UNLOCK("解锁车门", "确认解锁车辆", "确认解锁车门"),
    VENT("微开车窗", "确认微开车窗", "确认车窗微开", "确认开窗透气", "确认打开开窗透气", "确认开启开窗透气", "确认打开透气", "确认开启透气"),
    OPEN("全开车窗", "确认打开车窗", "确认开启车窗", "确认全开车窗", "确认车窗全开"),
    CLOSE("关闭车窗", "确认关闭车窗", "确认关窗", "确认关闭开窗透气", "确认关闭透气"),
    WINDOW_TOGGLE("切换车窗"),
    LOCK_TOGGLE("切换车锁"),
    TRUNK_TOGGLE("切换后备箱", "确认打开后备箱", "确认开启后备箱", "确认关闭后备箱", "确认解锁后备箱",
            "确认打开尾门", "确认开启尾门", "确认关闭尾门", "确认解锁尾门",
            "确认打开电动尾门", "确认开启电动尾门", "确认关闭电动尾门"),
    CLIMATE_OPEN("开启空调", "确认开启空调", "确认打开空调"),
    CLIMATE_CLOSE("关闭空调", "确认关闭空调"),
    CLIMATE("空调"),
    FIND("寻车"),
    ENGINE_OPEN("启动发动机", "确认启动引擎", "确认开启引擎", "确认启动发动机", "确认开启发动机"),
    ENGINE_CLOSE("关闭发动机", "确认关闭引擎", "确认关闭发动机", "确认熄火"),
    ENGINE("发动机"),
    SUNROOF("天窗", "确认打开天窗", "确认开启天窗", "确认关闭天窗"),
    SUNSHADE("遮阳帘", "确认打开遮阳帘", "确认开启遮阳帘", "确认关闭遮阳帘"),
    HEAT("快速升温", "极速升温", "快速升温", "确认打开极速升温", "确认开启极速升温", "确认关闭极速升温",
            "确认打开快速升温", "确认开启快速升温", "确认关闭快速升温"),
    COOL("快速降温", "极速降温", "快速降温", "确认打开极速降温", "确认开启极速降温", "确认关闭极速降温",
            "确认打开快速降温", "确认开启快速降温", "确认关闭快速降温"),
    PURIFY("净化", "确认打开座舱通风", "确认开启座舱通风", "确认关闭座舱通风",
            "确认打开空气净化", "确认开启空气净化", "确认关闭空气净化", "确认开启净化", "确认关闭净化"),
    DEFROST("除霜", "确认开启除霜", "确认打开除霜", "确认关闭除霜"),
    SENTRY("哨兵模式", "确认开启哨兵模式", "确认打开哨兵模式", "确认关闭哨兵模式",
            "确认开启停车守卫", "确认打开停车守卫", "确认关闭停车守卫"),
    CHARGE_PORT("充电口", "确认打开充电口", "确认开启充电口", "确认关闭充电口",
            "确认打开充电口盖", "确认开启充电口盖", "确认关闭充电口盖");

    final String label;
    private final String[] titles;

    LynkConfirmation(String label, String... titles) {
        this.label = label;
        this.titles = titles;
    }

    String functionName() {
        return label.startsWith("切换") ? label.substring("切换".length()) : label;
    }

    static LynkConfirmation forMark(String ownerCategory, ControlDirection direction) {
        if (ownerCategory == null || ownerCategory.isEmpty()) return null;
        return switch (ownerCategory) {
            case "锁", "车锁" -> forLockDirection(direction);
            case "车窗", "车窗微开", "车窗全开" -> {
                if (direction == ControlDirection.CLOSE) yield CLOSE;
                if (direction == ControlDirection.OPEN) yield "车窗微开".equals(ownerCategory) ? VENT : OPEN;
                yield null;
            }
            case "空调" -> forClimateDirection(direction);
            case "发动机" -> forEngineDirection(direction);
            case "后备箱" -> TRUNK_TOGGLE;
            case "天窗" -> SUNROOF;
            case "遮阳帘" -> SUNSHADE;
            case "快速升温" -> HEAT;
            case "快速降温" -> COOL;
            case "净化" -> PURIFY;
            case "除霜" -> DEFROST;
            case "哨兵", "哨兵模式" -> SENTRY;
            case "充电口" -> CHARGE_PORT;
            default -> null;
        };
    }

    static LynkConfirmation forLockDirection(ControlDirection direction) {
        if (direction == ControlDirection.LOCK) return LOCK;
        if (direction == ControlDirection.UNLOCK) return UNLOCK;
        return null;
    }

    static LynkConfirmation forClimateDirection(ControlDirection direction) {
        if (direction == ControlDirection.OPEN) return CLIMATE_OPEN;
        if (direction == ControlDirection.CLOSE) return CLIMATE_CLOSE;
        return CLIMATE;
    }

    static LynkConfirmation forEngineDirection(ControlDirection direction) {
        if (direction == ControlDirection.OPEN) return ENGINE_OPEN;
        if (direction == ControlDirection.CLOSE) return ENGINE_CLOSE;
        return ENGINE;
    }

    boolean matches(String title) {
        if (title == null) return false;
        if (this == WINDOW_TOGGLE) return VENT.matches(title) || OPEN.matches(title) || CLOSE.matches(title);
        if (this == LOCK_TOGGLE) return LOCK.matches(title) || UNLOCK.matches(title);
        if (this == CLIMATE) return CLIMATE_OPEN.matches(title) || CLIMATE_CLOSE.matches(title);
        if (this == ENGINE) return ENGINE_OPEN.matches(title) || ENGINE_CLOSE.matches(title);
        String text = title.trim();
        if (text.endsWith("？") || text.endsWith("?")) text = text.substring(0, text.length() - 1).trim();
        if (text.endsWith("吗") || text.endsWith("么")) text = text.substring(0, text.length() - 1).trim();
        if (text.startsWith("是否确认")) text = text.substring("是否".length());
        else if (text.startsWith("是否确定")) text = "确认" + text.substring("是否确定".length());
        else if (text.startsWith("确定")) text = "确认" + text.substring("确定".length());
        for (String candidate : titles) if (candidate.equals(text)) return true;
        return false;
    }
}
