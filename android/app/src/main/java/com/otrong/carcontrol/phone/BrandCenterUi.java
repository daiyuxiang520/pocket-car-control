package com.otrong.carcontrol.phone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Brand selection, online resource center, local import confirmation and App Link handling. */
final class BrandCenterUi {
    private static final String CATALOG_PATH_PREFIX = "/import/brand/";

    private final MainActivity activity;
    private final GarageApp app;
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final ExecutorService previewExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService closeExecutor = Executors.newSingleThreadExecutor();
    private final Set<String> previewInFlight = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final BrandResourceCenter.TaskTracker tracker = new BrandResourceCenter.TaskTracker();

    private AlertDialog centerDialog;
    private LinearLayout centerContent;
    private AlertDialog confirmDialog;
    private AlertDialog auxiliaryDialog;
    private AlertDialog localProgressDialog;
    private BrandCatalog.Snapshot snapshot;
    private boolean catalogLoading;
    private String pendingLinkId;
    private boolean closingForTransition;
    private boolean localPickerReturnToCenter;

    BrandCenterUi(MainActivity activity, GarageApp app) {
        this.activity = activity;
        this.app = app;
    }

    static String importBrandId(Intent intent) {
        if (intent == null) return null;
        return importBrandIdFromUrl(intent.getAction(), intent.getDataString());
    }

    static String importBrandIdFromUrl(String action, String href) {
        if (!Intent.ACTION_VIEW.equals(action) || href == null) return null;
        java.net.URI uri;
        try {
            uri = new java.net.URI(href);
        } catch (java.net.URISyntaxException invalid) {
            return null;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"otrong.com".equalsIgnoreCase(uri.getHost())) return null;
        int port = uri.getPort();
        if (port != -1 && port != 443) return null;
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
        String encodedPath = uri.getRawPath();
        if (encodedPath == null || !encodedPath.matches("/import/brand/[a-z0-9][a-z0-9-]{0,23}")) return null;
        if (!encodedPath.equals(uri.getPath())) return null;
        return encodedPath.substring(CATALOG_PATH_PREFIX.length());
    }

    static boolean hasImportLink(Intent intent) {
        return importBrandId(intent) != null;
    }

    void destroy() {
        cancelActiveTaskAsync();
        tracker.beginNewPageSession(false);
        previewInFlight.clear();
        dismissSecondaryDialogsForTransition();
        if (centerDialog != null) {
            AlertDialog closing = centerDialog;
            centerDialog = null;
            centerContent = null;
            closing.dismiss();
        }
        executor.shutdownNow();
        previewExecutor.shutdownNow();
        closeExecutor.shutdownNow();
    }

    void show() {
        showInternal(null);
    }

    void openLink(String brandId) {
        if (brandId == null || activity.isFinishing() || activity.isDestroyed()) return;
        BrandResourceCenter.TaskHandle current = tracker.activeTask();
        if (current != null
                && (current.kind() == BrandResourceCenter.TaskKind.DOWNLOAD_PACK
                        || current.kind() == BrandResourceCenter.TaskKind.REPAIR_ICON)
                && brandId.equals(current.brandId())) {
            return;
        }
        if (centerDialog != null && centerDialog.isShowing() && brandId.equals(pendingLinkId) && catalogLoading) {
            return;
        }
        showInternal(brandId);
    }

    void handleDeepLink(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri data = intent.getData();
        if (data == null) return;
        boolean looksLikeImport = "https".equalsIgnoreCase(data.getScheme())
                && "otrong.com".equalsIgnoreCase(data.getHost())
                && (data.getEncodedPath() == null || data.getEncodedPath().startsWith(CATALOG_PATH_PREFIX));
        String id = importBrandId(intent);
        intent.setData(null);
        if (id == null) {
            if (looksLikeImport) activity.toast("导入链接无效");
            return;
        }
        openLink(id);
    }

    void handleLocalImportResult(int resultCode, Intent data) {
        boolean returnToCenter = localPickerReturnToCenter || app.needsBrandSelection();
        localPickerReturnToCenter = false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            if (returnToCenter) show();
            return;
        }
        Uri uri = data.getData();
        cancelActiveTaskAsync();
        dismissSecondaryDialogsForTransition();
        BrandResourceCenter.StartResult started = tracker.startTask(
                BrandResourceCenter.TaskKind.LOCAL_IMPORT, "", 0);
        if (started.status() != BrandResourceCenter.StartStatus.STARTED) {
            activity.toast("正在处理其他适配包任务，请稍候");
            if (returnToCenter) show();
            return;
        }
        BrandResourceCenter.TaskHandle task = started.task();
        showLocalReadingDialog(task, returnToCenter);
        executor.execute(() -> {
            InputStream opened = null;
            try {
                if (task.isCancelled()) return;
                opened = activity.getContentResolver().openInputStream(uri);
                if (opened == null) throw new IOException("无法打开适配包文件");
                task.attachCloseable(opened);
                byte[] bytes = BrandPackStore.readBounded(opened, task::isCancelled);
                BrandPackStore.Prepared prepared = app.prepareLocalBrandPack(bytes);
                BrandPack.OfficialState officialState = prepared.pack().officialState(activity.getPackageManager());
                if (task.isCancelled()) return;
                activity.runOnUiThread(() -> {
                    dismissLocalProgressIfMatches();
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    if (prepared.alreadyInstalled()) {
                        BrandConfig installed = installedFor(prepared.pack().id());
                        if (installed != null) showAlreadyInstalled(installed, returnToCenter);
                        else showImportConfirm(new Candidate(null, prepared, null, false, "本地文件", returnToCenter, officialState));
                    } else {
                        showImportConfirm(new Candidate(null, prepared, null, false, "本地文件", returnToCenter, officialState));
                    }
                });
            } catch (InterruptedIOException cancelled) {
                activity.runOnUiThread(() -> {
                    dismissLocalProgressIfMatches();
                    tracker.finishIfCurrent(task);
                });
            } catch (IOException | RuntimeException invalid) {
                activity.runOnUiThread(() -> {
                    dismissLocalProgressIfMatches();
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    activity.toast("导入失败 · " + message(invalid));
                    if (returnToCenter || app.needsBrandSelection()) show();
                });
            } finally {
                BrandResourceCenter.TaskHandle.closeQuietly(opened);
            }
        });
    }

    private void showLocalReadingDialog(BrandResourceCenter.TaskHandle task, boolean returnToCenter) {
        if (!canDeliverToUi()) return;
        AtomicBoolean userCancelled = new AtomicBoolean(false);
        AlertDialog dialog = activity.dialogBuilder()
                .setTitle("正在读取适配包")
                .setMessage("正在后台读取文件、验证签名并检查官方组件兼容性…")
                .setNegativeButton("取消", (d, w) -> {
                    userCancelled.set(true);
                    cancelTaskAsync(task);
                })
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> {
            userCancelled.set(true);
            cancelTaskAsync(task);
        });
        localProgressDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (localProgressDialog == dialog) localProgressDialog = null;
            if (userCancelled.get() && !closingForTransition && canDeliverToUi()) {
                if (returnToCenter || app.needsBrandSelection()) show();
            }
        });
        dialog.show();
    }

    private void dismissLocalProgressIfMatches() {
        AlertDialog current = localProgressDialog;
        if (current != null) {
            localProgressDialog = null;
            if (current.isShowing()) current.dismiss();
        }
    }

    private void dismissSecondaryDialogsForTransition() {
        boolean previous = closingForTransition;
        closingForTransition = true;
        try {
            if (confirmDialog != null) {
                AlertDialog closing = confirmDialog;
                confirmDialog = null;
                if (closing.isShowing()) closing.dismiss();
            }
            if (auxiliaryDialog != null) {
                AlertDialog closing = auxiliaryDialog;
                auxiliaryDialog = null;
                if (closing.isShowing()) closing.dismiss();
            }
            if (localProgressDialog != null) {
                AlertDialog closing = localProgressDialog;
                localProgressDialog = null;
                if (closing.isShowing()) closing.dismiss();
            }
        } finally {
            closingForTransition = previous;
        }
    }

    private void cancelActiveTaskAsync() {
        Closeable stream = tracker.cancelActiveTask();
        if (stream != null) {
            closeExecutor.execute(() -> BrandResourceCenter.TaskHandle.closeQuietly(stream));
        }
    }

    private void cancelTaskAsync(BrandResourceCenter.TaskHandle task) {
        Closeable stream = task.cancel();
        if (tracker.activeTask() == task) {
            tracker.cancelActiveTask();
        }
        if (stream != null) {
            closeExecutor.execute(() -> BrandResourceCenter.TaskHandle.closeQuietly(stream));
        }
    }

    private void showInternal(String linkId) {
        if (!canDeliverToUi()) return;
        cancelActiveTaskAsync();
        dismissSecondaryDialogsForTransition();
        tracker.beginNewPageSession(false);
        if (centerDialog != null) {
            AlertDialog old = centerDialog;
            boolean previous = closingForTransition;
            closingForTransition = true;
            centerDialog = null;
            centerContent = null;
            try {
                if (old.isShowing()) old.dismiss();
            } finally {
                closingForTransition = previous;
            }
        }
        pendingLinkId = linkId;
        snapshot = null;
        catalogLoading = true;
        buildDialog();
        centerDialog.show();
        loadCatalog();
    }

    private void buildDialog() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(activity.dp(22), activity.dp(8), activity.dp(22), activity.dp(10));
        centerContent = content;
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        AlertDialog.Builder builder = activity.dialogBuilder()
                .setTitle("品牌资源中心")
                .setView(scroll)
                .setPositiveButton("刷新目录", null)
                .setNeutralButton("导入本地适配包", null);
        boolean firstSelection = app.needsBrandSelection();
        if (!firstSelection) builder.setNegativeButton("关闭", null);
        AlertDialog created = builder.create();
        created.setCancelable(!firstSelection);
        centerDialog = created;
        created.setOnShowListener(d -> {
            if (centerDialog != created) return;
            Button refresh = created.getButton(AlertDialog.BUTTON_POSITIVE);
            if (refresh != null) refresh.setOnClickListener(v -> {
                if (tracker.canRefreshCatalog(catalogLoading)) loadCatalog();
            });
            Button local = created.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (local != null) local.setOnClickListener(v -> {
                if (tracker.hasActiveTask()) {
                    activity.toast("正在获取适配包，请稍候或取消后重试");
                    return;
                }
                localPickerReturnToCenter = true;
                boolean opened = activity.openBrandPack();
                if (opened) {
                    dismissCenterForNext();
                } else {
                    localPickerReturnToCenter = false;
                }
            });
            updateDialogButtons();
        });
        created.setOnDismissListener(d -> {
            if (centerDialog != created) return;
            centerDialog = null;
            if (centerContent == content) centerContent = null;
            if (!closingForTransition) {
                pendingLinkId = null;
                cancelActiveTaskAsync();
                tracker.beginNewPageSession(false);
            }
        });
        render();
    }

    private void updateDialogButtons() {
        if (centerDialog == null || !centerDialog.isShowing()) return;
        Button refresh = centerDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (refresh != null) refresh.setEnabled(tracker.canRefreshCatalog(catalogLoading));
        Button local = centerDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (local != null) local.setEnabled(!tracker.hasActiveTask());
    }

    private void loadCatalog() {
        if (centerDialog == null || !centerDialog.isShowing()) return;
        if (tracker.hasActiveTask()) {
            updateDialogButtons();
            return;
        }
        int life = tracker.lifecycleId();
        int requestSeq = tracker.nextCatalogRequest();
        catalogLoading = true;
        render();
        URL url = catalogUrl();
        executor.execute(() -> {
            BrandCatalog.Snapshot loaded = BrandCatalog.load(activity, url);
            activity.runOnUiThread(() -> {
                if (!canDeliverToUi() || !tracker.isCurrentCatalogRequest(life, requestSeq)) return;
                snapshot = loaded;
                catalogLoading = false;
                if (centerDialog != null) render();
                if (pendingLinkId != null) processPendingLink();
            });
        });
    }

    private void processPendingLink() {
        if (pendingLinkId == null || snapshot == null) return;
        String id = pendingLinkId;
        pendingLinkId = null;
        BrandCatalog.Entry entry = snapshot.entries().stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
        if (entry == null) {
            activity.toast("目录中没有该品牌，或导入链接已失效");
            render();
            return;
        }
        if (entry.minPhoneVersionCode() > BuildConfig.VERSION_CODE) {
            activity.toast("请先升级口袋车控后再导入" + entry.name());
            render();
            return;
        }
        BrandConfig installed = installedFor(entry.id());
        if (installed != null && installed.pack.version() == entry.version()) {
            if (installed.pack.icon() != null && BrandIcons.verifiedCached(activity, installed.pack) == null) {
                startIconRepair(installed, entry, "官网链接", false);
                return;
            }
            dismissCenterForNext();
            showAlreadyInstalled(installed, false);
            return;
        }
        if (installed != null && installed.pack.version() > entry.version()) {
            activity.toast("已安装更新版本，无需重复导入");
            render();
            return;
        }
        startDownload(entry, "官网链接", false);
    }

    private void render() {
        if (centerContent == null) return;
        updateDialogButtons();
        centerContent.removeAllViews();
        TextView status = new TextView(activity);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        status.setPadding(0, 0, 0, activity.dp(4));
        String statusText;
        if (catalogLoading) {
            statusText = snapshot == null ? "正在获取品牌目录…" : "正在刷新在线目录…";
        } else if (snapshot != null && !snapshot.notice().isEmpty()) {
            statusText = snapshot.notice();
        } else if (snapshot != null) {
            statusText = "在线目录已更新；下载后仍会校验签名、版本和图标摘要。";
        } else {
            statusText = "等待刷新在线目录。";
        }
        String downloadingId = tracker.downloadingBrandId();
        BrandResourceCenter.TaskHandle currentTask = tracker.activeTask();
        if (downloadingId != null && currentTask != null) {
            BrandCatalog.Entry active = snapshot == null ? null : snapshot.entries().stream()
                    .filter(item -> item.id().equals(downloadingId)).findFirst().orElse(null);
            String targetName = active != null ? "「" + active.name() + "」" : "品牌资源";
            statusText += currentTask.kind() == BrandResourceCenter.TaskKind.REPAIR_ICON
                    ? "\n正在获取" + targetName + "图标并核对本机已验签摘要…"
                    : "\n正在获取" + targetName + "适配包并校验签名与图标…";
        }
        status.setText(statusText);
        centerContent.addView(status);

        addSection("内置品牌");
        for (BrandConfig brand : BrandConfig.options()) addInstalledRow(brand, "内置品牌");

        List<BrandConfig> external = new ArrayList<>();
        for (BrandConfig brand : app.brandOptions()) if (brand.external()) external.add(brand);
        addSection("已安装适配包");
        if (external.isEmpty()) addHint("尚未导入外置品牌适配包。可使用下方在线目录或本地文件导入。");
        else for (BrandConfig brand : external) {
            String slug = brand.pack.id().toLowerCase(Locale.ROOT);
            BrandCatalog.Entry matchingEntry = snapshot == null ? null : snapshot.entries().stream()
                    .filter(item -> item.id().equals(slug)).findFirst().orElse(null);
            BrandCatalog.Entry update = matchingEntry != null && matchingEntry.version() > brand.pack.version()
                    ? matchingEntry : null;
            boolean hasIconDigest = brand.pack.icon() != null;
            boolean iconVerified = hasIconDigest && BrandIcons.verifiedCached(activity, brand.pack) != null;
            String officialLabel = brand.pack.officialVersionName().isBlank()
                    ? String.valueOf(brand.pack.officialVersion())
                    : brand.pack.officialVersionName() + "（" + brand.pack.officialVersion() + "）";
            String iconStatus = !hasIconDigest ? " · 旧包无图标摘要"
                    : (!iconVerified ? " · 图标待修复" : "");
            String subtitle = "v" + brand.pack.version() + " · 官方 " + officialLabel + " · 已安装" + iconStatus
                    + (update == null ? "" : " · 可更新至 v" + update.version());
            String extra = null;
            Runnable extraAction = null;
            if (update != null) {
                extra = "更新 v" + update.version();
                extraAction = () -> {
                    if (update.minPhoneVersionCode() > BuildConfig.VERSION_CODE) {
                        activity.toast("请先升级口袋车控后再更新");
                    } else {
                        startDownload(update, "官网", true);
                    }
                };
            } else if (!hasIconDigest) {
                extra = "更新适配包";
                extraAction = () -> activity.toast("当前旧版适配包缺少签名图标摘要，请更新新版适配包");
            } else if (!iconVerified) {
                extra = "修复图标";
                extraAction = () -> startIconRepair(brand, matchingEntry, "官网", true);
            }
            addInstalledRow(brand, subtitle, extra, extraAction);
        }

        addSection("在线品牌");
        if (snapshot == null || snapshot.entries().isEmpty()) {
            addHint(catalogLoading ? "正在获取在线品牌目录…" : "暂无可用的在线品牌目录，可点击「刷新目录」重试或使用本地导入。");
        } else {
            for (BrandCatalog.Entry entry : snapshot.entries()) addOnlineRow(entry);
        }
    }

    private void addSection(String title) {
        TextView header = new TextView(activity);
        header.setText(title);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        header.setTextColor(themeColor(android.R.attr.textColorPrimary, Color.DKGRAY));
        header.setPadding(0, activity.dp(14), 0, activity.dp(2));
        centerContent.addView(header);
    }

    private void addHint(String text) {
        TextView hint = new TextView(activity);
        hint.setText(text);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        hint.setPadding(0, activity.dp(6), 0, activity.dp(4));
        centerContent.addView(hint);
    }

    private void addInstalledRow(BrandConfig brand, String subtitle) {
        addInstalledRow(brand, subtitle, null, null);
    }

    private void addInstalledRow(BrandConfig brand, String subtitle, String extraButton, Runnable extraAction) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, activity.dp(7), 0, activity.dp(7));

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView title = new TextView(activity);
        title.setText(brand.name);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        activity.showBrandIcon(title, brand, 28);
        labels.addView(title);
        TextView detail = new TextView(activity);
        detail.setText(subtitle);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        detail.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        detail.setPadding(activity.dp(35), 0, 0, 0);
        labels.addView(detail);
        row.addView(labels);

        boolean current = brand == app.brand && !app.needsBrandSelection();
        Button use = makeButton(current ? "当前" : (app.needsBrandSelection() ? "使用" : "切换"), !current, () -> {
            if (current) return;
            activateBrand(brand);
        });
        row.addView(use);
        if (extraButton != null && extraAction != null) {
            boolean enabled = !tracker.hasActiveTask();
            row.addView(makeButton(extraButton, enabled, extraAction));
        }
        centerContent.addView(row);
    }

    private void addOnlineRow(BrandCatalog.Entry entry) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, activity.dp(8), 0, activity.dp(8));

        BrandConfig installed = installedFor(entry.id());
        BrandPack pack = installed == null ? null : installed.pack;
        BrandPack.OfficialState targetState = BrandResourceCenter.targetOfficialState(activity, entry, pack);
        boolean compatible = entry.minPhoneVersionCode() <= BuildConfig.VERSION_CODE;
        boolean currentSame = pack != null && pack.version() == entry.version();
        boolean newerInstalled = pack != null && pack.version() > entry.version();
        boolean officialBad = targetState.status() != BrandPack.OfficialStatus.MATCHED;
        boolean currentBrand = installed != null && !app.needsBrandSelection()
                && app.brand.external() && app.brand.id.equals(installed.id)
                && app.brand.pack != null && app.brand.pack.version() == pack.version();
        boolean hasInstalledIconDigest = pack != null && pack.icon() != null;
        File verifiedInstalledIcon = hasInstalledIconDigest ? BrandIcons.verifiedCached(activity, pack) : null;
        boolean needsSameVersionIconRepair = currentSame && hasInstalledIconDigest && verifiedInstalledIcon == null;
        boolean legacyMissingIconDigest = currentSame && !hasInstalledIconDigest;

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(activity);
        title.setText(entry.name());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        String rowIconTag = entry.id() + "@v" + entry.version();
        title.setTag(rowIconTag);
        Drawable icon = resolveOnlineRowIcon(entry, installed, verifiedInstalledIcon, title, rowIconTag);
        attachIcon(title, icon, 28);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        String downloadingId = tracker.downloadingBrandId();
        boolean busy = tracker.hasActiveTask();
        String actionLabel;
        boolean actionEnabled = true;
        Runnable action;
        if (!compatible) {
            actionLabel = "升级手机端";
            action = () -> activity.toast("需要升级口袋车控（最低构建号 " + entry.minPhoneVersionCode() + "）");
        } else if (newerInstalled) {
            actionLabel = "已安装更新版本";
            actionEnabled = false;
            action = null;
        } else if (busy && entry.id().equals(downloadingId)) {
            BrandResourceCenter.TaskHandle task = tracker.activeTask();
            actionLabel = task != null && task.kind() == BrandResourceCenter.TaskKind.REPAIR_ICON ? "修复中…" : "获取中…";
            actionEnabled = false;
            action = null;
        } else if (needsSameVersionIconRepair) {
            actionLabel = "修复图标";
            actionEnabled = !busy;
            action = () -> startIconRepair(installed, entry, "官网", true);
        } else if (legacyMissingIconDigest) {
            actionLabel = "需更新适配包";
            action = () -> activity.toast("已安装旧版包缺少图标摘要，请等待并更新新版适配包");
        } else if (currentSame && officialBad) {
            actionLabel = "查看安装指引";
            action = () -> showEntryInstallGuide(entry, installed, null);
        } else if (currentSame && currentBrand) {
            actionLabel = "当前";
            actionEnabled = false;
            action = null;
        } else if (currentSame) {
            actionLabel = "使用";
            action = () -> activateBrand(installed);
        } else if (officialBad) {
            actionLabel = "查看安装指引";
            actionEnabled = !busy;
            action = () -> showEntryInstallGuide(entry, installed, () -> startDownload(entry, "官网", true));
        } else if (installed != null) {
            actionLabel = "更新";
            actionEnabled = !busy;
            action = () -> startDownload(entry, "官网", true);
        } else {
            actionLabel = "获取";
            actionEnabled = !busy;
            action = () -> startDownload(entry, "官网", true);
        }
        top.addView(makeButton(actionLabel, actionEnabled, action));
        if (needsSameVersionIconRepair && !currentBrand) {
            top.addView(makeButton("使用", !busy, () -> activateBrand(installed)));
        }
        row.addView(top);

        String official = switch (targetState.status()) {
            case MATCHED -> currentSame ? "官方 App 已匹配" : "目标版本官方 App 匹配（导入时验签）";
            case NOT_INSTALLED -> "官方 App 未安装";
            case VERSION_MISMATCH -> "目标需要官方 " + entry.officialVersionName()
                    + "（已装 " + targetState.installedVersion() + "）";
            case UNRECOGNIZED -> pack == null ? "官方 App 待验签确认" : "官方 App 签名或版本无法识别";
        };
        if (pack != null && pack.version() < entry.version()) {
            BrandPack.OfficialState installedState = pack.officialState(activity.getPackageManager());
            if (installedState.status() != targetState.status() || pack.officialVersion() != entry.officialVersion()) {
                official += "；当前已装 v" + pack.version() + " 为"
                        + BrandResourceCenter.officialShortStatus(installedState);
            }
        }
        String installedText = newerInstalled ? "已安装 v" + pack.version() + "（较新）"
                : needsSameVersionIconRepair ? "已安装同版（图标待修复）"
                : legacyMissingIconDigest ? "已安装同版（旧包无图标摘要）"
                : currentSame ? "已安装同版"
                : pack != null ? "已安装 v" + pack.version() + "，可更新" : "未安装";
        TextView detail = new TextView(activity);
        detail.setText("v" + entry.version() + " · 官方 " + entry.officialVersionName() + " · " + entry.status()
                + " · " + official + " · " + installedText);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        detail.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        detail.setPadding(activity.dp(35), 0, 0, 0);
        row.addView(detail);
        TextView features = new TextView(activity);
        features.setText("支持：" + String.join("、", entry.features()));
        features.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        features.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        features.setPadding(activity.dp(35), 0, 0, 0);
        row.addView(features);
        centerContent.addView(row);
    }

    private Drawable resolveOnlineRowIcon(BrandCatalog.Entry entry, BrandConfig installed,
                                          File verifiedInstalledIcon, TextView targetView, String rowIconTag) {
        if (verifiedInstalledIcon != null) {
            Drawable drawable = decodeIconFile(verifiedInstalledIcon);
            if (drawable != null) return drawable;
        }
        File cachedPreview = BrandIcons.verifiedPreviewCached(activity, entry);
        if (cachedPreview != null) {
            Drawable drawable = decodeIconFile(cachedPreview);
            if (drawable != null) return drawable;
        }
        if (snapshot != null && snapshot.online()) {
            requestPreviewLogo(entry, targetView, rowIconTag);
        }
        String pkg = installed != null ? installed.packageName : entry.androidPackage();
        Drawable fallback = officialIcon(pkg);
        return fallback != null ? fallback : letterIcon(entry.name());
    }

    private void requestPreviewLogo(BrandCatalog.Entry entry, TextView targetView, String rowIconTag) {
        if (!previewInFlight.add(rowIconTag)) return;
        int expectedLife = tracker.lifecycleId();
        URL url = catalogUrl();
        previewExecutor.execute(() -> {
            try {
                File previewFile = BrandResourceCenter.loadOrFetchPreviewIcon(
                        activity, url, entry, true, () -> expectedLife != tracker.lifecycleId());
                if (previewFile == null || expectedLife != tracker.lifecycleId()) return;
                Bitmap bitmap = BitmapFactory.decodeFile(previewFile.getAbsolutePath());
                if (bitmap == null) return;
                activity.runOnUiThread(() -> {
                    if (!canDeliverToUi() || expectedLife != tracker.lifecycleId()) return;
                    if (centerDialog == null || !centerDialog.isShowing()) return;
                    if (!rowIconTag.equals(targetView.getTag())) return;
                    attachIcon(targetView, new BitmapDrawable(activity.getResources(), bitmap), 28);
                });
            } finally {
                previewInFlight.remove(rowIconTag);
            }
        });
    }

    private Drawable decodeIconFile(File file) {
        if (file == null) return null;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
        return bitmap == null ? null : new BitmapDrawable(activity.getResources(), bitmap);
    }

    private void activateBrand(BrandConfig selected) {
        boolean firstSelection = app.needsBrandSelection();
        if (!firstSelection && selected == app.brand) {
            activity.toast("当前正在使用" + selected.name);
            return;
        }
        if (centerDialog != null) centerDialog.dismiss();
        if (firstSelection) activity.selectBrand(selected);
        else activity.confirmBrandChange(selected);
    }

    private void startDownload(BrandCatalog.Entry entry, String source, boolean returnToCenter) {
        BrandResourceCenter.StartResult started = tracker.startTask(
                BrandResourceCenter.TaskKind.DOWNLOAD_PACK, entry.id(), entry.version());
        if (started.status() == BrandResourceCenter.StartStatus.DUPLICATE) return;
        if (started.status() == BrandResourceCenter.StartStatus.BUSY) {
            activity.toast("正在获取另一品牌适配包，请稍候");
            return;
        }
        BrandResourceCenter.TaskHandle task = started.task();
        render();
        URL url = catalogUrl();
        executor.execute(() -> {
            try {
                BrandResourceCenter.OnlinePrepared online = app.prepareOnlineBrandPack(url, entry, task::isCancelled);
                BrandPack.OfficialState officialState = online.prepared().pack().officialState(activity.getPackageManager());
                activity.runOnUiThread(() -> {
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    dismissCenterForNext();
                    if (online.prepared().alreadyInstalled()) {
                        BrandConfig installed = installedFor(entry.id());
                        if (installed != null && installed.pack.icon() != null
                                && BrandIcons.verifiedCached(activity, installed.pack) == null) {
                            showImportConfirm(new Candidate(entry, online.prepared(), online.iconBytes(),
                                    true, source, returnToCenter, officialState));
                        } else if (installed != null) {
                            showAlreadyInstalled(installed, returnToCenter);
                        } else {
                            showImportConfirm(new Candidate(entry, online.prepared(), online.iconBytes(),
                                    false, source, returnToCenter, officialState));
                        }
                    } else {
                        showImportConfirm(new Candidate(entry, online.prepared(), online.iconBytes(),
                                false, source, returnToCenter, officialState));
                    }
                });
            } catch (InterruptedIOException cancelled) {
                activity.runOnUiThread(() -> {
                    if (tracker.finishIfCurrent(task) && centerDialog != null) render();
                });
            } catch (Exception failure) {
                activity.runOnUiThread(() -> {
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    if (centerDialog != null) render();
                    activity.toast("获取失败 · " + message(failure));
                });
            }
        });
    }

    private void startIconRepair(BrandConfig installed, BrandCatalog.Entry entry,
                                 String source, boolean returnToCenter) {
        if (installed == null || installed.pack == null) return;
        BrandPack pack = installed.pack;
        if (pack.icon() == null) {
            activity.toast("当前适配包缺少图标摘要，请更新适配包");
            if (!returnToCenter) {
                dismissCenterForNext();
                showAlreadyInstalled(installed, false);
            }
            return;
        }
        String slug = pack.id().toLowerCase(Locale.ROOT);
        BrandResourceCenter.StartResult started = tracker.startTask(
                BrandResourceCenter.TaskKind.REPAIR_ICON, slug, pack.version());
        if (started.status() == BrandResourceCenter.StartStatus.DUPLICATE) return;
        if (started.status() == BrandResourceCenter.StartStatus.BUSY) {
            activity.toast("正在获取另一品牌资源，请稍候");
            return;
        }
        BrandResourceCenter.TaskHandle task = started.task();
        render();
        URL url = catalogUrl();
        executor.execute(() -> {
            try {
                byte[] iconBytes = app.downloadInstalledBrandIcon(url, pack, task::isCancelled);
                BrandPack.OfficialState officialState = pack.officialState(activity.getPackageManager());
                BrandPackStore.Prepared samePrepared = new BrandPackStore.Prepared(pack, new byte[0], true);
                activity.runOnUiThread(() -> {
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    dismissCenterForNext();
                    showImportConfirm(new Candidate(entry, samePrepared, iconBytes,
                            true, source, returnToCenter, officialState));
                });
            } catch (InterruptedIOException cancelled) {
                activity.runOnUiThread(() -> {
                    if (tracker.finishIfCurrent(task) && centerDialog != null) render();
                });
            } catch (Exception failure) {
                activity.runOnUiThread(() -> {
                    if (!canDeliverToUi() || !tracker.finishIfCurrent(task)) return;
                    activity.toast("修复图标失败 · " + message(failure));
                    if (centerDialog != null && centerDialog.isShowing()) {
                        render();
                    } else if (!returnToCenter) {
                        showAlreadyInstalled(installed, false);
                    }
                });
            }
        });
    }

    private void dismissCenterForNext() {
        if (centerDialog == null) return;
        AlertDialog closing = centerDialog;
        boolean previous = closingForTransition;
        closingForTransition = true;
        try {
            if (closing.isShowing()) closing.dismiss();
        } finally {
            closingForTransition = previous;
        }
    }

    private void showEntryInstallGuide(BrandCatalog.Entry entry, BrandConfig installed, Runnable retryDownload) {
        BrandPack installedPack = installed == null ? null : installed.pack;
        BrandPack.OfficialState targetState = BrandResourceCenter.targetOfficialState(activity, entry, installedPack);
        String detail = switch (targetState.status()) {
            case NOT_INSTALLED -> "未安装官方 App，目标版本 v" + entry.version() + " 需要 "
                    + entry.officialVersionName() + "（" + entry.officialVersion() + "）。";
            case VERSION_MISMATCH -> "已安装官方 App 版本 " + targetState.installedVersion()
                    + "，目标适配包 v" + entry.version() + " 需要 "
                    + entry.officialVersionName() + "（" + entry.officialVersion() + "）。";
            case UNRECOGNIZED -> "官方 App 签名或版本无法识别，目标适配包 v" + entry.version() + " 需要 "
                    + entry.officialVersionName() + "（" + entry.officialVersion() + "）。";
            case MATCHED -> "官方 App 版本与目标适配包 v" + entry.version() + " 匹配。";
        };
        if (installedPack != null && installedPack.version() < entry.version()) {
            BrandPack.OfficialState currentRuleState = installedPack.officialState(activity.getPackageManager());
            detail += "\n当前已安装适配包 v" + installedPack.version() + " 适配官方 App "
                    + BrandResourceCenter.officialVersionLabel(installedPack) + "（"
                    + BrandResourceCenter.officialShortStatus(currentRuleState) + "）。";
        }
        String message = detail + "\n\n请先安装或更新官方 App，并在官方 App 内登录、选择车辆。"
                + "\n适配包可以保存，但官方 App 未匹配时无法绑定官方小组件或启用车控。";
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle(entry.name() + " · 安装指引")
                .setMessage(message)
                .setPositiveButton("打开应用商店", (d, w) -> openMarket(entry.androidPackage()))
                .setNegativeButton("取消", null);
        if (retryDownload != null) {
            builder.setNeutralButton(installed == null ? "仍要获取适配包" : "仍要更新适配包",
                    (d, w) -> retryDownload.run());
        }
        AlertDialog dialog = builder.create();
        replaceAuxiliaryDialog(dialog);
        dialog.setOnDismissListener(d -> {
            if (auxiliaryDialog == dialog) auxiliaryDialog = null;
        });
        dialog.show();
    }

    private void showAlreadyInstalled(BrandConfig installed, boolean returnToCenter) {
        BrandPack pack = installed.pack;
        BrandPack.OfficialState state = pack.officialState(activity.getPackageManager());
        boolean hasIconDigest = pack.icon() != null;
        boolean iconVerified = hasIconDigest && BrandIcons.verifiedCached(activity, pack) != null;
        String iconHint = !hasIconDigest
                ? "\n\n当前旧版适配包缺少签名图标摘要，如需品牌图标请更新新版适配包。"
                : (!iconVerified ? "\n\n品牌图标尚未缓存或校验失败，可点击「修复图标」重新获取，不影响绑定与车控授权。"
                        : "\n\n无需重复导入。");
        String message = pack.name() + " 适配包 v" + pack.version() + " 已经安装。\n"
                + BrandResourceCenter.officialMessage(pack, state)
                + iconHint;
        boolean canUse = installed != app.brand && !app.needsBrandSelection();
        AtomicBoolean handled = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle("已安装当前版本")
                .setMessage(message)
                .setNegativeButton(canUse ? "取消" : "关闭", null);
        if (canUse) {
            builder.setPositiveButton("使用该品牌", (d, w) -> {
                handled.set(true);
                activateBrand(installed);
            });
        }
        if (hasIconDigest && !iconVerified) {
            builder.setNeutralButton("修复图标", (d, w) -> {
                handled.set(true);
                startIconRepair(installed, null, "官网", returnToCenter);
            });
        } else if (state.status() != BrandPack.OfficialStatus.MATCHED) {
            builder.setNeutralButton("查看安装指引", (d, w) -> {
                handled.set(true);
                showInstallGuide(pack, state, () -> showAlreadyInstalled(installed, returnToCenter));
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setCancelable(canUse || !app.needsBrandSelection());
        replaceAuxiliaryDialog(dialog);
        dialog.setOnDismissListener(d -> {
            if (auxiliaryDialog == dialog) auxiliaryDialog = null;
            if (handled.get() || closingForTransition) return;
            if (returnToCenter || app.needsBrandSelection()) show();
        });
        dialog.show();
    }

    private BrandResourceCenter.OperationPlan currentPlanFor(Candidate candidate) {
        BrandPack targetPack = candidate.prepared().pack();
        BrandPack installedPack = targetPack == null ? null : app.installedBrandPack(targetPack.id());
        boolean brandSelected = !app.needsBrandSelection();
        String currentBrandId = brandSelected && app.brand != null ? app.brand.id : "";
        return BrandResourceCenter.classifyOperation(
                targetPack, candidate.iconRepairOnly(), installedPack, brandSelected, currentBrandId);
    }

    private void showImportConfirm(Candidate candidate) {
        if (!canDeliverToUi()) return;
        BrandPack pack = candidate.prepared().pack();
        BrandResourceCenter.OperationPlan shownPlan = currentPlanFor(candidate);
        if (shownPlan.operation() == BrandResourceCenter.ImportOperation.ALREADY_INSTALLED) {
            BrandConfig installed = installedFor(pack.id());
            if (installed != null) {
                showAlreadyInstalled(installed, candidate.returnToCenter());
                return;
            }
        }
        if (!shownPlan.actionable()) {
            activity.toast("适配包版本状态已变化，请刷新后重试");
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            return;
        }
        BrandPack.OfficialState targetState = pack.officialState(activity.getPackageManager());
        BrandPack installedPack = app.installedBrandPack(pack.id());
        BrandPack.OfficialState installedState = installedPack == null ? null
                : installedPack.officialState(activity.getPackageManager());
        List<String> features = BrandResourceCenter.deriveFeatures(pack);
        String source = candidate.source();
        int expectedLife = tracker.lifecycleId();

        View view = buildConfirmView(pack, installedPack, candidate.iconBytes(), source,
                features, targetState, installedState, shownPlan.operation());
        AtomicBoolean committed = new AtomicBoolean(false);
        AtomicBoolean openingGuide = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder()
                .setView(view)
                .setNegativeButton("取消", null)
                .setPositiveButton(BrandResourceCenter.confirmationButtonLabel(shownPlan.operation()), null);
        if (targetState.status() != BrandPack.OfficialStatus.MATCHED) {
            builder.setNeutralButton("查看安装指引", null);
        }
        AlertDialog dialog = builder.create();
        replaceConfirmDialog(dialog);
        dialog.setOnShowListener(ignored -> {
            if (confirmDialog != dialog) return;
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (positive != null) positive.setOnClickListener(v -> {
                if (!committed.compareAndSet(false, true)) return;
                positive.setEnabled(false);
                dialog.dismiss();
                if (!canDeliverToUi() || expectedLife != tracker.lifecycleId()) return;
                commitCandidate(candidate, shownPlan);
            });
            Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (neutral != null) neutral.setOnClickListener(v -> {
                if (committed.get() || !openingGuide.compareAndSet(false, true)) return;
                dialog.dismiss();
                showInstallGuide(pack, targetState, () -> {
                    if (canDeliverToUi() && expectedLife == tracker.lifecycleId()) {
                        showImportConfirm(candidate);
                    }
                });
            });
        });
        dialog.setOnDismissListener(d -> {
            if (confirmDialog == dialog) confirmDialog = null;
            if (committed.get() || openingGuide.get() || closingForTransition) return;
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
        });
        dialog.show();
    }

    private void replaceConfirmDialog(AlertDialog next) {
        AlertDialog previousDialog = confirmDialog;
        confirmDialog = next;
        if (previousDialog != null && previousDialog != next && previousDialog.isShowing()) {
            boolean previousFlag = closingForTransition;
            closingForTransition = true;
            try {
                previousDialog.dismiss();
            } finally {
                closingForTransition = previousFlag;
            }
        }
    }

    private void replaceAuxiliaryDialog(AlertDialog next) {
        AlertDialog previousDialog = auxiliaryDialog;
        auxiliaryDialog = next;
        if (previousDialog != null && previousDialog != next && previousDialog.isShowing()) {
            boolean previousFlag = closingForTransition;
            closingForTransition = true;
            try {
                previousDialog.dismiss();
            } finally {
                closingForTransition = previousFlag;
            }
        }
    }

    private View buildConfirmView(BrandPack pack, BrandPack installedPack, byte[] iconBytes, String source,
                                  List<String> features, BrandPack.OfficialState targetState,
                                  BrandPack.OfficialState installedState,
                                  BrandResourceCenter.ImportOperation operation) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(activity.dp(22), activity.dp(14), activity.dp(22), activity.dp(4));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iconView = new ImageView(activity);
        Drawable icon = iconDrawable(pack, iconBytes);
        iconView.setImageDrawable(icon);
        int iconSize = activity.dp(48);
        header.addView(iconView, new LinearLayout.LayoutParams(iconSize, iconSize));
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(activity.dp(12), 0, 0, 0);
        TextView name = new TextView(activity);
        name.setText(pack.name());
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(name);
        TextView version = new TextView(activity);
        String versionLabel = (operation == BrandResourceCenter.ImportOperation.UPDATE_CURRENT_BRAND
                || operation == BrandResourceCenter.ImportOperation.UPDATE_OTHER_BRAND) && installedPack != null
                ? "适配包 v" + installedPack.version() + " → v" + pack.version()
                : operation == BrandResourceCenter.ImportOperation.REPAIR_ICON
                        ? "适配包 v" + pack.version() + "（同版补图）"
                        : "适配包 v" + pack.version();
        version.setText(versionLabel + " · " + source);
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        version.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        titles.addView(version);
        header.addView(titles);
        root.addView(header);

        StringBuilder message = new StringBuilder();
        message.append(BrandResourceCenter.officialComparisonMessage(
                pack, targetState, installedPack, installedState)).append('\n');
        if (features != null && !features.isEmpty()) {
            message.append("支持功能（已验签规则）：").append(String.join("、", features)).append('\n');
        }
        if (pack.minPhoneVersionCode() > 0) {
            message.append("最低手机版本：构建号 ").append(pack.minPhoneVersionCode())
                    .append("（当前 ").append(BuildConfig.VERSION_CODE).append("）\n");
        }
        if (!pack.changeNotes().isBlank() && operation != BrandResourceCenter.ImportOperation.REPAIR_ICON) {
            message.append("更新说明：").append(pack.changeNotes()).append('\n');
        }
        message.append('\n');
        if (targetState.status() != BrandPack.OfficialStatus.MATCHED
                && operation != BrandResourceCenter.ImportOperation.REPAIR_ICON) {
            message.append("官方 App 未匹配，可保存适配包，但禁止启用车控；请先安装或更新官方 App。\n");
        }
        message.append(BrandResourceCenter.confirmationNotice(operation)).append('\n');
        message.append("来源：").append(source).append("；签名与资源摘要已验证，未绕过官方 App 账号或云端授权。");

        TextView body = new TextView(activity);
        body.setText(message.toString());
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        body.setPadding(0, activity.dp(12), 0, activity.dp(4));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(220)));
        return root;
    }

    private void commitCandidate(Candidate candidate, BrandResourceCenter.OperationPlan shownPlan) {
        BrandPack pack = candidate.prepared().pack();
        if (pack == null || !pack.hasVerifiedPayload()
                || !pack.id().equals(shownPlan.targetBrandId())
                || !pack.payloadSha256().equals(shownPlan.targetPayloadSha256())) {
            activity.toast("待安装适配包校验状态无效，请重新获取");
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            return;
        }
        BrandResourceCenter.OperationPlan livePlan = currentPlanFor(candidate);
        if (!livePlan.equals(shownPlan)) {
            if (livePlan.actionable()) {
                activity.toast("当前品牌或已安装版本已变化，请重新核对确认信息");
                showImportConfirm(candidate);
            } else if (livePlan.operation() == BrandResourceCenter.ImportOperation.ALREADY_INSTALLED) {
                BrandConfig installed = installedFor(pack.id());
                if (installed != null) showAlreadyInstalled(installed, candidate.returnToCenter());
                else if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            } else {
                activity.toast("已安装版本发生变化，无法继续提交");
                if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            }
            return;
        }

        if (livePlan.operation() == BrandResourceCenter.ImportOperation.REPAIR_ICON) {
            try {
                app.repairBrandIcon(pack, candidate.iconBytes());
                activity.toast(pack.name() + "品牌图标已修复");
                if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            } catch (IOException | RuntimeException failure) {
                activity.toast("修复图标失败 · " + message(failure));
                if (candidate.returnToCenter() || app.needsBrandSelection()) show();
            }
            return;
        }

        boolean wasFirstSelection = app.needsBrandSelection();
        boolean updatesCurrent = livePlan.operation() == BrandResourceCenter.ImportOperation.UPDATE_CURRENT_BRAND;
        BrandPack.OfficialState liveOfficialState = pack.officialState(activity.getPackageManager());
        try {
            BrandPack installed = app.commitBrandPack(candidate.prepared(), candidate.iconBytes());
            if (updatesCurrent) {
                activity.toast("适配包已更新，请重新核对小组件并开启车控授权");
                activity.recreate();
                return;
            }
            BrandConfig config = app.brandOptions().stream().filter(item -> item.external()
                    && item.id.equals(installed.id())).findFirst().orElse(null);
            showImported(installed, config, candidate.source(), liveOfficialState,
                    wasFirstSelection, livePlan.operation());
        } catch (IOException | RuntimeException failure) {
            activity.toast("导入失败 · " + message(failure));
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
        }
    }

    private void showImported(BrandPack pack, BrandConfig config, String source,
                              BrandPack.OfficialState state, boolean wasFirstSelection,
                              BrandResourceCenter.ImportOperation operation) {
        boolean updatedOther = operation == BrandResourceCenter.ImportOperation.UPDATE_OTHER_BRAND;
        String title = updatedOther ? "已更新适配包" : "已导入适配包";
        String summary = updatedOther
                ? pack.name() + " 适配包已更新至 v" + pack.version() + "。"
                : pack.name() + " 适配包 v" + pack.version() + " 已导入。";
        String tail = updatedOther
                ? "当前品牌和车控授权保持不变。"
                : "导入后不会自动切换品牌或开启车控。";
        String message = summary + "\n"
                + BrandResourceCenter.officialMessage(pack, state)
                + "\n来源：" + source
                + "\n\n" + tail;
        AtomicBoolean switched = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle(title)
                .setMessage(message)
                .setNegativeButton("稍后使用", null);
        if (config != null) {
            builder.setPositiveButton(wasFirstSelection ? "使用该品牌" : "切换到该品牌", (d, w) -> {
                switched.set(true);
                if (wasFirstSelection) activity.selectBrand(config);
                else activity.confirmBrandChange(config);
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setCancelable(!wasFirstSelection);
        replaceAuxiliaryDialog(dialog);
        dialog.setOnDismissListener(d -> {
            if (auxiliaryDialog == dialog) auxiliaryDialog = null;
            if (!switched.get() && !closingForTransition && wasFirstSelection) show();
        });
        dialog.show();
    }

    private void showInstallGuide(BrandPack pack, BrandPack.OfficialState state, Runnable afterDismiss) {
        String message = BrandResourceCenter.officialMessage(pack, state)
                + "\n\n请先安装或更新官方 App，并在官方 App 内登录、选择车辆。"
                + "\n适配包可以保存，但官方 App 未匹配时无法绑定官方小组件或启用车控。";
        AtomicBoolean after = new AtomicBoolean(true);
        AtomicBoolean openMarket = new AtomicBoolean(false);
        AlertDialog dialog = activity.dialogBuilder()
                .setTitle(pack.name() + " · 安装指引")
                .setMessage(message)
                .setPositiveButton("打开应用商店", (d, w) -> openMarket.set(true))
                .setNegativeButton("关闭", null)
                .create();
        replaceAuxiliaryDialog(dialog);
        dialog.setOnDismissListener(d -> {
            if (auxiliaryDialog == dialog) auxiliaryDialog = null;
            if (openMarket.get()) openMarket(pack.packageName());
            if (!closingForTransition && after.compareAndSet(true, false) && afterDismiss != null
                    && canDeliverToUi()) {
                afterDismiss.run();
            }
        });
        dialog.show();
    }

    private void openMarket(String packageName) {
        if (packageName == null || packageName.isBlank()) {
            activity.toast("请手动安装官方 App");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException missing) {
            activity.toast("未找到应用商店，请手动安装官方 App（" + packageName + "）");
        }
    }

    private BrandConfig installedFor(String id) {
        String upper = id.toUpperCase(Locale.ROOT);
        for (BrandConfig config : app.brandOptions()) {
            if (config.external() && config.id.equals(upper)) return config;
        }
        return null;
    }

    private Drawable iconDrawable(BrandPack pack, byte[] iconBytes) {
        if (iconBytes != null) {
            Bitmap bitmap = BitmapFactory.decodeByteArray(iconBytes, 0, iconBytes.length);
            if (bitmap != null) return new BitmapDrawable(activity.getResources(), bitmap);
        }
        if (pack != null) {
            File cached = BrandIcons.verifiedCached(activity, pack);
            if (cached != null) {
                Bitmap bitmap = BitmapFactory.decodeFile(cached.getAbsolutePath());
                if (bitmap != null) return new BitmapDrawable(activity.getResources(), bitmap);
            }
            Drawable official = officialIcon(pack.packageName());
            if (official != null) return official;
            return letterIcon(pack.name());
        }
        return letterIcon("车");
    }

    private Drawable officialIcon(String packageName) {
        if (packageName == null) return null;
        PackageManager packages = activity.getPackageManager();
        try {
            Intent launcher = packages.getLaunchIntentForPackage(packageName);
            if (launcher != null) {
                Drawable icon = packages.getActivityIcon(launcher);
                if (icon != null && !isDefaultIcon(packages, icon)) return icon;
            }
            Drawable icon = packages.getApplicationIcon(packageName);
            if (icon != null && !isDefaultIcon(packages, icon)) return icon;
        } catch (PackageManager.NameNotFoundException ignored) {
            // Fall back to the brand initial placeholder.
        }
        return null;
    }

    private static boolean isDefaultIcon(PackageManager packages, Drawable icon) {
        if (android.os.Build.VERSION.SDK_INT >= 30) return packages.isDefaultApplicationIcon(icon);
        Drawable.ConstantState state = icon.getConstantState();
        return state != null && state.equals(packages.getDefaultActivityIcon().getConstantState());
    }

    private Drawable letterIcon(String name) {
        int size = activity.dp(96);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        background.setColor(Color.rgb(42, 52, 64));
        canvas.drawRoundRect(new RectF(0, 0, size, size), size * 0.22f, size * 0.22f, background);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(size * 0.46f);
        String initial = name == null || name.isBlank() ? "车" : name.substring(0, 1);
        Paint.FontMetrics metrics = text.getFontMetrics();
        canvas.drawText(initial, size / 2f, size / 2f - (metrics.ascent + metrics.descent) / 2f, text);
        return new BitmapDrawable(activity.getResources(), bitmap);
    }

    private void attachIcon(TextView view, Drawable icon, int sizeDp) {
        int size = activity.dp(sizeDp);
        icon.setBounds(0, 0, size, size);
        view.setCompoundDrawablePadding(activity.dp(7));
        view.setCompoundDrawablesRelative(icon, null, null, null);
    }

    private Button makeButton(String text, boolean enabled, Runnable action) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        button.setAllCaps(false);
        button.setEnabled(enabled);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(activity.dp(10), activity.dp(4), activity.dp(10), activity.dp(4));
        button.setOnClickListener(v -> {
            if (enabled && action != null) action.run();
        });
        return button;
    }

    private boolean canDeliverToUi() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private int themeColor(int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (!activity.getTheme().resolveAttribute(attr, value, true)) return fallback;
        if (value.resourceId != 0) return activity.getColor(value.resourceId);
        return value.data;
    }

    private URL catalogUrl() {
        try {
            return new URL(BuildConfig.BRAND_CATALOG_URL);
        } catch (MalformedURLException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String message(Throwable failure) {
        String value = failure == null ? null : failure.getMessage();
        return value == null || value.isBlank() ? "未知错误" : value;
    }

    private record Candidate(BrandCatalog.Entry entry, BrandPackStore.Prepared prepared,
                             byte[] iconBytes, boolean iconRepairOnly, String source,
                             boolean returnToCenter, BrandPack.OfficialState initialOfficialState) {}
}