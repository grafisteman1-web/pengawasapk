package com.exambrow.pengawas;

import android.Manifest;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final int COLOR_PRIMARY = 0xFFEA580C;
    private static final int COLOR_BLUE = 0xFF2563EB;
    private static final int COLOR_GREEN = 0xFF059669;
    private static final int COLOR_AMBER = 0xFFD97706;
    private static final int COLOR_RED = 0xFFDC2626;
    private static final int COLOR_BG = 0xFFF1F5F9;
    private static final int COLOR_TEXT = 0xFF0F172A;
    private static final int COLOR_MUTED = 0xFF64748B;

    private PrefStore prefs;
    private final ExecutorService ioExec = Executors.newCachedThreadPool();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private LinearLayout rootContainer;
    private View viewLogin, viewApp;
    private LinearLayout tabDashboard, tabBeritaAcara, tabTukarJadwal;
    private Button btnTabDash, btnTabBa, btnTabSwap;

    private EditText inpServerUrl, inpUser, inpPass;
    private TextView lblLoginStatus, lblBrandLogin;

    private TextView lblTopTitle, lblTopSub, lblConnBadge, lblBellQuick;
    private LinearLayout boxRoomBanner, listSessionsContainer;
    private TextView lblRoomBadge, lblRoomHeading, lblRoomSub, lblSlotCountdown;
    private TextView lblTokenCode, lblTokenSub, stActive, stViol, stSusp, stDone;
    private EditText inpSearchLive;
    private Spinner selFilterStatus, selFilterMapel, selFilterKelas;

    private TextView lblBaSyncBanner, kpiBaTotal, kpiBaHadir, kpiBaAbsen, kpiBaPct;
    private Spinner selBaExam, selBaPaper;
    private EditText inpBaKop1, inpBaKop2, inpBaSekolah, inpBaAlamat;
    private EditText inpBaKegiatan, inpBaTa, inpBaKota, inpBaTanggal, inpBaSesi, inpBaJamMulai, inpBaJamSelesai, inpBaDurasi;
    private EditText inpBaP1Nama, inpBaP1Nip, inpBaP2Nama, inpBaP2Nip, inpBaCatatan;
    private LinearLayout listAttendanceContainer;

    private LinearLayout listSwapIncoming, listSwapHistory;
    private Spinner selSwapMode, selSwapFrom, selSwapTo, selSwapTeacher;
    private EditText inpSwapReason;

    private JSONArray liveSessions = new JSONArray();
    private JSONArray attendanceSessions = new JSONArray();
    private JSONArray studentsLookup = new JSONArray();
    private JSONArray examsMeta = new JSONArray();
    private JSONObject roomScope = new JSONObject();
    private JSONObject baStore = new JSONObject();
    private JSONObject swapState = new JSONObject();

    private String currentToken = "------";
    private int tokenRotateMin = 15;
    private int tokenNextRotateSec = 0;
    private long nextTransitionEpochMs = 0;
    private long transitionFiredMs = 0;
    private int pendingSwapCount = 0;
    private int activeTabIndex = 0;

    private final Runnable secondTicker = new Runnable() {
        @Override
        public void run() {
            if (prefs.isLoggedIn()) {
                if (tokenRotateMin > 0 && tokenNextRotateSec > 0) {
                    tokenNextRotateSec--;
                    updateTokenUi();
                }
                updateSlotCountdownUi();
            }
            uiHandler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver serviceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String act = intent.getAction();
            if (ProctorMonitorService.BROADCAST_LIVE_DATA.equals(act)) {
                String liveJson = intent.getStringExtra("live_json");
                onReceiveLivePayload(liveJson);
            } else if (ProctorMonitorService.BROADCAST_CONN_ERR.equals(act)) {
                String err = intent.getStringExtra("error");
                setConnStatus(false, "Terputus: " + (err == null ? "Offline" : err));
            } else if (ProctorMonitorService.BROADCAST_AUTH_EXPIRED.equals(act)) {
                Toast.makeText(MainActivity.this, "Sesi login berakhir. Silakan masuk kembali.", Toast.LENGTH_LONG).show();
                prefs.clearSession();
                showLoginScreen();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new PrefStore(this);
        try {
            baStore = new JSONObject(prefs.getBaCacheJson());
        } catch (Exception e) {
            baStore = new JSONObject();
        }

        requestNotificationPermissionIfNeeded();
        buildEntireUi();
        setContentView(rootContainer);

        IntentFilter filter = new IntentFilter();
        filter.addAction(ProctorMonitorService.BROADCAST_LIVE_DATA);
        filter.addAction(ProctorMonitorService.BROADCAST_CONN_ERR);
        filter.addAction(ProctorMonitorService.BROADCAST_AUTH_EXPIRED);
        ContextCompat.registerReceiver(this, serviceReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);

        if (prefs.isLoggedIn()) {
            enterAppDashboard();
        } else {
            showLoginScreen();
            testBrandingQuiet();
        }
        uiHandler.postDelayed(secondTicker, 1000);
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(secondTicker);
        try { unregisterReceiver(serviceReceiver); } catch (Exception ignored) {}
        ioExec.shutdownNow();
        super.onDestroy();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundBg(int fillColor, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    private TextView makeLabel(String text, float sp, boolean bold, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private EditText makeInput(String hint, String value, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setInputType(inputType);
        et.setTextSize(14);
        et.setTextColor(COLOR_TEXT);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setBackground(roundBg(0xFFF8FAFC, 10, 0xFFCBD5E1, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        et.setLayoutParams(lp);
        return et;
    }

    private Button makeBtn(String text, int bgColor, int textColor, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(13);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(roundBg(bgColor, 10, bgColor == Color.WHITE ? 0xFFCBD5E1 : bgColor, bgColor == Color.WHITE ? 1 : 0));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setMinHeight(dp(40));
        b.setOnClickListener(listener);
        return b;
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundBg(Color.WHITE, 14, 0xFFE2E8F0, 1));
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private void buildEntireUi() {
        rootContainer = new LinearLayout(this);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setBackgroundColor(COLOR_BG);
        rootContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        viewLogin = buildLoginView();
        viewApp = buildAppView();

        rootContainer.addView(viewLogin);
        rootContainer.addView(viewApp);
    }

    private View buildLoginView() {
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sv.setFillViewport(true);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(dp(20), dp(28), dp(20), dp(28));
        wrap.setBackgroundColor(0xFFFFF7ED);

        LinearLayout card = makeCard();
        card.setPadding(dp(20), dp(22), dp(20), dp(22));

        lblBrandLogin = makeLabel("CBT-Pengawas Live", 22, true, COLOR_PRIMARY);
        card.addView(lblBrandLogin);
        TextView sub = makeLabel("Aplikasi Android Native C++ \u2022 Alarm Lonceng Real-Time", 12, false, COLOR_MUTED);
        sub.setPadding(0, dp(2), 0, dp(16));
        card.addView(sub);

        card.addView(makeLabel("Alamat Server ExamBrow (LAN / Domain)", 12, true, COLOR_TEXT));
        inpServerUrl = makeInput("http://192.168.1.10:3000", prefs.getServerUrl(), InputType.TYPE_TEXT_VARIATION_URI);
        card.addView(inpServerUrl);

        Button btnTest = makeBtn("Tes Koneksi Server", Color.WHITE, COLOR_PRIMARY, v -> testServerConnection());
        LinearLayout.LayoutParams lpTest = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpTest.bottomMargin = dp(12);
        btnTest.setLayoutParams(lpTest);
        card.addView(btnTest);

        card.addView(makeLabel("Username Pengawas / Admin", 12, true, COLOR_TEXT));
        inpUser = makeInput("Masukkan username...", "", InputType.TYPE_CLASS_TEXT);
        card.addView(inpUser);

        card.addView(makeLabel("Password", 12, true, COLOR_TEXT));
        inpPass = makeInput("Masukkan password...", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(inpPass);

        CheckBox cbShow = new CheckBox(this);
        cbShow.setText("Tampilkan Password");
        cbShow.setTextSize(12);
        cbShow.setOnCheckedChangeListener((b, checked) -> {
            inpPass.setInputType(checked
                    ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
            inpPass.setSelection(inpPass.getText().length());
        });
        card.addView(cbShow);

        Button btnLogin = makeBtn("Masuk Mode Pengawas Live", COLOR_PRIMARY, Color.WHITE, v -> doLogin());
        LinearLayout.LayoutParams lpLogin = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        lpLogin.topMargin = dp(10);
        btnLogin.setLayoutParams(lpLogin);
        card.addView(btnLogin);

        lblLoginStatus = makeLabel("", 12, true, COLOR_RED);
        lblLoginStatus.setGravity(Gravity.CENTER);
        lblLoginStatus.setPadding(0, dp(10), 0, 0);
        card.addView(lblLoginStatus);

        wrap.addView(card);
        TextView foot = makeLabel("\u00A9 2026 Firman Simulacrum | SMAN 1 Tamansari", 11, false, COLOR_MUTED);
        foot.setGravity(Gravity.CENTER);
        wrap.addView(foot);

        sv.addView(wrap);
        return sv;
    }

    private View buildAppView() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topbar = new LinearLayout(this);
        topbar.setOrientation(LinearLayout.HORIZONTAL);
        topbar.setGravity(Gravity.CENTER_VERTICAL);
        topbar.setBackgroundColor(COLOR_PRIMARY);
        topbar.setPadding(dp(14), dp(12), dp(12), dp(12));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lblTopTitle = makeLabel("CBT-Pengawas Live", 16, true, Color.WHITE);
        lblTopSub = makeLabel("Pengawas Ruang", 11, false, 0xFFFFEDD5);
        titleCol.addView(lblTopTitle);
        titleCol.addView(lblTopSub);
        topbar.addView(titleCol);

        lblBellQuick = makeLabel("\uD83D\uDD14 Penuh", 11, true, Color.WHITE);
        lblBellQuick.setBackground(roundBg(0x33FFFFFF, 20, 0x66FFFFFF, 1));
        lblBellQuick.setPadding(dp(10), dp(6), dp(10), dp(6));
        lblBellQuick.setOnClickListener(v -> showBellSettingsDialog());
        topbar.addView(lblBellQuick);

        TextView btnRef = makeLabel(" \u21BB ", 16, true, Color.WHITE);
        btnRef.setPadding(dp(8), dp(4), dp(6), dp(4));
        btnRef.setOnClickListener(v -> triggerManualRefresh());
        topbar.addView(btnRef);

        TextView btnOut = makeLabel("Keluar", 11, true, Color.WHITE);
        btnOut.setBackground(roundBg(COLOR_RED, 8, 0, 0));
        btnOut.setPadding(dp(9), dp(6), dp(9), dp(6));
        btnOut.setOnClickListener(v -> confirmLogout());
        topbar.addView(btnOut);

        shell.addView(topbar);

        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundColor(Color.WHITE);
        strip.setPadding(dp(14), dp(6), dp(14), dp(6));
        lblConnBadge = makeLabel("\u25CF Live C++ Event-Driven", 11, true, COLOR_GREEN);
        strip.addView(lblConnBadge);
        shell.addView(strip);

        ScrollView contentScroll = new ScrollView(this);
        contentScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout contentHost = new LinearLayout(this);
        contentHost.setOrientation(LinearLayout.VERTICAL);
        contentHost.setPadding(dp(12), dp(12), dp(12), dp(20));

        boxRoomBanner = makeCard();
        boxRoomBanner.setVisibility(View.GONE);
        boxRoomBanner.setBackground(roundBg(0xFFEFF6FF, 14, 0xFF93C5FD, 1));
        lblRoomBadge = makeLabel("Ruang Tugas Aktif", 11, true, COLOR_BLUE);
        lblRoomHeading = makeLabel("-", 15, true, COLOR_TEXT);
        lblRoomSub = makeLabel("", 12, false, COLOR_MUTED);
        lblSlotCountdown = makeLabel("", 12, true, COLOR_PRIMARY);
        boxRoomBanner.addView(lblRoomBadge);
        boxRoomBanner.addView(lblRoomHeading);
        boxRoomBanner.addView(lblRoomSub);
        boxRoomBanner.addView(lblSlotCountdown);
        contentHost.addView(boxRoomBanner);

        tabDashboard = buildTabDashboard();
        tabBeritaAcara = buildTabBeritaAcara();
        tabTukarJadwal = buildTabTukarJadwal();
        contentHost.addView(tabDashboard);
        contentHost.addView(tabBeritaAcara);
        contentHost.addView(tabTukarJadwal);

        contentScroll.addView(contentHost);
        shell.addView(contentScroll);

        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(Color.WHITE);
        navBar.setPadding(dp(6), dp(6), dp(6), dp(6));

        btnTabDash = makeNavBtn("Dashboard Live", v -> switchTab(0));
        btnTabBa = makeNavBtn("Daftar Hadir & BA", v -> switchTab(1));
        btnTabSwap = makeNavBtn("Tukar Ruang", v -> switchTab(2));
        navBar.addView(btnTabDash);
        navBar.addView(btnTabBa);
        navBar.addView(btnTabSwap);
        shell.addView(navBar);

        return shell;
    }

    private Button makeNavBtn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11.5f);
        b.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout buildTabDashboard() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout tokCard = makeCard();
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{0xFFEA580C, 0xFFF59E0B});
        grad.setCornerRadius(dp(16));
        tokCard.setBackground(grad);
        tokCard.addView(makeLabel("TOKEN UJIAN LIVE", 11, true, 0xFFFFEDD5));
        lblTokenCode = makeLabel("------", 34, true, Color.WHITE);
        lblTokenCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tokCard.addView(lblTokenCode);
        lblTokenSub = makeLabel("Menunggu sinkronisasi...", 12, false, Color.WHITE);
        tokCard.addView(lblTokenSub);

        Button btnCopy = makeBtn("Salin Token Ujian", 0x33FFFFFF, Color.WHITE, v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && !currentToken.equals("------")) {
                cm.setPrimaryClip(ClipData.newPlainText("Token", currentToken));
                Toast.makeText(this, "Token disalin: " + currentToken, Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams lpCopy = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpCopy.topMargin = dp(10);
        btnCopy.setLayoutParams(lpCopy);
        tokCard.addView(btnCopy);
        root.addView(tokCard);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        stActive = addStatBox(row1, "SEDANG UJIAN", COLOR_BLUE);
        stViol = addStatBox(row1, "PELANGGARAN", COLOR_AMBER);
        root.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        stSusp = addStatBox(row2, "TERKUNCI", COLOR_RED);
        stDone = addStatBox(row2, "SELESAI", COLOR_GREEN);
        root.addView(row2);

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpAct = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpAct.bottomMargin = dp(10);
        actRow.setLayoutParams(lpAct);

        Button btnPurge = makeBtn("Bersihkan Residu", 0xFFFFFBEB, COLOR_AMBER, v -> confirmPurgeResidu());
        btnPurge.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View sp = new View(this);
        sp.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        Button btnAbsen = makeBtn("Catat Tidak Hadir", 0xFFFEF2F2, COLOR_RED, v -> showCancelExamDialog("", ""));
        btnAbsen.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actRow.addView(btnPurge);
        actRow.addView(sp);
        actRow.addView(btnAbsen);
        root.addView(actRow);

        LinearLayout fCard = makeCard();
        fCard.addView(makeLabel("Filter Pemantauan Peserta", 13, true, COLOR_TEXT));
        inpSearchLive = makeInput("Cari Nama Siswa / NISN...", "", InputType.TYPE_CLASS_TEXT);
        inpSearchLive.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { renderLiveSessionsList(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        fCard.addView(inpSearchLive);

        selFilterStatus = new Spinner(this);
        String[] statusOpts = {
                "Semua Status", "SUSPENDED", "AWAY", "VIOLATION",
                "UJIAN", "ALLOWED_RESUME", "SELESAI", "CANCELLED_SUSULAN", "SUSULAN_APPROVED", "RESET"
        };
        selFilterStatus.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, statusOpts));
        selFilterStatus.setOnItemSelectedListener(new SimpleItemSel(() -> renderLiveSessionsList()));
        fCard.addView(selFilterStatus);

        selFilterMapel = new Spinner(this);
        selFilterMapel.setOnItemSelectedListener(new SimpleItemSel(() -> renderLiveSessionsList()));
        fCard.addView(selFilterMapel);

        selFilterKelas = new Spinner(this);
        selFilterKelas.setOnItemSelectedListener(new SimpleItemSel(() -> renderLiveSessionsList()));
        fCard.addView(selFilterKelas);

        root.addView(fCard);

        listSessionsContainer = new LinearLayout(this);
        listSessionsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listSessionsContainer);

        return root;
    }

    private TextView addStatBox(LinearLayout row, String label, int numColor) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundBg(Color.WHITE, 12, 0xFFE2E8F0, 1));
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), dp(8));
        box.setLayoutParams(lp);
        box.addView(makeLabel(label, 10, true, COLOR_MUTED));
        TextView num = makeLabel("0", 24, true, numColor);
        box.addView(num);
        row.addView(box);
        return num;
    }

    private LinearLayout buildTabBeritaAcara() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setVisibility(View.GONE);

        LinearLayout hdrCard = makeCard();
        hdrCard.addView(makeLabel("Daftar Hadir & Berita Acara", 15, true, COLOR_TEXT));
        lblBaSyncBanner = makeLabel("Memuat konteks jadwal ruang...", 11.5f, true, COLOR_GREEN);
        lblBaSyncBanner.setPadding(0, dp(4), 0, dp(8));
        hdrCard.addView(lblBaSyncBanner);

        hdrCard.addView(makeLabel("Mata Pelajaran / Paket Soal", 11, true, COLOR_MUTED));
        selBaExam = new Spinner(this);
        selBaExam.setOnItemSelectedListener(new SimpleItemSel(() -> renderAttendanceList()));
        hdrCard.addView(selBaExam);

        LinearLayout kpiRow = new LinearLayout(this);
        kpiRow.setOrientation(LinearLayout.HORIZONTAL);
        kpiBaTotal = addStatBox(kpiRow, "TOTAL", COLOR_TEXT);
        kpiBaHadir = addStatBox(kpiRow, "HADIR", COLOR_GREEN);
        kpiBaAbsen = addStatBox(kpiRow, "ABSEN", COLOR_RED);
        kpiBaPct = addStatBox(kpiRow, "%", COLOR_BLUE);
        hdrCard.addView(kpiRow);

        LinearLayout pdfRow = new LinearLayout(this);
        pdfRow.setOrientation(LinearLayout.HORIZONTAL);
        selBaPaper = new Spinner(this);
        selBaPaper.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new String[]{"A4", "F4"}));
        selBaPaper.setLayoutParams(new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button btnSaveBa = makeBtn("Simpan", COLOR_BLUE, Color.WHITE, v -> saveBeritaAcaraToServer(true));
        btnSaveBa.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View sp = new View(this);
        sp.setLayoutParams(new LinearLayout.LayoutParams(dp(6), 1));
        Button btnPdf = makeBtn("Cetak PDF", COLOR_PRIMARY, Color.WHITE, v -> exportBeritaAcaraPdf());
        btnPdf.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pdfRow.addView(selBaPaper);
        pdfRow.addView(btnSaveBa);
        pdfRow.addView(sp);
        pdfRow.addView(btnPdf);
        hdrCard.addView(pdfRow);
        root.addView(hdrCard);

        LinearLayout formCard = makeCard();
        formCard.addView(makeLabel("Identitas Berita Acara & Kop Surat", 14, true, COLOR_TEXT));
        inpBaKop1 = makeInput("Kop Baris 1", "PEMERINTAH PROVINSI JAWA BARAT", InputType.TYPE_CLASS_TEXT);
        inpBaKop2 = makeInput("Kop Baris 2", "DINAS PENDIDIKAN", InputType.TYPE_CLASS_TEXT);
        inpBaSekolah = makeInput("Nama Sekolah", "SMA NEGERI 1 TAMANSARI", InputType.TYPE_CLASS_TEXT);
        inpBaAlamat = makeInput("Alamat Sekolah", "Jl. Raya Tamansari, Kabupaten Bogor", InputType.TYPE_CLASS_TEXT);
        inpBaKegiatan = makeInput("Nama Kegiatan", "ASESMEN SUMATIF AKHIR SEMESTER", InputType.TYPE_CLASS_TEXT);
        inpBaTa = makeInput("Tahun Ajaran", "2026 / 2027", InputType.TYPE_CLASS_TEXT);
        inpBaKota = makeInput("Kota", "Bogor", InputType.TYPE_CLASS_TEXT);
        inpBaTanggal = makeInput("Tanggal (YYYY-MM-DD)", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()), InputType.TYPE_CLASS_TEXT);
        inpBaSesi = makeInput("Sesi", "Sesi 1", InputType.TYPE_CLASS_TEXT);
        inpBaJamMulai = makeInput("Jam Mulai", "07:30", InputType.TYPE_CLASS_TEXT);
        inpBaJamSelesai = makeInput("Jam Selesai", "09:00", InputType.TYPE_CLASS_TEXT);
        inpBaDurasi = makeInput("Durasi (Menit)", "90", InputType.TYPE_CLASS_NUMBER);
        inpBaP1Nama = makeInput("Pengawas I (Nama)", prefs.getNama(), InputType.TYPE_CLASS_TEXT);
        inpBaP1Nip = makeInput("Pengawas I (NIP)", prefs.getNip(), InputType.TYPE_CLASS_TEXT);
        inpBaP2Nama = makeInput("Pengawas II (Opsional)", "", InputType.TYPE_CLASS_TEXT);
        inpBaP2Nip = makeInput("Pengawas II (NIP)", "-", InputType.TYPE_CLASS_TEXT);
        inpBaCatatan = makeInput("Catatan Kejadian", "Pelaksanaan ujian berbasis komputer berlangsung dengan tertib, aman, dan lancar.", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        for (View f : new View[]{inpBaKop1, inpBaKop2, inpBaSekolah, inpBaAlamat, inpBaKegiatan, inpBaTa,
                inpBaKota, inpBaTanggal, inpBaSesi, inpBaJamMulai, inpBaJamSelesai, inpBaDurasi,
                inpBaP1Nama, inpBaP1Nip, inpBaP2Nama, inpBaP2Nip, inpBaCatatan}) {
            formCard.addView(f);
        }

        Button btnPresetOk = makeBtn("Preset: Tertib & Lancar", Color.WHITE, COLOR_GREEN,
                v -> inpBaCatatan.setText("Pelaksanaan ujian berbasis komputer berlangsung dengan tertib, aman, dan lancar. Seluruh peserta mengikuti tata tertib ujian dengan baik."));
        formCard.addView(btnPresetOk);
        root.addView(formCard);

        LinearLayout listHdr = makeCard();
        listHdr.addView(makeLabel("Daftar Hadir Peserta (Tap status untuk ubah manual)", 13, true, COLOR_TEXT));
        listAttendanceContainer = new LinearLayout(this);
        listAttendanceContainer.setOrientation(LinearLayout.VERTICAL);
        listHdr.addView(listAttendanceContainer);
        root.addView(listHdr);

        return root;
    }

    private LinearLayout buildTabTukarJadwal() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setVisibility(View.GONE);

        LinearLayout incCard = makeCard();
        incCard.setBackground(roundBg(0xFFEFF6FF, 14, 0xFF93C5FD, 1));
        incCard.addView(makeLabel("1. Permintaan Masuk (Menunggu Persetujuan Anda)", 14, true, COLOR_BLUE));
        listSwapIncoming = new LinearLayout(this);
        listSwapIncoming.setOrientation(LinearLayout.VERTICAL);
        incCard.addView(listSwapIncoming);
        root.addView(incCard);

        LinearLayout formCard = makeCard();
        formCard.addView(makeLabel("2. Ajukan Tukar 1-Lawan-1 / Oper Tugas", 14, true, COLOR_TEXT));
        selSwapMode = new Spinner(this);
        selSwapMode.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Tukar Jadwal 1-Lawan-1 (swap)", "Oper Tugas ke Pengganti (handoff)"}));
        selSwapMode.setOnItemSelectedListener(new SimpleItemSel(() -> {
            boolean isSwap = selSwapMode.getSelectedItemPosition() == 0;
            selSwapTo.setVisibility(isSwap ? View.VISIBLE : View.GONE);
            selSwapTeacher.setVisibility(isSwap ? View.GONE : View.VISIBLE);
        }));
        formCard.addView(selSwapMode);

        formCard.addView(makeLabel("Jadwal Tugas Anda:", 11, true, COLOR_MUTED));
        selSwapFrom = new Spinner(this);
        formCard.addView(selSwapFrom);

        formCard.addView(makeLabel("Target Rekan Pengawas / Jadwal:", 11, true, COLOR_MUTED));
        selSwapTo = new Spinner(this);
        selSwapTeacher = new Spinner(this);
        selSwapTeacher.setVisibility(View.GONE);
        formCard.addView(selSwapTo);
        formCard.addView(selSwapTeacher);

        inpSwapReason = makeInput("Alasan singkat (dinas luar, sakit, dll)...", "", InputType.TYPE_CLASS_TEXT);
        formCard.addView(inpSwapReason);

        Button btnSubmitSwap = makeBtn("Kirim Permintaan Tukar", COLOR_PRIMARY, Color.WHITE, v -> submitSwapRequest());
        formCard.addView(btnSubmitSwap);
        root.addView(formCard);

        LinearLayout histCard = makeCard();
        histCard.addView(makeLabel("3. Pengajuan Keluar & Riwayat", 14, true, COLOR_TEXT));
        listSwapHistory = new LinearLayout(this);
        listSwapHistory.setOrientation(LinearLayout.VERTICAL);
        histCard.addView(listSwapHistory);
        root.addView(histCard);

        return root;
    }

    private void showLoginScreen() {
        viewLogin.setVisibility(View.VISIBLE);
        viewApp.setVisibility(View.GONE);
        stopService(new Intent(this, ProctorMonitorService.class));
    }

    private void enterAppDashboard() {
        viewLogin.setVisibility(View.GONE);
        viewApp.setVisibility(View.VISIBLE);
        lblTopSub.setText(prefs.getNama() + " (" + prefs.getPeran() + ")");
        updateBellQuickLabel();
        switchTab(0);

        Intent svc = new Intent(this, ProctorMonitorService.class);
        svc.setAction(ProctorMonitorService.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        loadBeritaAcaraFromServer();
    }

    private void switchTab(int idx) {
        activeTabIndex = idx;
        tabDashboard.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        tabBeritaAcara.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        tabTukarJadwal.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);

        styleNavBtn(btnTabDash, idx == 0);
        styleNavBtn(btnTabBa, idx == 1);
        styleNavBtn(btnTabSwap, idx == 2);

        if (idx == 1) {
            populateBeritaAcaraContext();
            renderAttendanceList();
        } else if (idx == 2) {
            loadSwapData();
        }
    }

    private void styleNavBtn(Button b, boolean active) {
        b.setBackground(roundBg(active ? COLOR_PRIMARY : 0xFFF1F5F9, 10, 0, 0));
        b.setTextColor(active ? Color.WHITE : COLOR_MUTED);
    }

    private void testBrandingQuiet() {
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.get(prefs.getServerUrl(), "/api/branding", "");
            if (res.isOk()) {
                try {
                    JSONObject o = new JSONObject(res.body);
                    String name = o.optString("appName", "CBT-Pengawas");
                    uiHandler.post(() -> lblBrandLogin.setText(name + " Pengawas"));
                } catch (Exception ignored) {}
            }
        });
    }

    private void testServerConnection() {
        String url = inpServerUrl.getText().toString().trim();
        prefs.setServerUrl(url);
        lblLoginStatus.setTextColor(COLOR_BLUE);
        lblLoginStatus.setText("Menghubungi " + prefs.getServerUrl() + " ...");
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.get(prefs.getServerUrl(), "/api/branding", "");
            uiHandler.post(() -> {
                if (res.isOk()) {
                    lblLoginStatus.setTextColor(COLOR_GREEN);
                    lblLoginStatus.setText("\u2713 Terhubung ke Server ExamBrow!");
                    try {
                        JSONObject o = new JSONObject(res.body);
                        lblBrandLogin.setText(o.optString("appName", "CBT-Pengawas") + " Pengawas");
                    } catch (Exception ignored) {}
                } else {
                    lblLoginStatus.setTextColor(COLOR_RED);
                    lblLoginStatus.setText("\u2717 Gagal terhubung (" + (res.error != null ? res.error : "HTTP " + res.code) + ")");
                }
            });
        });
    }

    private void doLogin() {
        prefs.setServerUrl(inpServerUrl.getText().toString().trim());
        String u = inpUser.getText().toString().trim();
        String p = inpPass.getText().toString();
        lblLoginStatus.setTextColor(COLOR_BLUE);
        lblLoginStatus.setText("Masuk ke server...");

        ioExec.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("username", u);
                body.put("password", p);
                body.put("portal", "pengawas");

                ApiClient.HttpResult res = ApiClient.postJson(prefs.getServerUrl(), "/api/admin/login", body.toString(), "");
                JSONObject out = res.body.isEmpty() ? new JSONObject() : new JSONObject(res.body);
                if (!res.isOk() || !out.optBoolean("ok", false) || out.optString("token", "").isEmpty()) {
                    String err = out.optString("error", res.error != null ? res.error : "Username / Password salah!");
                    uiHandler.post(() -> {
                        lblLoginStatus.setTextColor(COLOR_RED);
                        lblLoginStatus.setText(err);
                    });
                    return;
                }
                prefs.saveSession(
                        out.optString("token"),
                        out.optString("username", u),
                        out.optString("nama", "Pengawas Ruang"),
                        out.optString("nip", "-"),
                        out.optString("peran", "Pengawas"),
                        out.optBoolean("isAdmin", false)
                );
                uiHandler.post(this::enterAppDashboard);
            } catch (Exception e) {
                uiHandler.post(() -> {
                    lblLoginStatus.setTextColor(COLOR_RED);
                    lblLoginStatus.setText("Error: " + e.getMessage());
                });
            }
        });
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Keluar dari Mode Pengawas?")
                .setMessage("Pemantauan latar belakang dan alarm lonceng akan dihentikan.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Ya, Keluar", (d, w) -> {
                    String tok = prefs.getToken();
                    ioExec.execute(() -> ApiClient.postJson(prefs.getServerUrl(), "/api/admin/logout", "{}", tok));
                    prefs.clearSession();
                    Intent stop = new Intent(this, ProctorMonitorService.class);
                    stop.setAction(ProctorMonitorService.ACTION_STOP);
                    startService(stop);
                    showLoginScreen();
                }).show();
    }

    private void triggerManualRefresh() {
        Intent svc = new Intent(this, ProctorMonitorService.class);
        svc.setAction(ProctorMonitorService.ACTION_FORCE_POLL);
        startService(svc);
        if (activeTabIndex == 2) loadSwapData();
        Toast.makeText(this, "Menyegarkan data live...", Toast.LENGTH_SHORT).show();
    }

    private void setConnStatus(boolean ok, String text) {
        lblConnBadge.setText("\u25CF " + text);
        lblConnBadge.setTextColor(ok ? COLOR_GREEN : COLOR_RED);
    }

    private void onReceiveLivePayload(String jsonStr) {
        if (jsonStr == null || jsonStr.isEmpty()) return;
        setConnStatus(true, "Live C++ Event-Driven");
        try {
            JSONObject data = new JSONObject(jsonStr);
            if (data.has("nextTransitionEpochMs")) {
                nextTransitionEpochMs = data.optLong("nextTransitionEpochMs", 0);
            }
            JSONObject tok = data.optJSONObject("tokenInfo");
            if (tok != null) {
                currentToken = tok.optString("token", "------");
                tokenRotateMin = tok.optInt("rotateMinutes", 0);
                tokenNextRotateSec = tok.optInt("nextRotateInSec", 0);
                updateTokenUi();
            }

            if (data.has("pendingSwapIncomingCount")) {
                pendingSwapCount = data.optInt("pendingSwapIncomingCount", 0);
                btnTabSwap.setText(pendingSwapCount > 0 ? ("Tukar (" + pendingSwapCount + ")") : "Tukar Ruang");
            }

            if (!data.optBoolean("changed", true)) return;

            JSONObject brand = data.optJSONObject("branding");
            if (brand != null && !brand.optString("appName", "").isEmpty()) {
                lblTopTitle.setText(brand.optString("appName") + " Pengawas");
            }

            roomScope = data.optJSONObject("roomScope") != null ? data.optJSONObject("roomScope") : new JSONObject();
            if (roomScope.has("nextTransitionEpochMs")) {
                nextTransitionEpochMs = roomScope.optLong("nextTransitionEpochMs", nextTransitionEpochMs);
            }
            examsMeta = data.optJSONArray("examsMeta") != null ? data.optJSONArray("examsMeta") : new JSONArray();
            studentsLookup = data.optJSONArray("studentsLookup") != null ? data.optJSONArray("studentsLookup") : new JSONArray();
            liveSessions = data.optJSONArray("sessions") != null ? data.optJSONArray("sessions") : new JSONArray();
            attendanceSessions = data.optJSONArray("attendanceSessions") != null ? data.optJSONArray("attendanceSessions") : liveSessions;

            renderRoomBanner();
            refreshFilterDropdowns();
            renderLiveSessionsList();

            if (activeTabIndex == 1) {
                populateBeritaAcaraContext();
                renderAttendanceList();
            }
        } catch (Exception ignored) {
        }
    }

    private void updateTokenUi() {
        lblTokenCode.setText(currentToken);
        if (tokenRotateMin <= 0) {
            lblTokenSub.setText("Mode Token Tetap (Manual oleh Admin)");
        } else {
            int m = Math.max(0, tokenNextRotateSec) / 60;
            int s = Math.max(0, tokenNextRotateSec) % 60;
            lblTokenSub.setText(String.format(Locale.US, "Rotasi tiap %d mnt \u2022 Ganti dalam %02d:%02d", tokenRotateMin, m, s));
        }
    }

    private void updateSlotCountdownUi() {
        if (!roomScope.optBoolean("restricted", false) || roomScope.optBoolean("isAdmin", false) || nextTransitionEpochMs <= 0) {
            lblSlotCountdown.setVisibility(View.GONE);
            return;
        }
        long nowCal = NativeCore.isLoaded()
                ? NativeCore.nativeCalibratedNowMs(System.currentTimeMillis())
                : System.currentTimeMillis();
        long diff = nextTransitionEpochMs - nowCal;
        lblSlotCountdown.setVisibility(View.VISIBLE);
        if (diff <= 0) {
            lblSlotCountdown.setText("Memperbarui jadwal sesi otomatis...");
            if (transitionFiredMs != nextTransitionEpochMs) {
                transitionFiredMs = nextTransitionEpochMs;
                triggerManualRefresh();
            }
            return;
        }
        long sec = (diff + 999) / 1000;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        String fmt = h > 0 ? String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
                           : String.format(Locale.US, "%02d:%02d", m, s);
        String duty = roomScope.optString("dutyStatus", "");
        if ("ACTIVE".equals(duty)) lblSlotCountdown.setText("[JAM] Sesi berakhir dalam " + fmt);
        else if ("PREP".equals(duty)) lblSlotCountdown.setText("[JAM] Sesi dimulai dalam " + fmt);
        else lblSlotCountdown.setText("[JAM] Ruang berikutnya dibuka dalam " + fmt);
    }

    private void renderRoomBanner() {
        if (!roomScope.optBoolean("restricted", false) || roomScope.optBoolean("isAdmin", false)) {
            boxRoomBanner.setVisibility(View.GONE);
            return;
        }
        boxRoomBanner.setVisibility(View.VISIBLE);
        String duty = roomScope.optString("dutyStatus", "");
        if (roomScope.optBoolean("hasActiveSlot", false)) {
            lblRoomBadge.setText("ACTIVE".equals(duty) ? "\u25CF RUANG TUGAS AKTIF" : "\u25CF PERSIAPAN SESI");
            lblRoomBadge.setTextColor("ACTIVE".equals(duty) ? COLOR_GREEN : COLOR_BLUE);
            lblRoomHeading.setText(roomScope.optString("namaRuang") + " \u2022 " + roomScope.optString("sesi")
                    + " (" + roomScope.optString("jamMulai") + "-" + roomScope.optString("jamSelesai") + ")");
            lblRoomSub.setText("Tanggal " + roomScope.optString("todayYmd") + " \u2022 Total " + roomScope.optInt("totalRoomStudents", 0) + " peserta terplot");
        } else if ("ALL_DONE".equals(duty)) {
            lblRoomBadge.setText("\u2713 JADWAL HARI INI SELESAI");
            lblRoomBadge.setTextColor(COLOR_GREEN);
            lblRoomHeading.setText("Semua sesi mengawas Anda hari ini telah selesai");
            lblRoomSub.setText("Buka Tab Daftar Hadir & BA untuk menyimpan dan mencetak PDF.");
        } else {
            lblRoomBadge.setText("[i] MENUNGGU / TIDAK ADA JADWAL AKTIF");
            lblRoomBadge.setTextColor(COLOR_AMBER);
            lblRoomHeading.setText("Belum ada jadwal ruang aktif saat ini (" + roomScope.optString("todayYmd") + ")");
            lblRoomSub.setText("Ruang otomatis terbuka 15 menit sebelum jadwal sesi dimulai.");
        }
        updateSlotCountdownUi();
    }

    private void refreshFilterDropdowns() {
        Set<String> mapels = new HashSet<>();
        Set<String> kelases = new HashSet<>();
        for (int i = 0; i < liveSessions.length(); i++) {
            JSONObject s = liveSessions.optJSONObject(i);
            if (s == null) continue;
            String m = s.optString("mapel", "").trim();
            String k = s.optString("kelas", "").trim();
            if (!m.isEmpty() && !"-".equals(m)) mapels.add(m);
            if (!k.isEmpty() && !"-".equals(k)) kelases.add(k);
        }
        List<String> mList = new ArrayList<>(mapels);
        Collections.sort(mList);
        mList.add(0, "Semua Mata Pelajaran");
        updateSpinnerPreserve(selFilterMapel, mList);

        List<String> kList = new ArrayList<>(kelases);
        Collections.sort(kList);
        kList.add(0, "Semua Kelas");
        updateSpinnerPreserve(selFilterKelas, kList);
    }

    private void updateSpinnerPreserve(Spinner sp, List<String> items) {
        String prev = sp.getSelectedItem() != null ? sp.getSelectedItem().toString() : "";
        ArrayAdapter<String> adp = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        sp.setAdapter(adp);
        int pos = items.indexOf(prev);
        if (pos >= 0) sp.setSelection(pos, false);
    }

    private void renderLiveSessionsList() {
        int cAct = 0, cViol = 0, cSusp = 0, cDone = 0;
        String q = inpSearchLive.getText().toString().trim().toLowerCase(Locale.ROOT);
        String fSt = selFilterStatus.getSelectedItem() != null ? selFilterStatus.getSelectedItem().toString() : "Semua Status";
        String fMp = selFilterMapel.getSelectedItem() != null ? selFilterMapel.getSelectedItem().toString() : "Semua Mata Pelajaran";
        String fKl = selFilterKelas.getSelectedItem() != null ? selFilterKelas.getSelectedItem().toString() : "Semua Kelas";

        listSessionsContainer.removeAllViews();
        int shown = 0;

        for (int i = 0; i < liveSessions.length(); i++) {
            JSONObject s = liveSessions.optJSONObject(i);
            if (s == null) continue;
            String status = s.optString("status", "");
            int viol = s.optInt("violations", 0);

            if ("UJIAN".equals(status) || "ALLOWED_RESUME".equals(status)) cAct++;
            if ("AWAY".equals(status) || viol > 0) cViol++;
            if ("SUSPENDED".equals(status)) cSusp++;
            if ("SELESAI".equals(status)) cDone++;

            String nama = s.optString("nama", s.optString("nisn"));
            String nisn = s.optString("nisn", "");
            String kelas = s.optString("kelas", "-");
            String mapel = s.optString("mapel", "-");

            if (!q.isEmpty() && !(nama + " " + nisn + " " + kelas + " " + mapel).toLowerCase(Locale.ROOT).contains(q)) continue;
            if (!"Semua Status".equals(fSt)) {
                if ("VIOLATION".equals(fSt)) { if (viol <= 0) continue; }
                else if (!status.equals(fSt)) continue;
            }
            if (!"Semua Mata Pelajaran".equals(fMp) && !mapel.equals(fMp)) continue;
            if (!"Semua Kelas".equals(fKl) && !kelas.equals(fKl)) continue;

            shown++;
            listSessionsContainer.addView(buildStudentCard(s));
        }

        stActive.setText(String.valueOf(cAct));
        stViol.setText(String.valueOf(cViol));
        stSusp.setText(String.valueOf(cSusp));
        stDone.setText(String.valueOf(cDone));

        if (shown == 0) {
            TextView empty = makeLabel("Belum ada sesi ujian peserta yang sesuai filter.", 13, false, COLOR_MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(24), dp(12), dp(24));
            listSessionsContainer.addView(empty);
        }
    }

    private View buildStudentCard(JSONObject s) {
        String status = s.optString("status", "");
        int viol = s.optInt("violations", 0);
        int maxP = s.optInt("maxPelanggaran", 3);
        int awaySec = s.optInt("totalAwaySeconds", 0);

        int borderCol = 0xFFE2E8F0;
        int bgCol = Color.WHITE;
        int stCol = COLOR_BLUE;
        if ("SUSPENDED".equals(status) || "CANCELLED_SUSULAN".equals(status)) {
            borderCol = 0xFFFCA5A5; bgCol = 0xFFFEF2F2; stCol = COLOR_RED;
        } else if ("AWAY".equals(status)) {
            borderCol = 0xFFFCD34D; bgCol = 0xFFFFFBEB; stCol = COLOR_AMBER;
        } else if ("SELESAI".equals(status) || "ALLOWED_RESUME".equals(status)) {
            stCol = COLOR_GREEN;
        }

        LinearLayout card = makeCard();
        card.setBackground(roundBg(bgCol, 12, borderCol, 1));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView tvNama = makeLabel(s.optString("nama", s.optString("nisn")), 14, true, COLOR_TEXT);
        tvNama.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvSt = makeLabel(status, 11, true, stCol);
        top.addView(tvNama);
        top.addView(tvSt);
        card.addView(top);

        String info = "NISN: " + s.optString("nisn") + " \u2022 Kelas " + s.optString("kelas", "-")
                + " \u2022 " + s.optString("mapel", "-");
        if (!s.optString("roomName", "").isEmpty()) {
            info += " \u2022 " + s.optString("roomName") + " #" + s.optInt("seatNumber", 0);
        }
        card.addView(makeLabel(info, 11.5f, false, COLOR_MUTED));

        String metric = "Pelanggaran: " + viol + "/" + maxP + "x \u2022 Keluar: " + awaySec + " dtk";
        int draft = s.optInt("draftCount", 0);
        if (draft > 0) metric += " \u2022 Draf: " + draft + " soal";
        TextView tvM = makeLabel(metric, 11.5f, true, viol > 0 ? COLOR_RED : COLOR_GREEN);
        tvM.setPadding(0, dp(3), 0, 0);
        card.addView(tvM);

        String log = s.optString("lastLog", "");
        if (!log.isEmpty()) {
            card.addView(makeLabel("Log: " + log, 11, false, COLOR_MUTED));
        }

        card.setOnClickListener(v -> showStudentActionsDialog(s));
        return card;
    }

    private void showStudentActionsDialog(JSONObject s) {
        String nama = s.optString("nama", s.optString("nisn"));
        String nisn = s.optString("nisn", "");
        String examId = s.optString("examId", "");
        String token = s.optString("token", "");
        String key = s.optString("key", "");
        String status = s.optString("status", "");

        boolean isSusp = "SUSPENDED".equals(status);
        boolean isCancel = "CANCELLED_SUSULAN".equals(status);

        List<String> opts = new ArrayList<>();
        if (isCancel) opts.add("Aktifkan Jadwal Susulan");
        else opts.add(isSusp ? "Izinkan Lanjut Ujian (Buka Kunci)" : "Reset Status Ujian");
        opts.add("Pindah Perangkat & Transfer Draf");
        if (!isCancel && !"SELESAI".equals(status)) opts.add("Batalkan Ujian (Tidak Hadir / Sakit)");
        opts.add("Hapus Baris Sesi");

        new AlertDialog.Builder(this)
                .setTitle(nama + " (" + nisn + ")")
                .setItems(opts.toArray(new String[0]), (d, which) -> {
                    String chosen = opts.get(which);
                    if (chosen.startsWith("Izinkan") || chosen.startsWith("Reset")) {
                        postAction("/api/admin/submissions/reset",
                                jsonOf("nisn", nisn, "examId", examId, "token", token),
                                isSusp ? "Izin lanjut diberikan!" : "Ujian siswa di-reset!");
                    } else if (chosen.startsWith("Pindah")) {
                        postAction("/api/proctor/transfer-device",
                                jsonOf("nisn", nisn),
                                "Pindah perangkat aktif! Draf siap dipulihkan.");
                    } else if (chosen.startsWith("Batalkan")) {
                        showCancelExamDialog(nisn, examId);
                    } else if (chosen.startsWith("Aktifkan")) {
                        showActivateSusulanDialog(nisn, nama, examId);
                    } else if (chosen.startsWith("Hapus")) {
                        postAction("/api/proctor/delete-session",
                                jsonOf("key", key, "nisn", nisn, "examId", examId, "token", token),
                                "Baris sesi dihapus.");
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void confirmPurgeResidu() {
        new AlertDialog.Builder(this)
                .setTitle("Bersihkan Sesi Hangus / Residu?")
                .setMessage("Nilai siswa yang sudah masuk di database induk tetap aman.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Bersihkan", (d, w) ->
                        postAction("/api/proctor/purge-expired", "{}", "Sesi residu berhasil dibersihkan!"))
                .show();
    }

    private void showCancelExamDialog(String prefNisn, String prefExamId) {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(18), dp(12), dp(18), dp(8));

        EditText etNisn = makeInput("NISN Siswa", prefNisn, InputType.TYPE_CLASS_TEXT);
        Spinner spEx = new Spinner(this);
        List<String> exLabels = new ArrayList<>();
        List<String> exIds = new ArrayList<>();
        int selIdx = 0;
        for (int i = 0; i < examsMeta.length(); i++) {
            JSONObject e = examsMeta.optJSONObject(i);
            if (e == null) continue;
            String id = e.optString("id");
            exIds.add(id);
            exLabels.add(e.optString("mapel", e.optString("judul", id)));
            if (id.equals(prefExamId)) selIdx = exIds.size() - 1;
        }
        spEx.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, exLabels));
        if (!exIds.isEmpty()) spEx.setSelection(selIdx);

        EditText etReason = makeInput("Alasan", "Tidak Hadir / Sakit", InputType.TYPE_CLASS_TEXT);
        lay.addView(makeLabel("NISN Peserta:", 11, true, COLOR_MUTED));
        lay.addView(etNisn);
        lay.addView(makeLabel("Mata Pelajaran:", 11, true, COLOR_MUTED));
        lay.addView(spEx);
        lay.addView(makeLabel("Alasan Ketidakhadiran:", 11, true, COLOR_MUTED));
        lay.addView(etReason);

        new AlertDialog.Builder(this)
                .setTitle("Batalkan Ujian (Wajib Susulan)")
                .setView(lay)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Batalkan Ujian", (d, w) -> {
                    String n = etNisn.getText().toString().trim();
                    String eid = exIds.isEmpty() ? "" : exIds.get(spEx.getSelectedItemPosition());
                    String r = etReason.getText().toString().trim();
                    if (n.isEmpty() || eid.isEmpty()) {
                        Toast.makeText(this, "NISN & Mapel wajib diisi.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    postAction("/api/proctor/cancel-exam",
                            jsonOf("nisn", n, "examId", eid, "reason", r, "cancelledBy", prefs.getNama()),
                            "Ujian siswa dibatalkan & masuk antrian susulan.");
                }).show();
    }

    private void showActivateSusulanDialog(String nisn, String nama, String examId) {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(18), dp(12), dp(18), dp(8));
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        EditText etTgl = makeInput("Tanggal (YYYY-MM-DD)", today, InputType.TYPE_CLASS_TEXT);
        EditText etMul = makeInput("Jam Mulai", "07:30", InputType.TYPE_CLASS_TEXT);
        EditText etSel = makeInput("Jam Selesai", "15:00", InputType.TYPE_CLASS_TEXT);
        lay.addView(etTgl);
        lay.addView(etMul);
        lay.addView(etSel);

        new AlertDialog.Builder(this)
                .setTitle("Aktifkan Susulan: " + nama)
                .setView(lay)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Aktifkan", (d, w) -> {
                    try {
                        JSONObject o = new JSONObject();
                        o.put("nisn", nisn);
                        o.put("examId", examId);
                        o.put("tanggalUjian", etTgl.getText().toString().trim());
                        o.put("sesi", "Sesi Susulan");
                        o.put("jamMulai", etMul.getText().toString().trim());
                        o.put("jamSelesai", etSel.getText().toString().trim());
                        postAction("/api/admin/activate-susulan", o.toString(), "Susulan berhasil diaktifkan!");
                    } catch (Exception ignored) {}
                }).show();
    }

    private void postAction(String path, String jsonBody, String okMsg) {
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.postJson(prefs.getServerUrl(), path, jsonBody, prefs.getToken());
            uiHandler.post(() -> {
                if (res.isOk()) {
                    Toast.makeText(this, okMsg, Toast.LENGTH_SHORT).show();
                    triggerManualRefresh();
                } else {
                    Toast.makeText(this, "Gagal: " + (res.error != null ? res.error : res.body), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private String jsonOf(String... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(kv[i], kv[i + 1]);
        } catch (Exception ignored) {}
        return o.toString();
    }

    private void loadBeritaAcaraFromServer() {
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.get(prefs.getServerUrl(), "/api/proctor/berita-acara", prefs.getToken());
            if (res.isOk() && !res.body.isEmpty()) {
                try {
                    baStore = new JSONObject(res.body);
                    prefs.setBaCacheJson(res.body);
                    uiHandler.post(() -> {
                        applyKopToFields();
                        if (activeTabIndex == 1) renderAttendanceList();
                    });
                } catch (Exception ignored) {}
            }
        });
    }

    private void applyKopToFields() {
        JSONObject kop = baStore.optJSONObject("kop");
        if (kop == null) return;
        if (!kop.optString("baris1", "").isEmpty()) inpBaKop1.setText(kop.optString("baris1"));
        if (!kop.optString("baris2", "").isEmpty()) inpBaKop2.setText(kop.optString("baris2"));
        if (!kop.optString("sekolah", "").isEmpty()) inpBaSekolah.setText(kop.optString("sekolah"));
        if (!kop.optString("alamat", "").isEmpty()) inpBaAlamat.setText(kop.optString("alamat"));
    }

    private void populateBeritaAcaraContext() {
        applyKopToFields();
        List<String> exLabels = new ArrayList<>();
        exLabels.add("Semua Mapel Aktif di Ruang Ini");
        for (int i = 0; i < examsMeta.length(); i++) {
            JSONObject e = examsMeta.optJSONObject(i);
            if (e != null) exLabels.add(e.optString("mapel", e.optString("judul", e.optString("id"))));
        }
        updateSpinnerPreserve(selBaExam, exLabels);

        boolean hasSlot = roomScope.optBoolean("hasActiveSlot", false);
        if (hasSlot) {
            lblBaSyncBanner.setText("\u2713 Terintegrasi & Terkunci Otomatis dari Analitik: "
                    + roomScope.optString("namaRuang") + " \u2022 " + roomScope.optString("sesi"));
            lblBaSyncBanner.setTextColor(COLOR_GREEN);
            inpBaTanggal.setText(roomScope.optString("tanggalUjian", roomScope.optString("todayYmd")));
            inpBaSesi.setText(roomScope.optString("sesi", "Sesi 1"));
            inpBaJamMulai.setText(roomScope.optString("jamMulai", "07:30"));
            inpBaJamSelesai.setText(roomScope.optString("jamSelesai", "09:00"));
            inpBaDurasi.setText(String.valueOf(roomScope.optInt("durasiMenit", 90)));
            for (EditText et : new EditText[]{inpBaTanggal, inpBaSesi, inpBaJamMulai, inpBaJamSelesai, inpBaDurasi}) {
                et.setEnabled(false);
            }
        } else {
            lblBaSyncBanner.setText("Mode Input Manual (Belum ada jadwal aktif terkunci)");
            lblBaSyncBanner.setTextColor(COLOR_AMBER);
            for (EditText et : new EditText[]{inpBaTanggal, inpBaSesi, inpBaJamMulai, inpBaJamSelesai, inpBaDurasi}) {
                et.setEnabled(true);
            }
        }
    }

    private String getBaRecordKey() {
        String roomId = roomScope.optString("roomId", "ALL_ROOM");
        int exPos = selBaExam.getSelectedItemPosition();
        String examId = (exPos > 0 && exPos - 1 < examsMeta.length())
                ? examsMeta.optJSONObject(exPos - 1).optString("id", "ALL_EXAM")
                : "ALL_EXAM";
        return inpBaTanggal.getText().toString().trim() + "::"
                + inpBaSesi.getText().toString().trim() + "::" + roomId + "::" + examId;
    }

    private JSONObject getCurrentBaRecord() {
        try {
            JSONObject recs = baStore.optJSONObject("records");
            if (recs == null) { recs = new JSONObject(); baStore.put("records", recs); }
            String key = getBaRecordKey();
            JSONObject rec = recs.optJSONObject(key);
            if (rec == null) { rec = new JSONObject(); rec.put("overrides", new JSONObject()); rec.put("meta", new JSONObject()); recs.put(key, rec); }
            return rec;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private JSONArray computeAttendanceRows() {
        JSONArray result = new JSONArray();
        int exPos = selBaExam.getSelectedItemPosition();
        String examIdFilter = (exPos > 0 && exPos - 1 < examsMeta.length())
                ? examsMeta.optJSONObject(exPos - 1).optString("id", "")
                : "";

        JSONObject rec = getCurrentBaRecord();
        JSONObject overrides = rec.optJSONObject("overrides") != null ? rec.optJSONObject("overrides") : new JSONObject();
        Map<String, JSONObject> stuMap = new HashMap<>();

        for (int i = 0; i < studentsLookup.length(); i++) {
            JSONObject st = studentsLookup.optJSONObject(i);
            if (st != null && !st.optString("nisn").isEmpty()) stuMap.put(st.optString("nisn"), st);
        }
        for (int i = 0; i < attendanceSessions.length(); i++) {
            JSONObject s = attendanceSessions.optJSONObject(i);
            if (s != null && !s.optString("nisn").isEmpty() && !stuMap.containsKey(s.optString("nisn"))) {
                stuMap.put(s.optString("nisn"), s);
            }
        }

        List<JSONObject> sorted = new ArrayList<>(stuMap.values());
        Collections.sort(sorted, (a, b) -> {
            int sa = a.optInt("seatNumber", 0), sb = b.optInt("seatNumber", 0);
            if (sa > 0 && sb > 0 && sa != sb) return Integer.compare(sa, sb);
            return a.optString("nama").compareToIgnoreCase(b.optString("nama"));
        });

        for (JSONObject st : sorted) {
            String nisn = st.optString("nisn");
            boolean autoPresent = false;
            String cbtLabel = "Belum Login CBT";
            String autoNote = "Belum hadir";

            for (int i = 0; i < attendanceSessions.length(); i++) {
                JSONObject s = attendanceSessions.optJSONObject(i);
                if (s == null || !nisn.equals(s.optString("nisn"))) continue;
                if (!examIdFilter.isEmpty() && !examIdFilter.equals(s.optString("examId"))) continue;
                String status = s.optString("status");
                if ("CANCELLED_SUSULAN".equals(status)) {
                    autoPresent = false;
                    cbtLabel = "Dibatalkan Pengawas";
                    autoNote = "Tidak Hadir / Susulan";
                    break;
                } else if ("SELESAI".equals(status) || "UJIAN".equals(status) || "AWAY".equals(status)
                        || "ALLOWED_RESUME".equals(status) || "SUSPENDED".equals(status)) {
                    autoPresent = true;
                    cbtLabel = "SELESAI".equals(status) ? "Selesai CBT" : "Mengerjakan CBT";
                    autoNote = "";
                }
            }

            JSONObject ov = overrides.optJSONObject(nisn);
            boolean finalPres = (ov != null && ov.has("present")) ? ov.optBoolean("present") : autoPresent;
            String finalNote = (ov != null && ov.has("note")) ? ov.optString("note") : (finalPres ? "" : autoNote);

            try {
                JSONObject row = new JSONObject();
                row.put("nisn", nisn);
                row.put("nama", st.optString("nama", nisn));
                row.put("kelas", st.optString("kelas", "-"));
                row.put("seatNumber", st.optInt("seatNumber", 0));
                row.put("cbtLabel", cbtLabel);
                row.put("present", finalPres);
                row.put("note", finalNote);
                result.put(row);
            } catch (Exception ignored) {}
        }
        return result;
    }

    private void renderAttendanceList() {
        JSONArray rows = computeAttendanceRows();
        int total = rows.length(), hadir = 0;
        listAttendanceContainer.removeAllViews();

        for (int i = 0; i < total; i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            boolean pres = r.optBoolean("present", false);
            if (pres) hadir++;

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            item.setBackground(roundBg(pres ? Color.WHITE : 0xFFFEF2F2, 8, 0xFFE2E8F0, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            item.setLayoutParams(lp);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            left.addView(makeLabel((i + 1) + ". " + r.optString("nama"), 13, true, COLOR_TEXT));
            left.addView(makeLabel(r.optString("nisn") + " \u2022 " + r.optString("kelas") + " \u2022 " + r.optString("cbtLabel"), 11, false, COLOR_MUTED));
            if (!r.optString("note", "").isEmpty()) {
                left.addView(makeLabel("Ket: " + r.optString("note"), 11, false, COLOR_RED));
            }

            TextView badge = makeLabel(pres ? "\u2713 HADIR" : "\u2717 ABSEN", 11, true, Color.WHITE);
            badge.setBackground(roundBg(pres ? COLOR_GREEN : COLOR_RED, 8, 0, 0));
            badge.setPadding(dp(8), dp(5), dp(8), dp(5));

            item.addView(left);
            item.addView(badge);
            item.setOnClickListener(v -> toggleAttendanceOverride(r));
            listAttendanceContainer.addView(item);
        }

        int absen = total - hadir;
        int pct = total > 0 ? Math.round((hadir * 100f) / total) : 0;
        kpiBaTotal.setText(String.valueOf(total));
        kpiBaHadir.setText(String.valueOf(hadir));
        kpiBaAbsen.setText(String.valueOf(absen));
        kpiBaPct.setText(pct + "%");
    }

    private void toggleAttendanceOverride(JSONObject row) {
        String nisn = row.optString("nisn");
        EditText etKet = makeInput("Keterangan (Sakit / Izin / Alpa)", row.optString("note", ""), InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("Ubah Kehadiran: " + row.optString("nama"))
                .setView(etKet)
                .setPositiveButton("Set HADIR", (d, w) -> setManualOverride(nisn, true, etKet.getText().toString().trim()))
                .setNegativeButton("Set TIDAK HADIR", (d, w) -> setManualOverride(nisn, false, etKet.getText().toString().trim()))
                .setNeutralButton("Batal", null)
                .show();
    }

    private void setManualOverride(String nisn, boolean present, String note) {
        try {
            JSONObject rec = getCurrentBaRecord();
            JSONObject ovs = rec.optJSONObject("overrides");
            if (ovs == null) { ovs = new JSONObject(); rec.put("overrides", ovs); }
            JSONObject ov = new JSONObject();
            ov.put("present", present);
            ov.put("note", note.isEmpty() && !present ? "Tidak Hadir" : note);
            ovs.put(nisn, ov);
            prefs.setBaCacheJson(baStore.toString());
            renderAttendanceList();
        } catch (Exception ignored) {}
    }

    private void collectFormToBaStore() {
        try {
            JSONObject kop = new JSONObject();
            kop.put("baris1", inpBaKop1.getText().toString().trim());
            kop.put("baris2", inpBaKop2.getText().toString().trim());
            kop.put("sekolah", inpBaSekolah.getText().toString().trim());
            kop.put("alamat", inpBaAlamat.getText().toString().trim());
            baStore.put("kop", kop);

            JSONObject meta = new JSONObject();
            meta.put("kegiatan", inpBaKegiatan.getText().toString().trim());
            meta.put("tahunAjaran", inpBaTa.getText().toString().trim());
            meta.put("kota", inpBaKota.getText().toString().trim());
            meta.put("tanggal", inpBaTanggal.getText().toString().trim());
            meta.put("sesi", inpBaSesi.getText().toString().trim());
            meta.put("jamMulai", inpBaJamMulai.getText().toString().trim());
            meta.put("jamSelesai", inpBaJamSelesai.getText().toString().trim());
            meta.put("durasiMenit", Integer.parseInt(inpBaDurasi.getText().toString().trim().isEmpty() ? "90" : inpBaDurasi.getText().toString().trim()));
            meta.put("pengawas1Nama", inpBaP1Nama.getText().toString().trim());
            meta.put("pengawas1Nip", inpBaP1Nip.getText().toString().trim());
            meta.put("pengawas2Nama", inpBaP2Nama.getText().toString().trim());
            meta.put("pengawas2Nip", inpBaP2Nip.getText().toString().trim());
            meta.put("catatan", inpBaCatatan.getText().toString().trim());

            JSONObject rec = getCurrentBaRecord();
            rec.put("meta", meta);
            prefs.setBaCacheJson(baStore.toString());
        } catch (Exception ignored) {}
    }

    private void saveBeritaAcaraToServer(boolean notify) {
        collectFormToBaStore();
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.postJson(prefs.getServerUrl(), "/api/proctor/berita-acara", baStore.toString(), prefs.getToken());
            if (notify) {
                uiHandler.post(() -> Toast.makeText(this,
                        res.isOk() ? "Berita Acara tersimpan ke server!" : "Tersimpan lokal di HP.",
                        Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void exportBeritaAcaraPdf() {
        saveBeritaAcaraToServer(false);
        String paper = selBaPaper.getSelectedItem() != null ? selBaPaper.getSelectedItem().toString() : "A4";
        String roomName = roomScope.optString("namaRuang", "Semua Ruang Ujian");
        String mapelName = selBaExam.getSelectedItem() != null ? selBaExam.getSelectedItem().toString() : "Semua Mata Pelajaran";
        JSONObject kop = baStore.optJSONObject("kop") != null ? baStore.optJSONObject("kop") : new JSONObject();
        JSONObject meta = getCurrentBaRecord().optJSONObject("meta") != null ? getCurrentBaRecord().optJSONObject("meta") : new JSONObject();
        PdfReportHelper.printBeritaAcaraPdf(this, paper, kop, meta, roomName, mapelName, computeAttendanceRows());
    }

    private final List<String> mySchedIds = new ArrayList<>();
    private final List<String> otherSchedIds = new ArrayList<>();
    private final List<String> teacherUsers = new ArrayList<>();

    private void loadSwapData() {
        ioExec.execute(() -> {
            ApiClient.HttpResult res = ApiClient.get(prefs.getServerUrl(), "/api/proctor/swaps", prefs.getToken());
            if (res.isOk()) {
                try {
                    swapState = new JSONObject(res.body);
                    uiHandler.post(this::renderSwapUi);
                } catch (Exception ignored) {}
            }
        });
    }

    private void renderSwapUi() {
        mySchedIds.clear();
        List<String> myLabels = new ArrayList<>();
        JSONArray myArr = swapState.optJSONArray("mySchedules");
        if (myArr != null) {
            for (int i = 0; i < myArr.length(); i++) {
                JSONObject s = myArr.optJSONObject(i);
                mySchedIds.add(s.optString("id"));
                myLabels.add(s.optString("tanggalUjian") + " \u2022 " + s.optString("sesi") + " \u2022 " + s.optString("namaRuang"));
            }
        }
        if (myLabels.isEmpty()) myLabels.add("-- Belum ada jadwal aktif/mendatang --");
        selSwapFrom.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, myLabels));

        otherSchedIds.clear();
        List<String> othLabels = new ArrayList<>();
        JSONArray othArr = swapState.optJSONArray("otherSchedules");
        if (othArr != null) {
            for (int i = 0; i < othArr.length(); i++) {
                JSONObject s = othArr.optJSONObject(i);
                otherSchedIds.add(s.optString("id"));
                othLabels.add(s.optString("proctorNama") + " \u2022 " + s.optString("sesi") + " \u2022 " + s.optString("namaRuang"));
            }
        }
        if (othLabels.isEmpty()) othLabels.add("-- Tidak ada jadwal rekan --");
        selSwapTo.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, othLabels));

        teacherUsers.clear();
        List<String> tchLabels = new ArrayList<>();
        JSONArray tchArr = swapState.optJSONArray("availableTeachers");
        if (tchArr != null) {
            for (int i = 0; i < tchArr.length(); i++) {
                JSONObject t = tchArr.optJSONObject(i);
                teacherUsers.add(t.optString("username"));
                tchLabels.add(t.optString("nama") + " (" + t.optString("username") + ")");
            }
        }
        if (tchLabels.isEmpty()) tchLabels.add("-- Tidak ada guru tersedia --");
        selSwapTeacher.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, tchLabels));

        listSwapIncoming.removeAllViews();
        JSONArray inc = swapState.optJSONArray("incoming");
        if (inc == null || inc.length() == 0) {
            listSwapIncoming.addView(makeLabel("Belum ada permintaan masuk.", 12, false, COLOR_MUTED));
        } else {
            for (int i = 0; i < inc.length(); i++) {
                JSONObject r = inc.optJSONObject(i);
                LinearLayout box = makeCard();
                box.addView(makeLabel(r.optString("requesterNama") + " (" + ("handoff".equals(r.optString("mode")) ? "Oper Tugas" : "Tukar 1-1") + ")", 13, true, COLOR_TEXT));
                box.addView(makeLabel("Dari: " + r.optString("fromRoomName") + " \u2022 " + r.optString("fromSesi"), 12, false, COLOR_MUTED));
                box.addView(makeLabel("Alasan: " + r.optString("reason", "-"), 12, false, COLOR_TEXT));

                LinearLayout btns = new LinearLayout(this);
                btns.setOrientation(LinearLayout.HORIZONTAL);
                Button bOk = makeBtn("\u2713 Setujui", COLOR_GREEN, Color.WHITE, v -> respondSwap(r.optString("id"), "approve"));
                Button bNo = makeBtn("x Tolak", COLOR_RED, Color.WHITE, v -> respondSwap(r.optString("id"), "reject"));
                btns.addView(bOk);
                View sp = new View(this); sp.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1)); btns.addView(sp);
                btns.addView(bNo);
                box.addView(btns);
                listSwapIncoming.addView(box);
            }
        }

        listSwapHistory.removeAllViews();
        JSONArray outArr = swapState.optJSONArray("outgoing");
        JSONArray histArr = swapState.optJSONArray("history");
        int cnt = 0;
        for (JSONArray arr : new JSONArray[]{outArr, histArr}) {
            if (arr == null) continue;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                cnt++;
                LinearLayout box = makeCard();
                box.addView(makeLabel(r.optString("requesterNama") + " -> " + r.optString("targetNama") + " [" + r.optString("status") + "]", 12.5f, true, COLOR_TEXT));
                box.addView(makeLabel(r.optString("fromRoomName") + " (" + r.optString("fromSesi") + ") \u2022 " + r.optString("reason", "-"), 11.5f, false, COLOR_MUTED));
                if ("PENDING".equals(r.optString("status"))
                        && prefs.getUsername().equalsIgnoreCase(r.optString("requesterUsername"))) {
                    box.addView(makeBtn("Batalkan Pengajuan", COLOR_RED, Color.WHITE, v -> respondSwap(r.optString("id"), "cancel")));
                }
                listSwapHistory.addView(box);
            }
        }
        if (cnt == 0) listSwapHistory.addView(makeLabel("Belum ada riwayat pertukaran.", 12, false, COLOR_MUTED));
    }

    private void submitSwapRequest() {
        if (mySchedIds.isEmpty()) {
            Toast.makeText(this, "Anda belum memiliki jadwal tugas untuk ditukar.", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean isSwap = selSwapMode.getSelectedItemPosition() == 0;
        String mode = isSwap ? "swap" : "handoff";
        String fromId = mySchedIds.get(selSwapFrom.getSelectedItemPosition());
        String toId = (isSwap && !otherSchedIds.isEmpty()) ? otherSchedIds.get(selSwapTo.getSelectedItemPosition()) : "";
        String targetUser = (!isSwap && !teacherUsers.isEmpty()) ? teacherUsers.get(selSwapTeacher.getSelectedItemPosition()) : "";
        String reason = inpSwapReason.getText().toString().trim();

        postAction("/api/proctor/swaps/request",
                jsonOf("mode", mode, "fromScheduleId", fromId, "toScheduleId", toId, "targetUsername", targetUser, "reason", reason),
                "Permintaan tukar jadwal terkirim!");
        inpSwapReason.setText("");
        uiHandler.postDelayed(this::loadSwapData, 600);
    }

    private void respondSwap(String swapId, String action) {
        postAction("/api/proctor/swaps/respond",
                jsonOf("swapId", swapId, "action", action),
                "approve".equals(action) ? "Pertukaran disetujui! Jadwal diperbarui." : "Permintaan diproses.");
        uiHandler.postDelayed(this::loadSwapData, 600);
    }

    private void updateBellQuickLabel() {
        int m = prefs.getBellMode();
        if (m == 0) lblBellQuick.setText("\uD83D\uDD07 Senyap");
        else if (m == 1) lblBellQuick.setText("\uD83D\uDEA8 Darurat");
        else lblBellQuick.setText("\uD83D\uDD14 Penuh");
    }

    private void showBellSettingsDialog() {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(18), dp(14), dp(18), dp(10));

        lay.addView(makeLabel("Mode Lonceng Notifikasi:", 12, true, COLOR_TEXT));
        Spinner spMode = new Spinner(this);
        spMode.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"\uD83D\uDD07 Senyap (Mute)", "\uD83D\uDEA8 Khusus Pelanggaran / Darurat", "\uD83D\uDD14 Penuh (Semua Perubahan)"}));
        spMode.setSelection(prefs.getBellMode());
        lay.addView(spMode);

        Switch swBypass = new Switch(this);
        swBypass.setText("Tembus Mode Silent (Khusus Darurat)");
        swBypass.setChecked(prefs.isBypassSilent());
        lay.addView(swBypass);

        Switch swVib = new Switch(this);
        swVib.setText("Aktifkan Getar (Vibrate)");
        swVib.setChecked(prefs.isVibrateEnabled());
        lay.addView(swVib);

        lay.addView(makeLabel("\nUji Coba Synthesizer Lonceng C++:", 12, true, COLOR_TEXT));
        lay.addView(makeBtn("\uD83D\uDD14 Tes Lonceng Darurat (3x Pelanggaran)", COLOR_RED, Color.WHITE,
                v -> BellPlayer.ringBell(this, 3, swBypass.isChecked(), swVib.isChecked())));
        lay.addView(makeBtn("\uD83D\uDD14 Tes Lonceng Penting (2x Tukar Jadwal)", COLOR_AMBER, Color.WHITE,
                v -> BellPlayer.ringBell(this, 2, swBypass.isChecked(), swVib.isChecked())));
        lay.addView(makeBtn("\uD83D\uDD14 Tes Lonceng Info (1x Token/Status)", COLOR_BLUE, Color.WHITE,
                v -> BellPlayer.ringBell(this, 1, swBypass.isChecked(), swVib.isChecked())));

        if (NativeCore.isLoaded()) {
            TextView tvVer = makeLabel("\nEngine: " + NativeCore.nativeGetEngineVersion(), 10.5f, false, COLOR_MUTED);
            lay.addView(tvVer);
        }

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan Alarm Lonceng C++")
                .setView(lay)
                .setPositiveButton("Simpan", (d, w) -> {
                    prefs.setBellMode(spMode.getSelectedItemPosition());
                    prefs.setBypassSilent(swBypass.isChecked());
                    prefs.setVibrateEnabled(swVib.isChecked());
                    updateBellQuickLabel();
                    Toast.makeText(this, "Pengaturan lonceng disimpan.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private static final class SimpleItemSel implements AdapterView.OnItemSelectedListener {
        private final Runnable cb;
        SimpleItemSel(Runnable cb) { this.cb = cb; }
        @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { cb.run(); }
        @Override public void onNothingSelected(AdapterView<?> p) {}
    }
}