package io.github.aaxianyu.mainscreenswitch;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Surface;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String TAG = "MainScreenSwitch";
    private static int PRIMARY = Color.parseColor("#0B57D0");
    private static int PRIMARY_CONTAINER = Color.parseColor("#D3E3FD");
    private static int ON_PRIMARY_CONTAINER = Color.parseColor("#041E49");
    private static int ON_SURFACE = Color.parseColor("#1A1B1F");
    private static int ON_SURFACE_VARIANT = Color.parseColor("#44474F");
    private static int OUTLINE = Color.parseColor("#74777F");
    private static int ON_PRIMARY = Color.parseColor("#FFFFFF");
    private static int SURFACE = Color.parseColor("#FAFAFA");
    private static int CARD = Color.parseColor("#FFFFFF");
    private static int BORDER = Color.parseColor("#E3E6EE");
    private static final int CONFIRM_SECONDS = 10;
    private static final int REFRESH_MS = 5000;

    private TextView statusValue;
    private TextView chipRes, chipDpi, chipFold, chipCutout;
    private Button toggleBtn;
    private TextView logView;
    private ScrollView logScroll;
    private ScrollView outerScroll;
    private final List<Button> resSeg = new ArrayList<>();
    private final List<Button> dpiSeg = new ArrayList<>();
    private final List<Button> foldSeg = new ArrayList<>();
    private final List<Button> backendSeg = new ArrayList<>();
    private final List<Button> cutSeg = new ArrayList<>();
    private final List<Button> rotSeg = new ArrayList<>();
    private final List<Button> ftrSeg = new ArrayList<>();
    private String lastFoldText = "默认";
    private boolean currentSwapped;
    private boolean switching;
    private TextView infoView;
    private String posturePart = "姿态 —";
    private String screenPart = "主屏 —";
    private SensorManager sensorManager;
    private Sensor hingeSensor;
    private volatile float hingeAngle = -1f;
    private boolean waitingFold;
    private boolean logTouching;
    private boolean logHasContent;
    private float downY;
    private float createdScrollY;
    private boolean logLockedInner;
    private String lastResLabel;
    private String lastDpiLabel;
    private List<Button> prevSegGroup;
    private Button prevSegButton;
    private TextView resTitle, resHelper, dpiHelper;
    private TextView noteView;
    private Dialog foldTipDialog;
    private DisplayManager displayManager;

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
            updateScreenState();
        }

        @Override
        public void onDisplayRemoved(int displayId) {
            updateScreenState();
        }

        @Override
        public void onDisplayChanged(int displayId) {
            updateScreenState();
        }
    };

    private final SensorEventListener hingeListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            float angle = event.values[0];
            hingeAngle = angle;
            boolean folded = angle < 30f;
            boolean opened = angle > 150f;
            String label = folded ? "折叠" : opened ? "展开" : "半开";
            posturePart = "姿态：" + label + "（" + Math.round(angle) + "°）";
            updateInfo();
            if (waitingFold && folded) {
                waitingFold = false;
                handler.removeCallbacks(foldTimeout);
                dismissFoldTip();
                appendLog("检测到已合上，开始切换…");
                startSwap(false);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    private final Runnable foldTimeout = () -> {
        if (!waitingFold) return;
        waitingFold = false;
        switching = false;
        toggleBtn.setEnabled(true);
        toggleBtn.setText("切换为外屏主显示");
        dismissFoldTip();
        appendLog("等待合上超时，已取消。请合上手机后重试。");
    };
    private EditText wInput, hInput, dpiInput;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean resumed;
    private final Runnable refreshLoop = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            refreshStatus(true);
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    private String pendingLabel;
    private boolean awaitingShizukuGrant;
    private String pendingRevertCmd;
    private Runnable pendingPrefRestore;
    private Dialog confirmDialog;
    private TextView confirmMessage;
    private ProgressBar confirmProgress;
    private String pendingBaseMsg;
    private int confirmLeft;
    private final Runnable confirmTick = new Runnable() {
        @Override
        public void run() {
            if (pendingLabel == null) return;
            confirmLeft--;
            if (confirmLeft <= 0) {
                String label = pendingLabel;
                String revert = pendingRevertCmd;
                Runnable restorePref = pendingPrefRestore;
                clearPending();
                if (confirmDialog != null && confirmDialog.isShowing()) confirmDialog.dismiss();
                appendLog("超时未确认，自动还原：" + label);
                restorePrevSelection();
                if (restorePref != null) restorePref.run();
                if (revert != null) execBg(revert, "还原 " + label);
                return;
            }
            if (confirmMessage != null && pendingBaseMsg != null) {
                confirmMessage.setText(pendingBaseMsg.replace("__SEC__", String.valueOf(confirmLeft)));
            }
            if (confirmProgress != null) confirmProgress.setProgress(confirmLeft);
            handler.postDelayed(this, 1000);
        }
    };

    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener shizukuPermissionListener =
            (requestCode, grantResult) -> runOnUiThread(() -> {
                boolean granted = grantResult == PackageManager.PERMISSION_GRANTED;
                if (granted && awaitingShizukuGrant) {
                    awaitingShizukuGrant = false;
                    prefs().edit().putString("backend", "shizuku").apply();
                }
                appendLog(granted ? "Shizuku 授权成功。" : "Shizuku 未授权：命令不会执行，请点允许。");
                refreshStatus(true);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            SURFACE = Color.parseColor("#121317");
            CARD = Color.parseColor("#1E2026");
            BORDER = Color.parseColor("#2E3138");
            ON_SURFACE = Color.parseColor("#E4E6EB");
            ON_SURFACE_VARIANT = Color.parseColor("#B4B8C1");
            OUTLINE = Color.parseColor("#8A8F9A");
            PRIMARY = Color.parseColor("#A8C7FA");
            ON_PRIMARY = Color.parseColor("#062E6F");
            PRIMARY_CONTAINER = Color.parseColor("#0842A0");
            ON_PRIMARY_CONTAINER = Color.parseColor("#D3E3FD");
        } else {
            SURFACE = Color.parseColor("#FAFAFA");
            CARD = Color.parseColor("#FFFFFF");
            BORDER = Color.parseColor("#E3E6EE");
            ON_SURFACE = Color.parseColor("#1A1B1F");
            ON_SURFACE_VARIANT = Color.parseColor("#44474F");
            OUTLINE = Color.parseColor("#74777F");
            PRIMARY = Color.parseColor("#0B57D0");
            ON_PRIMARY = Color.parseColor("#FFFFFF");
            PRIMARY_CONTAINER = Color.parseColor("#D3E3FD");
            ON_PRIMARY_CONTAINER = Color.parseColor("#041E49");
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(SURFACE));
        int sysUi = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (!dark) sysUi |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(sysUi);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10) + statusBarHeight(), dp(18), dp(16));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(4), dp(18), dp(10));
        TextView appTitle = text(header, "主屏切换", 22, ON_SURFACE);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(header);

        LinearLayout statusCard = card(root);
        text(statusCard, "当前状态", 15, ON_SURFACE_VARIANT);
        statusValue = text(statusCard, "—", 26, ON_SURFACE);
        statusValue.setTypeface(Typeface.DEFAULT_BOLD);
        toggleBtn = filledButton("切换");
        toggleBtn.setOnClickListener(v -> onToggle());
        statusCard.addView(toggleBtn);

        Button presetBtn = new Button(this);
        presetBtn.setText("切换参数");
        presetBtn.setTextSize(15);
        presetBtn.setTextColor(PRIMARY);
        GradientDrawable presetBg = new GradientDrawable();
        presetBg.setColor(Color.TRANSPARENT);
        presetBg.setCornerRadius(dp(999));
        presetBg.setStroke(dp(1), OUTLINE);
        presetBtn.setBackground(presetBg);
        presetBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams presetLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetLp.setMargins(0, dp(10), 0, dp(6));
        presetBtn.setLayoutParams(presetLp);
        presetBtn.setOnClickListener(v -> startActivity(new Intent(this, PresetActivity.class)));
        infoView = text(statusCard, "姿态：— | 主屏：— | 方向：—", 13, ON_SURFACE_VARIANT);
        infoView.setPadding(0, 0, 0, dp(6));
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        hingeSensor = sensorManager != null
                ? sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) : null;
        displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        updateScreenState();
        LinearLayout chips1 = new LinearLayout(this);
        chips1.setOrientation(LinearLayout.HORIZONTAL);
        chipRes = chip(chips1, false);
        chipDpi = chip(chips1, true);
        statusCard.addView(chips1);
        LinearLayout chips2 = new LinearLayout(this);
        chips2.setOrientation(LinearLayout.HORIZONTAL);
        chipFold = chip(chips2, false);
        chipCutout = chip(chips2, true);
        statusCard.addView(chips2);

        TextView backendLabel = text(statusCard, "执行方式", 15, ON_SURFACE_VARIANT);
        backendLabel.setPadding(0, dp(10), 0, dp(4));
        LinearLayout backendRow = segRow(statusCard);
        segButton(backendRow, backendSeg, "Root", () -> {
            appendLog("检查 Root 授权…");
            new Thread(() -> {
                String out = SwapScripts.execSu("id", 10);
                boolean ok = out != null && out.contains("uid=0");
                runOnUiThread(() -> {
                    if (ok) {
                        awaitingShizukuGrant = false;
                        prefs().edit().putString("backend", "root").apply();
                        appendLog("执行方式：Root");
                        refreshStatus(true);
                    } else {
                        selectSegByLabel(backendSeg,
                                "shizuku".equals(prefs().getString("backend", "root")) ? "Shizuku" : "Root");
                        showSimpleConfirm("Root 未授权",
                                "请先授予本应用 root 权限，然后重试。",
                                "确认", () -> {
                                });
                    }
                });
            }).start();
        });
        segButton(backendRow, backendSeg, "Shizuku", () -> {
            appendLog("检查 Shizuku 授权…");
            ensureShizukuPermission();
        });
        selectSegByLabel(backendSeg, "shizuku".equals(prefs().getString("backend", "root")) ? "Shizuku" : "Root");

        noteView = text(statusCard, "", 14, ON_SURFACE_VARIANT);
        noteView.setPadding(0, dp(8), 0, 0);

        LinearLayout resCard = card(root);
        resTitle = sectionTitle(resCard, "分辨率（主屏当前为内屏）");
        LinearLayout resRow = segRow(resCard);
        segButton(resRow, resSeg, "1400×1000", () -> applyResolution("1400x1000"));
        segButton(resRow, resSeg, "800×573", () -> applyResolution("800x573"));
        LinearLayout resRow2 = segRow(resCard);
        LinearLayout.LayoutParams resRow2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resRow2Lp.setMargins(0, dp(8), 0, 0);
        resRow2.setLayoutParams(resRow2Lp);
        segButton(resRow2, resSeg, "1080×2400", () -> applyResolution("1080x2400"));
        segButton(resRow2, resSeg, "还原", () -> applyResolution(""));
        resHelper = helper(resCard, "应用到当前主屏（内屏）并保存；10 秒内点「保存更改」保留，超时自动还原。");
        LinearLayout custRow = new LinearLayout(this);
        resCard.addView(custRow);
        wInput = field(custRow, "宽");
        hInput = field(custRow, "高");
        Button applyRes = filledButtonSmall("应用分辨率");
        applyRes.setOnClickListener(v -> {
            String w = wInput.getText().toString().trim();
            String h = hInput.getText().toString().trim();
            if (w.isEmpty() || h.isEmpty()) {
                appendLog("分辨率失败：宽高不能为空。");
                return;
            }
            applyResolution(w + "x" + h);
        });
        custRow.addView(applyRes);

        LinearLayout dpiCard = card(root);
        sectionTitle(dpiCard, "密度（内容大小）");
        LinearLayout dpiRow = segRow(dpiCard);
        segButton(dpiRow, dpiSeg, "306", () -> applyDpi(306));
        segButton(dpiRow, dpiSeg, "360", () -> applyDpi(360));
        segButton(dpiRow, dpiSeg, "400", () -> applyDpi(400));
        segButton(dpiRow, dpiSeg, "还原", () -> applyDpi(0));
        dpiHelper = helper(dpiCard, "应用到当前主屏（内屏）并保存；10 秒内点「保存更改」保留，超时自动还原。过低密度可能导致桌面异常。");
        LinearLayout dpiCustRow = new LinearLayout(this);
        dpiCard.addView(dpiCustRow);
        dpiInput = field(dpiCustRow, "DPI，如 280");
        Button applyDpiBtn = filledButtonSmall("应用 DPI");
        applyDpiBtn.setOnClickListener(v -> {
            String d = dpiInput.getText().toString().trim();
            if (d.isEmpty()) {
                appendLog("密度失败：DPI 不能为空。");
                return;
            }
            try {
                applyDpi(Integer.parseInt(d));
            } catch (NumberFormatException e) {
                appendLog("密度失败：DPI 必须是数字。");
            }
        });
        dpiCustRow.addView(applyDpiBtn);

        LinearLayout foldCard = card(root);
        sectionTitle(foldCard, "折叠状态");
        LinearLayout foldRow = segRow(foldCard);
        segButton(foldRow, foldSeg, "展开", () -> applyFold("5", "折叠锁定：展开"));
        segButton(foldRow, foldSeg, "默认", () -> applyFold("reset", "折叠锁定：默认"));
        segButton(foldRow, foldSeg, "折叠", () -> applyFold("0", "折叠锁定：折叠"));
        helper(foldCard, "锁定状态，屏幕将不受折叠状态影响；10 秒内可还原，超时自动还原。");

        LinearLayout cutCard = card(root);
        sectionTitle(cutCard, "刘海屏设置");
        LinearLayout cutRow = segRow(cutCard);
        segButton(cutRow, cutSeg, "瀑布屏", () -> runCmd(
                "settings put secure display_cutout_emulation com.android.internal.display.cutout.emulation.waterfall && "
                        + "cmd overlay enable --user 0 com.android.internal.display.cutout.emulation.waterfall",
                "刘海：瀑布屏"));
        segButton(cutRow, cutSeg, "默认", () -> runCmd(
                "settings delete secure display_cutout_emulation && "
                        + "cmd overlay disable --user 0 com.android.internal.display.cutout.emulation.waterfall",
                "刘海：默认"));
        helper(cutCard, "消除某些应用在外屏作为主屏时的黑边；切换全功能外屏时自动应用瀑布屏，恢复内屏时还原默认。");

        LinearLayout rotCard = card(root);
        sectionTitle(rotCard, "主屏方向");
        LinearLayout ftrRow = segRow(rotCard);
        segButton(ftrRow, ftrSeg, "跟随系统", () -> runCmd(
                "wm fixed-to-user-rotation -d 0 disabled", "方向锁定：跟随系统"));
        segButton(ftrRow, ftrSeg, "锁定方向", () -> runCmd(
                "wm fixed-to-user-rotation -d 0 enabled", "方向锁定：锁定方向"));
        LinearLayout rotRow = segRow(rotCard);
        LinearLayout.LayoutParams rotRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rotRowLp.setMargins(0, dp(8), 0, 0);
        rotRow.setLayoutParams(rotRowLp);
        segButton(rotRow, rotSeg, "自由", () -> runCmd("wm user-rotation -d 0 free", "方向：自由"));
        segButton(rotRow, rotSeg, "0°", () -> runCmd("wm user-rotation -d 0 lock 0", "方向：0°"));
        segButton(rotRow, rotSeg, "90°", () -> runCmd("wm user-rotation -d 0 lock 1", "方向：90°"));
        segButton(rotRow, rotSeg, "180°", () -> runCmd("wm user-rotation -d 0 lock 2", "方向：180°"));
        segButton(rotRow, rotSeg, "270°", () -> runCmd("wm user-rotation -d 0 lock 3", "方向：270°"));
        helper(rotCard, "作用于当前主屏（display 0）。跟随系统时方向由系统旋转控制；锁定方向后系统旋转开关不再生效，用下方按钮选择角度或恢复自由。");

        LinearLayout logCard = card(root);
        sectionTitle(logCard, "执行日志");
        logView = new TextView(this);
        logView.setTextSize(12);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(ON_SURFACE_VARIANT);
        logView.setLayoutParams(new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logView.setText("暂无日志");
        logView.setLineSpacing(0f, 1.15f);
        logScroll = new ScrollView(this);
        logScroll.addView(logView);
        logScroll.setSmoothScrollingEnabled(true);
        logScroll.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                logTouching = true;
                downY = event.getRawY();
            } else if (action == MotionEvent.ACTION_MOVE) {
                float raw = event.getRawY();
                int dy = (int) (downY - raw);
                downY = raw;
                if (dy == 0) return false;
                int maxScroll = Math.max(0, logView.getHeight() - logScroll.getHeight());
                int cur = logScroll.getScrollY();
                int applied = dy > 0
                        ? Math.min(dy, Math.max(0, maxScroll - cur))
                        : -Math.min(-dy, Math.max(0, cur));
                if (applied != 0) logScroll.scrollBy(0, applied);
                int left = dy - applied;
                if (left != 0 && outerScroll != null) {
                    outerScroll.scrollBy(0, left);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                logTouching = false;
            }
            return false;
        });
        logCard.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));
        TextView logHint = text(logCard, "可上下滑动查看历史。", 12, ON_SURFACE_VARIANT);
        logHint.setPadding(0, dp(6), 0, 0);

        LinearLayout aboutCard = card(root);
        text(aboutCard, versionText(), 13, ON_SURFACE_VARIANT);
        TextView projectLink = text(aboutCard, "项目主页 github.com/aaxianyu/MainScreenSwitch", 13, PRIMARY);
        text(aboutCard, "仅支持 Moto Razr 2022（XT2251-1）", 13, ON_SURFACE_VARIANT);
        projectLink.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/aaxianyu/MainScreenSwitch")));
            } catch (Exception e) {
                appendLog("无法打开浏览器：" + e.getMessage());
            }
        });
        root.addView(presetBtn);

        ScrollView outer = new ScrollView(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (logScroll != null) {
                    int[] loc = new int[2];
                    logScroll.getLocationOnScreen(loc);
                    float x = ev.getRawX();
                    float y = ev.getRawY();
                    if (x >= loc[0] && x <= loc[0] + logScroll.getWidth()
                            && y >= loc[1] && y <= loc[1] + logScroll.getHeight()) {
                        return false;
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
        outer.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(outer);
        outerScroll = outer;

        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);

        SwapScripts.ensurePrefs(this);
        boolean initiallySwapped = SwapScripts.isSwappedFast(this);
        String[] savedRes = prefs().getString(initiallySwapped ? "res_outer" : "res_inner", "").split("x");
        if (savedRes.length == 2) {
            wInput.setText(savedRes[0]);
            hInput.setText(savedRes[1]);
        }
        int savedDpi = prefs().getInt(initiallySwapped ? "dpi_outer" : "dpi_inner", 0);
        if (savedDpi > 0) dpiInput.setText(String.valueOf(savedDpi));
        if (!prefs().contains("fold_lock") && initiallySwapped) {
            prefs().edit().putString("fold_lock", "5").apply();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (sensorManager != null && hingeSensor != null) {
            sensorManager.registerListener(hingeListener, hingeSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        if (displayManager != null) {
            displayManager.registerDisplayListener(displayListener, handler);
        }
        updateScreenState();
        handler.removeCallbacks(refreshLoop);
        handler.post(refreshLoop);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (sensorManager != null) sensorManager.unregisterListener(hingeListener);
        if (displayManager != null) displayManager.unregisterDisplayListener(displayListener);
        if (waitingFold) {
            waitingFold = false;
            switching = false;
            handler.removeCallbacks(foldTimeout);
            toggleBtn.setEnabled(true);
            toggleBtn.setText("切换为外屏主显示");
        }
        handler.removeCallbacks(refreshLoop);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
        dismissFoldTip();
        if (confirmDialog != null && confirmDialog.isShowing()) confirmDialog.dismiss();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private SharedPreferences prefs() {
        return createDeviceProtectedStorageContext()
                .getSharedPreferences("main_screen_switch", MODE_PRIVATE);
    }

    private void showIfActive(Dialog dialog) {
        if (dialog == null) return;
        if (isFinishing() || isDestroyed()) return;
        dialog.show();
    }

    private TextView text(LinearLayout parent, String t, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        parent.addView(tv);
        return tv;
    }

    private TextView chip(LinearLayout parent, boolean last) {
        TextView tv = new TextView(this);
        tv.setTextSize(13);
        tv.setTextColor(ON_PRIMARY_CONTAINER);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PRIMARY_CONTAINER);
        bg.setCornerRadius(dp(999));
        tv.setBackground(bg);
        tv.setPadding(dp(8), dp(5), dp(8), dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, last ? 0 : dp(8), dp(8));
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    private Button filledButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(18);
        b.setTextColor(ON_PRIMARY);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PRIMARY);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setPadding(0, dp(14), 0, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private Button filledButtonSmall(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(ON_PRIMARY);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PRIMARY);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        return b;
    }

    private LinearLayout card(LinearLayout root) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), BORDER);
        c.setBackground(bg);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        c.setLayoutParams(lp);
        root.addView(c);
        return c;
    }

    private TextView sectionTitle(LinearLayout card, String t) {
        TextView tv = text(card, t, 17, PRIMARY);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, 0, 0, dp(8));
        return tv;
    }

    private TextView helper(LinearLayout card, String t) {
        TextView tv = text(card, t, 13, ON_SURFACE_VARIANT);
        tv.setPadding(0, dp(6), 0, 0);
        return tv;
    }

    private LinearLayout segRow(LinearLayout card) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.TRANSPARENT);
        bg.setCornerRadius(dp(999));
        bg.setStroke(dp(1), OUTLINE);
        r.setBackground(bg);
        r.setPadding(dp(4), dp(4), dp(4), dp(4));
        card.addView(r);
        return r;
    }

    private void segButton(LinearLayout row, List<Button> group, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setTextColor(ON_SURFACE);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            prevSegGroup = group;
            prevSegButton = findSelected(group);
            selectSeg(group, b);
            action.run();
        });
        group.add(b);
        row.addView(b);
        styleSeg(group, b);
    }

    private void selectSeg(List<Button> group, Button chosen) {
        for (Button b : group) {
            b.setTag(b == chosen);
            styleSeg(group, b);
        }
    }

    private Button findSelected(List<Button> group) {
        for (Button b : group) {
            if (b.getTag() != null && (Boolean) b.getTag()) return b;
        }
        return null;
    }

    private void restorePrevSelection() {
        if (prevSegGroup != null && prevSegButton != null) {
            selectSeg(prevSegGroup, prevSegButton);
        }
    }

    private void styleSeg(List<Button> group, Button b) {
        boolean sel = b.getTag() != null && (Boolean) b.getTag();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(sel ? PRIMARY_CONTAINER : Color.TRANSPARENT);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setTextColor(sel ? ON_PRIMARY_CONTAINER : ON_SURFACE);
        if (sel) b.setTypeface(Typeface.DEFAULT_BOLD);
        else b.setTypeface(Typeface.DEFAULT);
    }

    private void selectSegByLabel(List<Button> group, String label) {
        for (Button b : group) {
            b.setTag(label != null && label.equals(b.getText().toString()));
            styleSeg(group, b);
        }
    }

    private EditText field(LinearLayout row, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextSize(16);
        e.setTextColor(ON_SURFACE);
        e.setHintTextColor(ON_SURFACE_VARIANT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(4), dp(6), dp(4), 0);
        e.setLayoutParams(lp);
        row.addView(e);
        return e;
    }

    private void applyResolution(String res) {
        if (pendingLabel != null) {
            appendLog("请先确认或等待上次更改超时还原，再改分辨率。");
            return;
        }
        if (applyingToHiddenInner()) {
            showSimpleConfirm("应用到内屏？",
                    hiddenInnerMsg("分辨率"),
                    "仍要应用", () -> doApplyResolution(res), this::restorePrevSelection);
            return;
        }
        doApplyResolution(res);
    }

    private void doApplyResolution(String res) {
        String resKey = SwapScripts.isSwappedFast(this) ? "res_outer" : "res_inner";
        SwapScripts.ensurePrefs(this);
        String prevRes = prefs().getString(resKey, "");
        String label = res.isEmpty() ? "分辨率：还原" : "分辨率：" + res;
        String applyCmd = res.isEmpty() ? "wm size reset -d 0" : "wm size " + res + " -d 0";
        String revertCmd = prevRes.isEmpty() ? "wm size reset -d 0" : "wm size " + prevRes + " -d 0";
        Runnable savePref = () -> {
            if (res.isEmpty()) prefs().edit().remove(resKey).apply();
            else prefs().edit().putString(resKey, res).apply();
        };
        Runnable restorePref = () -> {
            if (prevRes.isEmpty()) prefs().edit().remove(resKey).apply();
            else prefs().edit().putString(resKey, prevRes).apply();
        };
        applyWithConfirm(label, applyCmd, revertCmd, savePref, restorePref,
                this::restorePrevSelection);
    }

    private void applyDpi(int dpi) {
        if (pendingLabel != null) {
            appendLog("请先确认或等待上次更改超时还原，再改密度。");
            return;
        }
        if (applyingToHiddenInner()) {
            showSimpleConfirm("应用到内屏？",
                    hiddenInnerMsg("密度"),
                    "仍要应用", () -> doApplyDpi(dpi), this::restorePrevSelection);
            return;
        }
        doApplyDpi(dpi);
    }

    private void doApplyDpi(int dpi) {
        String dpiKey = SwapScripts.isSwappedFast(this) ? "dpi_outer" : "dpi_inner";
        SwapScripts.ensurePrefs(this);
        int prevDpi = prefs().getInt(dpiKey, 0);
        String label = dpi <= 0 ? "密度：还原" : "密度：" + dpi;
        String applyCmd = dpi <= 0 ? "wm density reset -d 0" : "wm density " + dpi + " -d 0";
        String revertCmd = prevDpi <= 0 ? "wm density reset -d 0" : "wm density " + prevDpi + " -d 0";
        Runnable savePref = () -> {
            if (dpi <= 0) prefs().edit().remove(dpiKey).apply();
            else prefs().edit().putInt(dpiKey, dpi).apply();
        };
        Runnable restorePref = () -> {
            if (prevDpi <= 0) prefs().edit().remove(dpiKey).apply();
            else prefs().edit().putInt(dpiKey, prevDpi).apply();
        };
        applyWithConfirm(label, applyCmd, revertCmd, savePref, restorePref,
                this::restorePrevSelection);
    }

    private boolean applyingToHiddenInner() {
        Display d = getDisplay();
        return d != null && isOuterPanel(d) && !SwapScripts.isSwappedFast(this);
    }

    private String hiddenInnerMsg(String kind) {
        boolean folded = hingeAngle >= 0 && hingeAngle < 30f;
        String target = "内屏" + kind;
        return folded
                ? "将会修改" + target + "，当前已合上，外屏内容不会变化。请确认修改目标。"
                : "将会修改" + target + "，当前在外屏操作，外屏内容不会变化。请确认修改目标。";
    }

    private void applyFold(String stateArg, String label) {
        if (pendingLabel != null) {
            appendLog("请先确认或等待上次更改超时还原，再改折叠状态。");
            return;
        }
        String title;
        if ("5".equals(stateArg)) title = "切换到展开？";
        else if ("0".equals(stateArg)) title = "切换到折叠？";
        else title = "跟随铰链？";
        showSimpleConfirm(title,
                foldEffectText(stateArg) + "\n\n10 秒内可还原，超时自动还原。",
                "继续", () -> doApplyFold(stateArg, label), this::restorePrevSelection);
    }

    private void doApplyFold(String stateArg, String label) {
        String revertCmd;
        switch (lastFoldText) {
            case "展开":
                revertCmd = "cmd device_state state 5";
                break;
            case "折叠":
                revertCmd = "cmd device_state state 0";
                break;
            default:
                revertCmd = "cmd device_state state reset";
                break;
        }
        String prevFold = prefs().getString("fold_lock", "reset");
        applyWithConfirm(label, "cmd device_state state " + stateArg, revertCmd,
                () -> prefs().edit().putString("fold_lock", stateArg).apply(),
                () -> prefs().edit().putString("fold_lock", prevFold).apply(),
                this::restorePrevSelection);
    }

    private String foldEffectText(String stateArg) {
        boolean swapped = SwapScripts.isSwappedFast(this);
        if (swapped) {
            if ("reset".equals(stateArg)) {
                return "外屏为主屏，跟随手机开合：展开时外屏显示，合上时内屏显示。";
            }
            if ("0".equals(stateArg)) {
                return "外屏将会熄灭；无论是否折叠，始终在内屏显示内容。";
            }
            return "外屏继续显示；无论是否折叠，始终在外屏显示内容。";
        }
        if ("reset".equals(stateArg)) {
            return "跟随铰链：展开时内屏显示，合上时外屏显示。";
        }
        if ("0".equals(stateArg)) {
            return "锁定在外屏：内屏熄灭，内容固定在外屏显示。";
        }
        return "锁定在内屏：外屏熄灭，内容固定在内屏显示。";
    }

    private void ensureShizukuPermission() {
        new Thread(() -> {
            boolean up;
            int perm;
            try {
                up = rikka.shizuku.Shizuku.pingBinder();
                perm = up ? rikka.shizuku.Shizuku.checkSelfPermission() : -1;
            } catch (Exception e) {
                up = false;
                perm = -1;
            }
            final boolean running = up;
            final int permission = perm;
            runOnUiThread(() -> {
                if (!running) {
                    selectSegByLabel(backendSeg,
                            "root".equals(prefs().getString("backend", "root")) ? "Root" : "Shizuku");
                    appendLog("Shizuku 未运行：请打开 Shizuku 应用点「启动」（root 方式启动）。");
                    showSimpleConfirm("Shizuku 未运行",
                            "请打开 Shizuku 应用点「启动」，完成后重试。",
                            "确认", () -> {
                            });
                } else if (permission != PackageManager.PERMISSION_GRANTED) {
                    appendLog("正在请求 Shizuku 授权，请在弹窗点允许。");
                    awaitingShizukuGrant = true;
                    try {
                        rikka.shizuku.Shizuku.requestPermission(1001);
                    } catch (Exception e) {
                        appendLog("Shizuku 授权请求失败：" + e.getMessage());
                    }
                } else {
                    prefs().edit().putString("backend", "shizuku").apply();
                    appendLog("执行方式：Shizuku（已授权）");
                }
                refreshStatus(true);
            });
        }).start();
    }

    private void showConfirmDialog(String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(26), dp(22), dp(26), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(28));
        box.setBackground(bg);
        box.setElevation(dp(6));

        TextView title = new TextView(this);
        title.setText("确认更改？");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ON_SURFACE);
        box.addView(title);

        pendingBaseMsg = label + " 已生效，__SEC__ 秒后自动还原。";
        confirmMessage = new TextView(this);
        confirmMessage.setTextSize(17);
        confirmMessage.setTextColor(ON_SURFACE_VARIANT);
        confirmMessage.setPadding(0, dp(10), 0, dp(14));
        confirmMessage.setText(pendingBaseMsg.replace("__SEC__", String.valueOf(confirmLeft)));
        box.addView(confirmMessage);

        confirmProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        confirmProgress.setMax(CONFIRM_SECONDS);
        confirmProgress.setProgress(confirmLeft);
        confirmProgress.setMinimumHeight(dp(8));
        box.addView(confirmProgress);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, dp(20), 0, 0);
        btnRow.setLayoutParams(rowLp);
        box.addView(btnRow);

        Button revertBtn = new Button(this);
        revertBtn.setText("还原");
        revertBtn.setTextSize(18);
        revertBtn.setTextColor(PRIMARY);
        GradientDrawable og = new GradientDrawable();
        og.setColor(Color.TRANSPARENT);
        og.setCornerRadius(dp(999));
        og.setStroke(dp(2), PRIMARY);
        revertBtn.setBackground(og);
        revertBtn.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp1.setMargins(0, 0, dp(8), 0);
        revertBtn.setLayoutParams(lp1);
        revertBtn.setOnClickListener(v -> {
            String revert = pendingRevertCmd;
            Runnable restore = pendingPrefRestore;
            String revertLabel = pendingLabel;
            clearPending();
            if (confirmDialog != null && confirmDialog.isShowing()) confirmDialog.dismiss();
            if (restore != null) restore.run();
            appendLog("手动还原：" + revertLabel);
            restorePrevSelection();
            if (revert != null) execBg(revert, "还原 " + revertLabel);
        });
        btnRow.addView(revertBtn);

        Button saveBtn = new Button(this);
        saveBtn.setText("保存更改");
        saveBtn.setTextSize(18);
        saveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        saveBtn.setTextColor(ON_PRIMARY);
        GradientDrawable fg = new GradientDrawable();
        fg.setColor(PRIMARY);
        fg.setCornerRadius(dp(999));
        saveBtn.setBackground(fg);
        saveBtn.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp2.setMargins(dp(8), 0, 0, 0);
        saveBtn.setLayoutParams(lp2);
        saveBtn.setOnClickListener(v -> {
            String doneLabel = pendingLabel;
            clearPending();
            if (confirmDialog != null && confirmDialog.isShowing()) confirmDialog.dismiss();
            appendLog("已确认保留：" + doneLabel);
            refreshStatus(true);
        });
        btnRow.addView(saveBtn);

        confirmDialog = new Dialog(this);
        confirmDialog.setContentView(box);
        confirmDialog.setCancelable(false);
        if (confirmDialog.getWindow() != null) {
            confirmDialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.86);
            confirmDialog.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        showIfActive(confirmDialog);
    }

    private void applyWithConfirm(String label, String applyCmd, String revertCmd,
                                  Runnable savePref, Runnable restorePref) {
        applyWithConfirm(label, applyCmd, revertCmd, savePref, restorePref, null);
    }

    private void applyWithConfirm(String label, String applyCmd, String revertCmd,
                                  Runnable savePref, Runnable restorePref, Runnable onFail) {
        if (pendingLabel != null) return;
        pendingLabel = label;
        appendLog("应用：" + label);
        new Thread(() -> {
            String out;
            try {
                out = SwapScripts.execCmd(this, applyCmd, 15);
            } catch (Throwable t) {
                out = null;
            }
            final String result = out;
            runOnUiThread(() -> {
                if (result == null) {
                    pendingLabel = null;
                    appendLog("失败/超时：" + label + "（请确认当前执行方式已授权）");
                    if (onFail != null) onFail.run();
                    showBackendError();
                    return;
                }
                savePref.run();
                pendingRevertCmd = revertCmd;
                pendingPrefRestore = restorePref;
                confirmLeft = CONFIRM_SECONDS;
                showConfirmDialog(label);
                handler.removeCallbacks(confirmTick);
                handler.postDelayed(confirmTick, 1000);
                refreshStatus(true);
            });
        }).start();
    }

    private void clearPending() {
        pendingLabel = null;
        pendingRevertCmd = null;
        pendingPrefRestore = null;
        handler.removeCallbacks(confirmTick);
    }

    private String backendText() {
        String b = prefs().getString("backend", "root");
        if ("shizuku".equals(b)) {
            return "Shizuku 未运行或未授权，请在 Shizuku 应用中启动服务并授权后重试。";
        }
        return "请先授予本应用 root 权限，然后重试。";
    }

    private void showBackendError() {
        showSimpleConfirm("执行方式未授权", backendText(), "确认", () -> {
        });
    }

    private void execBg(String cmd, String label) {
        new Thread(() -> {
            String out = SwapScripts.execCmd(this, cmd, 15);
            runOnUiThread(() -> {
                appendLog(out == null ? ("失败/超时：" + label) : ("完成：" + label));
                if (out == null) {
                    restorePrevSelection();
                    showBackendError();
                }
                refreshStatus(true);
            });
        }).start();
    }

    private void runCmd(String suCmd, String label) {
        appendLog("执行：" + label);
        execBg(suCmd, label);
    }

    private void appendLog(String s) {
        if (logView == null) return;
        if (!logHasContent) {
            logView.setText("");
            logHasContent = true;
        }
        logView.append(s + "\n");
        String all = logView.getText().toString();
        int cut = all.length();
        int lines = 0;
        while (cut > 0 && lines < 100) {
            cut = all.lastIndexOf('\n', cut - 1);
            lines++;
        }
        if (cut > 0) logView.setText(all.substring(cut + 1));
        if (logScroll != null) {
            logScroll.post(() -> {
                if (!logTouching) logScroll.fullScroll(View.FOCUS_DOWN);
            });
        }
    }

    // Heuristic status is applied immediately; root-only details follow in the background.

    private void refreshStatus(boolean useRoot) {
        boolean swapped = SwapScripts.isSwappedFast(this);
        currentSwapped = swapped;
        updateInfo();
        enableFoldSegment();
        statusValue.setText(swapped ? "外屏为主屏（当前已切换）" : "正常内屏主屏");
        if (!switching) {
            toggleBtn.setText(swapped ? "恢复正常内屏" : "切换为外屏主显示");
            toggleBtn.setEnabled(true);
        }
        if (useRoot) {
            new Thread(() -> {
                String out = SwapScripts.execCmd(this,
                        "echo SIZE; wm size -d 0; echo DENSITY; wm density -d 0; "
                                + "echo DS; cmd device_state state; "
                                + "echo CUTOUT; settings get secure display_cutout_emulation; "
                                + "echo ROT; wm user-rotation -d 0; "
                                + "echo FTR; wm fixed-to-user-rotation -d 0", 15);
                runOnUiThread(() -> applyStatusDetails(out));
            }).start();
        }
    }

    private void applyStatusDetails(String out) {
        if (out == null) return;
        String physical = findAfter(out, "Physical size:", null);
        if (physical != null) {
            boolean swappedNow = physical.contains("800x573");
            currentSwapped = swappedNow;
            enableFoldSegment();
            statusValue.setText(swappedNow ? "外屏为主屏（当前已切换）" : "正常内屏主屏");
            if (!switching) {
                toggleBtn.setText(swappedNow ? "恢复正常内屏" : "切换为外屏主显示");
            }
        }
        String res = findAfter(out, "Override size:", "Physical size:");
        String dpi = findAfter(out, "Override density:", "Physical density:");
        chipRes.setText(res != null ? res.replace("x", "×") : "分辨率 —");
        chipDpi.setText(dpi != null ? dpi + " DPI" : "DPI —");
        String foldText = foldLockText();
        lastFoldText = foldText;
        chipFold.setText("折叠锁定：" + foldText);
        selectSegByLabel(foldSeg, foldText);
        String cut = section(out, "CUTOUT", null);
        boolean waterfall = cut != null && cut.contains("waterfall");
        chipCutout.setText("刘海：" + (waterfall ? "瀑布屏" : "默认"));
        selectSegByLabel(cutSeg, waterfall ? "瀑布屏" : "默认");

        String ftr = section(out, "FTR", null);
        selectSegByLabel(ftrSeg, ftr != null && ftr.contains("enabled") ? "锁定方向" : "跟随系统");
        String rot = section(out, "ROT", "FTR");
        String rotLabel = "自由";
        if (rot != null) {
            for (int i = 0; i < 4; i++) {
                if (rot.contains("lock " + i)) rotLabel = (i * 90) + "°";
            }
        }
        selectSegByLabel(rotSeg, rotLabel);
        lastResLabel = applyResHighlight(res);
        lastDpiLabel = applyDpiHighlight(dpi);
        String curName = currentSwapped ? "外屏" : "内屏";
        if (resTitle != null) {
            resTitle.setText("分辨率（主屏当前为" + curName + "）");
        }
        if (resHelper != null) {
            resHelper.setText("应用到当前主屏（" + curName + "）并保存；10 秒内点「保存更改」保留，超时自动还原。");
        }
        if (dpiHelper != null) {
            dpiHelper.setText("应用到当前主屏（" + curName + "）并保存；10 秒内点「保存更改」保留，超时自动还原。过低密度可能导致桌面异常。");
        }
        if (noteView != null) {
            boolean folded = hingeAngle >= 0 && hingeAngle < 30f;
            if (currentSwapped) {
                noteView.setText("恢复会完整重启（约 1 分钟）。");
            } else if (folded) {
                noteView.setText("切换会软重启（约 30 秒），当前已合上，点开始即执行。");
            } else {
                noteView.setText("切换会软重启（约 30 秒），请合上手机后开始。");
            }
        }
    }

    private String applyResHighlight(String res) {
        String matched = null;
        if (res != null) {
            for (Button b : resSeg) {
                String label = b.getText().toString().replace("×", "x");
                boolean m = label.equals(res);
                b.setTag(m);
                styleSeg(resSeg, b);
                if (m) matched = b.getText().toString();
            }
        }
        if (matched == null) {
            for (Button b : resSeg) {
                boolean m = "还原".equals(b.getText().toString());
                b.setTag(m);
                styleSeg(resSeg, b);
                if (m) matched = b.getText().toString();
            }
        }
        return matched;
    }

    private String applyDpiHighlight(String dpi) {
        String matched = null;
        if (dpi != null) {
            for (Button b : dpiSeg) {
                boolean m = b.getText().toString().equals(dpi);
                b.setTag(m);
                styleSeg(dpiSeg, b);
                if (m) matched = b.getText().toString();
            }
        }
        if (matched == null) {
            for (Button b : dpiSeg) {
                boolean m = "还原".equals(b.getText().toString());
                b.setTag(m);
                styleSeg(dpiSeg, b);
                if (m) matched = b.getText().toString();
            }
        }
        return matched;
    }

    private void updateScreenState() {
        if (displayManager == null) return;
        Display d0 = displayManager.getDisplay(Display.DEFAULT_DISPLAY);
        if (d0 == null) return;
        boolean outerPrimary = isOuterPanel(d0);
        boolean innerOn = false;
        boolean outerOn = false;
        for (Display d : displayManager.getDisplays()) {
            if (d.getState() != Display.STATE_ON) continue;
            if (isOuterPanel(d)) outerOn = true;
            else innerOn = true;
        }
        screenPart = "主屏：" + (outerPrimary ? "外屏" : "内屏")
                + " | 内屏" + (innerOn ? "亮" : "灭")
                + " | 外屏" + (outerOn ? "亮" : "灭");
        updateInfo();
    }

    private void updateInfo() {
        if (infoView != null) {
            infoView.setText(posturePart + " | " + screenPart + " | 方向：" + rotationLabel());
        }
    }

    private String rotationLabel() {
        Display d = getDisplay();
        if (d == null) return "—";
        switch (d.getRotation()) {
            case Surface.ROTATION_90: return "90°";
            case Surface.ROTATION_180: return "180°";
            case Surface.ROTATION_270: return "270°";
            default: return "0°";
        }
    }

    private static boolean isOuterPanel(Display display) {
        Display.Mode[] modes = display.getSupportedModes();
        if (modes != null) {
            for (Display.Mode mode : modes) {
                int w = mode.getPhysicalWidth();
                int h = mode.getPhysicalHeight();
                if (w == 800 && h == 573) return true;
                if (w == 1080 && h == 2400) return false;
            }
        }
        return false;
    }

    private void enableFoldSegment() {
        for (Button b : foldSeg) {
            b.setEnabled(true);
            b.setAlpha(1f);
        }
    }

    private String foldLockText() {
        String v = prefs().getString("fold_lock", "reset");
        if ("5".equals(v)) return "展开";
        if ("0".equals(v)) return "折叠";
        return "默认";
    }

    private static String findAfter(String text, String first, String second) {
        String[] lines = text.split("\n");
        for (String probe : new String[]{first, second}) {
            if (probe == null) continue;
            for (String line : lines) {
                if (line.contains(probe)) {
                    String v = line.substring(line.indexOf(probe) + probe.length()).trim();
                    return v.isEmpty() ? null : v;
                }
            }
        }
        return null;
    }

    private static String section(String text, String start, String end) {
        int i = text.indexOf(start);
        if (i < 0) return null;
        int j = end == null ? text.length() : text.indexOf(end, i + start.length());
        if (j < 0) j = text.length();
        return text.substring(i, j);
    }

    private void onToggle() {
        boolean toOuter = !currentSwapped;
        withBackend(() -> showSwapConfirm(toOuter));
    }

    private void withBackend(Runnable action) {
        String backend = prefs().getString("backend", "root");
        new Thread(() -> {
            boolean result;
            if ("shizuku".equals(backend)) {
                boolean perm = false;
                try {
                    perm = rikka.shizuku.Shizuku.pingBinder()
                            && rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
                } catch (Exception ignored) {
                }
                result = perm;
            } else {
                String out = SwapScripts.execSu("id", 10);
                result = out != null && out.contains("uid=0");
            }
            final boolean ok = result;
            runOnUiThread(() -> {
                if (ok) action.run();
                else showBackendError();
            });
        }).start();
    }

    private void showSwapConfirm(boolean toOuter) {
        String msg;
        if (toOuter) {
            boolean folded = hingeAngle >= 0 && hingeAngle < 30f;
            String head = folded
                    ? "外屏将作为主屏，设备软重启（约 30 秒）。当前已合上，点「开始切换」即开始。"
                    : "外屏将作为主屏，设备软重启（约 30 秒）。点「开始切换」后请合上手机，合上即开始。";
            msg = head + "切换后自动锁定为展开并应用瀑布屏，此后无论是否合上都由外屏显示。";
        } else {
            msg = "系统将会完整重启（约 1 分钟），恢复后刘海为默认，请确认。";
        }
        showSimpleConfirm(
                toOuter ? "切换到全功能外屏？" : "恢复正常内屏？",
                msg,
                toOuter ? "开始切换" : "开始恢复",
                () -> beginSwap(!toOuter));
    }

    private void showSimpleConfirm(String titleText, String messageText, String okText, Runnable onOk) {
        showSimpleConfirm(titleText, messageText, okText, onOk, null);
    }

    private void showSimpleConfirm(String titleText, String messageText, String okText,
                                   Runnable onOk, Runnable onCancel) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(26), dp(22), dp(26), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(28));
        box.setBackground(bg);
        box.setElevation(dp(6));

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ON_SURFACE);
        box.addView(title);

        TextView msg = new TextView(this);
        msg.setTextSize(17);
        msg.setTextColor(ON_SURFACE_VARIANT);
        msg.setPadding(0, dp(10), 0, dp(14));
        msg.setText(messageText);
        box.addView(msg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, dp(20), 0, 0);
        btnRow.setLayoutParams(rowLp);
        box.addView(btnRow);

        Button cancelBtn = new Button(this);
        cancelBtn.setText("取消");
        cancelBtn.setTextSize(18);
        cancelBtn.setTextColor(PRIMARY);
        GradientDrawable og = new GradientDrawable();
        og.setColor(Color.TRANSPARENT);
        og.setCornerRadius(dp(999));
        og.setStroke(dp(2), PRIMARY);
        cancelBtn.setBackground(og);
        cancelBtn.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp1.setMargins(0, 0, dp(8), 0);
        cancelBtn.setLayoutParams(lp1);
        btnRow.addView(cancelBtn);

        Button okBtn = new Button(this);
        okBtn.setText(okText);
        okBtn.setTextSize(18);
        okBtn.setTypeface(Typeface.DEFAULT_BOLD);
        okBtn.setTextColor(ON_PRIMARY);
        GradientDrawable fg = new GradientDrawable();
        fg.setColor(PRIMARY);
        fg.setCornerRadius(dp(999));
        okBtn.setBackground(fg);
        okBtn.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp2.setMargins(dp(8), 0, 0, 0);
        okBtn.setLayoutParams(lp2);
        btnRow.addView(okBtn);

        Dialog dialog = new Dialog(this);
        dialog.setContentView(box);
        dialog.setCancelable(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.86);
            dialog.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        cancelBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (onCancel != null) onCancel.run();
        });
        dialog.setOnCancelListener(d -> {
            if (onCancel != null) onCancel.run();
        });
        okBtn.setOnClickListener(v -> {
            dialog.dismiss();
            onOk.run();
        });
        showIfActive(dialog);
    }

    private void showFoldTip() {
        dismissFoldTip();
        foldTipDialog = new Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(26), dp(22), dp(26), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(28));
        box.setBackground(bg);
        TextView title = new TextView(this);
        title.setText("请合上手机");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ON_SURFACE);
        box.addView(title);
        TextView msg = new TextView(this);
        msg.setText("合上手机后会自动开始切换，无需再次点击。");
        msg.setTextSize(16);
        msg.setTextColor(ON_SURFACE_VARIANT);
        msg.setPadding(0, dp(8), 0, dp(6));
        box.addView(msg);
        Button ok = filledButton("确认");
        ok.setOnClickListener(v -> dismissFoldTip());
        box.addView(ok);
        foldTipDialog.setContentView(box);
        foldTipDialog.setCancelable(false);
        if (foldTipDialog.getWindow() != null) {
            foldTipDialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.86);
            foldTipDialog.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        showIfActive(foldTipDialog);
    }

    private void dismissFoldTip() {
        if (foldTipDialog != null) {
            if (foldTipDialog.isShowing()) foldTipDialog.dismiss();
            foldTipDialog = null;
        }
    }

    private void beginSwap(boolean swapped) {
        if (!swapped) {
            if (hingeAngle >= 0) {
                if (hingeAngle < 30f) {
                    startSwap(false);
                    return;
                }
                waitingFold = true;
                switching = true;
                toggleBtn.setEnabled(false);
                toggleBtn.setText("请合上手机…");
                appendLog("请合上手机，合上后自动开始切换。");
                showFoldTip();
                handler.postDelayed(foldTimeout, 60000);
                return;
            }
            switching = true;
            toggleBtn.setEnabled(false);
            toggleBtn.setText("正在检查合上状态…");
            appendLog("检查手机是否已合上…");
            new Thread(() -> {
                String ds = SwapScripts.execCmd(this, "cmd device_state print-state", 8);
                Log.d(TAG, "fold check raw=" + ds);
                boolean folded = ds != null && ds.trim().startsWith("0");
                runOnUiThread(() -> {
                    if (!folded) {
                        switching = false;
                        toggleBtn.setEnabled(true);
                        toggleBtn.setText("切换为外屏主显示");
                        appendLog("请先合上手机，等外屏亮起后再点切换。");
                        return;
                    }
                    startSwap(false);
                });
            }).start();
            return;
        }
        switching = true;
        startSwap(true);
    }

    private void startSwap(boolean swapped) {
        switching = true;
        prefs().edit().putString("fold_lock", swapped ? "reset" : "5").apply();
        Log.d(TAG, "startSwap swapped=" + swapped);
        toggleBtn.setEnabled(false);
        toggleBtn.setText(swapped ? "正在恢复，即将完整重启…" : "正在切换，即将软重启…");
        appendLog((swapped ? "开始恢复" : "开始切换") + "…");
        if (swapped) appendLog("恢复正常需要完整重启，约 1 分钟。");
        new Thread(() -> {
            boolean ok = swapped
                    ? SwapScripts.launch(this, SwapScripts.SCRIPT_OFF, "swap_off.sh")
                    : SwapScripts.launch(this, SwapScripts.SCRIPT_ON, "swap_on.sh");
            runOnUiThread(() -> {
                Log.d(TAG, "launch result=" + ok);
                appendLog(ok
                        ? "切换脚本已启动，等待重启完成…"
                        : "启动失败：请确认当前执行方式已授权。");
                if (!ok) {
                    switching = false;
                    showBackendError();
                }
            });
        }).start();
    }

    private String versionText() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "版本 " + info.versionName + "（versionCode " + info.getLongVersionCode() + "）";
        } catch (Exception e) {
            return "版本 —";
        }
    }
}
