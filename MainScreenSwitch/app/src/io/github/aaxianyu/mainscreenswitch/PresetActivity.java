package io.github.aaxianyu.mainscreenswitch;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.widget.FrameLayout;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class PresetActivity extends Activity {
    static final String PREFS = "main_screen_switch";
    static final String KEY_RES = "preset_res_outer";
    static final String KEY_DPI = "preset_dpi_outer";
    static final String KEY_FOLD = "preset_fold";
    static final String KEY_CUTOUT = "preset_cutout";
    static final String KEY_FTR = "preset_ftr";
    static final String KEY_ROT = "preset_rotation";

    private static int PRIMARY = Color.parseColor("#0B57D0");
    private static int PRIMARY_CONTAINER = Color.parseColor("#D3E3FD");
    private static int ON_PRIMARY = Color.parseColor("#FFFFFF");
    private static int ON_PRIMARY_CONTAINER = Color.parseColor("#041E49");
    private static int ON_SURFACE = Color.parseColor("#1A1B1F");
    private static int ON_SURFACE_VARIANT = Color.parseColor("#44474F");
    private static int SURFACE = Color.parseColor("#FAFAFA");
    private static int CARD = Color.parseColor("#FFFFFF");
    private static int BORDER = Color.parseColor("#E3E6EE");
    private static int OUTLINE = Color.parseColor("#74777F");

    private void loadColors(boolean dark) {
        if (dark) {
            SURFACE = Color.parseColor("#121317");
            CARD = Color.parseColor("#1E2026");
            BORDER = Color.parseColor("#2E3138");
            ON_SURFACE = Color.parseColor("#E4E6EB");
            ON_SURFACE_VARIANT = Color.parseColor("#B4B8C1");
            OUTLINE = Color.parseColor("#8A8F9A");
            PRIMARY = Color.parseColor("#A8C7FA");
            PRIMARY_CONTAINER = Color.parseColor("#0842A0");
            ON_PRIMARY = Color.parseColor("#062E6F");
            ON_PRIMARY_CONTAINER = Color.parseColor("#D3E3FD");
        }
    }

    private final List<Button> resSeg = new ArrayList<>();
    private final List<Button> dpiSeg = new ArrayList<>();
    private final List<Button> foldSeg = new ArrayList<>();
    private final List<Button> cutSeg = new ArrayList<>();
    private final List<Button> ftrSeg = new ArrayList<>();
    private final List<Button> rotSeg = new ArrayList<>();
    private EditText widthInput, heightInput, dpiInput;
    private TextView resChip, dpiChip, foldChip, cutChip, rotChip;
    private TextView resHelper, dpiHelper, savedHint;
    private TextView foldNow, cutNow;
    private final Runnable hideSaved = () -> {
        if (savedHint != null) savedHint.setVisibility(View.INVISIBLE);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        loadColors(dark);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().setBackgroundDrawable(new ColorDrawable(SURFACE));
        int sysUi = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (!dark) sysUi |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(sysUi);

        ensureDefaults();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(SURFACE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10) + statusBarHeight(), dp(18), dp(16));
        scroll.addView(root);
        setContentView(scroll);

        FrameLayout header = new FrameLayout(this);
        header.setPadding(dp(18), dp(4), dp(18), dp(10));
        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);
        headText.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        TextView appTitle = text(headText, "切换参数", 22, ON_SURFACE);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        text(headText, "切换到外屏时使用这里的值，与主页的即时调整互不影响", 13, ON_SURFACE_VARIANT);
        header.addView(headText);
        savedHint = new TextView(this);
        savedHint.setText("已保存");
        savedHint.setTextSize(12);
        savedHint.setTextColor(PRIMARY);
        savedHint.setPadding(dp(8), dp(4), 0, 0);
        savedHint.setVisibility(View.INVISIBLE);
        header.addView(savedHint, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.TOP));
        root.addView(header);

        LinearLayout chipCard = card(root);
        LinearLayout chipRow1 = chipRow(chipCard);
        resChip = chip(chipRow1, false);
        dpiChip = chip(chipRow1, true);
        LinearLayout chipRow2 = chipRow(chipCard);
        foldChip = chip(chipRow2, false);
        cutChip = chip(chipRow2, true);
        LinearLayout chipRow3 = chipRow(chipCard);
        rotChip = chip(chipRow3, false);
        TextView ghost = chip(chipRow3, true);
        ghost.setVisibility(View.INVISIBLE);

        // 1. 分辨率
        LinearLayout resCard = card(root);
        sectionTitle(resCard, "分辨率");
        LinearLayout resRow = segRow(resCard);
        segButton(resRow, resSeg, "1400×1000", () -> saveRes("1400x1000"));
        segButton(resRow, resSeg, "1080×2400", () -> saveRes("1080x2400"));
        segButton(resRow, resSeg, "自定义", () -> {
            selectSegByLabel(resSeg, "自定义");
            if (widthInput != null) widthInput.requestFocus();
        });
        resHelper = helper(resCard, "当前：" + resText() + ("自定义".equals(resSegLabel()) ? "（自定义）" : ""));
        LinearLayout resCustom = new LinearLayout(this);
        resCustom.setOrientation(LinearLayout.HORIZONTAL);
        resCustom.setGravity(Gravity.CENTER_VERTICAL);
        resCustom.setLayoutParams(marginTop(dp(8)));
        widthInput = field(resCustom, "宽");
        heightInput = field(resCustom, "高");
        String curRes = prefs().getString(KEY_RES, "1400x1000");
        if (curRes != null && curRes.matches("\\d+x\\d+")) {
            String[] wh = curRes.split("x");
            widthInput.setText(wh[0]);
            heightInput.setText(wh[1]);
        }
        Button applyRes = filledButtonSmall("应用");
        applyRes.setOnClickListener(v -> applyCustomResolution());
        resCustom.addView(applyRes);
        resCard.addView(resCustom);

        // 2. 密度
        LinearLayout dpiCard = card(root);
        sectionTitle(dpiCard, "密度");
        LinearLayout dpiRow = segRow(dpiCard);
        segButton(dpiRow, dpiSeg, "306", () -> saveDpi(306));
        segButton(dpiRow, dpiSeg, "360", () -> saveDpi(360));
        segButton(dpiRow, dpiSeg, "400", () -> saveDpi(400));
        segButton(dpiRow, dpiSeg, "自定义", () -> {
            selectSegByLabel(dpiSeg, "自定义");
            if (dpiInput != null) dpiInput.requestFocus();
        });
        dpiHelper = helper(dpiCard, "当前：" + dpiDisplay());
        LinearLayout dpiCustom = new LinearLayout(this);
        dpiCustom.setOrientation(LinearLayout.HORIZONTAL);
        dpiCustom.setGravity(Gravity.CENTER_VERTICAL);
        dpiCustom.setLayoutParams(marginTop(dp(8)));
        dpiInput = field(dpiCustom, "DPI");
        int curDpi = prefs().getInt(KEY_DPI, 0);
        if (curDpi > 0) dpiInput.setText(String.valueOf(curDpi));
        Button applyDpi = filledButtonSmall("应用");
        applyDpi.setOnClickListener(v -> applyCustomDpi());
        dpiCustom.addView(applyDpi);
        dpiCard.addView(dpiCustom);
        helper(dpiCard, "密度设置过低可能导致桌面异常。");

        // 3. 折叠状态
        LinearLayout foldCard = card(root);
        sectionTitle(foldCard, "折叠状态");
        LinearLayout foldRow = segRow(foldCard);
        segButton(foldRow, foldSeg, "展开", () -> saveFold("5"));
        segButton(foldRow, foldSeg, "默认", () -> saveFold("reset"));
        foldNow = helper(foldCard, "当前：" + foldText());
        helper(foldCard, "切换完成后外屏的折叠锁定状态。");

        // 4. 刘海屏
        LinearLayout cutCard = card(root);
        sectionTitle(cutCard, "刘海屏设置");
        LinearLayout cutRow = segRow(cutCard);
        segButton(cutRow, cutSeg, "瀑布屏", () -> saveCutout(true));
        segButton(cutRow, cutSeg, "默认", () -> saveCutout(false));
        cutNow = helper(cutCard, "当前：" + cutText());
        helper(cutCard, "切换时是否应用瀑布屏。");

        // 5. 主屏方向
        LinearLayout rotCard = card(root);
        sectionTitle(rotCard, "主屏方向");
        LinearLayout ftrRow = segRow(rotCard);
        segButton(ftrRow, ftrSeg, "跟随系统", () -> {
            prefs().edit().putString(KEY_FTR, "disabled").apply();
            selectSegByLabel(ftrSeg, "跟随系统");
            refreshSummary();
            toast("方向锁定：跟随系统");
        });
        segButton(ftrRow, ftrSeg, "锁定方向", () -> {
            prefs().edit().putString(KEY_FTR, "enabled").apply();
            selectSegByLabel(ftrSeg, "锁定方向");
            refreshSummary();
            toast("方向锁定：锁定方向");
        });
        LinearLayout rotRow = segRow(rotCard);
        rotRow.setLayoutParams(marginTop(dp(8)));
        segButton(rotRow, rotSeg, "自由", () -> saveRot("free"));
        segButton(rotRow, rotSeg, "0°", () -> saveRot("0"));
        segButton(rotRow, rotSeg, "90°", () -> saveRot("1"));
        segButton(rotRow, rotSeg, "180°", () -> saveRot("2"));
        segButton(rotRow, rotSeg, "270°", () -> saveRot("3"));
        helper(rotCard, "锁定方向后系统旋转开关不再改变方向；自由则交回系统。");

        syncSelection();
        refreshSummary();
    }

    private void ensureDefaults() {
        SharedPreferences p = prefs();
        if (!p.contains(KEY_RES)) {
            String legacy = p.getString("res_outer", "");
            p.edit().putString(KEY_RES, legacy == null || legacy.isEmpty() ? "1400x1000" : legacy).apply();
        }
        if (!p.contains(KEY_DPI)) {
            int legacyDpi = p.getInt("dpi_outer", 0);
            p.edit().putInt(KEY_DPI, legacyDpi > 0 ? legacyDpi : 360).apply();
        }
        if (!p.contains(KEY_FOLD)) p.edit().putString(KEY_FOLD, "5").apply();
        if ("0".equals(p.getString(KEY_FOLD, "5"))) p.edit().putString(KEY_FOLD, "reset").apply();
        if (!p.contains(KEY_CUTOUT)) p.edit().putBoolean(KEY_CUTOUT, true).apply();
        if (!p.contains(KEY_FTR)) p.edit().putString(KEY_FTR, "disabled").apply();
        if (!p.contains(KEY_ROT)) p.edit().putString(KEY_ROT, "free").apply();
    }

    private void syncSelection() {
        selectSegByLabel(resSeg, resSegLabel());
        selectSegByLabel(dpiSeg, dpiSegLabel());
        selectSegByLabel(foldSeg, foldText());
        selectSegByLabel(cutSeg, cutText());
        selectSegByLabel(ftrSeg, ftrText());
        selectSegByLabel(rotSeg, rotText());
    }

    private String resText() {
        String v = prefs().getString(KEY_RES, "1400x1000");
        if ("1400x1000".equals(v)) return "1400×1000";
        if ("1080x2400".equals(v)) return "1080×2400";
        return v;
    }

    private String dpiText() {
        int d = prefs().getInt(KEY_DPI, 0);
        return d <= 0 ? "不设" : String.valueOf(d);
    }

    private String foldText() {
        String v = prefs().getString(KEY_FOLD, "5");
        return "reset".equals(v) ? "默认" : "展开";
    }

    private String cutText() {
        return prefs().getBoolean(KEY_CUTOUT, true) ? "瀑布屏" : "默认";
    }

    private String ftrText() {
        return "enabled".equals(prefs().getString(KEY_FTR, "disabled")) ? "锁定方向" : "跟随系统";
    }

    private String rotText() {
        String v = prefs().getString(KEY_ROT, "free");
        if ("0".equals(v)) return "0°";
        if ("1".equals(v)) return "90°";
        if ("2".equals(v)) return "180°";
        if ("3".equals(v)) return "270°";
        return "自由";
    }

    private void saveRes(String res) {
        prefs().edit().putString(KEY_RES, res).apply();
        selectSegByLabel(resSeg, resSegLabel());
        refreshSummary();
        flashSaved();
    }

    private void saveDpi(int dpi) {
        prefs().edit().putInt(KEY_DPI, dpi).apply();
        selectSegByLabel(dpiSeg, dpiSegLabel());
        refreshSummary();
        flashSaved();
    }

    private void saveFold(String v) {
        prefs().edit().putString(KEY_FOLD, v).apply();
        selectSegByLabel(foldSeg, foldText());
        refreshSummary();
        flashSaved();
    }

    private void saveCutout(boolean on) {
        prefs().edit().putBoolean(KEY_CUTOUT, on).apply();
        selectSegByLabel(cutSeg, cutText());
        refreshSummary();
        flashSaved();
    }

    private void saveRot(String v) {
        prefs().edit().putString(KEY_ROT, v).apply();
        selectSegByLabel(rotSeg, rotText());
        refreshSummary();
        flashSaved();
    }

    private void refreshSummary() {
        if (resChip != null) resChip.setText("分辨率 " + resText());
        if (dpiChip != null) dpiChip.setText("密度 " + dpiText());
        if (foldChip != null) foldChip.setText("折叠 " + foldText());
        if (cutChip != null) cutChip.setText("刘海 " + cutText());
        if (rotChip != null) rotChip.setText(dirText());
        if (resHelper != null) {
            resHelper.setText("当前：" + resText()
                    + ("自定义".equals(resSegLabel()) ? "（自定义）" : ""));
        }
        if (dpiHelper != null) dpiHelper.setText("当前：" + dpiDisplay());
        if (foldNow != null) foldNow.setText("当前：" + foldText());
        if (cutNow != null) cutNow.setText("当前：" + cutText());
    }

    private void flashSaved() {
        if (savedHint == null) return;
        savedHint.setVisibility(View.VISIBLE);
        savedHint.removeCallbacks(hideSaved);
        savedHint.postDelayed(hideSaved, 2600);
    }

    private String resSegLabel() {
        String v = resText();
        if ("1400×1000".equals(v) || "1080×2400".equals(v)) return v;
        return "自定义";
    }

    private String dpiDisplay() {
        int d = prefs().getInt(KEY_DPI, 0);
        if (d <= 0) return "不设";
        return (d == 306 || d == 360 || d == 400) ? String.valueOf(d) : d + "（自定义）";
    }

    private String dpiSegLabel() {
        int d = prefs().getInt(KEY_DPI, 0);
        if (d == 306 || d == 360 || d == 400) return String.valueOf(d);
        return "自定义";
    }

    private String dirText() {
        if ("自由".equals(rotText())) return "方向自由";
        return "方向 " + rotText()
                + ("enabled".equals(prefs().getString(KEY_FTR, "disabled")) ? "（锁定）" : "");
    }

    private void applyCustomResolution() {
        String w = widthInput.getText().toString().trim();
        String h = heightInput.getText().toString().trim();
        if (w.isEmpty() || h.isEmpty()) {
            toast("请填写宽和高");
            return;
        }
        int wi, hi;
        try {
            wi = Integer.parseInt(w);
            hi = Integer.parseInt(h);
        } catch (Exception e) {
            toast("请输入数字");
            return;
        }
        if (wi < 200 || wi > 4000 || hi < 200 || hi > 4000) {
            toast("宽高需在 200–4000 之间");
            return;
        }
        prefs().edit().putString(KEY_RES, wi + "x" + hi).apply();
        selectSegByLabel(resSeg, resSegLabel());
        refreshSummary();
        flashSaved();
    }

    private void applyCustomDpi() {
        String v = dpiInput.getText().toString().trim();
        if (v.isEmpty()) {
            toast("请填写 DPI");
            return;
        }
        int dpi;
        try {
            dpi = Integer.parseInt(v);
        } catch (Exception e) {
            toast("请输入数字");
            return;
        }
        if (dpi < 100 || dpi > 1000) {
            toast("DPI 需在 100–1000 之间");
            return;
        }
        prefs().edit().putInt(KEY_DPI, dpi).apply();
        selectSegByLabel(dpiSeg, dpiSegLabel());
        refreshSummary();
        flashSaved();
    }

    private SharedPreferences prefs() {
        return createDeviceProtectedStorageContext().getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams marginTop(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px, 0, 0);
        return lp;
    }

    private TextView text(LinearLayout parent, String t, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        parent.addView(tv);
        return tv;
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
        b.setOnClickListener(v -> action.run());
        group.add(b);
        row.addView(b);
        styleSeg(b);
    }

    private void styleSeg(Button b) {
        boolean sel = b.getTag() != null && (Boolean) b.getTag();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(sel ? PRIMARY_CONTAINER : Color.TRANSPARENT);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setTextColor(sel ? ON_PRIMARY_CONTAINER : ON_SURFACE);
        b.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void selectSegByLabel(List<Button> group, String label) {
        for (Button b : group) {
            b.setTag(label != null && label.equals(b.getText().toString()));
            styleSeg(b);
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
        lp.setMargins(dp(4), 0, dp(4), 0);
        e.setLayoutParams(lp);
        row.addView(e);
        return e;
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

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private LinearLayout chipRow(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, 0, 0, dp(8));
        parent.addView(r);
        return r;
    }

    private TextView chip(LinearLayout row, boolean last) {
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, last ? 0 : dp(8), 0);
        tv.setLayoutParams(lp);
        row.addView(tv);
        return tv;
    }
}