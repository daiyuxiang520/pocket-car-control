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

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Brand selection, online resource center, local import confirmation and App Link handling. */
final class BrandCenterUi {
    private static final String CATALOG_PATH_PREFIX = "/import/brand/";

    private final MainActivity activity;
    private final GarageApp app;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private AlertDialog centerDialog;
    private LinearLayout centerContent;
    private BrandCatalog.Snapshot snapshot;
    private boolean catalogLoading;
    private int session;
    private String downloadingId;
    private boolean viaLink;
    private String pendingLinkId;
    private boolean closingForConfirm;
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
        session++;
        if (centerDialog != null) centerDialog.dismiss();
        executor.shutdownNow();
    }

    void show() {
        showInternal(false, null);
    }

    void openLink(String brandId) {
        showInternal(true, brandId);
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
        try (InputStream input = activity.getContentResolver().openInputStream(data.getData())) {
            byte[] bytes = BrandCatalog.readBounded(input, BrandPackStore.MAX_BYTES);
            BrandPackStore.Prepared prepared = app.prepareLocalBrandPack(bytes);
            if (prepared.alreadyInstalled()) {
                BrandConfig installed = installedFor(prepared.pack().id());
                if (installed != null) showAlreadyInstalled(installed, returnToCenter);
                else showImportConfirm(new Candidate(null, prepared, null, "本地文件", returnToCenter));
            } else {
                showImportConfirm(new Candidate(null, prepared, null, "本地文件", returnToCenter));
            }
        } catch (IOException | RuntimeException invalid) {
            activity.toast("导入失败 · " + message(invalid));
            if (returnToCenter) show();
        }
    }

    private void showInternal(boolean link, String linkId) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (centerDialog != null && centerDialog.isShowing()) centerDialog.dismiss();
        session++;
        viaLink = link;
        pendingLinkId = linkId;
        snapshot = null;
        catalogLoading = true;
        downloadingId = null;
        buildDialog();
        centerDialog.show();
        loadCatalog();
    }

    private void buildDialog() {
        centerContent = new LinearLayout(activity);
        centerContent.setOrientation(LinearLayout.VERTICAL);
        centerContent.setPadding(activity.dp(22), activity.dp(8), activity.dp(22), activity.dp(10));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(centerContent);
        AlertDialog.Builder builder = activity.dialogBuilder()
                .setTitle("品牌资源中心")
                .setView(scroll)
                .setPositiveButton("刷新目录", null)
                .setNeutralButton("导入本地适配包", null);
        boolean firstSelection = app.needsBrandSelection();
        if (!firstSelection) builder.setNegativeButton("关闭", null);
        centerDialog = builder.create();
        if (!firstSelection) centerDialog.setCancelable(true);
        else centerDialog.setCancelable(false);
        centerDialog.setOnShowListener(dialog -> {
            Button refresh = centerDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (refresh != null) refresh.setOnClickListener(v -> loadCatalog());
            Button local = centerDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (local != null) local.setOnClickListener(v -> {
                localPickerReturnToCenter = true;
                boolean opened = activity.openBrandPack();
                if (opened) {
                    centerDialog.dismiss();
                } else {
                    localPickerReturnToCenter = false;
                }
            });
        });
        centerDialog.setOnDismissListener(d -> {
            session++;
            if (!closingForConfirm) {
                pendingLinkId = null;
                viaLink = false;
            }
            centerDialog = null;
            centerContent = null;
        });
        render();
    }

    private void loadCatalog() {
        if (centerDialog == null || !centerDialog.isShowing()) return;
        int generation = ++session;
        catalogLoading = true;
        render();
        URL url = catalogUrl();
        executor.execute(() -> {
            BrandCatalog.Snapshot loaded = BrandCatalog.load(activity, url);
            activity.runOnUiThread(() -> {
                if (generation != session || activity.isFinishing() || activity.isDestroyed()) return;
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
            dismissForNext();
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
        if (downloadingId != null) {
            BrandCatalog.Entry active = snapshot == null ? null : snapshot.entries().stream()
                    .filter(item -> item.id().equals(downloadingId)).findFirst().orElse(null);
            statusText += "\n正在获取" + (active == null ? "适配包" : "「" + active.name() + "」") + "并校验签名与图标…";
        }
        status.setText(statusText);
        centerContent.addView(status);

        addSection("内置品牌");
        for (BrandConfig brand : BrandConfig.options()) addInstalledRow(brand, "内置品牌", false);

        List<BrandConfig> external = new ArrayList<>();
        for (BrandConfig brand : app.brandOptions()) if (brand.external()) external.add(brand);
        addSection("已安装适配包");
        if (external.isEmpty()) addHint("尚未导入外置品牌适配包。可使用下方在线目录或本地文件导入。");
        else for (BrandConfig brand : external) {
            BrandCatalog.Entry update = snapshot == null ? null : snapshot.entries().stream()
                    .filter(item -> item.id().equals(brand.pack.id().toLowerCase(Locale.ROOT))
                            && item.version() > brand.pack.version()).findFirst().orElse(null);
            String subtitle = "v" + brand.pack.version() + " · 官方 " + brand.pack.officialVersionName()
                    + "（" + brand.pack.officialVersion() + "） · 已安装"
                    + (update == null ? "" : " · 可更新至 v" + update.version());
            String extra = update == null ? null : "更新 v" + update.version();
            Runnable updateAction = update == null ? null : () -> {
                if (update.minPhoneVersionCode() > BuildConfig.VERSION_CODE) {
                    activity.toast("请先升级口袋车控后再更新");
                } else {
                    startDownload(update, "官网", true);
                }
            };
            addInstalledRow(brand, subtitle, true, extra, updateAction);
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

    private void addInstalledRow(BrandConfig brand, String subtitle, boolean external) {
        addInstalledRow(brand, subtitle, external, null, null);
    }

    private void addInstalledRow(BrandConfig brand, String subtitle, boolean external,
                                 String extraButton, Runnable extraAction) {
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
            boolean enabled = downloadingId == null;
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
        BrandPack.OfficialState state = pack == null
                ? BrandResourceCenter.catalogOfficialState(activity, entry)
                : pack.officialState(activity.getPackageManager());
        boolean compatible = entry.minPhoneVersionCode() <= BuildConfig.VERSION_CODE;
        boolean currentSame = pack != null && pack.version() == entry.version();
        boolean newerInstalled = pack != null && pack.version() > entry.version();
        boolean officialBad = state.status() != BrandPack.OfficialStatus.MATCHED;
        boolean currentBrand = installed != null && app.brand.external() && app.brand.id.equals(installed.id)
                && app.brand.pack != null && app.brand.pack.version() == pack.version();

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Drawable icon = installed != null ? activity.brandIcon(installed)
                : officialIcon(entry.androidPackage());
        if (icon == null) icon = letterIcon(entry.name());
        TextView title = new TextView(activity);
        title.setText(entry.name());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        attachIcon(title, icon, 28);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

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
            boolean update = installed != null;
            action = () -> showEntryInstallGuide(entry, installed,
                    () -> startDownload(entry, "官网", true));
        } else if (downloadingId != null) {
            actionLabel = downloadingId.equals(entry.id()) ? "获取中…" : "获取";
            actionEnabled = false;
            action = null;
        } else if (installed != null) {
            actionLabel = "更新";
            action = () -> startDownload(entry, "官网", true);
        } else {
            actionLabel = "获取";
            action = () -> startDownload(entry, "官网", true);
        }
        if (downloadingId != null && !(actionLabel.equals("使用") || actionLabel.equals("查看安装指引")
                || actionLabel.equals("当前") || actionLabel.equals("已安装更新版本") || actionLabel.equals("升级手机端"))) {
            actionEnabled = false;
        }
        Button button = makeButton(actionLabel, actionEnabled, action);
        top.addView(button);
        row.addView(top);

        String official = switch (state.status()) {
            case MATCHED -> pack == null ? "官方 App 版本匹配（导入时验签）" : "官方 App 已匹配";
            case NOT_INSTALLED -> "官方 App 未安装";
            case VERSION_MISMATCH -> "官方 App 版本不匹配（已装 " + state.installedVersion() + "）";
            case UNRECOGNIZED -> pack == null ? "官方 App 待验签确认" : "官方 App 无法识别";
        };
        String installedText = newerInstalled ? "已安装 v" + pack.version() + "（较新）"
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
        if (downloadingId != null) {
            activity.toast("正在获取另一品牌适配包，请稍候");
            return;
        }
        downloadingId = entry.id();
        int generation = session;
        render();
        executor.execute(() -> {
            try {
                BrandResourceCenter.OnlinePrepared online = app.prepareOnlineBrandPack(catalogUrl(), entry);
                activity.runOnUiThread(() -> {
                    if (generation != session || activity.isFinishing() || activity.isDestroyed()) return;
                    downloadingId = null;
                    dismissForNext();
                    if (online.prepared().alreadyInstalled()) {
                        BrandConfig installed = installedFor(entry.id());
                        if (installed != null) showAlreadyInstalled(installed, returnToCenter);
                        else showImportConfirm(new Candidate(entry, online.prepared(), online.iconBytes(), source, returnToCenter));
                    } else {
                        showImportConfirm(new Candidate(entry, online.prepared(), online.iconBytes(), source, returnToCenter));
                    }
                });
            } catch (Exception failure) {
                activity.runOnUiThread(() -> {
                    if (generation != session || activity.isFinishing() || activity.isDestroyed()) return;
                    downloadingId = null;
                    if (centerDialog != null) render();
                    activity.toast("获取失败 · " + message(failure));
                });
            }
        });
    }

    private void dismissForNext() {
        closingForConfirm = true;
        if (centerDialog != null) centerDialog.dismiss();
        closingForConfirm = false;
    }

    private void showEntryInstallGuide(BrandCatalog.Entry entry, BrandConfig installed, Runnable retryDownload) {
        BrandPack.OfficialState state = installed == null
                ? BrandResourceCenter.catalogOfficialState(activity, entry)
                : installed.pack.officialState(activity.getPackageManager());
        String detail = switch (state.status()) {
            case NOT_INSTALLED -> "未安装官方 App，需要 " + entry.officialVersionName()
                    + "（" + entry.officialVersion() + "）。";
            case VERSION_MISMATCH -> "已安装版本 " + state.installedVersion() + "，需要 "
                    + entry.officialVersionName() + "（" + entry.officialVersion() + "）。";
            case UNRECOGNIZED -> "官方 App 签名或版本无法识别，需要 " + entry.officialVersionName()
                    + "（" + entry.officialVersion() + "）。";
            case MATCHED -> "官方 App 版本匹配。";
        };
        String message = detail + "\n\n请先安装或更新官方 App，并在官方 App 内登录、选择车辆。"
                + "\n适配包可以保存，但官方 App 未匹配时无法绑定官方小组件或启用车控。";
        AtomicBoolean proceed = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle(entry.name() + " · 安装指引")
                .setMessage(message)
                .setPositiveButton("打开应用商店", (d, w) -> openMarket(entry.androidPackage()))
                .setNegativeButton("取消", null);
        if (retryDownload != null) {
            builder.setNeutralButton(installed == null ? "仍要获取适配包" : "仍要更新适配包", (d, w) -> {
                proceed.set(true);
                startDownload(entry, "官网", true);
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(d -> {
            if (proceed.get() && retryDownload != null && centerDialog == null) {
                // startDownload was invoked before dismiss; it renders the active dialog if still open.
            }
        });
        dialog.show();
    }

    private void showAlreadyInstalled(BrandConfig installed, boolean returnToCenter) {
        BrandPack pack = installed.pack;
        BrandPack.OfficialState state = pack.officialState(activity.getPackageManager());
        String message = pack.name() + " 适配包 v" + pack.version() + " 已经安装。\n"
                + BrandResourceCenter.officialMessage(pack, state)
                + "\n\n无需重复导入。";
        boolean canUse = installed != app.brand && !app.needsBrandSelection();
        AtomicBoolean used = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle("已安装当前版本")
                .setMessage(message)
                .setNegativeButton(canUse ? "取消" : "关闭", null);
        if (canUse) {
            builder.setPositiveButton("使用该品牌", (d, w) -> {
                used.set(true);
                activateBrand(installed);
            });
        }
        if (state.status() != BrandPack.OfficialStatus.MATCHED) {
            builder.setNeutralButton("查看安装指引", (d, w) -> showInstallGuide(pack, state,
                    () -> showAlreadyInstalled(installed, returnToCenter)));
        }
        AlertDialog dialog = builder.create();
        dialog.setCancelable(canUse);
        dialog.setOnDismissListener(d -> {
            if (used.get()) return;
            if (returnToCenter || app.needsBrandSelection()) show();
        });
        dialog.show();
    }

    private void showImportConfirm(Candidate candidate) {
        BrandPack pack = candidate.prepared().pack();
        BrandPack.OfficialState state = pack.officialState(activity.getPackageManager());
        BrandConfig previous = installedFor(pack.id());
        boolean update = previous != null && previous.pack.version() < pack.version();
        List<String> features = candidate.entry() != null && candidate.entry().features() != null
                ? candidate.entry().features() : deriveFeatures(pack);
        String source = candidate.source();

        View view = buildConfirmView(pack, candidate.iconBytes(), source, features, state, update);
        AtomicBoolean committed = new AtomicBoolean(false);
        AtomicBoolean openingGuide = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder()
                .setView(view)
                .setNegativeButton("取消", null)
                .setPositiveButton(update ? "确认更新" : "确认导入", (d, w) -> commitCandidate(candidate, state));
        if (state.status() != BrandPack.OfficialStatus.MATCHED) {
            builder.setNeutralButton("查看安装指引", null);
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (positive != null) positive.setOnClickListener(v -> {
                committed.set(true);
                dialog.dismiss();
                commitCandidate(candidate, state);
            });
            Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (neutral != null) neutral.setOnClickListener(v -> {
                openingGuide.set(true);
                dialog.dismiss();
                showInstallGuide(pack, state, () -> showImportConfirm(candidate));
            });
        });
        dialog.setOnDismissListener(d -> {
            if (committed.get() || openingGuide.get()) return;
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
        });
        dialog.show();
    }

    private View buildConfirmView(BrandPack pack, byte[] iconBytes, String source, List<String> features,
                                  BrandPack.OfficialState state, boolean update) {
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
        version.setText("适配包 v" + pack.version() + " · " + source);
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        version.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.GRAY));
        titles.addView(version);
        header.addView(titles);
        root.addView(header);

        StringBuilder message = new StringBuilder();
        message.append(BrandResourceCenter.officialMessage(pack, state)).append('\n');
        if (features != null && !features.isEmpty()) {
            message.append("支持动作：").append(String.join("、", features)).append('\n');
        }
        message.append("最低手机版本：构建号 ").append(pack.minPhoneVersionCode())
                .append("（当前 ").append(BuildConfig.VERSION_CODE).append("）\n");
        if (!pack.changeNotes().isBlank()) message.append("更新说明：").append(pack.changeNotes()).append('\n');
        message.append('\n');
        if (state.status() != BrandPack.OfficialStatus.MATCHED) {
            message.append("官方 App 未匹配，可保存适配包，但禁止启用车控；请先安装或更新官方 App。\n");
        }
        if (update) {
            message.append("这是当前品牌的升级包：确认后会取消旧确认和旧令牌，并重新开启车控授权；")
                    .append("官方组件身份相同会保留系统小组件绑定，规则变化后需要重新核对。\n");
        } else {
            message.append("导入后不会自动切换品牌，也不会自动开启车控。\n");
        }
        message.append("来源：").append(source).append("；适配包签名已验证，未绕过官方 App 账号或云端授权。");

        TextView body = new TextView(activity);
        body.setText(message.toString());
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        body.setPadding(0, activity.dp(12), 0, activity.dp(4));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(220)));
        return root;
    }

    private void commitCandidate(Candidate candidate, BrandPack.OfficialState state) {
        BrandPack pack = candidate.prepared().pack();
        boolean wasFirstSelection = app.needsBrandSelection();
        BrandConfig old = app.brand;
        boolean updatesCurrent = old != null && old.external() && old.id.equals(pack.id())
                && old.pack != null && old.pack.version() < pack.version();
        try {
            BrandPack installed = app.commitBrandPack(candidate.prepared(), candidate.iconBytes());
            if (updatesCurrent) {
                activity.toast("适配包已更新，请重新核对小组件并开启车控授权");
                activity.recreate();
                return;
            }
            BrandConfig config = app.brandOptions().stream().filter(item -> item.external()
                    && item.id.equals(installed.id())).findFirst().orElse(null);
            showImported(installed, config, candidate.source(), state, wasFirstSelection);
        } catch (IOException | RuntimeException failure) {
            activity.toast("导入失败 · " + message(failure));
            if (candidate.returnToCenter() || app.needsBrandSelection()) show();
        }
    }

    private void showImported(BrandPack pack, BrandConfig config, String source,
                              BrandPack.OfficialState state, boolean wasFirstSelection) {
        String message = pack.name() + " 适配包 v" + pack.version() + " 已导入。\n"
                + BrandResourceCenter.officialMessage(pack, state)
                + "\n来源：" + source
                + "\n\n导入不会自动切换品牌，也不会自动开启车控。";
        AtomicBoolean switched = new AtomicBoolean(false);
        AlertDialog.Builder builder = activity.dialogBuilder().setTitle("已导入适配包")
                .setMessage(message)
                .setNegativeButton("稍后使用", null);
        if (config != null) {
            builder.setPositiveButton(wasFirstSelection ? "使用该品牌" : "切换到该品牌", (d, w) -> {
                switched.set(true);
                activity.selectBrand(config);
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setCancelable(!wasFirstSelection);
        dialog.setOnDismissListener(d -> {
            if (!switched.get() && wasFirstSelection) show();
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
        dialog.setOnDismissListener(d -> {
            if (openMarket.get()) openMarket(pack.packageName());
            if (after.compareAndSet(true, false) && afterDismiss != null
                    && !activity.isFinishing() && !activity.isDestroyed()) {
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

    private List<String> deriveFeatures(BrandPack pack) {
        List<String> features = new ArrayList<>();
        features.add("车况");
        if (pack.controls() != null && pack.controls().actionLabels() != null) {
            for (String label : pack.controls().actionLabels().values()) {
                if (label != null && !label.isBlank() && !features.contains(label)) features.add(label);
            }
        } else if (pack.ownerButtons() != null) {
            for (String label : List.of("车锁", "空调", "寻车", "切换车窗")) {
                if (!features.contains(label)) features.add(label);
            }
        }
        if (!features.contains("语音")) features.add("语音");
        return features;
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
            java.io.File cached = BrandIcons.verifiedCached(activity, pack);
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
                             byte[] iconBytes, String source, boolean returnToCenter) {}
}