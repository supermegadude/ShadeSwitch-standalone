package com.samsung.music.qs.lagfix.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.samsung.music.qs.lagfix.R;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.Presets;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import org.json.JSONObject;

/**
 * Status banner plus two tiers: Basic (one-tap presets and a Quick Health Check) and Advanced
 * (per-module controls synced with the presets, hook inspector, shade-timing benchmark, logs).
 */
public final class MainActivity extends Activity {
    private static final int PREVIEW_LOG_LINES = 14;
    private static final long HEALTH_TIMEOUT_MS = 6_000;
    private static final int BENCH_PULLS = 5;
    private static final String UI_PREFS = "ui";
    private static final String KEY_ADVANCED = "advanced";
    private static final String KEY_BENCH_PHASE = "bench_phase";
    private static final String KEY_BENCH_RESTORE = "bench_restore";

    private enum Phase { IDLE, BASELINE, OPTIMIZED, DONE }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean healthRunning = new AtomicBoolean();
    private ConfigStore store;
    private SharedPreferences ui;
    private Ui v;
    private boolean binding;

    private Diagnostics.FrameworkInfo lastFramework = new Diagnostics.FrameworkInfo();
    private StatusStore.Report lastReport;
    private ModuleConfig lastConfig = ModuleConfig.DEFAULTS;
    private StatusEvaluator.Verdict lastVerdict;

    // Banner
    private TextView bannerTitle, bannerDetail;
    private Button restartButton;
    // Tabs
    private Button tabBasic, tabAdvanced;
    private LinearLayout basicPane, advancedPane;
    // Basic
    private final Map<String, LinearLayout> presetCards = new LinkedHashMap<>();
    private TextView presetHeader;
    private TextView healthSummary;
    private LinearLayout healthList;
    private Button healthButton;
    private TextView basicDevice;
    // Advanced
    private Switch master, waveSwitch, blurSwitch, colorsSwitch, verboseSwitch, profilingSwitch;
    private SeekBar legacySeek, colorfulSeek, blurSeek;
    private TextView legacyLabel, colorfulLabel, blurLabel, waveStatus, blurStatus, colorsStatus, advancedPreset;
    private final Map<String, CheckBox> logModules = new LinkedHashMap<>();
    private TextView inspectorText, benchText, shadeText, timingsText, logsText, deviceText, connectionNote;
    private Button benchStart, benchNext, benchCancel;

    private final ContentObserver reportObserver = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            refresh();
        }
    };
    private final Runnable serviceListener = this::refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = ConfigStore.get(this);
        ui = getSharedPreferences(UI_PREFS, MODE_PRIVATE);
        v = new Ui(this);

        ScrollView root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout content = findViewById(R.id.content);

        TextView appTitle = v.text("ShadeSwitch", 26);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setPadding(0, v.dp(16), 0, 0);
        content.addView(appTitle);
        content.addView(v.muted("Quick Settings lag fixes for Samsung One UI"));

        buildBanner(content);
        buildTabs(content);
        basicPane = v.column();
        advancedPane = v.column();
        content.addView(basicPane);
        content.addView(advancedPane);
        buildBasic(basicPane);
        buildAdvanced(advancedPane);
        showAdvanced(ui.getBoolean(KEY_ADVANCED, false));
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(Uri.parse(Contract.STATUS_URI), true, reportObserver);
        ModuleApp.addListener(serviceListener);
        refresh();
        ping(false);
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(reportObserver);
        ModuleApp.removeListener(serviceListener);
        super.onStop();
    }

    // ================================================================ layout

    private void buildBanner(LinearLayout content) {
        LinearLayout card = v.card(content, null);
        bannerTitle = v.text("Checking…", 19);
        bannerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(bannerTitle);
        bannerDetail = v.body("");
        card.addView(bannerDetail);
        restartButton = v.button("Restart System UI", x -> confirmRestart());
        restartButton.setVisibility(View.GONE);
        v.buttons(card, v.button("Refresh", x -> ping(true)), restartButton);
    }

    private void buildTabs(LinearLayout content) {
        LinearLayout row = v.row();
        ((LinearLayout.LayoutParams) row.getLayoutParams()).topMargin = v.dp(12);
        tabBasic = v.button("Basic", x -> showAdvanced(false));
        tabAdvanced = v.button("Advanced", x -> showAdvanced(true));
        row.addView(tabBasic);
        row.addView(tabAdvanced);
        content.addView(row);
    }

    private void showAdvanced(boolean advanced) {
        ui.edit().putBoolean(KEY_ADVANCED, advanced).apply();
        basicPane.setVisibility(advanced ? View.GONE : View.VISIBLE);
        advancedPane.setVisibility(advanced ? View.VISIBLE : View.GONE);
        styleTab(tabBasic, !advanced);
        styleTab(tabAdvanced, advanced);
    }

    private void styleTab(Button tab, boolean selected) {
        tab.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tab.setBackgroundResource(selected ? R.drawable.card_selected : R.drawable.card_background);
        tab.setTextColor(getColor(selected ? R.color.accent : R.color.muted));
    }

    // ---------------------------------------------------------------- Basic

    private void buildBasic(LinearLayout pane) {
        presetHeader = v.title("Choose a preset");
        presetHeader.setPadding(v.dp(4), v.dp(16), 0, 0);
        pane.addView(presetHeader);
        pane.addView(v.muted("Applies instantly to System UI; no reboot. Fine-tune in Advanced."));
        for (Presets.Preset preset : Presets.ALL) {
            LinearLayout card = v.card(pane, preset.title);
            card.addView(v.body(preset.summary));
            StringBuilder bullets = new StringBuilder();
            for (String change : preset.changes) bullets.append("✓  ").append(change).append('\n');
            for (String tradeoff : preset.tradeoffs) bullets.append("–  ").append(tradeoff).append('\n');
            TextView list = v.muted(bullets.toString().trim());
            list.setPadding(0, v.dp(6), 0, 0);
            card.addView(list);
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(x -> applyPreset(preset.id));
            presetCards.put(preset.id, card);
        }

        LinearLayout health = v.card(pane, "Quick Health Check");
        health.addView(v.muted("Checks that the module is enabled, loaded into System UI, talking to this app, and that each optimisation found its target on your firmware."));
        healthButton = v.primary("Run Quick Health Check", x -> runHealthCheck());
        health.addView(healthButton);
        healthSummary = v.body("");
        healthSummary.setTypeface(Typeface.DEFAULT_BOLD);
        healthSummary.setPadding(0, v.dp(8), 0, 0);
        health.addView(healthSummary);
        healthList = v.column();
        health.addView(healthList);

        LinearLayout device = v.card(pane, "This phone");
        basicDevice = v.mono("");
        device.addView(basicDevice);
    }

    // ---------------------------------------------------------------- Advanced

    private void buildAdvanced(LinearLayout pane) {
        LinearLayout top = v.card(pane, "Optimisations");
        advancedPreset = v.body("");
        top.addView(advancedPreset);
        master = v.toggle(top, "All optimisations", "Master switch. Off = Stock: Samsung's values are restored live.");
        master.setOnCheckedChangeListener((b, on) -> edit(c -> c.enabled(on)));
        connectionNote = v.muted("");
        top.addView(connectionNote);
        v.buttons(top, v.button("Reset to Balanced", x -> applyPreset(Presets.BALANCED)));

        LinearLayout wave = v.card(pane, "Media player wave");
        wave.addView(v.muted("Samsung redraws the playback wave with a sample every 2 px, every frame. A larger step draws the same shape with fewer points."));
        waveSwitch = v.toggle(wave, "Lighter wave sampling", null);
        waveSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.mediaWave(on)));
        legacyLabel = v.body("");
        wave.addView(legacyLabel);
        legacySeek = v.seek(wave, ModuleConfig.MAX_LEGACY_STEP - ModuleConfig.MIN_LEGACY_STEP);
        legacySeek.setOnSeekBarChangeListener(seekWriter(
                p -> legacyLabel.setText(legacyText(p + ModuleConfig.MIN_LEGACY_STEP)),
                p -> c -> c.legacyStep(p + ModuleConfig.MIN_LEGACY_STEP)));
        colorfulLabel = v.body("");
        wave.addView(colorfulLabel);
        colorfulSeek = v.seek(wave, ModuleConfig.MAX_COLORFUL_STEP - ModuleConfig.MIN_COLORFUL_STEP);
        colorfulSeek.setOnSeekBarChangeListener(seekWriter(
                p -> colorfulLabel.setText(colorfulText(p + ModuleConfig.MIN_COLORFUL_STEP)),
                p -> c -> c.colorfulStep(p + ModuleConfig.MIN_COLORFUL_STEP)));
        waveStatus = v.muted("");
        wave.addView(waveStatus);

        LinearLayout blur = v.card(pane, "Panel background blur");
        blur.addView(v.muted("Scales the blur radius Samsung requests for the Quick Settings window. 100% is stock; lower is lighter for the GPU and shows more wallpaper. Takes effect from the next pull-down."));
        blurSwitch = v.toggle(blur, "Lighter blur", null);
        blurSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.blur(on)));
        blurLabel = v.body("");
        blur.addView(blurLabel);
        blurSeek = v.seek(blur, ModuleConfig.MAX_BLUR_SCALE / 5);
        blurSeek.setOnSeekBarChangeListener(seekWriter(
                p -> blurLabel.setText(blurText(p * 5)),
                p -> c -> c.blurScale(p * 5)));
        blurStatus = v.muted("");
        blur.addView(blurStatus);

        LinearLayout colors = v.card(pane, "Album-art colours");
        colors.addView(v.muted("Samsung recomputes the media card's colour palette from the artwork whenever the card rebinds. This reuses the result while the artwork bitmap is unchanged."));
        colorsSwitch = v.toggle(colors, "Cache artwork colours", null);
        colorsSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.mediaColors(on)));
        colorsStatus = v.muted("");
        colors.addView(colorsStatus);

        LinearLayout skipped = v.card(pane, "Measured, not changed");
        skipped.addView(v.body("Tile refresh debouncing and shade animation / layout-pass throttling are not offered."));
        skipped.addView(v.muted("On the S23 Ultra trace, tile state updates and their binder calls were a negligible share of System UI time while the shade moved, so a debounce would only delay tile state. Skipping measure/layout passes or animation frames risks stuck or half-drawn panels. "
                + "The profiling probes below time notification-stack layout, shade window measure, QS expansion and the quick-panel blur animation, so you can see these costs on your own phone. "
                + "Other Xposed modules that add views to the status bar or shade can cost more than all of these: with profiling on, the Hook Inspector lists who keeps re-laying out the shade, with the package of any non-Samsung code."));

        LinearLayout logging = v.card(pane, "Profiling and logging");
        profilingSwitch = v.toggle(logging, "Profiling probes",
                "Times shade frames and key System UI methods. Hooks only while on; adds a few µs per call.");
        profilingSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.profiling(on)));
        verboseSwitch = v.toggle(logging, "Verbose logging", "Debug lines in the System UI log, for the modules ticked below (none ticked = all).");
        verboseSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.verbose(on)));
        for (String module : HookTargets.LOGGABLE_MODULES) {
            CheckBox box = new CheckBox(this);
            box.setText(HookTargets.moduleLabel(module));
            box.setOnCheckedChangeListener((b, on) -> {
                if (binding) return;
                edit(c -> c.verboseModules(checkedModules()));
            });
            logModules.put(module, box);
            logging.addView(box);
        }

        LinearLayout bench = v.card(pane, "Shade benchmark (before / after)");
        bench.addView(v.muted("Measures real pull-downs: frame intervals, dropped frames and the UI-thread work per shade frame with optimisations off, then on. You pull the shade; the app switches settings between steps."));
        benchText = v.body("");
        benchText.setPadding(0, v.dp(6), 0, 0);
        bench.addView(benchText);
        benchStart = v.button("Start", x -> benchStart());
        benchNext = v.button("Next", x -> benchNext());
        benchCancel = v.button("Cancel", x -> benchCancel());
        v.buttons(bench, benchStart, benchNext, benchCancel);
        shadeText = v.mono("");
        shadeText.setPadding(0, v.dp(8), 0, 0);
        bench.addView(shadeText);

        LinearLayout timings = v.card(pane, "Method timings");
        timings.addView(v.muted("Per-call time of each probed method, split by whether optimisations were on."));
        timingsText = v.mono("");
        timings.addView(timingsText);

        LinearLayout inspector = v.card(pane, "Hook inspector");
        inspector.addView(v.muted("✓ attached · – not on this build · ✗ failed · · waiting (profiling probes attach only while profiling is on)"));
        inspectorText = v.mono("");
        inspector.addView(inspectorText);

        LinearLayout logs = v.card(pane, "System UI log");
        logsText = v.mono("");
        logs.addView(logsText);
        v.buttons(logs, v.button("View all", x -> showLogs()), v.button("Copy", x -> copy(reportText())),
                v.button("Export", x -> shareReport()));
        v.buttons(logs, v.button("Reset counters and log", x -> io(store::resetCounters)));

        LinearLayout device = v.card(pane, "Device");
        deviceText = v.mono("");
        device.addView(deviceText);
    }

    // ================================================================ data

    /** Collects framework + report + config off the main thread, then renders. */
    private void refresh() {
        ModuleApp.IO.execute(() -> {
            Diagnostics.FrameworkInfo fw = Diagnostics.framework();
            StatusStore.Report report = StatusStore.load(this);
            ModuleConfig config = store.load();
            StatusEvaluator.Verdict verdict = StatusEvaluator.evaluate(Diagnostics.input(fw, report, config));
            String device = Diagnostics.deviceInfo(this, report, fw);
            main.post(() -> render(fw, report, config, verdict, device));
        });
    }

    private void render(Diagnostics.FrameworkInfo fw, StatusStore.Report report, ModuleConfig config,
                        StatusEvaluator.Verdict verdict, String device) {
        if (isDestroyed()) return;
        lastFramework = fw;
        lastReport = report;
        lastConfig = config;
        lastVerdict = verdict;

        renderBanner(verdict);
        renderControls(config);
        connectionNote.setText(fw.bound
                ? "Changes apply live to System UI."
                : "Not connected to LSPosed/Vector. Changes are saved here and pushed once the module is enabled.");
        String hooks = Diagnostics.hooksText(report);
        inspectorText.setText(hooks);
        waveStatus.setText(moduleStatus(report, HookTargets.WAVE_HOOKS));
        blurStatus.setText(moduleStatus(report, List.of(HookTargets.BLUR_RADIUS)) + extraLine(report, "Panel blur"));
        colorsStatus.setText(moduleStatus(report, List.of(HookTargets.MEDIA_COLOR_CACHE)) + extraLine(report, "Album-art"));
        shadeText.setText(Diagnostics.shadeText(report));
        timingsText.setText(Diagnostics.timingsText(report));
        renderBench(report);
        basicDevice.setText(device);
        deviceText.setText(device);
        List<String> logs = report == null ? List.of() : report.logs();
        logsText.setText(logs.isEmpty() ? "No log lines yet."
                : String.join("\n", logs.subList(Math.max(0, logs.size() - PREVIEW_LOG_LINES), logs.size())));
    }

    private void renderBanner(StatusEvaluator.Verdict verdict) {
        int color = getColor(switch (verdict.level) {
            case ACTIVE -> R.color.ok;
            case PARTIAL, RESTART_REQUIRED -> R.color.warn;
            case INACTIVE -> R.color.bad;
        });
        String state = switch (verdict.level) {
            case ACTIVE -> "● Active";
            case PARTIAL -> "● Active with warnings";
            case RESTART_REQUIRED -> "● System UI restart required";
            case INACTIVE -> "● Inactive";
        };
        bannerTitle.setText(state);
        bannerTitle.setTextColor(color);
        String headline = verdict.headline;
        int colon = headline.indexOf(": ");
        if (colon > 0 && verdict.level == StatusEvaluator.Level.ACTIVE) headline = headline.substring(colon + 2);
        headline = Character.toUpperCase(headline.charAt(0)) + headline.substring(1);
        StringBuilder detail = new StringBuilder(headline);
        for (StatusEvaluator.Check check : verdict.checks) {
            if (check.result == StatusEvaluator.Result.FAIL || check.result == StatusEvaluator.Result.WARN) {
                detail.append('\n').append(check);
            }
        }
        bannerDetail.setText(detail);
        restartButton.setVisibility(verdict.level == StatusEvaluator.Level.RESTART_REQUIRED ? View.VISIBLE : View.GONE);
    }

    private void renderControls(ModuleConfig config) {
        String preset = Presets.match(config);
        presetHeader.setText("Choose a preset · current: " + Presets.title(preset));
        for (Map.Entry<String, LinearLayout> entry : presetCards.entrySet()) {
            entry.getValue().setBackgroundResource(entry.getKey().equals(preset)
                    ? R.drawable.card_selected : R.drawable.card_background);
        }
        advancedPreset.setText("Preset: " + Presets.title(preset)
                + (Presets.CUSTOM.equals(preset) ? " (your own mix; pick a preset in Basic to replace it)" : ""));

        binding = true;
        master.setChecked(config.enabled);
        waveSwitch.setChecked(config.mediaWave);
        blurSwitch.setChecked(config.blur);
        colorsSwitch.setChecked(config.mediaColors);
        verboseSwitch.setChecked(config.verbose);
        profilingSwitch.setChecked(config.profiling);
        legacySeek.setProgress(config.legacyStep - ModuleConfig.MIN_LEGACY_STEP);
        colorfulSeek.setProgress(config.colorfulStep - ModuleConfig.MIN_COLORFUL_STEP);
        blurSeek.setProgress(config.blurScale / 5);
        for (Map.Entry<String, CheckBox> entry : logModules.entrySet()) {
            entry.getValue().setChecked(config.verboseModules.contains(entry.getKey()));
            entry.getValue().setEnabled(config.verbose);
        }
        binding = false;

        for (View control : List.of(waveSwitch, blurSwitch, colorsSwitch, legacySeek, colorfulSeek, blurSeek)) {
            control.setEnabled(config.enabled);
        }
        legacySeek.setEnabled(config.enabled && config.mediaWave);
        colorfulSeek.setEnabled(config.enabled && config.mediaWave);
        blurSeek.setEnabled(config.enabled && config.blur);
        legacyLabel.setText(legacyText(config.legacyStep));
        colorfulLabel.setText(colorfulText(config.colorfulStep));
        blurLabel.setText(blurText(config.blurScale));
    }

    private static String legacyText(int step) {
        return "Legacy wave step: " + step + "  (stock " + ModuleConfig.STOCK_STEP + ")";
    }

    private static String colorfulText(int step) {
        return "Colourful wave step: " + step + "  (stock " + ModuleConfig.STOCK_STEP + ", max 8)";
    }

    private static String blurText(int percent) {
        return "Blur radius: " + percent + "% of stock";
    }

    private static String moduleStatus(StatusStore.Report report, List<String> ids) {
        if (report == null) return "Hook status: waiting for System UI";
        int attached = 0;
        long calls = 0;
        long applied = 0;
        for (String id : ids) {
            JSONObject h = report.hook(id);
            if (h == null) continue;
            if (Contract.STATUS_ATTACHED.equals(h.optString(Contract.H_STATUS))) attached++;
            calls += h.optLong(Contract.H_HITS);
            applied += h.optLong(Contract.H_APPLIED);
        }
        if (attached == 0) return "Hook status: not available on this System UI build";
        return "Hook status: " + attached + "/" + ids.size() + " attached · " + calls + " calls · " + applied + " applied";
    }

    private static String extraLine(StatusStore.Report report, String prefix) {
        for (String line : Diagnostics.extrasText(report).split("\n")) {
            if (line.startsWith(prefix)) return "\n" + line;
        }
        return "";
    }

    private Set<String> checkedModules() {
        Set<String> modules = new LinkedHashSet<>();
        for (Map.Entry<String, CheckBox> entry : logModules.entrySet()) {
            if (entry.getValue().isChecked()) modules.add(entry.getKey());
        }
        return modules.size() == logModules.size() ? Set.of() : modules;
    }

    // ================================================================ actions

    /** Advanced edit: applied on top of the latest config; the preset indicator follows. */
    private void edit(UnaryOperator<ModuleConfig.Builder> change) {
        if (binding) return;
        ModuleConfig next = change.apply(lastConfig.toBuilder()).build();
        lastConfig = next;
        renderControls(next);
        io(() -> store.apply(next));
    }

    private void applyPreset(String presetId) {
        ModuleConfig next = Presets.apply(presetId, lastConfig);
        lastConfig = next;
        renderControls(next);
        io(() -> store.apply(next));
        toast(Presets.title(presetId) + " applied");
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface Change {
        UnaryOperator<ModuleConfig.Builder> of(int progress);
    }

    private SeekBar.OnSeekBarChangeListener seekWriter(IntConsumer label, Change change) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) label.accept(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                edit(change.of(bar.getProgress()));
            }
        };
    }

    private interface Write {
        boolean run();
    }

    /** Runs a config write off the main thread and tells the user if SystemUI won't see it yet. */
    private void io(Write write) {
        ModuleApp.IO.execute(() -> {
            boolean delivered = write.run();
            main.post(() -> {
                if (!delivered) toast("Saved locally. LSPosed/Vector service not connected");
                refresh();
            });
        });
    }

    private void ping(boolean announce) {
        ModuleApp.IO.execute(() -> {
            long nonce = store.ping();
            if (announce) main.post(() -> toast(nonce > 0 ? "Asked System UI for a fresh report"
                    : "Service not connected; showing last known state"));
            main.post(this::refresh);
        });
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this)
                .setTitle("Restart System UI?")
                .setMessage("The status bar and navigation restart (the screen flickers for a second or two). Needs root; approve the su prompt. Without root, reboot the phone instead.")
                .setPositiveButton("Restart", (d, w) -> ModuleApp.IO.execute(() -> {
                    String error = RootShell.restartSystemUi();
                    main.post(() -> toast(error == null ? "System UI restarting…" : "Couldn't restart: " + error + ". Reboot instead."));
                    if (error == null) main.postDelayed(() -> ping(false), 6_000);
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- health check

    /**
     * Framework, scope and load checks; a ping round trip (app → remote prefs → System UI listener
     * → provider → app); settings echo; per-module hook attachment.
     */
    private void runHealthCheck() {
        if (!healthRunning.compareAndSet(false, true)) return;
        healthButton.setEnabled(false);
        healthSummary.setText("Checking…");
        healthList.removeAllViews();
        ModuleApp.IO.execute(() -> {
            StatusEvaluator.Verdict verdict;
            try {
                Diagnostics.FrameworkInfo fw = Diagnostics.framework();
                ModuleConfig config = store.load();
                long start = System.currentTimeMillis();
                long nonce = store.ping();
                StatusStore.Report report = null;
                long roundTrip = -1;
                if (nonce > 0) {
                    while (System.currentTimeMillis() - start < HEALTH_TIMEOUT_MS) {
                        report = StatusStore.load(this);
                        if (report != null && report.pingNonce() == nonce) {
                            roundTrip = System.currentTimeMillis() - start;
                            break;
                        }
                        Thread.sleep(150);
                    }
                }
                if (report == null) report = StatusStore.load(this);
                StatusEvaluator.Input in = Diagnostics.input(fw, report, config);
                in.pingAttempted = true;
                in.pingRoundTripMs = roundTrip;
                in.pingTimeoutMs = HEALTH_TIMEOUT_MS;
                if (roundTrip < 0) in.reportConfig = null; // an old report says nothing about current settings
                verdict = StatusEvaluator.evaluate(in);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                verdict = null;
            } catch (Throwable error) {
                verdict = null;
                main.post(() -> healthSummary.setText("Health check crashed: " + error));
            } finally {
                healthRunning.set(false);
            }
            StatusEvaluator.Verdict result = verdict;
            main.post(() -> {
                healthButton.setEnabled(true);
                refresh();
                if (result == null || isDestroyed()) return;
                renderHealth(result);
            });
        });
    }

    private void renderHealth(StatusEvaluator.Verdict verdict) {
        int pass = verdict.count(StatusEvaluator.Result.PASS);
        int warn = verdict.count(StatusEvaluator.Result.WARN);
        int fail = verdict.count(StatusEvaluator.Result.FAIL);
        String overall = fail > 0 ? "Fail" : warn > 0 ? "Pass with warnings" : "Pass";
        healthSummary.setText(overall + " · " + pass + " passed, " + warn + " warnings, " + fail + " failed");
        healthSummary.setTextColor(getColor(fail > 0 ? R.color.bad : warn > 0 ? R.color.warn : R.color.ok));
        healthList.removeAllViews();
        for (StatusEvaluator.Check check : verdict.checks) {
            TextView line = v.body(check.toString());
            line.setPadding(0, v.dp(4), 0, 0);
            switch (check.result) {
                case PASS -> line.setTextColor(getColor(R.color.ok));
                case WARN -> line.setTextColor(getColor(R.color.warn));
                case FAIL -> line.setTextColor(getColor(R.color.bad));
                case INFO -> line.setTextColor(getColor(R.color.muted));
            }
            healthList.addView(line);
        }
        Button copyButton = v.button("Copy result", x -> copy(verdict.format()));
        v.buttons(healthList, copyButton);
    }

    // ---------------------------------------------------------------- benchmark

    private Phase phase() {
        try {
            return Phase.valueOf(ui.getString(KEY_BENCH_PHASE, Phase.IDLE.name()));
        } catch (IllegalArgumentException unknown) {
            return Phase.IDLE;
        }
    }

    private ModuleConfig benchRestore() {
        try {
            JSONObject json = new JSONObject(ui.getString(KEY_BENCH_RESTORE, "{}"));
            Map<String, Object> map = new LinkedHashMap<>();
            for (java.util.Iterator<String> it = json.keys(); it.hasNext(); ) {
                String key = it.next();
                map.put(key, json.get(key));
            }
            return map.isEmpty() ? lastConfig : ModuleConfig.from(map);
        } catch (Exception broken) {
            return lastConfig;
        }
    }

    private void setPhase(Phase phase) {
        ui.edit().putString(KEY_BENCH_PHASE, phase.name()).apply();
        renderBench(lastReport);
    }

    private void benchStart() {
        ModuleConfig restore = lastConfig;
        ui.edit().putString(KEY_BENCH_RESTORE, new JSONObject(restore.toMap()).toString()).apply();
        ModuleConfig baseline = restore.toBuilder().enabled(false).profiling(true).build();
        lastConfig = baseline;
        renderControls(baseline);
        io(() -> store.apply(baseline) & store.resetCounters());
        setPhase(Phase.BASELINE);
    }

    private void benchNext() {
        Phase phase = phase();
        ModuleConfig restore = benchRestore();
        if (phase == Phase.BASELINE) {
            ModuleConfig target = restore.enabled ? restore : Presets.apply(Presets.BALANCED, restore);
            ModuleConfig optimized = target.toBuilder().profiling(true).build();
            lastConfig = optimized;
            renderControls(optimized);
            io(() -> store.apply(optimized));
            setPhase(Phase.OPTIMIZED);
        } else if (phase == Phase.OPTIMIZED) {
            ModuleConfig finished = (restore.enabled ? restore : Presets.apply(Presets.BALANCED, restore))
                    .toBuilder().profiling(restore.profiling).build();
            lastConfig = finished;
            renderControls(finished);
            io(() -> store.apply(finished));
            setPhase(Phase.DONE);
            ping(false);
        }
    }

    private void benchCancel() {
        Phase phase = phase();
        if (phase == Phase.BASELINE || phase == Phase.OPTIMIZED) {
            ModuleConfig restore = benchRestore();
            lastConfig = restore;
            renderControls(restore);
            io(() -> store.apply(restore));
        }
        setPhase(Phase.IDLE);
    }

    private void renderBench(StatusStore.Report report) {
        Phase phase = phase();
        JSONObject off = report == null ? null : report.shade(false);
        JSONObject on = report == null ? null : report.shade(true);
        long offPulls = off == null ? 0 : off.optLong(Contract.SH_SESSIONS);
        long onPulls = on == null ? 0 : on.optLong(Contract.SH_SESSIONS);
        switch (phase) {
            case IDLE -> {
                benchText.setText("Tap Start. Optimisations switch off and profiling switches on; counters are reset.");
                benchStart.setText("Start");
                benchNext.setEnabled(false);
                benchCancel.setEnabled(false);
            }
            case BASELINE -> {
                benchText.setText("Step 1 of 2 · optimisations OFF\nPull Quick Settings fully down and back up "
                        + BENCH_PULLS + " times, then tap Next.\nRecorded: " + offPulls + " pull-downs"
                        + (offPulls >= BENCH_PULLS ? " ✓" : "") + "  (updates every few seconds)");
                benchNext.setEnabled(true);
                benchCancel.setEnabled(true);
            }
            case OPTIMIZED -> {
                benchText.setText("Step 2 of 2 · optimisations ON\nPull Quick Settings down and up "
                        + BENCH_PULLS + " more times the same way, then tap Next for results.\nRecorded: "
                        + onPulls + " pull-downs" + (onPulls >= BENCH_PULLS ? " ✓" : ""));
                benchNext.setEnabled(true);
                benchCancel.setEnabled(true);
            }
            case DONE -> {
                benchText.setText("Done. Settings restored. Results below compare the two runs; tap Start to run again.\n"
                        + "Media playing during both runs makes the wave comparison meaningful.");
                benchStart.setText("Run again");
                benchNext.setEnabled(false);
                benchCancel.setEnabled(true);
                benchCancel.setText("Clear");
            }
        }
        if (phase != Phase.DONE) benchCancel.setText("Cancel");
        benchStart.setEnabled(phase == Phase.IDLE || phase == Phase.DONE);
    }

    // ---------------------------------------------------------------- logs and export

    private String reportText() {
        StatusEvaluator.Verdict verdict = lastVerdict != null ? lastVerdict
                : StatusEvaluator.evaluate(Diagnostics.input(lastFramework, lastReport, lastConfig));
        return Diagnostics.fullReport(this, lastFramework, lastReport, lastConfig, verdict);
    }

    private void showLogs() {
        List<String> logs = lastReport == null ? List.of() : lastReport.logs();
        TextView view = v.mono(logs.isEmpty() ? "No log lines yet." : String.join("\n", logs));
        view.setTextSize(11);
        int pad = v.dp(16);
        view.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        new AlertDialog.Builder(this)
                .setTitle("System UI log (" + logs.size() + " lines)")
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton("Export", (d, w) -> shareReport())
                .show();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void copy(String text) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("ShadeSwitch diagnostics", text));
        toast("Copied");
    }

    private void shareReport() {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "ShadeSwitch diagnostics")
                .putExtra(Intent.EXTRA_TEXT, reportText());
        startActivity(Intent.createChooser(send, "Export diagnostics"));
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
