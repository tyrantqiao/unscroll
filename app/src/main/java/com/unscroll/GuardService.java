package com.unscroll;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class GuardService extends AccessibilityService {
    public static boolean connected;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, UsagePolicy> policies = new HashMap<>();
    private Set<String> protectedApps;
    private Store store;
    private long last;
    private String foreground = "", previous = "", overlayPackage = "";
    private View overlay;
    private TextView countdown;
    private ProgressBar countdownProgress;
    private long remindUntil;
    private boolean blocking;
    private UsagePolicy.Kind overlayKind = UsagePolicy.Kind.NONE;
    private final Runnable ticker = new Runnable() {
        public void run() { tick(); handler.postDelayed(this, 500); }
    };

    @Override protected void onServiceConnected() {
        handler.removeCallbacks(ticker);
        policies.clear();
        previous = foreground = "";
        removeOverlay();
        store = new Store(this);
        protectedApps = AppCatalog.protectedPackages(this);
        connected = true;
        GuardAlert.clear(this);
        last = SystemClock.elapsedRealtime();
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        boolean sameBoot = boot >= 0 && boot == store.prefs.getInt("boot", -2);
        for (String p : store.configuredPackages()) {
            UsagePolicy policy = new UsagePolicy();
            // An interrupted service cannot prove that a continuous session persisted.
            // Keep a pending cooldown within the same boot, but start a fresh session.
            if (sameBoot) policy.session.blockedUntil = store.prefs.getLong(p + "blocked", 0);
            policies.put(p, policy);
        }
        store.prefs.edit().putInt("boot", boot).apply();
        handler.post(ticker);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (store != null) tick();
    }

    private String currentPackage() {
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        KeyguardManager key = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (!power.isInteractive() || key.isKeyguardLocked()) return "";
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isActive()) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) return "";
            CharSequence name = root.getPackageName();
            String result = name == null ? "" : name.toString();
            root.recycle();
            return result;
        }
        return "";
    }

    private boolean launchable;

    private void extend(String p) {
        if (!p.equals(currentPackage())) return;
        String day = Store.recentDays(1, new Date()).get(0);
        UsagePolicy policy = policies.get(p);
        if (policy != null && store.enabled(p)) {
            UsagePolicy.Rules rules = store.rules(p, day);
            if (rules.daily && day.equals(policy.day) && policy.total >= rules.dailyStop)
                store.extend(p, day, policy.total);
            if (rules.continuous && (policy.session.blockedUntil > SystemClock.elapsedRealtime()
                    || policy.continuousReached(rules))) {
                policy.extendContinuous();
                save(p, policy);
            }
        }
        String key = Store.globalKey(p);
        long total = store.prefs.getLong(key + "today" + day, 0);
        if (overlayKind == UsagePolicy.Kind.GLOBAL_BLOCK && total >= store.limit(key, day))
            store.extend(key, day, total);
        removeOverlay();
        last = SystemClock.elapsedRealtime();
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        long delta = Math.min(1000, Math.max(0, now - last));
        last = now;
        foreground = currentPackage();
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        java.util.Calendar midnight = java.util.Calendar.getInstance();
        midnight.set(java.util.Calendar.HOUR_OF_DAY, 0);
        midnight.set(java.util.Calendar.MINUTE, 0);
        midnight.set(java.util.Calendar.SECOND, 0);
        midnight.set(java.util.Calendar.MILLISECOND, 0);
        long sinceMidnight = Math.max(0, System.currentTimeMillis() - midnight.getTimeInMillis());
        if (!foreground.equals(previous)) {
            launchable = !foreground.isEmpty() && !protectedApps.contains(foreground)
                    && getPackageManager().getLaunchIntentForPackage(foreground) != null;
        }
        boolean global = launchable && store.daily(Store.GLOBAL) && !store.excluded(foreground);
        String keyForApp = Store.globalKey(foreground);
        String globalKey = keyForApp + "today" + day;
        long total = store.prefs.getLong(globalKey, 0);
        long limit = store.limit(keyForApp, day);
        long increment = foreground.equals(previous) ? Math.min(delta, sinceMidnight) : 0;
        boolean needsBlock = false;
        for (String p : store.configuredPackages()) {
            UsagePolicy policy = policies.get(p);
            if (policy == null) { policy = new UsagePolicy(); policies.put(p, policy); }
            policy.day(day, store.prefs.getLong(p + "today" + day, 0),
                    store.prefs.getBoolean(p + "dayWarned" + day, false));
            if (!store.enabled(p) || protectedApps.contains(p)) {
                policy.resetContinuous(); policy.session.blockedUntil = 0;
                save(p, policy);
                store.prefs.edit().putBoolean(p + "lockDone", false).apply();
                continue;
            }
            UsagePolicy.Rules rules = store.rules(p, day);
            boolean active = p.equals(foreground);
            long elapsed = active && p.equals(previous) && !(global && total >= limit) ? delta : 0;

            if (!active && policy.session.used > 0) store.prefs.edit().putLong(p + "lastSession", policy.session.used).apply();
            UsagePolicy.Result result = policy.advance(now, elapsed, Math.min(elapsed, sinceMidnight), active, rules);
            // Assign the sub-second interval straddling midnight to the correct calendar day.
            if (result.counted > sinceMidnight) {
                long oldDayTime = result.counted - sinceMidnight;
                String yesterday = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                        .format(new Date(midnight.getTimeInMillis() - 1));
                String key = p + "today" + yesterday;
                store.prefs.edit().putLong(key, store.prefs.getLong(key, 0) + oldDayTime).apply();

            }
            if (active) increment = Math.min(increment, result.counted);
            if (global && active && total + increment >= limit) {
                save(p, policy);
                continue;
            }
            if (result.blocked()) {
                needsBlock = true;
                if (overlay == null || !blocking || !p.equals(overlayPackage) || overlayKind != result.kind) {
                    showOverlay(p, result);
                }
                if (countdown != null) {
                    countdown.setText(result.kind == UsagePolicy.Kind.DAILY_BLOCK
                            ? "今日累计已达上限，次日恢复使用。"
                            : "休息剩余 " + Math.max(0, (policy.session.blockedUntil - now + 999) / 1000) + " 秒");
                }
                String lockKey = result.kind == UsagePolicy.Kind.DAILY_BLOCK
                        ? p + "dailyLock" + day : p + "lockDone";
                if (store.prefs.getBoolean(p + "lock", false) && !store.prefs.getBoolean(lockKey, false)) {
                    store.prefs.edit().putBoolean(lockKey, true).apply();
                    boolean ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                    store.prefs.edit().putString("lockResult", ok
                            ? "系统已接受锁屏请求，需确认实际效果" : "锁屏请求失败，已保留应用中断").apply();
                }
            } else if (result.kind != UsagePolicy.Kind.NONE
                    && (overlayKind != UsagePolicy.Kind.USE_EXIT && overlayKind != UsagePolicy.Kind.USE_COUNTDOWN
                    || result.kind == UsagePolicy.Kind.USE_EXIT || !p.equals(overlayPackage))) {
                showOverlay(p, result);
                remindUntil = now + reminderDuration(result.kind);
            }
            if (policy.session.blockedUntil == 0) store.prefs.edit().putBoolean(p + "lockDone", false).apply();
            save(p, policy);
        }
        if (global) {
            if (total < limit && increment > 0) {
                total += increment;
                store.prefs.edit().putLong(globalKey, total).apply();
            }
            if (total >= limit) {
                needsBlock = true;
                if (overlay == null || !foreground.equals(overlayPackage)
                        || overlayKind != UsagePolicy.Kind.GLOBAL_BLOCK)
                    showOverlay(foreground, new UsagePolicy.Result(UsagePolicy.Kind.GLOBAL_BLOCK, 0, 0));
            } else if (!needsBlock && (overlay == null || !foreground.equals(overlayPackage))
                    && store.takeGlobalReminder(keyForApp, day, total, limit)) {
                showOverlay(foreground, new UsagePolicy.Result(UsagePolicy.Kind.GLOBAL_REMINDER, 0, 0));
                remindUntil = now + 8000;
                if (countdown != null) countdown.setText("本应用今日还可使用约 " + ((limit - total + 999) / 1000) + " 秒");
            }
        }
        if (overlay != null) {
            if (blocking ? !needsBlock : !overlayPackage.equals(foreground) || (overlayKind == UsagePolicy.Kind.GLOBAL_REMINDER ? !global : !store.enabled(overlayPackage))) {
                removeOverlay();
            } else if (!blocking) {
                long remaining = remindUntil - now;
                if (remaining <= 0) {
                    if (overlayKind == UsagePolicy.Kind.USE_EXIT) leaveApp();
                    else removeOverlay();
                } else if (countdownProgress != null) {
                    updateCountdown(remaining);
                }
            }
        }
        previous = foreground;
    }

    private long reminderDuration(UsagePolicy.Kind kind) {
        switch (kind) {
            case USE_NOTICE: return 4000;
            case USE_COUNTDOWN: return 10000;
            case USE_EXIT: return 30000;
            default: return 8000;
        }
    }

    private void updateCountdown(long remaining) {
        long seconds = (remaining + 999) / 1000;
        String message = overlayKind == UsagePolicy.Kind.USE_EXIT
                ? "将在 " + seconds + " 秒后退出应用" : "提示将在 " + seconds + " 秒后收起";
        if (!message.contentEquals(countdown.getText())) countdown.setText(message);
        countdownProgress.setProgress((int) remaining);
    }

    private void leaveApp() {
        String target = overlayPackage;
        removeOverlay();
        if (!target.equals(currentPackage())) return;
        if (!performGlobalAction(GLOBAL_ACTION_HOME)) {
            store.prefs.edit().putString("error", "系统未能返回桌面，请手动退出应用。").apply();
        }
    }

    private void save(String p, UsagePolicy policy) {
        SharedPreferences.Editor editor = store.prefs.edit();
        editor.putLong(p + "used", policy.session.used)
                .putLong(p + "blocked", policy.session.blockedUntil)
                .putLong(p + "today" + policy.day, policy.total)
                .putBoolean(p + "dayWarned" + policy.day, policy.dailyWarned).apply();
    }

    private void showOverlay(String p, UsagePolicy.Result result) {
        removeOverlay();
        blocking = result.blocked(); overlayPackage = p; overlayKind = result.kind;
        boolean small = result.kind == UsagePolicy.Kind.USE_NOTICE;
        boolean exit = result.kind == UsagePolicy.Kind.USE_EXIT;
        boolean timed = exit || result.kind == UsagePolicy.Kind.USE_COUNTDOWN;
        Ui ui = new Ui(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = ui.dp(small ? 18 : 24);
        panel.setPadding(padding, padding, padding, padding);
        android.graphics.drawable.GradientDrawable card = ui.shape(small ? ui.soft : ui.surface, 24);
        card.setStroke(ui.dp(1), ui.outline);
        panel.setBackground(card);
        panel.setElevation(ui.dp(6));
        String name = p;
        try { name = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(p, 0)).toString(); }
        catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        TextView appName = ui.text(panel, name, 14);
        appName.setTextColor(ui.accent);
        int minutes = result.minutes;
        String duration = minutes < 60 ? minutes + " 分钟"
                : minutes / 60 + " 小时" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " 分钟");
        ui.text(panel, small || timed ? "已连续使用 " + duration
                : result.kind == UsagePolicy.Kind.GLOBAL_BLOCK ? "本应用今日额度已用完"
                : result.kind == UsagePolicy.Kind.GLOBAL_REMINDER ? "即将达到全局设置的上限"
                : result.kind == UsagePolicy.Kind.DAILY_BLOCK ? "今日使用已达上限"
                : blocking ? "连续使用已达上限"
                : result.kind == UsagePolicy.Kind.DAILY_REMINDER ? "今日累计接近上限"
                : "连续使用接近上限", small ? 20 : 26);
        if (small) {
            ui.text(panel, "可以起来活动一下。", 14);
        } else if (timed) {
            countdown = ui.text(panel, "", 15);
            countdownProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            countdownProgress.setMax((int) reminderDuration(result.kind));
            ui.tint(countdownProgress);
            panel.addView(countdownProgress);
            updateCountdown(reminderDuration(result.kind));
            ui.button(panel, exit ? "确认继续使用" : "关闭提醒", true, this::removeOverlay);
            if (exit) ui.button(panel, "现在退出应用", false, this::leaveApp);
        } else {
            countdown = ui.text(panel, blocking ? "休息一会儿，再决定要不要继续。"
                    : "即将到达你设定的使用上限。", 15);
            ui.button(panel, "返回桌面", true, this::leaveApp);
            if (blocking) {
                if (result.kind == UsagePolicy.Kind.GLOBAL_BLOCK)
                    countdown.setText("明日恢复。延长仅对本应用生效。");
                ui.button(panel, "延长 15 分钟", false, () -> extend(p));
            } else {
                ui.button(panel,"继续使用",false,this::removeOverlay);
            }
            ui.button(panel,"调整使用边界",false,() -> { removeOverlay(); startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); });
        }
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (small) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                blocking ? WindowManager.LayoutParams.MATCH_PARENT : WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = blocking ? Gravity.CENTER : Gravity.TOP;
        android.widget.ScrollView container = new android.widget.ScrollView(this);
        container.setClipToPadding(false);
        container.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        if (blocking) container.setBackgroundColor(0x990b1610);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        int width = Math.min(ui.dp(440), Math.max(1, getResources().getDisplayMetrics().widthPixels - ui.dp(32)));
        frame.addView(panel, new android.widget.FrameLayout.LayoutParams(width,
                WindowManager.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        container.setFillViewport(blocking);
        container.addView(frame);
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(container, lp); overlay = container; }
        catch (RuntimeException e) {
            removeOverlay();
            store.prefs.edit().putString("error", "提示界面显示失败：" + e.getClass().getSimpleName()).apply();
        }
    }

    private void removeOverlay() {
        if (overlay != null) ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(overlay);
        overlay = null;
        countdown = null;
        countdownProgress = null;
        overlayKind = UsagePolicy.Kind.NONE;
        overlayPackage = "";
        blocking = false;
    }
    @Override public void onInterrupt() { removeOverlay(); }
    @Override public void onDestroy() {
        boolean wasConnected = connected;
        connected = false;
        handler.removeCallbacksAndMessages(null);
        removeOverlay();
        if (wasConnected) GuardAlert.show(this);
        super.onDestroy();
    }
}
