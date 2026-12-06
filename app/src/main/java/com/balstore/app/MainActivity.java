package com.balstore.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    // ---- Paleta: verde oscuro sobrio con detalles dorados ----
    static final int CARD_A = 0xFF173326;
    static final int CARD_B = 0xFF0F2119;
    static final int CARD_FA = 0xFF265443;
    static final int CARD_FB = 0xFF173B2B;
    static final int CARD_FOCUS = 0xFF1B3B2C;
    static final int LINE = 0xFF244436;
    static final int ACCENT = 0xFF3FAE7C;
    static final int ACCENT_2 = 0xFF5CCB98;
    static final int ACCENT_LIGHT = 0xFF7BDDB0;
    static final int FOCUS_RING = 0xFFA8F3D2;
    static final int PROG = 0xFF2E8B63;
    static final int GOLD = 0xFFD9C58B;
    static final int TEXT = 0xFFE8F1EC;
    static final int MUTED = 0xFF8DA89A;
    static final int ON_ACCENT = 0xFF06140D;
    static final int ICON_BG = 0xFF0C1C15;
    static final int[] ICON_COLORS = {0xFF1F5D43, 0xFF2D6A4F, 0xFF3A5F4A, 0xFF4A6B3A, 0xFF2F5D5A, 0xFF5A5A3A};

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int REQ_PICK = 11;

    interface Pick {
        void on(AppEntry a);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newCachedThreadPool();
    private SharedPreferences prefs;
    private LinearLayout listHost;
    private ScrollView scroll;
    private TextView statusView;
    private TextView adminBtn;
    private List<AppEntry> apps = new ArrayList<>();
    private final Set<String> downloading = new HashSet<>();
    private final Map<String, Integer> progress = new HashMap<>();
    private File pendingInstall;
    private AppEntry replaceTarget;
    private int logoTaps = 0;
    private long lastTap = 0;
    private boolean loaded = false;
    private boolean animateNext = true;
    private boolean tvMode = false;
    private boolean resumed = false;
    private boolean refreshing = false;
    private String lastBody = null;
    private long lastFetchAt = 0;
    private String loadError = null;
    private TextView footerFresh;
    private int fAcc = 0;
    private int fVpn = 0;
    private int fDev = 0;
    private boolean filtersOpen = false;
    private LinearLayout filterPanel;
    private TextView filterBtn;
    private final List<TextView> fChips = new ArrayList<>();
    private final List<int[]> fMeta = new ArrayList<>();
    private boolean skipFocusOnce = false;

    /** Datos de clasificacion que se eligen al subir o editar una app. */
    static class Meta {
        final int[] account = new int[1]; // 0 sin definir, 1 sin cuenta, 2 necesita cuenta
        final int[] vpn = new int[1];     // 0 sin definir, 1 sin VPN, 2 necesita VPN
        final int[] device = new int[1];  // 0 sin definir, 1 celular, 2 TV, 3 ambos
        final int[] rating = new int[1];  // 0 sin calificar, 1 a 10
        final int[] badge = new int[1];   // 1 nueva, 2 actualizacion, 3 sin aviso
    }
    private final Set<String> cancelled = Collections.synchronizedSet(new HashSet<String>());
    private LinearLayout mainRoot;
    private View detailRoot;
    private LinearLayout detailRing;
    private View detailCancel;
    private View detailUninstall;
    private boolean detailInstalled = false;
    private boolean inDetail = false;
    private String detailId;
    private int returnIdx = 0;
    private String returnKey = null;
    private AlertDialog busy;

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("bal", MODE_PRIVATE);
        String m = prefs.getString("mode", "");
        tvMode = "tv".equals(m);
        buildUi();
        cleanOldApks();

        // arranque instantaneo: se muestra lo ultimo guardado y se actualiza en silencio
        String cached = readCache();
        if (cached != null) {
            try {
                apps = Gh.parse(cached);
                lastBody = cached;
                lastFetchAt = prefs.getLong("fetchedAt", 0);
                loaded = true;
                renderList();
                updateStatus();
            } catch (Exception ignored) {
                lastBody = null;
            }
        }
        refreshSilent();
        if (m.length() == 0) ui.post(() -> askMode(false));

        // subir un APK compartiendolo desde el administrador de archivos (solo admin)
        Intent in = getIntent();
        if (in != null && Intent.ACTION_SEND.equals(in.getAction())) {
            final Uri shared = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (shared != null) {
                if (adminOn()) {
                    ui.post(() -> {
                        replaceTarget = null;
                        handlePicked(shared);
                    });
                } else {
                    toast("Para subir un APK abrí BalStore en modo celular con sesión de admin");
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (pendingInstall != null) {
            File f = pendingInstall;
            pendingInstall = null;
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                installApk(f);
            }
        }
        if (loaded) {
            renderList();
            updateStatus();
        }
        if (inDetail) refreshDetail();
        // si pasaron mas de 5 minutos, se pone al dia el catalogo en silencio
        if (loaded && !refreshing && System.currentTimeMillis() - lastFetchAt > 300000L) refreshSilent();
        // se borran los APK descargados (solo si la tienda esta a la vista, para no pisar al instalador)
        ui.postDelayed(this::cleanIfIdle, 20000);
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private void cleanIfIdle() {
        if (resumed && downloading.isEmpty() && pendingInstall == null) cleanOldApks();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (loaded) renderList();
        if (inDetail) refreshDetail();
    }

    @Override
    public void onBackPressed() {
        if (inDetail) {
            closeDetail();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ interfaz

    private Drawable bgDrawable() {
        GradientDrawable lin = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF10291F, 0xFF07120D});
        if (tvMode) return lin;
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(dp(560));
        glow.setGradientCenter(0.12f, 0.0f);
        glow.setColors(new int[]{0x462E8B63, 0x00000000});
        return new LayerDrawable(new Drawable[]{lin, glow});
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bgDrawable());
        root.setPadding(dp(tvMode ? 48 : 22), dp(tvMode ? 30 : 20), dp(tvMode ? 48 : 22), dp(tvMode ? 28 : 12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);

        SpannableStringBuilder sb = new SpannableStringBuilder("BalStore");
        sb.setSpan(new ForegroundColorSpan(GOLD), 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(TEXT), 3, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView logo = new TextView(this);
        logo.setText(sb);
        logo.setTextSize(fs(32));
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setLetterSpacing(0.04f);
        logo.setSingleLine(true);
        logo.setOnClickListener(v -> {
            if (tvMode) return;
            long now = System.currentTimeMillis();
            if (now - lastTap > 2000) logoTaps = 0;
            lastTap = now;
            logoTaps++;
            if (logoTaps >= 7) {
                logoTaps = 0;
                openAdmin();
            }
        });
        brand.addView(logo);

        TextView tag = new TextView(this);
        tag.setText("TU TIENDA PERSONAL");
        tag.setTextColor(MUTED);
        tag.setTextSize(fs(11));
        tag.setLetterSpacing(tvMode ? 0.22f : 0.16f);
        tag.setSingleLine(true);
        tag.setPadding(dp(3), 0, 0, 0);
        brand.addView(tag);
        final LinearLayout chipHost;
        if (tvMode) {
            header.addView(brand, new LinearLayout.LayoutParams(0, WRAP, 1f));
            chipHost = header;
        } else {
            header.setOrientation(LinearLayout.VERTICAL);
            header.setGravity(Gravity.START);
            header.addView(brand, new LinearLayout.LayoutParams(MATCH, WRAP));
            chipHost = new LinearLayout(this);
            chipHost.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(MATCH, WRAP);
            chp.setMargins(0, dp(12), 0, 0);
            header.addView(chipHost, chp);
        }


        filterBtn = chip(filterLabel());
        filterBtn.setOnClickListener(v -> toggleFilters());
        LinearLayout.LayoutParams lpf = new LinearLayout.LayoutParams(WRAP, WRAP);
        lpf.setMargins(tvMode ? dp(8) : 0, 0, tvMode ? 0 : dp(8), 0);
        chipHost.addView(filterBtn, lpf);

        TextView refreshBtn = chip(tvMode ? "Actualizar lista" : "Actualizar");
        refreshBtn.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp1.setMargins(tvMode ? dp(8) : 0, 0, tvMode ? 0 : dp(8), 0);
        chipHost.addView(refreshBtn, lp1);

        adminBtn = chip("Admin");
        adminBtn.setOnClickListener(v -> openAdmin());
        adminBtn.setVisibility(adminOn() ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp2.setMargins(tvMode ? dp(8) : 0, 0, tvMode ? 0 : dp(8), 0);
        chipHost.addView(adminBtn, lp2);

        root.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));

        View line = new View(this);
        line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x99D9C58B, 0x00D9C58B}));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, dp(1));
        llp.setMargins(0, dp(12), 0, dp(4));
        root.addView(line, llp);

        statusView = new TextView(this);
        statusView.setTextColor(MUTED);
        statusView.setTextSize(fs(14));
        statusView.setPadding(dp(2), dp(6), 0, dp(6));
        root.addView(statusView, new LinearLayout.LayoutParams(MATCH, WRAP));

        filterPanel = buildFilterPanel();
        filterPanel.setVisibility(filtersOpen ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams fpl = new LinearLayout.LayoutParams(MATCH, WRAP);
        fpl.setMargins(0, dp(4), 0, dp(4));
        root.addView(filterPanel, fpl);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, dp(12), 0, dp(6));
        scroll.setVerticalFadingEdgeEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        listHost = new LinearLayout(this);
        listHost.setOrientation(LinearLayout.VERTICAL);
        listHost.setClipChildren(false);
        listHost.setPadding(0, dp(4), 0, dp(24));
        scroll.addView(listHost, new ViewGroup.LayoutParams(MATCH, WRAP));
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        mainRoot = root;
        inDetail = false;
        detailRoot = null;
        setContentView(root);
        status("Cargando catálogo…");
    }

    private void status(String s) {
        statusView.setText(s);
    }

    private void updateStatus() {
        if (apps.isEmpty()) {
            status(loadError != null ? "Sin conexión" : "Todavía no hay apps publicadas");
            return;
        }
        int upd = 0;
        int nuevas = 0;
        for (AppEntry a : apps) {
            PackageInfo p = installed(a.id);
            if (p != null && codeOf(p) < a.versionCode) upd++;
            if (isNewApp(a, p)) nuevas++;
        }
        String s;
        if (filtersActive()) {
            s = visibleApps().size() + " de " + apps.size() + " apps  ·  con filtros";
        } else {
            s = apps.size() + (apps.size() == 1 ? " app" : " apps");
            if (nuevas > 0) s += "  ·  " + nuevas + (nuevas == 1 ? " nueva" : " nuevas");
            if (upd > 0) s += "  ·  " + upd + (upd == 1 ? " actualización disponible" : " actualizaciones disponibles");
        }
        status(s);
    }

    private void renderList() {
        if (inDetail) return; // la lista se rearma al volver del detalle
        final int sy = scroll.getScrollY();
        View f = getCurrentFocus();
        int keep = returnIdx;
        String keepKey = returnKey;
        returnIdx = 0;
        returnKey = null;
        if (f != null && f.getTag() instanceof Integer) keep = (Integer) f.getTag();
        if (f != null && f.getTag() instanceof String) keepKey = (String) f.getTag();

        listHost.removeAllViews();
        if (apps.isEmpty()) {
            if (loadError != null) {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(6), dp(34), dp(6), 0);
                TextView t1 = new TextView(this);
                t1.setText("No pude cargar la tienda");
                t1.setTextColor(TEXT);
                t1.setTextSize(fs(20));
                t1.setTypeface(Typeface.DEFAULT_BOLD);
                box.addView(t1);
                TextView t2 = new TextView(this);
                t2.setText(loadError);
                t2.setTextColor(MUTED);
                t2.setTextSize(fs(15));
                box.addView(t2, new LinearLayout.LayoutParams(MATCH, WRAP));
                TextView retry = chip("Reintentar");
                retry.setOnClickListener(v -> refresh());
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(WRAP, WRAP);
                rp.setMargins(0, dp(18), 0, 0);
                box.addView(retry, rp);
                listHost.addView(box, new LinearLayout.LayoutParams(MATCH, WRAP));
                retry.requestFocus();
                return;
            }
            TextView t = new TextView(this);
            t.setText("Cuando subas una app desde el panel de admin, va a aparecer acá.");
            t.setTextColor(MUTED);
            t.setTextSize(fs(16));
            t.setPadding(dp(4), dp(30), dp(4), 0);
            listHost.addView(t);
            return;
        }

        boolean animate = animateNext;
        animateNext = false;
        final boolean fx = animate && animOn();
        pkgCache.clear();
        pkgCacheOn = true;
        List<View> cards = new ArrayList<>();

        List<AppEntry> vis = visibleApps();
        if (vis.isEmpty()) {
            // los filtros no dejan ninguna app
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(6), dp(30), dp(6), 0);
            TextView t1 = new TextView(this);
            t1.setText("Ninguna app coincide con los filtros");
            t1.setTextColor(TEXT);
            t1.setTextSize(fs(18));
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            box.addView(t1);
            TextView clearBtn = chip("Quitar filtros");
            clearBtn.setOnClickListener(v -> clearFilters());
            LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(WRAP, WRAP);
            cbp.setMargins(0, dp(16), 0, 0);
            box.addView(clearBtn, cbp);
            listHost.addView(box, new LinearLayout.LayoutParams(MATCH, WRAP));
            listHost.addView(buildFooter(), new LinearLayout.LayoutParams(MATCH, WRAP));
            pkgCacheOn = false;
            scroll.post(() -> scroll.scrollTo(0, 0));
            if (!skipFocusOnce) clearBtn.requestFocus();
            skipFocusOnce = false;
            return;
        }

        // banner destacado: la app mas reciente avisada como nueva o actualizacion (solo sin filtros)
        AppEntry heroApp = null;
        if (!filtersActive()) {
            for (AppEntry a : vis) {
                PackageInfo p = installed(a.id);
                long ic = p == null ? -1 : codeOf(p);
                if (isNewApp(a, p) || isUpdateBadge(a, p, ic)) {
                    heroApp = a;
                    break;
                }
            }
        }
        if (heroApp != null) {
            View hero = buildHero(heroApp);
            if (tvMode) hero.setTag("hero");
            else hero.setTag(Integer.valueOf(0));
            cards.add(hero);
            hero.setId(View.generateViewId());
            hero.setNextFocusLeftId(hero.getId());
            hero.setNextFocusRightId(hero.getId());
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            hlp.setMargins(dp(10), dp(10), dp(10), dp(10));
            listHost.addView(hero, hlp);
            if (fx) {
                hero.setAlpha(0f);
                hero.setTranslationY(dp(18));
                hero.animate().alpha(1f).translationY(0f).setDuration(300).start();
            }
        }

        if (tvMode) {
            // estilo Play Store de TV: filas horizontales
            List<AppEntry> ups = new ArrayList<>();
            List<AppEntry> news = new ArrayList<>();
            for (AppEntry a : vis) {
                PackageInfo p = installed(a.id);
                if (p != null && codeOf(p) < a.versionCode) ups.add(a);
                if (isNewApp(a, p)) news.add(a);
            }
            int ord = 1;
            addTvRow("Actualizaciones", "upd", ups, cards, fx, ord++);
            addTvRow("Nuevas", "new", news, cards, fx, ord++);
            addTvRow("Todas las apps", "all", vis, cards, fx, ord++);
        } else {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            float widthDp = dm.widthPixels / dm.density;
            int cols = (int) Math.max(1, Math.min(3, widthDp / 320f));
            List<AppEntry> rest = new ArrayList<>(vis);
            if (heroApp != null) rest.remove(heroApp);
            LinearLayout row = null;
            for (int i = 0; i < rest.size(); i++) {
                if (i % cols == 0) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    listHost.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
                }
                View card = buildCard(rest.get(i));
                card.setTag(Integer.valueOf(cards.size()));
                cards.add(card);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                lp.setMargins(dp(10), dp(10), dp(10), dp(10));
                row.addView(card, lp);
                if (fx) {
                    card.setAlpha(0f);
                    card.setTranslationY(dp(18));
                    card.animate().alpha(1f).translationY(0f).setStartDelay((i + 1) * 45L).setDuration(300).start();
                }
            }
            int rem = rest.size() % cols;
            if (rem != 0 && row != null) {
                for (int k = 0; k < cols - rem; k++) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                    lp.setMargins(dp(10), dp(10), dp(10), dp(10));
                    row.addView(new View(this), lp);
                }
            }
        }

        listHost.addView(buildFooter(), new LinearLayout.LayoutParams(MATCH, WRAP));
        pkgCacheOn = false;
        if (animate || skipFocusOnce) {
            keep = 0;
            keepKey = null;
            scroll.post(() -> scroll.scrollTo(0, 0));
        } else {
            scroll.post(() -> scroll.scrollTo(0, sy));
        }
        View target = null;
        if (tvMode) {
            if (keepKey != null) {
                for (View c : cards) {
                    if (keepKey.equals(c.getTag())) {
                        target = c;
                        break;
                    }
                }
            }
        } else if (keep < cards.size()) {
            target = cards.get(keep);
        }
        if (target == null) target = cards.get(0);
        if (!skipFocusOnce) target.requestFocus();
        skipFocusOnce = false;
    }

    /** Fila horizontal con titulo, estilo Play Store de TV. */
    private void addTvRow(String title, String rowId, List<AppEntry> list, List<View> cards, boolean animate, int order) {
        if (list.isEmpty()) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(fs(18));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t);
        TextView c = new TextView(this);
        c.setText("  ·  " + list.size());
        c.setTextColor(MUTED);
        c.setTextSize(fs(14));
        head.addView(c);
        box.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(2), dp(8), dp(2), dp(12));
        for (AppEntry a : list) {
            View tile = buildTile(a);
            tile.setTag(rowId + ":" + a.id);
            cards.add(tile);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(du(168), WRAP);
            lp.setMargins(dp(8), 0, dp(8), 0);
            strip.addView(tile, lp);
        }
        hs.addView(strip, new ViewGroup.LayoutParams(WRAP, WRAP));
        if (strip.getChildCount() > 0) {
            View firstTile = strip.getChildAt(0);
            View lastTile = strip.getChildAt(strip.getChildCount() - 1);
            firstTile.setId(View.generateViewId());
            lastTile.setId(View.generateViewId());
            firstTile.setNextFocusLeftId(firstTile.getId());
            lastTile.setNextFocusRightId(lastTile.getId());
        }
        box.addView(hs, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MATCH, WRAP);
        bp.setMargins(0, dp(14), 0, 0);
        listHost.addView(box, bp);
        if (animate) {
            box.setAlpha(0f);
            box.setTranslationY(dp(16));
            box.animate().alpha(1f).translationY(0f).setStartDelay(order * 90L).setDuration(300).start();
        }
    }

    /** Ficha compacta (icono, nombre y estado) para las filas de TV. */
    private View buildTile(final AppEntry a) {
        final PackageInfo pi = installed(a.id);
        long inst = pi == null ? -1 : codeOf(pi);
        boolean outdated = pi != null && inst < a.versionCode;
        boolean hasUpdate = isUpdateBadge(a, pi, inst);
        boolean isNew = isNewApp(a, pi);

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(du(14), du(14), du(14), du(12));
        tile.setFocusable(true);
        tile.setClickable(true);
        if (isNew) tile.setBackground(cardBg(0xFF2B3522, 0xFF16241A, GOLD, 2));
        else if (hasUpdate) tile.setBackground(cardBg(0xFF1B4535, 0xFF10261E, ACCENT_LIGHT, 2));
        else tile.setBackground(cardBg(CARD_A, CARD_B, LINE, 1));

        int isz = du(88);
        tile.addView(iconBox(a, pi), new LinearLayout.LayoutParams(isz, isz));

        TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextColor(TEXT);
        name.setTextSize(fs(15));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setGravity(Gravity.CENTER);
        name.setLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.setMargins(0, dp(10), 0, 0);
        tile.addView(name, nlp);

        TextView st = new TextView(this);
        st.setTextSize(fs(12));
        st.setTypeface(Typeface.DEFAULT_BOLD);
        st.setGravity(Gravity.CENTER);
        st.setSingleLine(true);
        if (downloading.contains(a.id)) {
            st.setText("Descargando…");
            st.setTextColor(ACCENT_LIGHT);
        } else if (outdated) {
            st.setText("Actualizar");
            st.setTextColor(ACCENT_LIGHT);
        } else if (isNew) {
            st.setText("Nueva");
            st.setTextColor(GOLD);
        } else if (pi != null) {
            st.setText("Instalada");
            st.setTextColor(MUTED);
        } else {
            st.setText("No instalada");
            st.setTextColor(0xFF5F7B6D);
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.setMargins(0, dp(4), 0, 0);
        tile.addView(st, slp);

        tile.setOnClickListener(v -> openDetail(a, v));
        return tile;
    }

    private boolean animOn() {
        return prefs.getBoolean("anim", !tvMode);
    }

    private String ownVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Pie de la lista: version de BalStore, frescura del catalogo y cambio de modo. */
    private View buildFooter() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setGravity(Gravity.CENTER_HORIZONTAL);
        f.setPadding(0, dp(22), 0, dp(8));
        TextView v = new TextView(this);
        v.setText("BalStore v" + ownVersion() + "  ·  tu tienda personal");
        v.setTextColor(MUTED);
        v.setTextSize(fs(12));
        v.setGravity(Gravity.CENTER);
        f.addView(v, new LinearLayout.LayoutParams(MATCH, WRAP));
        footerFresh = null;
        if (lastFetchAt > 0) {
            TextView u = new TextView(this);
            u.setText("Catálogo actualizado " + ago(lastFetchAt));
            u.setTextColor(0xFF5F7B6D);
            u.setTextSize(fs(12));
            u.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(MATCH, WRAP);
            up.setMargins(0, dp(4), 0, 0);
            f.addView(u, up);
            footerFresh = u;
        }
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER);
        TextView mode = chip(tvMode ? "Modo: TV" : "Modo: Celular");
        mode.setOnClickListener(x -> askMode(true));
        TextView fxChip = chip(animOn() ? "Animaciones: sí" : "Animaciones: no");
        fxChip.setOnClickListener(x -> {
            boolean on = !animOn();
            prefs.edit().putBoolean("anim", on).apply();
            ((TextView) x).setText(on ? "Animaciones: sí" : "Animaciones: no");
            toast(on ? "Animaciones activadas" : "Animaciones desactivadas (más liviano)");
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(WRAP, WRAP);
        c1.setMargins(0, 0, dp(8), 0);
        chips.addView(mode, c1);
        chips.addView(fxChip, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(WRAP, WRAP);
        mp.setMargins(0, dp(14), 0, 0);
        f.addView(chips, mp);
        return f;
    }

    /** Caja del icono (imagen de la app o letra) con esquinas redondeadas. */
    private FrameLayout iconBox(AppEntry a, PackageInfo pi) {
        FrameLayout holder = new FrameLayout(this);
        holder.setBackground(shape(ICON_BG, LINE, 16, 1));
        TextView letter = new TextView(this);
        String l = a.name.length() > 0 ? a.name.substring(0, 1).toUpperCase() : "?";
        letter.setText(l);
        letter.setGravity(Gravity.CENTER);
        letter.setTextSize(fs(30));
        letter.setTypeface(Typeface.DEFAULT_BOLD);
        letter.setTextColor(GOLD);
        GradientDrawable lb = new GradientDrawable();
        lb.setColor(ICON_COLORS[(a.id.hashCode() & 0x7fffffff) % ICON_COLORS.length]);
        lb.setCornerRadius(dp(14));
        letter.setBackground(lb);
        holder.addView(letter, new FrameLayout.LayoutParams(MATCH, MATCH));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        holder.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        bindIcon(a, pi, iv, letter);
        return holder;
    }

    private void applyPill(TextView pill, AppEntry a, long inst) {
        if (downloading.contains(a.id)) {
            Integer pr = progress.get(a.id);
            int pct = pr == null ? 0 : pr;
            pill.setText(pct > 0 ? "Descargando " + pct + "%" : "Descargando…");
            pill.setTextColor(TEXT);
            pill.setBackground(progressBg(pct));
        } else if (inst < 0) {
            pill.setText("Instalar");
            stylePrimary(pill);
        } else if (inst < a.versionCode) {
            pill.setText("Actualizar a v" + a.versionName);
            stylePrimary(pill);
        } else {
            pill.setText("Abrir");
            pill.setTextColor(ACCENT_LIGHT);
            pill.setBackground(shape(CARD_FOCUS, LINE, 10, 1));
        }
    }

    /** Tarjeta ancha de "Lo ultimo": la app mas reciente de la tienda. */
    private View buildHero(final AppEntry a) {
        final PackageInfo pi = installed(a.id);
        long inst = pi == null ? -1 : codeOf(pi);
        boolean outdated = pi != null && inst < a.versionCode;
        boolean hasUpdate = isUpdateBadge(a, pi, inst);
        boolean isNew = isNewApp(a, pi);
        boolean tv = tvMode;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(du(22), du(18), du(22), du(20));
        card.setFocusable(true);
        card.setClickable(true);
        if (isNew) card.setBackground(cardBg(0xFF33401F, 0xFF16241A, GOLD, 2));
        else if (hasUpdate) card.setBackground(cardBg(0xFF1B4535, 0xFF10261E, ACCENT_LIGHT, 2));
        else card.setBackground(cardBg(0xFF1F4A38, 0xFF10261E, 0x88D9C58B, 2));

        // fila de arriba: "LO ULTIMO" + etiqueta
        LinearLayout label = new LinearLayout(this);
        label.setOrientation(LinearLayout.HORIZONTAL);
        label.setGravity(Gravity.CENTER_VERTICAL);
        TextView lt = new TextView(this);
        lt.setText("LO ÚLTIMO");
        lt.setTextColor(GOLD);
        lt.setTextSize(fs(12));
        lt.setTypeface(Typeface.DEFAULT_BOLD);
        lt.setLetterSpacing(0.22f);
        label.addView(lt);
        if (isNew || hasUpdate) {
            TextView badge = new TextView(this);
            badge.setText(isNew ? "NUEVA" : "ACTUALIZACIÓN");
            badge.setTextSize(fs(11));
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setLetterSpacing(0.14f);
            badge.setPadding(dp(11), dp(4), dp(11), dp(4));
            badge.setTextColor(isNew ? 0xFF2B2310 : ON_ACCENT);
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(isNew ? GOLD : ACCENT_LIGHT);
            bb.setCornerRadius(dp(8));
            badge.setBackground(bb);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(WRAP, WRAP);
            bl.setMargins(dp(12), 0, 0, 0);
            label.addView(badge, bl);
        }
        LinearLayout.LayoutParams labLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        labLp.setMargins(0, 0, 0, dp(12));
        card.addView(label, labLp);

        // texto
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextColor(TEXT);
        name.setTextSize(fs(22));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(name);

        String verTxt = "v" + a.versionName;
        if (a.size > 0) verTxt += "  ·  " + String.format(java.util.Locale.US, "%.1f MB", a.size / 1048576.0);
        TextView ver = new TextView(this);
        ver.setText(verTxt);
        ver.setTextColor(MUTED);
        ver.setTextSize(fs(14));
        ver.setSingleLine(true);
        ver.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(ver);

        TextView ins = new TextView(this);
        ins.setTextSize(fs(14));
        ins.setSingleLine(true);
        ins.setEllipsize(TextUtils.TruncateAt.END);
        if (pi == null) {
            ins.setText("No instalada");
            ins.setTextColor(0xFF5F7B6D);
        } else {
            String iv2 = pi.versionName == null ? String.valueOf(inst) : pi.versionName;
            ins.setText("Instalada v" + iv2);
            ins.setTextColor(outdated ? MUTED : ACCENT_LIGHT);
        }
        info.addView(ins);

        if (a.description.length() > 0) {
            TextView d = new TextView(this);
            d.setText(a.description);
            d.setTextColor(MUTED);
            d.setTextSize(fs(14));
            d.setMaxLines(3);
            d.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            dlp.setMargins(0, dp(8), 0, 0);
            info.addView(d, dlp);
        }

        final TextView pill = new TextView(this);
        pill.setGravity(Gravity.CENTER);
        pill.setTextSize(fs(16));
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setPadding(dp(14), dp(14), dp(14), dp(14));
        applyPill(pill, a, inst);

        FrameLayout icon = iconBox(a, pi);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int isz = du(tv ? 84 : 72);
        row.addView(icon, new LinearLayout.LayoutParams(isz, isz));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        ilp.setMargins(dp(18), 0, 0, 0);
        row.addView(info, ilp);
        if (tv) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(du(230), WRAP);
            plp.setMargins(dp(20), 0, 0, 0);
            row.addView(pill, plp);
            card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        } else {
            card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
            plp.setMargins(0, dp(14), 0, 0);
            card.addView(pill, plp);
        }

        card.setOnClickListener(v -> openDetail(a, v));
        card.setOnLongClickListener(v -> {
            if (!adminOn()) return false;
            appMenu(a);
            return true;
        });
        return card;
    }

    private View buildCard(final AppEntry a) {
        final PackageInfo pi = installed(a.id);
        long inst = pi == null ? -1 : codeOf(pi);
        boolean outdated = pi != null && inst < a.versionCode;
        boolean hasUpdate = isUpdateBadge(a, pi, inst);
        boolean isNew = isNewApp(a, pi);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(du(18), du(18), du(18), du(16));
        card.setFocusable(true);
        card.setClickable(true);
        if (isNew) card.setBackground(cardBg(0xFF2B3522, 0xFF16241A, GOLD, 2));
        else if (hasUpdate) card.setBackground(cardBg(0xFF1B4535, 0xFF10261E, ACCENT_LIGHT, 2));
        else card.setBackground(cardBg(CARD_A, CARD_B, LINE, 1));

        // la etiqueta siempre ocupa su lugar (invisible si no corresponde) para que todas las tarjetas midan igual
        TextView badge = new TextView(this);
        badge.setText(isNew ? "NUEVA" : hasUpdate ? "ACTUALIZACIÓN" : "NUEVA");
        badge.setTextSize(fs(11));
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setLetterSpacing(0.14f);
        badge.setPadding(dp(11), dp(4), dp(11), dp(4));
        badge.setTextColor(isNew ? 0xFF2B2310 : ON_ACCENT);
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(isNew ? GOLD : ACCENT_LIGHT);
        bb.setCornerRadius(dp(8));
        badge.setBackground(bb);
        badge.setVisibility((isNew || hasUpdate) ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(WRAP, WRAP);
        bl.setMargins(0, 0, 0, dp(12));
        card.addView(badge, bl);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // icono: imagen del APK; si no hay, letra
        FrameLayout holder = new FrameLayout(this);
        holder.setBackground(shape(ICON_BG, LINE, 14, 1));
        final TextView letter = new TextView(this);
        String l = a.name.length() > 0 ? a.name.substring(0, 1).toUpperCase() : "?";
        letter.setText(l);
        letter.setGravity(Gravity.CENTER);
        letter.setTextSize(fs(24));
        letter.setTypeface(Typeface.DEFAULT_BOLD);
        letter.setTextColor(GOLD);
        GradientDrawable lb = new GradientDrawable();
        lb.setColor(ICON_COLORS[(a.id.hashCode() & 0x7fffffff) % ICON_COLORS.length]);
        lb.setCornerRadius(dp(14));
        letter.setBackground(lb);
        holder.addView(letter, new FrameLayout.LayoutParams(MATCH, MATCH));
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        holder.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        top.addView(holder, new LinearLayout.LayoutParams(du(58), du(58)));
        bindIcon(a, pi, iv, letter);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextColor(TEXT);
        name.setTextSize(fs(18));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(name);

        String verTxt = "v" + a.versionName;
        if (a.size > 0) verTxt += "  ·  " + String.format(java.util.Locale.US, "%.1f MB", a.size / 1048576.0);
        TextView ver = new TextView(this);
        ver.setText(verTxt);
        ver.setTextColor(MUTED);
        ver.setTextSize(fs(13));
        ver.setSingleLine(true);
        ver.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(ver);

        TextView insTv = new TextView(this);
        insTv.setTextSize(fs(13));
        insTv.setSingleLine(true);
        insTv.setEllipsize(TextUtils.TruncateAt.END);
        if (pi == null) {
            insTv.setText("No instalada");
            insTv.setTextColor(0xFF5F7B6D);
        } else {
            String iv2 = pi.versionName == null ? String.valueOf(inst) : pi.versionName;
            insTv.setText("Instalada v" + iv2);
            insTv.setTextColor(outdated ? MUTED : ACCENT_LIGHT);
        }
        titles.addView(insTv);

        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tp.setMargins(dp(14), 0, 0, 0);
        top.addView(titles, tp);
        card.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView d = new TextView(this);
        d.setText(a.description);
        d.setTextColor(MUTED);
        d.setTextSize(fs(13));
        d.setLines(2);
        d.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.setMargins(0, dp(12), 0, 0);
        card.addView(d, dlp);

        final TextView pill = new TextView(this);
        pill.setGravity(Gravity.CENTER);
        pill.setTextSize(fs(14));
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setPadding(dp(10), dp(11), dp(10), dp(11));
        if (downloading.contains(a.id)) {
            Integer pr = progress.get(a.id);
            int pct = pr == null ? 0 : pr;
            pill.setText(pct > 0 ? "Descargando " + pct + "%" : "Descargando…");
            pill.setTextColor(TEXT);
            pill.setBackground(progressBg(pct));
        } else if (inst < 0) {
            pill.setText("Instalar");
            stylePrimary(pill);
        } else if (inst < a.versionCode) {
            pill.setText("Actualizar a v" + a.versionName);
            stylePrimary(pill);
        } else {
            pill.setText("Abrir");
            pill.setTextColor(ACCENT_LIGHT);
            pill.setBackground(shape(CARD_FOCUS, LINE, 10, 1));
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
        plp.setMargins(0, dp(14), 0, 0);
        card.addView(pill, plp);

        card.setOnClickListener(v -> openDetail(a, v));
        card.setOnLongClickListener(v -> {
            if (!adminOn()) return false;
            appMenu(a);
            return true;
        });
        return card;
    }

    private void stylePrimary(TextView pill) {
        pill.setTextColor(ON_ACCENT);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{ACCENT, ACCENT_2});
        g.setCornerRadius(dp(10));
        pill.setBackground(g);
    }

    private Drawable progressBg(int pct) {
        Drawable base = shape(CARD_FOCUS, LINE, 10, 1);
        ClipDrawable clip = new ClipDrawable(shape(PROG, PROG, 10, 1), Gravity.LEFT, ClipDrawable.HORIZONTAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, clip});
        clip.setLevel(pct * 100);
        return ld;
    }

    private void setProgress(TextView pill, int pct) {
        Drawable bg = pill.getBackground();
        if (bg instanceof LayerDrawable) {
            Drawable clip = ((LayerDrawable) bg).getDrawable(1);
            if (animOn()) {
                android.animation.ObjectAnimator.ofInt(clip, "level", clip.getLevel(), pct * 100)
                        .setDuration(240).start();
            } else {
                clip.setLevel(pct * 100);
            }
        }
    }

    private void bindIcon(final AppEntry a, PackageInfo pi, final ImageView iv, final TextView letter) {
        Bitmap bm = a.icon.length() > 0 ? Icons.cached(a.icon) : null;
        if (bm != null) {
            iv.setImageBitmap(bm);
            letter.setVisibility(View.GONE);
            return;
        }
        if (pi != null) {
            try {
                iv.setImageDrawable(getPackageManager().getApplicationIcon(a.id));
                letter.setVisibility(View.GONE);
            } catch (Exception ignored) {
            }
        }
        if (a.icon.length() > 0) {
            io.execute(() -> {
                final Bitmap b = Icons.load(MainActivity.this, a.icon);
                if (b != null) {
                    ui.post(() -> {
                        iv.setImageBitmap(b);
                        letter.setVisibility(View.GONE);
                    });
                }
            });
        }
    }

    private TextView chip(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(TEXT);
        t.setTextSize(fs(14));
        t.setPadding(dp(tvMode ? 16 : 12), dp(tvMode ? 10 : 8), dp(tvMode ? 16 : 12), dp(tvMode ? 10 : 8));
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(stateBg(CARD_B, LINE, 0xFF244C3B, FOCUS_RING, 12));
        t.setOnFocusChangeListener((v, has) -> {
            float sc = has ? 1.08f : 1f;
            v.animate().scaleX(sc).scaleY(sc).setDuration(120).start();
        });
        return t;
    }

    private Drawable cardBg(int c1, int c2, int stroke, int strokeDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, gshape(0xFF25503F, 0xFF173A2B, FOCUS_RING, 16, 3));
        s.addState(new int[]{android.R.attr.state_pressed}, gshape(0xFF25503F, 0xFF173A2B, FOCUS_RING, 16, 3));
        s.addState(new int[]{}, gshape(c1, c2, stroke, 16, strokeDp));
        s.setEnterFadeDuration(animOn() ? 160 : 0);
        s.setExitFadeDuration(animOn() ? 240 : 0);
        return s;
    }

    /** Los avisos (nueva / actualizacion) duran 42 horas desde que se sube la app. */
    private boolean badgeActive(AppEntry a) {
        return a.updatedAt >= 1000000000000L
                && System.currentTimeMillis() - a.updatedAt < 42L * 3600 * 1000;
    }

    /** Aviso "NUEVA": la marco el admin al subir y esta en ventana; no se muestra si ya esta instalada. */
    private boolean isNewApp(AppEntry a, PackageInfo pi) {
        return pi == null && a.badge == 1 && badgeActive(a);
    }

    /** Aviso "ACTUALIZACION": la marco el admin al subir, esta en ventana y este equipo tiene una version vieja. */
    private boolean isUpdateBadge(AppEntry a, PackageInfo pi, long inst) {
        return pi != null && a.badge == 2 && badgeActive(a) && inst < a.versionCode;
    }

    private GradientDrawable gshape(int c1, int c2, int stroke, int rDp, int strokeDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(dp(rDp));
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private StateListDrawable stateBg(int fill, int stroke, int fillF, int strokeF, int r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, shape(fillF, FOCUS_RING, r, 3));
        s.addState(new int[]{android.R.attr.state_pressed}, shape(fillF, FOCUS_RING, r, 3));
        s.addState(new int[]{}, shape(fill, stroke, r, 1));
        s.setEnterFadeDuration(animOn() ? 160 : 0);
        s.setExitFadeDuration(animOn() ? 240 : 0);
        return s;
    }

    private GradientDrawable shape(int fill, int stroke, int rDp, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(rDp));
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private AlertDialog.Builder dlg() {
        return new AlertDialog.Builder(this, R.style.BalDialog);
    }

    // ------------------------------------------------------------------ catálogo

    private void refresh() {
        doRefresh(true);
    }

    private void refreshSilent() {
        doRefresh(false);
    }

    private String friendly(Exception e) {
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException
                || e instanceof java.net.ConnectException) {
            return "Sin conexión a internet";
        }
        String m = e.getMessage();
        return m == null ? e.toString() : m;
    }

    private String readCache() {
        try {
            File f = new File(getFilesDir(), "catalog.json");
            if (!f.exists()) return null;
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            in.close();
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String body) {
        try {
            OutputStream o = new FileOutputStream(new File(getFilesDir(), "catalog.json"));
            o.write(body.getBytes("UTF-8"));
            o.close();
        } catch (Exception ignored) {
        }
    }

    /** user = lo pidio la persona (botones o admin); si no, es una actualizacion silenciosa. */
    private void doRefresh(final boolean user) {
        if (refreshing) return;
        refreshing = true;
        if (user || !loaded) status("Cargando catálogo…");
        io.execute(() -> {
            try {
                final String body = Gh.fetchCatalogRaw();
                final List<AppEntry> list = Gh.parse(body);
                writeCache(body);
                ui.post(() -> {
                    refreshing = false;
                    long now = System.currentTimeMillis();
                    lastFetchAt = now;
                    prefs.edit().putLong("fetchedAt", now).apply();
                    loadError = null;
                    boolean same = loaded && body.equals(lastBody);
                    lastBody = body;
                    if (!same || user) {
                        boolean first = !loaded;
                        apps = list;
                        loaded = true;
                        if (!inDetail && (user || first)) animateNext = true;
                        renderList();
                    }
                    updateStatus();
                    if (footerFresh != null) footerFresh.setText("Catálogo actualizado " + ago(now));
                    if (inDetail) {
                        if (findApp(detailId) == null) closeDetail();
                        else if (!downloading.contains(detailId)) refreshDetail();
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    refreshing = false;
                    if (apps.isEmpty()) {
                        loadError = friendly(e);
                        loaded = true;
                        renderList();
                        updateStatus();
                    } else {
                        status("Sin conexión  ·  mostrando lo último guardado");
                    }
                });
            }
        });
    }

    private AppEntry findApp(String id) {
        for (AppEntry a : apps) if (a.id.equals(id)) return a;
        return null;
    }

    // ------------------------------------------------------------------ instalar / abrir

    private final Map<String, PackageInfo> pkgCache = new HashMap<>();
    private boolean pkgCacheOn = false;

    private PackageInfo installed(String pkg) {
        if (pkgCacheOn && pkgCache.containsKey(pkg)) return pkgCache.get(pkg);
        PackageInfo p;
        try {
            p = getPackageManager().getPackageInfo(pkg, 0);
        } catch (Exception e) {
            p = null;
        }
        if (pkgCacheOn) pkgCache.put(pkg, p);
        return p;
    }

    @SuppressWarnings("deprecation")
    private long codeOf(PackageInfo p) {
        if (Build.VERSION.SDK_INT >= 28) return p.getLongVersionCode();
        return p.versionCode;
    }

    private File apkDir() {
        File base = getExternalFilesDir(null);
        if (base == null) base = getCacheDir();
        return new File(base, "apks");
    }

    private void cleanOldApks() {
        File[] fs = apkDir().listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private void onCardClick(final AppEntry a, final TextView pill) {
        PackageInfo pi = installed(a.id);
        if (pi != null && codeOf(pi) >= a.versionCode) {
            openApp(a.id);
            return;
        }
        if (downloading.contains(a.id)) {
            cancelDownload(a.id);
            return;
        }
        if (a.apk.length() == 0) {
            toast("Esta app no tiene link de descarga");
            return;
        }
        downloading.add(a.id);
        progress.put(a.id, 0);
        setDetailDownloading(a.id, true);
        pill.setText("Descargando…");
        pill.setTextColor(TEXT);
        pill.setBackground(progressBg(0));
        File dir = apkDir();
        dir.mkdirs();
        final File out = new File(dir, a.id + "-" + a.versionCode + ".apk");
        io.execute(() -> {
            try {
                int attempt = 0;
                while (true) {
                    try {
                        Net.download(a.apk, out, (done, total) -> {
                            if (cancelled.contains(a.id)) throw new IllegalStateException("cancelada");
                            final int pct = total > 0 ? (int) (done * 100 / total) : 0;
                            ui.post(() -> {
                                progress.put(a.id, pct);
                                pill.setText(total > 0 ? "Descargando " + pct + "%" : "Descargando…");
                                setProgress(pill, pct);
                            });
                        });
                        break;
                    } catch (java.io.IOException ioe) {
                        // un reintento automatico si se corta la conexion
                        if (cancelled.contains(a.id) || ++attempt >= 2) throw ioe;
                        Thread.sleep(1200);
                    }
                }
                if (a.size > 0 && out.length() != a.size) {
                    throw new java.io.IOException("La descarga quedó incompleta. Probá de nuevo.");
                }
                ui.post(() -> {
                    downloading.remove(a.id);
                    progress.remove(a.id);
                    cancelled.remove(a.id);
                    renderList();
                    if (inDetail && a.id.equals(detailId)) refreshDetail();
                    installApk(out);
                });
            } catch (final Exception e) {
                out.delete();
                ui.post(() -> {
                    downloading.remove(a.id);
                    progress.remove(a.id);
                    renderList();
                    if (cancelled.remove(a.id)) toast("Descarga cancelada");
                    else toast("No se pudo descargar: " + friendly(e));
                    if (inDetail && a.id.equals(detailId)) refreshDetail();
                });
            }
        });
    }

    private void installApk(File f) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstall = f;
            toast("Activá \"permitir instalar apps\" para BalStore y volvé");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                } catch (Exception e2) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
            return;
        }
        Uri uri;
        if (Build.VERSION.SDK_INT >= 24) {
            uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
        } else {
            uri = Uri.fromFile(f);
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast("Este equipo no tiene instalador de paquetes");
        }
    }

    private void openApp(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) {
            toast("Esta app no se puede abrir directamente");
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    // ------------------------------------------------------------------ admin

    /** En modo TV los textos son mas grandes. */
    private float fs(float v) {
        return tvMode ? v * 1.05f : v * 0.92f;
    }

    /** dp que crecen un 20% en modo TV. */
    private int du(int v) {
        return dp(Math.round(v * (tvMode ? 1.0f : 0.94f)));
    }

    /** El panel de admin solo existe en modo celular. */
    private boolean adminOn() {
        return !tvMode && hasToken();
    }

    private boolean hasToken() {
        return prefs.getString("token", "").length() > 0;
    }

    private void openAdmin() {
        if (!hasToken()) {
            askToken();
            return;
        }
        String[] items = {
                "Subir un APK nuevo",
                "Actualizar una app existente",
                "Editar datos de la app",
                "Quitar una app",
                "Cambiar token",
                "Cerrar sesión de admin"
        };
        dlg().setTitle("Admin").setItems(items, (d, which) -> {
            if (which == 0) {
                replaceTarget = null;
                pickApk();
            } else if (which == 1) {
                chooseApp("¿Qué app querés actualizar?", this::startReplace);
            } else if (which == 2) {
                chooseApp("¿Qué app querés editar?", this::editMeta);
            } else if (which == 3) {
                chooseApp("¿Qué app querés quitar?", this::confirmRemove);
            } else if (which == 4) {
                askToken();
            } else {
                prefs.edit().remove("token").apply();
                adminBtn.setVisibility(View.GONE);
                toast("Sesión de admin cerrada");
            }
        }).show();
    }

    private void appMenu(final AppEntry a) {
        String[] items = {"Actualizar con otro APK", "Editar datos de la app", "Quitar de la tienda"};
        dlg().setTitle(a.name).setItems(items, (d, which) -> {
            if (which == 0) startReplace(a);
            else if (which == 1) editMeta(a);
            else confirmRemove(a);
        }).show();
    }

    private void chooseApp(String title, final Pick cb) {
        if (apps.isEmpty()) {
            toast("Todavía no hay apps en la tienda");
            return;
        }
        final String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AppEntry a = apps.get(i);
            names[i] = a.name + "  (v" + a.versionName + ")";
        }
        dlg().setTitle(title).setItems(names, (d, which) -> cb.on(apps.get(which))).show();
    }

    private void startReplace(AppEntry a) {
        replaceTarget = a;
        toast("Elegí el APK que va a reemplazar a \"" + a.name + "\"");
        pickApk();
    }

    private void askToken() {
        final EditText et = new EditText(this);
        et.setHint("github_pat_…");
        et.setTextColor(TEXT);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(et, new LinearLayout.LayoutParams(MATCH, WRAP));
        dlg().setTitle("Token de GitHub")
                .setMessage("Pegá tu token. Se guarda solo en este equipo.")
                .setView(box)
                .setPositiveButton("Guardar", (d, w) -> {
                    final String t = et.getText().toString().trim();
                    if (t.length() == 0) return;
                    showBusy("Verificando token…");
                    io.execute(() -> {
                        try {
                            final String err = Gh.checkToken(t);
                            ui.post(() -> {
                                hideBusy();
                                if (err == null) {
                                    prefs.edit().putString("token", t).apply();
                                    adminBtn.setVisibility(View.VISIBLE);
                                    toast("Admin activado");
                                } else {
                                    showError(err);
                                }
                            });
                        } catch (final Exception e) {
                            ui.post(() -> {
                                hideBusy();
                                showError(String.valueOf(e.getMessage()));
                            });
                        }
                    });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void pickApk() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            toast("Este equipo no tiene selector de archivos");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                handlePicked(data.getData());
            } else {
                replaceTarget = null;
            }
        }
    }

    private void handlePicked(final Uri uri) {
        final AppEntry target = replaceTarget;
        replaceTarget = null;
        showBusy("Leyendo el APK…");
        io.execute(() -> {
            try {
                final File f = new File(getCacheDir(), "upload.apk");
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("No pude abrir el archivo");
                OutputStream out = new FileOutputStream(f);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                out.close();
                in.close();

                PackageManager pm = getPackageManager();
                PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(), 0);
                if (pi == null || pi.applicationInfo == null) {
                    throw new Exception("Ese archivo no parece un APK válido");
                }
                pi.applicationInfo.sourceDir = f.getAbsolutePath();
                pi.applicationInfo.publicSourceDir = f.getAbsolutePath();
                final String label = pi.applicationInfo.loadLabel(pm).toString();
                final String pkg = pi.packageName;
                final String vn = pi.versionName == null ? "?" : pi.versionName;
                final long vc = codeOf(pi);

                // icono del APK -> PNG 144x144
                Bitmap bmp = null;
                byte[] png = null;
                try {
                    Drawable dr = pi.applicationInfo.loadIcon(pm);
                    bmp = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
                    Canvas cv = new Canvas(bmp);
                    if (Build.VERSION.SDK_INT >= 26 && dr instanceof AdaptiveIconDrawable) {
                        // se dibuja sin la mascara del sistema (fondo + frente a pantalla completa)
                        AdaptiveIconDrawable ad = (AdaptiveIconDrawable) dr;
                        Drawable lb = ad.getBackground();
                        Drawable lf = ad.getForeground();
                        if (lb != null) {
                            lb.setBounds(-36, -36, 180, 180);
                            lb.draw(cv);
                        }
                        if (lf != null) {
                            lf.setBounds(-36, -36, 180, 180);
                            lf.draw(cv);
                        }
                    } else {
                        dr.setBounds(0, 0, 144, 144);
                        dr.draw(cv);
                    }
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, bo);
                    png = bo.toByteArray();
                } catch (Throwable t) {
                    bmp = null;
                    png = null;
                }
                final Bitmap fbmp = bmp;
                final byte[] fpng = png;
                ui.post(() -> {
                    hideBusy();
                    confirmUpload(f, pkg, label, vn, vc, fbmp, fpng, target);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    hideBusy();
                    showError(String.valueOf(e.getMessage()));
                });
            }
        });
    }

    private void confirmUpload(final File f, final String pkg, final String label, final String vn,
                               final long vc, Bitmap bmp, final byte[] png, final AppEntry target) {
        AppEntry same = findApp(pkg);
        if (target != null && same != null && !same.id.equals(target.id)) {
            showError("Ya hay otra app en la tienda con ese mismo paquete (" + same.name + " v"
                    + same.versionName + "). Actualizá esa o quitala primero.");
            return;
        }
        String mb = String.format(java.util.Locale.US, "%.1f MB", f.length() / 1048576.0);
        String info = "";
        String prefill = "";
        if (target != null) {
            prefill = target.description;
            info = "Vas a reemplazar:\n" + target.name + " (v" + target.versionName + ", código "
                    + target.versionCode + ")\n\nPor este APK:\n";
        } else if (same != null) {
            prefill = same.description;
        }
        info += label + "\n" + pkg + "\nv" + vn + " (código " + vc + ")\n" + mb;
        if (target != null) {
            if (!pkg.equals(target.id)) {
                info += "\n\nOjo: el paquete es distinto al de la app que reemplazás. Los equipos que tengan la vieja instalada van a ver esta como una app aparte.";
            } else if (vc <= target.versionCode) {
                info += "\n\nOjo: el código de versión no es mayor al actual (" + target.versionCode
                        + "). Los equipos que ya tienen la actual no la van a ver como actualización, y Android no deja instalar una versión más vieja encima: habría que desinstalar primero.";
            }
        } else if (same != null) {
            info += "\n\nEn la tienda hoy: v" + same.versionName + " (código " + same.versionCode + ").";
            if (vc <= same.versionCode) {
                info += "\nOjo: el código de versión no es mayor, así que los equipos no la van a ofrecer como actualización.";
            }
        }

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.TOP);
        if (bmp != null) {
            ImageView pv = new ImageView(this);
            pv.setImageBitmap(bmp);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(56), dp(56));
            pl.setMargins(0, 0, dp(14), 0);
            head.addView(pv, pl);
        }
        TextView tv = new TextView(this);
        tv.setText(info);
        tv.setTextColor(TEXT);
        tv.setTextSize(fs(15));
        head.addView(tv, new LinearLayout.LayoutParams(0, WRAP, 1f));

        final EditText desc = new EditText(this);
        desc.setHint("Descripción (opcional)");
        desc.setTextColor(TEXT);
        desc.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        desc.setText(prefill);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));
        box.addView(desc, new LinearLayout.LayoutParams(MATCH, WRAP));
        final Meta m = new Meta();
        AppEntry base = target != null ? target : same;
        if (base != null) {
            m.account[0] = base.account;
            m.vpn[0] = base.vpn;
            m.device[0] = base.device;
            m.rating[0] = base.rating;
        }
        m.badge[0] = base == null ? 1 : 2;
        box.addView(buildMetaForm(m, true), new LinearLayout.LayoutParams(MATCH, WRAP));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        dlg().setTitle(target != null ? "Actualizar app" : "Subir a la tienda")
                .setView(sv)
                .setPositiveButton("Subir", (d, w) ->
                        doPublish(f, pkg, label, vn, vc, desc.getText().toString().trim(), png,
                                target != null ? target.id : null, m))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void doPublish(final File f, final String pkg, final String label, final String vn,
                           final long vc, final String desc, final byte[] png, final String replaceId,
                           final Meta m) {
        final String token = prefs.getString("token", "");
        showBusy("Preparando…");
        io.execute(() -> {
            try {
                int badgeVal = m.badge[0] == 1 ? 1 : (m.badge[0] == 2 ? 2 : 0);
                Gh.publish(token, f, pkg, label, vn, vc, desc,
                        m.account[0], m.vpn[0], m.device[0], m.rating[0], badgeVal,
                        png, replaceId,
                        (done, total) -> say("Subiendo APK… " + (total > 0 ? (done * 100 / total) : 0) + "%"),
                        s -> say(s));
                ui.post(() -> {
                    hideBusy();
                    toast(label + " v" + vn + " publicada");
                    refresh();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    hideBusy();
                    showError(String.valueOf(e.getMessage()));
                });
            }
        });
    }

    private void editMeta(final AppEntry a) {
        final EditText nm = new EditText(this);
        nm.setHint("Nombre");
        nm.setTextColor(TEXT);
        nm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nm.setText(a.name);
        final EditText ds = new EditText(this);
        ds.setHint("Descripción");
        ds.setTextColor(TEXT);
        ds.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ds.setMinLines(2);
        ds.setText(a.description);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(nm, new LinearLayout.LayoutParams(MATCH, WRAP));
        box.addView(ds, new LinearLayout.LayoutParams(MATCH, WRAP));
        final Meta m = new Meta();
        m.account[0] = a.account;
        m.vpn[0] = a.vpn;
        m.device[0] = a.device;
        m.rating[0] = a.rating;
        box.addView(buildMetaForm(m, false), new LinearLayout.LayoutParams(MATCH, WRAP));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        dlg().setTitle("Editar app")
                .setView(sv)
                .setPositiveButton("Guardar", (d, w) -> {
                    final String n = nm.getText().toString().trim();
                    final String t = ds.getText().toString().trim();
                    if (n.length() == 0) {
                        toast("El nombre no puede quedar vacío");
                        return;
                    }
                    final String token = prefs.getString("token", "");
                    showBusy("Guardando…");
                    io.execute(() -> {
                        try {
                            Gh.updateMeta(token, a.id, n, t, m.account[0], m.vpn[0], m.device[0], m.rating[0]);
                            ui.post(() -> {
                                hideBusy();
                                toast("Guardado");
                                refresh();
                            });
                        } catch (final Exception e) {
                            ui.post(() -> {
                                hideBusy();
                                showError(String.valueOf(e.getMessage()));
                            });
                        }
                    });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void confirmRemove(final AppEntry a) {
        dlg().setTitle("Quitar de la tienda")
                .setMessage("¿Quitar \"" + a.name + "\" del catálogo? El APK queda guardado en GitHub, solo deja de aparecer en la tienda.")
                .setPositiveButton("Quitar", (d, w) -> {
                    final String token = prefs.getString("token", "");
                    showBusy("Quitando…");
                    io.execute(() -> {
                        try {
                            Gh.remove(token, a.id);
                            ui.post(() -> {
                                hideBusy();
                                toast("Quitada");
                                refresh();
                            });
                        } catch (final Exception e) {
                            ui.post(() -> {
                                hideBusy();
                                showError(String.valueOf(e.getMessage()));
                            });
                        }
                    });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ------------------------------------------------------------------ diálogos auxiliares

    // ------------------------------------------------------------------ pantalla de detalle

    private void openDetail(AppEntry a, View from) {
        Object t = from.getTag();
        returnIdx = t instanceof Integer ? (Integer) t : 0;
        returnKey = t instanceof String ? (String) t : null;
        detailId = a.id;
        inDetail = true;
        detailRoot = buildDetail(a);
        setContentView(detailRoot);
        if (animOn()) {
            detailRoot.setAlpha(0f);
            detailRoot.setTranslationX(dp(32));
            detailRoot.animate().alpha(1f).translationX(0f).setDuration(240).start();
        }
        if (detailRing != null) detailRing.requestFocus();
    }

    private void closeDetail() {
        inDetail = false;
        detailRoot = null;
        detailId = null;
        setContentView(mainRoot);
        if (animOn()) {
            mainRoot.setAlpha(0f);
            mainRoot.animate().alpha(1f).setDuration(200).start();
        }
        if (loaded) {
            renderList();
            updateStatus();
        }
    }

    private void refreshDetail() {
        AppEntry a = findApp(detailId);
        if (a == null) {
            closeDetail();
            return;
        }
        if (downloading.contains(a.id)) return;
        detailRoot = buildDetail(a);
        setContentView(detailRoot);
        if (detailRing != null) detailRing.requestFocus();
    }

    private String ago(long ts) {
        long d = System.currentTimeMillis() - ts;
        if (d < 0) d = 0;
        long min = d / 60000;
        if (min < 1) return "ahora mismo";
        if (min < 60) return "hace " + min + " min";
        long h = min / 60;
        if (h < 24) return "hace " + h + (h == 1 ? " hora" : " horas");
        long days = h / 24;
        if (days < 30) return "hace " + days + (days == 1 ? " día" : " días");
        return new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(new java.util.Date(ts));
    }

    private View infoRow(String label, String value, boolean divider) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        if (divider) {
            View ln = new View(this);
            ln.setBackgroundColor(LINE);
            box.addView(ln, new LinearLayout.LayoutParams(MATCH, dp(1)));
        }
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(10), 0, dp(10));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(MUTED);
        l.setTextSize(fs(14));
        r.addView(l, new LinearLayout.LayoutParams(du(150), WRAP));
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(TEXT);
        v.setTextSize(fs(14));
        r.addView(v, new LinearLayout.LayoutParams(0, WRAP, 1f));
        box.addView(r, new LinearLayout.LayoutParams(MATCH, WRAP));
        return box;
    }

    private View buildDetail(final AppEntry a) {
        final PackageInfo pi = installed(a.id);
        final long inst = pi == null ? -1 : codeOf(pi);
        boolean outdated = pi != null && inst < a.versionCode;
        boolean hasUpdate = isUpdateBadge(a, pi, inst);
        boolean isNew = isNewApp(a, pi);
        final boolean tv = tvMode;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bgDrawable());
        root.setPadding(dp(tv ? 48 : 22), dp(tv ? 28 : 18), dp(tv ? 48 : 22), dp(tv ? 24 : 12));

        // barra superior
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = chip("Volver");
        back.setOnClickListener(v -> closeDetail());
        bar.addView(back);
        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        if (adminOn()) {
            TextView opts = chip("Opciones");
            opts.setOnClickListener(v -> appMenu(a));
            bar.addView(opts);
        }
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        // contenedores: TV = columna izquierda (ficha y botones) + derecha (texto); celular = una sola columna
        final LinearLayout left;
        final LinearLayout right;
        if (tv) {
            LinearLayout cols = new LinearLayout(this);
            cols.setOrientation(LinearLayout.HORIZONTAL);
            ScrollView lsv = new ScrollView(this);
            lsv.setVerticalScrollBarEnabled(false);
            left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setPadding(dp(4), dp(14), dp(8), dp(10));
            lsv.addView(left, new ViewGroup.LayoutParams(MATCH, WRAP));
            cols.addView(lsv, new LinearLayout.LayoutParams(du(400), MATCH));

            ScrollView rsv = new ScrollView(this);
            rsv.setVerticalScrollBarEnabled(false);
            rsv.setFocusable(true);
            rsv.setPadding(dp(20), dp(14), dp(20), dp(14));
            rsv.setBackground(stateBg(0x00000000, 0x00000000, 0x00000000, FOCUS_RING, 16));
            right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            rsv.addView(right, new ViewGroup.LayoutParams(MATCH, WRAP));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, MATCH, 1f);
            rlp.setMargins(dp(28), dp(10), 0, dp(6));
            cols.addView(rsv, rlp);
            root.addView(cols, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        } else {
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(2), dp(16), dp(2), dp(20));
            sv.addView(body, new ViewGroup.LayoutParams(MATCH, WRAP));
            root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            left = body;
            right = body;
        }

        // titulo: etiqueta, nombre, version y estado
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        if (isNew || hasUpdate) {
            TextView badge = new TextView(this);
            badge.setText(isNew ? "NUEVA" : "ACTUALIZACIÓN");
            badge.setTextSize(fs(11));
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setLetterSpacing(0.14f);
            badge.setPadding(dp(11), dp(4), dp(11), dp(4));
            badge.setTextColor(isNew ? 0xFF2B2310 : ON_ACCENT);
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(isNew ? GOLD : ACCENT_LIGHT);
            bb.setCornerRadius(dp(8));
            badge.setBackground(bb);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(WRAP, WRAP);
            bl.setMargins(0, 0, 0, dp(8));
            col.addView(badge, bl);
        }
        TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextColor(TEXT);
        name.setTextSize(fs(26));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);
        String sub = "v" + a.versionName;
        if (a.size > 0) sub += "  ·  " + String.format(java.util.Locale.US, "%.1f MB", a.size / 1048576.0);
        TextView subTv = new TextView(this);
        subTv.setText(sub);
        subTv.setTextColor(MUTED);
        subTv.setTextSize(fs(15));
        col.addView(subTv);
        TextView ins = new TextView(this);
        ins.setTextSize(fs(14));
        if (pi == null) {
            ins.setText("No instalada");
            ins.setTextColor(0xFF5F7B6D);
        } else {
            String iv2 = pi.versionName == null ? String.valueOf(inst) : pi.versionName;
            ins.setText("Instalada v" + iv2);
            ins.setTextColor(outdated ? MUTED : ACCENT_LIGHT);
        }
        col.addView(ins);

        if (tv) {
            int isz = du(128);
            left.addView(iconBox(a, pi), new LinearLayout.LayoutParams(isz, isz));
            LinearLayout.LayoutParams cl2 = new LinearLayout.LayoutParams(MATCH, WRAP);
            cl2.setMargins(0, dp(16), 0, 0);
            left.addView(col, cl2);
            View trw = traitsRow(a);
            if (trw != null) {
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(MATCH, WRAP);
                tl.setMargins(0, dp(14), 0, 0);
                left.addView(trw, tl);
            }
        } else {
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            int isz = du(92);
            head.addView(iconBox(a, pi), new LinearLayout.LayoutParams(isz, isz));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            clp.setMargins(dp(18), 0, 0, 0);
            head.addView(col, clp);
            left.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));
            View trw = traitsRow(a);
            if (trw != null) {
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(MATCH, WRAP);
                tl.setMargins(0, dp(14), 0, 0);
                left.addView(trw, tl);
            }
        }

        // boton principal (con aro de foco) + cancelar al lado mientras se descarga
        final TextView pill = new TextView(this);
        pill.setGravity(Gravity.CENTER);
        pill.setTextSize(fs(17));
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setPadding(dp(14), dp(15), dp(14), dp(15));
        applyPill(pill, a, inst);
        LinearLayout ring = new LinearLayout(this);
        ring.setPadding(dp(4), dp(4), dp(4), dp(4));
        ring.setFocusable(true);
        ring.setClickable(true);
        ring.setBackground(stateBg(0x00000000, 0x00000000, 0x00000000, ACCENT_LIGHT, 14));
        ring.addView(pill, new LinearLayout.LayoutParams(MATCH, WRAP));
        ring.setOnClickListener(v -> {
            if (downloading.contains(a.id)) return; // se cancela con el boton de al lado
            onCardClick(a, pill);
        });
        detailRing = ring;

        final LinearLayout cancel = dangerRing("Cancelar", v -> cancelDownload(a.id));
        cancel.setVisibility(downloading.contains(a.id) ? View.VISIBLE : View.GONE);
        detailCancel = cancel;

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(ring, new LinearLayout.LayoutParams(0, WRAP, 1f));
        LinearLayout.LayoutParams cnl = new LinearLayout.LayoutParams(WRAP, WRAP);
        cnl.setMargins(dp(8), 0, 0, 0);
        actions.addView(cancel, cnl);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(MATCH, WRAP);
        alp.setMargins(0, dp(tv ? 20 : 22), 0, 0);
        left.addView(actions, alp);

        // desinstalar: solo si la app esta instalada
        detailInstalled = pi != null;
        LinearLayout un = dangerRing("Desinstalar", v -> uninstallApp(a.id));
        un.setVisibility(pi != null && !downloading.contains(a.id) ? View.VISIBLE : View.GONE);
        detailUninstall = un;
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ulp.setMargins(0, dp(4), 0, 0);
        left.addView(un, ulp);

        View traitsCard = buildTraitsCard(a);
        boolean hasTraits = traitsCard != null;
        if (hasTraits) {
            LinearLayout.LayoutParams tcp = new LinearLayout.LayoutParams(MATCH, WRAP);
            tcp.setMargins(0, dp(tv ? 2 : 26), 0, 0);
            right.addView(traitsCard, tcp);
        }

        // acerca de
        TextView h1 = new TextView(this);
        h1.setText("Acerca de esta app");
        h1.setTextColor(TEXT);
        h1.setTextSize(fs(17));
        h1.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams h1p = new LinearLayout.LayoutParams(MATCH, WRAP);
        h1p.setMargins(0, dp(tv && !hasTraits ? 2 : 28), 0, dp(8));
        right.addView(h1, h1p);
        TextView desc = new TextView(this);
        desc.setText(a.description.length() > 0 ? a.description : "Sin descripción todavía.");
        desc.setTextColor(0xFFB9CFC3);
        desc.setTextSize(fs(15));
        desc.setLineSpacing(0f, 1.15f);
        right.addView(desc, new LinearLayout.LayoutParams(MATCH, WRAP));

        // informacion
        TextView h2 = new TextView(this);
        h2.setText("Información");
        h2.setTextColor(TEXT);
        h2.setTextSize(fs(17));
        h2.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams h2p = new LinearLayout.LayoutParams(MATCH, WRAP);
        h2p.setMargins(0, dp(28), 0, dp(8));
        right.addView(h2, h2p);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        card.setBackground(gshape(CARD_A, CARD_B, LINE, 16, 1));
        card.addView(infoRow("Versión disponible", "v" + a.versionName + " (código " + a.versionCode + ")", false));
        card.addView(infoRow("Instalada", pi == null ? "No instalada"
                : "v" + (pi.versionName == null ? String.valueOf(inst) : pi.versionName) + " (código " + inst + ")", true));
        if (a.size > 0) {
            card.addView(infoRow("Tamaño", String.format(java.util.Locale.US, "%.1f MB", a.size / 1048576.0), true));
        }
        if (a.updatedAt >= 1000000000000L) {
            card.addView(infoRow("Actualizada", ago(a.updatedAt), true));
        }
        card.addView(infoRow("Paquete", a.id, true));
        right.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
        return root;
    }

    // ------------------------------------------------------------------ filtros

    private boolean filtersActive() {
        return (fAcc | fVpn | fDev) != 0;
    }

    private String filterLabel() {
        int n = Integer.bitCount(fAcc) + Integer.bitCount(fVpn) + Integer.bitCount(fDev);
        return n > 0 ? "Filtros · " + n : "Filtros";
    }

    /** Dentro de un grupo alcanza con cumplir uno; entre grupos tienen que cumplirse todos. */
    private boolean matches(AppEntry a) {
        if (fAcc != 0) {
            boolean ok = (a.account == 1 && (fAcc & 1) != 0) || (a.account == 2 && (fAcc & 2) != 0);
            if (!ok) return false;
        }
        if (fVpn != 0) {
            boolean ok = (a.vpn == 1 && (fVpn & 1) != 0) || (a.vpn == 2 && (fVpn & 2) != 0);
            if (!ok) return false;
        }
        if (fDev != 0) {
            boolean ok = ((fDev & 1) != 0 && (a.device == 1 || a.device == 3))
                    || ((fDev & 2) != 0 && (a.device == 2 || a.device == 3));
            if (!ok) return false;
        }
        return true;
    }

    private List<AppEntry> visibleApps() {
        if (!filtersActive()) return apps;
        List<AppEntry> out = new ArrayList<>();
        for (AppEntry a : apps) if (matches(a)) out.add(a);
        return out;
    }

    private boolean filterOn(int group, int bit) {
        int mask = group == 0 ? fAcc : group == 1 ? fVpn : fDev;
        return (mask & bit) != 0;
    }

    private void styleToggle(TextView c, boolean on) {
        c.setTextColor(on ? ON_ACCENT : TEXT);
        if (on) c.setBackground(stateBg(ACCENT, ACCENT, 0xFF4CC393, FOCUS_RING, 12));
        else c.setBackground(stateBg(CARD_B, LINE, 0xFF244C3B, FOCUS_RING, 12));
    }

    private LinearLayout buildFilterPanel() {
        fChips.clear();
        fMeta.clear();
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(14), dp(8), dp(14), dp(10));
        p.setBackground(gshape(CARD_A, CARD_B, LINE, 14, 1));
        p.addView(filterRow("Cuenta", new String[]{"Sin cuenta", "Con cuenta"}, 0));
        p.addView(filterRow("VPN", new String[]{"Sin VPN", "Con VPN"}, 1));
        p.addView(filterRow("Dispositivo", new String[]{"Celular", "TV"}, 2));
        TextView clear = chip("Limpiar filtros");
        clear.setOnClickListener(v -> clearFilters());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(WRAP, WRAP);
        cl.setMargins(0, dp(8), 0, 0);
        p.addView(clear, cl);
        return p;
    }

    private View filterRow(String label, String[] opts, final int group) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(MUTED);
        l.setTextSize(fs(13));
        l.setSingleLine(true);
        row.addView(l, new LinearLayout.LayoutParams(du(82), WRAP));
        for (int i = 0; i < opts.length; i++) {
            final int bit = 1 << i;
            final TextView c = chip(opts[i]);
            c.setTextSize(fs(13));
            c.setPadding(dp(11), dp(7), dp(11), dp(7));
            fChips.add(c);
            fMeta.add(new int[]{group, bit});
            styleToggle(c, filterOn(group, bit));
            c.setOnClickListener(v -> toggleFilter(group, bit, c));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
            cp.setMargins(0, 0, dp(8), 0);
            row.addView(c, cp);
        }
        return row;
    }

    private void toggleFilters() {
        filtersOpen = !filtersOpen;
        filterPanel.setVisibility(filtersOpen ? View.VISIBLE : View.GONE);
    }

    private void toggleFilter(int group, int bit, TextView chip) {
        if (group == 0) fAcc ^= bit;
        else if (group == 1) fVpn ^= bit;
        else fDev ^= bit;
        styleToggle(chip, filterOn(group, bit));
        applyFilters();
    }

    private void clearFilters() {
        fAcc = 0;
        fVpn = 0;
        fDev = 0;
        for (int i = 0; i < fChips.size(); i++) styleToggle(fChips.get(i), false);
        applyFilters();
    }

    private void applyFilters() {
        filterBtn.setText(filterLabel());
        skipFocusOnce = true;
        animateNext = false;
        renderList();
        updateStatus();
    }

    // ------------------------------------------------------------------ datos de la app (formulario del admin)

    private void stylePick(TextView c, boolean on) {
        c.setTextColor(on ? ON_ACCENT : TEXT);
        c.setBackground(shape(on ? ACCENT : CARD_B, on ? ACCENT : LINE, 10, 1));
    }

    private void styleRate(TextView c, boolean on) {
        c.setTextColor(on ? 0xFF2B2310 : MUTED);
        c.setBackground(shape(on ? GOLD : CARD_B, on ? GOLD : LINE, 8, 1));
    }

    private View choiceRow(String title, final String[] opts, final int[] holder, final boolean allowNone) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(MUTED);
        t.setTextSize(fs(13));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tp.setMargins(0, dp(14), 0, dp(6));
        box.addView(t, tp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < opts.length; i++) {
            final int idx = i + 1;
            TextView c = new TextView(this);
            c.setText(opts[i]);
            c.setGravity(Gravity.CENTER);
            c.setTextSize(fs(13));
            c.setTypeface(Typeface.DEFAULT_BOLD);
            c.setSingleLine(true);
            c.setPadding(dp(4), dp(10), dp(4), dp(10));
            c.setClickable(true);
            chips.add(c);
            c.setOnClickListener(v -> {
                holder[0] = (holder[0] == idx && allowNone) ? 0 : idx;
                for (int k = 0; k < chips.size(); k++) stylePick(chips.get(k), holder[0] == k + 1);
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            cp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(c, cp);
        }
        for (int k = 0; k < chips.size(); k++) stylePick(chips.get(k), holder[0] == k + 1);
        box.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        return box;
    }

    private View ratingRow(final int[] holder) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText("Calificación (1 a 10)");
        t.setTextColor(MUTED);
        t.setTextSize(fs(13));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tp.setMargins(0, dp(14), 0, dp(6));
        box.addView(t, tp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final List<TextView> chips = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            final int n = i;
            TextView c = new TextView(this);
            c.setText(String.valueOf(n));
            c.setGravity(Gravity.CENTER);
            c.setTextSize(fs(13));
            c.setTypeface(Typeface.DEFAULT_BOLD);
            c.setSingleLine(true);
            c.setPadding(0, dp(10), 0, dp(10));
            c.setClickable(true);
            chips.add(c);
            c.setOnClickListener(v -> {
                holder[0] = holder[0] == n ? 0 : n;
                for (int k = 0; k < chips.size(); k++) styleRate(chips.get(k), k + 1 <= holder[0]);
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            cp.setMargins(dp(1), 0, dp(1), 0);
            row.addView(c, cp);
        }
        for (int k = 0; k < chips.size(); k++) styleRate(chips.get(k), k + 1 <= holder[0]);
        box.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        return box;
    }

    private LinearLayout buildMetaForm(Meta m, boolean withBadge) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.addView(choiceRow("Cuenta", new String[]{"Sin cuenta", "Necesita cuenta"}, m.account, true));
        f.addView(choiceRow("VPN", new String[]{"Sin VPN", "Necesita VPN"}, m.vpn, true));
        f.addView(choiceRow("Dispositivo", new String[]{"Celular", "TV", "Ambos"}, m.device, true));
        f.addView(ratingRow(m.rating));
        if (withBadge) {
            f.addView(choiceRow("Cómo se avisa en la tienda (dura 42 h)",
                    new String[]{"Nueva", "Actualización", "Sin aviso"}, m.badge, false));
        }
        return f;
    }

    // ------------------------------------------------------------------ caracteristicas en el detalle

    private TextView trait(String label, int kind) { // 1 = bueno, 2 = ojo, 0 = neutro
        TextView t = new TextView(this);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextSize(fs(12));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(8), dp(7), dp(8), dp(7));
        int fill;
        int stroke;
        int txt;
        if (kind == 1) {
            fill = 0x3340B07C;
            stroke = ACCENT;
            txt = ACCENT_LIGHT;
        } else if (kind == 2) {
            fill = 0x33D9C58B;
            stroke = GOLD;
            txt = GOLD;
        } else {
            fill = 0x22FFFFFF;
            stroke = 0x66A8C4B5;
            txt = TEXT;
        }
        t.setTextColor(txt);
        t.setBackground(shape(fill, stroke, 10, 1));
        return t;
    }

    /** Fila corta de etiquetas de color (cuenta, VPN, dispositivo) bajo el titulo. */
    private View traitsRow(AppEntry a) {
        List<TextView> chips = new ArrayList<>();
        if (a.account == 1) chips.add(trait("Sin cuenta", 1));
        else if (a.account == 2) chips.add(trait("Con cuenta", 2));
        if (a.vpn == 1) chips.add(trait("Sin VPN", 1));
        else if (a.vpn == 2) chips.add(trait("Con VPN", 2));
        if (a.device == 1) chips.add(trait("Celular", 0));
        else if (a.device == 2) chips.add(trait("TV", 0));
        else if (a.device == 3) chips.add(trait("Celular y TV", 0));
        if (chips.isEmpty()) return null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        boolean three = chips.size() == 3;
        for (int i = 0; i < chips.size(); i++) {
            LinearLayout.LayoutParams lp = three ? new LinearLayout.LayoutParams(0, WRAP, 1f)
                    : new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.setMargins(i == 0 ? 0 : dp(4), 0, i == chips.size() - 1 ? 0 : dp(4), 0);
            row.addView(chips.get(i), lp);
        }
        return row;
    }

    private View traitLine(String label, View valueView, boolean divider) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        if (divider) {
            View ln = new View(this);
            ln.setBackgroundColor(LINE);
            box.addView(ln, new LinearLayout.LayoutParams(MATCH, dp(1)));
        }
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(10), 0, dp(10));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(MUTED);
        l.setTextSize(fs(14));
        r.addView(l, new LinearLayout.LayoutParams(du(110), WRAP));
        r.addView(valueView, new LinearLayout.LayoutParams(0, WRAP, 1f));
        box.addView(r, new LinearLayout.LayoutParams(MATCH, WRAP));
        return box;
    }

    private TextView traitText(String text, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(fs(14));
        v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private View buildTraitsCard(AppEntry a) {
        if (a.account == 0 && a.vpn == 0 && a.device == 0 && a.rating == 0) return null;
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(this);
        h.setText("Características");
        h.setTextColor(TEXT);
        h.setTextSize(fs(17));
        h.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hp.setMargins(0, 0, 0, dp(8));
        wrap.addView(h, hp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        card.setBackground(gshape(CARD_A, CARD_B, LINE, 16, 1));
        boolean first = true;
        if (a.account != 0) {
            card.addView(traitLine("Cuenta", a.account == 1
                    ? traitText("No necesita cuenta", ACCENT_LIGHT)
                    : traitText("Necesita cuenta", GOLD), !first));
            first = false;
        }
        if (a.vpn != 0) {
            card.addView(traitLine("VPN", a.vpn == 1
                    ? traitText("No necesita VPN", ACCENT_LIGHT)
                    : traitText("Necesita VPN", GOLD), !first));
            first = false;
        }
        if (a.device != 0) {
            String d = a.device == 1 ? "Solo celular" : a.device == 2 ? "Solo TV" : "Celular y TV";
            card.addView(traitLine("Dispositivo", traitText(d, TEXT), !first));
            first = false;
        }
        if (a.rating > 0) {
            LinearLayout rv = new LinearLayout(this);
            rv.setOrientation(LinearLayout.HORIZONTAL);
            rv.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < 10; i++) {
                View pip = new View(this);
                boolean on = i < a.rating;
                pip.setBackground(shape(on ? GOLD : LINE, on ? GOLD : LINE, 3, 0));
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(9), dp(12));
                pl.setMargins(0, 0, dp(3), 0);
                rv.addView(pip, pl);
            }
            TextView num = traitText("  " + a.rating + "/10", GOLD);
            rv.addView(num);
            card.addView(traitLine("Calificación", rv, !first));
        }
        wrap.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
        return wrap;
    }

    /** Boton con aro de foco en tono coral suave, para acciones como cancelar o desinstalar. */
    private LinearLayout dangerRing(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(fs(15));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFFF0B1A8);
        t.setPadding(dp(18), dp(15), dp(18), dp(15));
        t.setBackground(shape(0x1FE58F84, 0x66E58F84, 10, 1));
        LinearLayout ring = new LinearLayout(this);
        ring.setPadding(dp(4), dp(4), dp(4), dp(4));
        ring.setFocusable(true);
        ring.setClickable(true);
        ring.setBackground(stateBg(0x00000000, 0x00000000, 0x00000000, FOCUS_RING, 14));
        ring.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));
        ring.setOnClickListener(l);
        return ring;
    }

    private void cancelDownload(String id) {
        cancelled.add(id);
        toast("Cancelando descarga…");
    }

    private void uninstallApp(String pkg) {
        try {
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
        } catch (Exception e) {
            toast("No se pudo abrir el desinstalador de este equipo");
        }
    }

    /** Muestra u oculta Cancelar / Desinstalar en el detalle segun haya una descarga en curso. */
    private void setDetailDownloading(String id, boolean on) {
        if (!inDetail || detailId == null || !detailId.equals(id)) return;
        if (detailCancel != null) detailCancel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (detailUninstall != null) {
            detailUninstall.setVisibility(!on && detailInstalled ? View.VISIBLE : View.GONE);
        }
    }

    private void askMode(boolean cancelable) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(10), dp(22), dp(6));
        final AlertDialog[] ref = new AlertDialog[1];
        View tvC = choice("TV", "Android TV, Google TV o TV Box. Se maneja con el control remoto.");
        View phC = choice("Celular", "Se maneja con el dedo. Acá vive el panel de admin.");
        tvC.setOnClickListener(v -> {
            ref[0].dismiss();
            setMode("tv");
        });
        phC.setOnClickListener(v -> {
            ref[0].dismiss();
            setMode("phone");
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.setMargins(0, 0, 0, dp(12));
        box.addView(tvC, lp);
        box.addView(phC, new LinearLayout.LayoutParams(MATCH, WRAP));
        ref[0] = dlg().setTitle("¿Qué es este dispositivo?").setView(box).setCancelable(cancelable).create();
        ref[0].show();
    }

    private View choice(String title, String sub) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setFocusable(true);
        c.setClickable(true);
        c.setBackground(stateBg(CARD_B, LINE, CARD_FOCUS, ACCENT_LIGHT, 14));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(22);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(t);
        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextColor(MUTED);
        st.setTextSize(14);
        c.addView(st);
        return c;
    }

    private void setMode(String m) {
        prefs.edit().putString("mode", m).remove("anim").apply();
        tvMode = "tv".equals(m);
        animateNext = true;
        buildUi();
        if (loaded) {
            renderList();
            updateStatus();
        }
    }

    private void showBusy(String msg) {
        hideBusy();
        busy = dlg().setTitle("Un momento").setMessage(msg).setCancelable(false).create();
        busy.show();
    }

    private void hideBusy() {
        if (busy != null) {
            try {
                busy.dismiss();
            } catch (Exception ignored) {
            }
            busy = null;
        }
    }

    private void say(final String s) {
        ui.post(() -> {
            if (busy != null) busy.setMessage(s);
        });
    }

    private void showError(String msg) {
        dlg().setTitle("Algo falló").setMessage(msg).setPositiveButton("OK", null).show();
    }
}
