package com.otrong.carcontrol.phone;

import android.app.Activity;
import android.appwidget.AppWidgetManager;

/**
 * Pure-Java policy and lifecycle state machine for official widgets that declare an
 * {@code AppWidgetProviderInfo.configure} setup activity (such as BYD's {@code WidgetSetActivity},
 * which uses {@code launchMode="singleTask"}) or expose an in-card settings action.
 */
final class WidgetConfigurationPolicy {
    static final long CONFIGURE_LISTEN_TIMEOUT_MS = 5 * 60_000L;

    private WidgetConfigurationPolicy() {}

    static boolean shouldAutoConfigureOnBind(boolean bindSucceeded, boolean hasSystemConfigure) {
        return bindSucceeded && hasSystemConfigure;
    }

    static boolean needsConfiguration(boolean hasCard, boolean hasSystemConfigure, boolean validReading,
                                      boolean showsUnavailable, boolean loading) {
        return hasCard && hasSystemConfigure && !validReading && !showsUnavailable && !loading;
    }

    static boolean showsConfigureButton(boolean armed, boolean hasReady,
                                        boolean hasSystemConfigure, boolean canConfigure) {
        if (armed) return false;
        return hasSystemConfigure || (!hasReady && canConfigure);
    }

    static boolean showsRebindButton(boolean armed, boolean hasReady) {
        return !armed && !hasReady;
    }

    static String mappingStatusOverride(boolean showsUnavailable, boolean showsSetup,
                                        boolean recognizedIconsOnly, boolean needsConfiguration,
                                        String brandName, String appName) {
        if (showsUnavailable) return "当前车辆不支持远程控制";
        if (recognizedIconsOnly && showsSetup) return "请在" + appName + " App 绑定车辆并配置小组件";
        if (needsConfiguration) return "待配置" + brandName + "小组件";
        return "";
    }

    static String setupHint(boolean needsConfiguration, String appName) {
        if (needsConfiguration) {
            return "请点击下方「配置小组件」，在" + appName + "选择车辆与车控按钮";
        }
        return "请刷新车况或在" + appName + " App 核对小组件按钮";
    }

    /**
     * Tracks an in-flight system widget configuration session across both standard
     * {@code startActivityForResult} flows and {@code launchMode="singleTask"} configuration
     * activities (which cause Android to deliver an immediate {@code RESULT_CANCELED} before
     * the host activity even pauses).
     */
    static final class ConfigureSession {
        private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        private boolean pausedSinceLaunch;
        private long deadlineElapsedMs;

        void start(int targetWidgetId, long nowElapsedMs) {
            if (targetWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                clear();
                return;
            }
            widgetId = targetWidgetId;
            pausedSinceLaunch = false;
            deadlineElapsedMs = nowElapsedMs + CONFIGURE_LISTEN_TIMEOUT_MS;
        }

        void restore(int savedWidgetId, boolean savedPaused, long savedDeadlineElapsedMs, long nowElapsedMs) {
            if (savedWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || nowElapsedMs >= savedDeadlineElapsedMs) {
                clear();
                return;
            }
            widgetId = savedWidgetId;
            pausedSinceLaunch = savedPaused;
            deadlineElapsedMs = savedDeadlineElapsedMs;
        }

        void onHostPaused() {
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                pausedSinceLaunch = true;
            }
        }

        int onActivityResult(int resultCode, long nowElapsedMs) {
            if (!isActive(nowElapsedMs)) return AppWidgetManager.INVALID_APPWIDGET_ID;
            if (!pausedSinceLaunch && resultCode != Activity.RESULT_OK) {
                // Cross-task singleTask configure activities (e.g. BYD WidgetSetActivity) trigger
                // an immediate RESULT_CANCELED during launch before MainActivity pauses. Keep the
                // session alive so AppWidgetHost stays listening until the user returns in onResume.
                return AppWidgetManager.INVALID_APPWIDGET_ID;
            }
            int completed = widgetId;
            clear();
            return completed;
        }

        int onHostResumed(long nowElapsedMs) {
            if (!isActive(nowElapsedMs)) return AppWidgetManager.INVALID_APPWIDGET_ID;
            if (!pausedSinceLaunch) return AppWidgetManager.INVALID_APPWIDGET_ID;
            int completed = widgetId;
            clear();
            return completed;
        }

        boolean isActive(long nowElapsedMs) {
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false;
            if (nowElapsedMs >= deadlineElapsedMs) {
                clear();
                return false;
            }
            return true;
        }

        void clear() {
            widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            pausedSinceLaunch = false;
            deadlineElapsedMs = 0L;
        }

        int widgetId() { return widgetId; }
        boolean pausedSinceLaunch() { return pausedSinceLaunch; }
        long deadlineElapsedMs() { return deadlineElapsedMs; }
    }
}
