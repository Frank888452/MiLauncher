package com.milauncher.tv;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ServiceInfo;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mi Launcher v4 (estilo Google TV, liviano)
 * - Pestañas arriba (Inicio + categorías), fila "Recientes", tarjetas banner 16:9.
 * - Cada tarjeta es UNA sola vista dibujada a mano: borde blanco al enfocar, nombre solo en la enfocada.
 * - Color suave de cada tarjeta y tinte del fondo tomados del color del ícono (sin imágenes extra).
 * - Apps ocultas, ayuda de uso y más fondos.
 */
public class MainActivity extends Activity {

    private static final String PREFS = "launcher";
    private static final String KEY_CATS = "cats";      // líneas "id|nombre"
    private static final String KEY_ASSIGN = "assign";  // líneas "paquete|id"
    private static final String KEY_ORDER = "order";    // líneas "paquete"
    private static final String KEY_RECENT = "recent";  // líneas "paquete" (más reciente primero)
    private static final String KEY_HIDDEN = "hidden"; // líneas "paquete"
    private static final String KEY_TIP = "tip_seen";  // ya vio la ayuda de uso
    private static final String KEY_AUTO_ON = "auto_on";           // cierre automático activado
    private static final String KEY_AUTO_PKGS = "auto_pkgs";       // apps elegidas para cerrarse solas
    private static final String KEY_AUTO_SEC = "auto_sec";         // segundos de espera
    private static final String KEY_AUTO_PENDING = "auto_pending"; // apps elegidas que se abrieron y faltan cerrar
    private static final String KEY_AUTO_CUSTOM = "auto_custom";     // líneas "paquete|segundos" (tiempo propio)
    private static final String KEY_AUTO_HELP = "auto_help";       // elegidos que son procesos auxiliares (sin ícono en el launcher)
    private static final int[] AUTO_SECS = {1, 3, 7, 15, 30, 60};            // tiempo por defecto
    private static final int[] CUSTOM_SECS = {1, 5, 15, 30, 60, 120};         // tiempo personalizado
    // Auxiliares del sistema que se pueden elegir a mano (no críticos): WebView, servicios extra, calendario y aprovisionamiento.
    private static final List<String> SAFE_HELPERS = Arrays.asList(
            "com.android.webview", "com.google.android.webview", "android.ext.services",
            "com.google.android.ext.services", "com.android.providers.calendar",
            "com.android.managedprovisioning", "com.android.providers.media",
            "com.android.packageinstaller", "com.android.keychain");
    private static final String KEY_LABELS = "labels";  // líneas "paquete|fecha|nombre"
    private static final String KEY_LABELS_LOC = "labels_loc"; // idioma con el que se guardaron
    private static final String KEY_BG = "bg";          // "p0".."p7"
    private static final String KEY_SIZE = "size";      // 0 chico, 1 mediano, 2 grande
    private static final String KEY_DYN = "dyn";        // fondo que se tiñe con la app enfocada

    private static final int MAX_RECENT = 5;
    private static final int TEXT_PRIMARY = 0xFFFFFFFF;
    private static final int TEXT_SECONDARY = 0xB3FFFFFF;
    private static final int TEXT_DARK = 0xFF1B1A2E;

    private static final String[] BG_NAMES = {
            "Azul noche", "Violeta", "Verde bosque", "Rojo vino", "Gris carbón",
            "Atardecer", "Océano", "Negro (el más liviano)",
            "Aurora", "Medianoche", "Esmeralda", "Rosa neón", "Cobre",
            "Cielo nocturno", "Grafito azulado", "Vino y azul"};
    private static final int[][] BG_COLORS = {
            {0xFF0B1220, 0xFF1C2744},
            {0xFF160B24, 0xFF3A1F5C},
            {0xFF08140F, 0xFF173B2A},
            {0xFF1A0A0D, 0xFF4A1620},
            {0xFF121212, 0xFF2A2A2E},
            {0xFF1B1030, 0xFF5A2A4A},
            {0xFF04121C, 0xFF0E4A5C},
            {0xFF000000, 0xFF000000},
            {0xFF05181C, 0xFF3A2A6B},
            {0xFF02040A, 0xFF101A33},
            {0xFF04140E, 0xFF0F5A45},
            {0xFF1A0714, 0xFF6A1F5C},
            {0xFF1A0F08, 0xFF5C3418},
            {0xFF0A1330, 0xFF1F5A8C},
            {0xFF0E1116, 0xFF283244},
            {0xFF14091F, 0xFF1D3A6B}};
    private static final String[] PRESET_NAMES = {
            "Streaming", "Juegos", "Música", "Herramientas", "Favoritas", "Otros"};
    private static final String[] SIZE_NAMES = {"Chico", "Mediano", "Grande"};
    private static final int[] TILE_DP = {128, 160, 192}; // ancho; el alto sale en 16:9

    private interface StringCb { void on(String s); }
    private interface CatCb { void on(Cat c); }

    private static class Entry {
        String pkg;
        String label;
        ComponentName cn;
    }

    private static class Cat {
        String id;
        String name;
        Cat(String id, String name) { this.id = id; this.name = name; }
    }

    private SharedPreferences prefs;
    private LinearLayout root;
    private FrameLayout screenRoot;
    private Panel currentPanel;
    private LinearLayout tabsRow;
    private LinearLayout rowsContainer;
    private ScrollView vscroll;
    private FocusTextView wifiBtn;

    private final List<Cat> cats = new ArrayList<>();
    private final Map<String, String> assign = new HashMap<>();
    private List<String> order = new ArrayList<>();
    private List<String> recent = new ArrayList<>();
    private List<String> hidden = new ArrayList<>();
    private final Map<String, String> labelCache = new HashMap<>();
    private final Map<String, String[]> labelStore = new HashMap<>(); // paquete -> {fecha, nombre}
    private boolean labelsDirty = false;

    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final Map<String, Integer> tintCache = new HashMap<>();
    private final List<TileView> allTiles = new ArrayList<>();
    private final Map<String, View> tabViews = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "iconos"));
    private int heavyInBatch = 0; // solo se toca desde el hilo de carga
    private final AtomicInteger pendingIcons = new AtomicInteger();
    private final AtomicBoolean heavyLoad = new AtomicBoolean();

    // Pinturas compartidas por todas las tarjetas.
    private final Paint tileFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tileRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tileText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final PorterDuffColorFilter dimFilter =
            new PorterDuffColorFilter(0x99000000, PorterDuff.Mode.SRC_ATOP);

    // Pinturas de los paneles de Ajustes.
    private final TextPaint pOptTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pOptVal = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pOptHead = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pOptState = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pOptSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<OptionRow> panelRows = new ArrayList<>();
    private boolean tilesDimmed = false;

    private int sizeIdx = 1;
    private boolean dynBg = true;
    private int iconPx, tileW, tileH, labelH, cornerPx, ringPx, circleD, circleW, ringGap, circleTop;

    private Drawable.ConstantState pillState;
    private Drawable.ConstantState tabState;
    private GradientDrawable bgGradient;
    private int[] curBg;
    private ValueAnimator bgAnim;
    private int bgIdx = 0;
    private int lastTint = 0;

    private String currentTabId = "";
    private String signature = "";
    private String pendingFocus = null;
    private String pendingTab = null;
    private View firstCardRef = null;

    private ConnectivityManager cm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Runnable> autoTimers = new ArrayList<>(); // un aviso programado por cada tiempo distinto
    private String imeCache; // paquete del teclado activo (se lee al abrir la lista o al cerrar)

    // ---------- Ciclo de vida ----------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        loadLabelStore();
        pillState = selectorBackground(40).getConstantState();
        tabState = tabSelector().getConstantState();
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        tileText.setColor(TEXT_DARK);
        tileText.setTextAlign(Paint.Align.CENTER);
        tileText.setTypeface(medium);
        tileRing.setStyle(Paint.Style.STROKE);
        tileRing.setColor(Color.WHITE);
        initPanelPaints(medium);
        applyMetrics();
        View main = buildRoot();
        screenRoot = new FrameLayout(this);
        screenRoot.addView(main, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(screenRoot);
        applyBackground();
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild(false);
        scheduleAutoClose();
        if (!prefs.getBoolean(KEY_TIP, false)) {
            prefs.edit().putBoolean(KEY_TIP, true).apply();
            root.post(() -> showHelp());
        }
    }

    @Override
    protected void onPause() {
        if (currentPanel != null) currentPanel.dismiss();
        cancelAutoTimers();
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (currentPanel != null) currentPanel.dismiss();
        // Al apretar Home: volver a "Inicio", arriba y con foco en la primera app.
        if (currentTabId.length() > 0) {
            currentTabId = "";
            rebuild(true);
        } else if (firstCardRef != null) {
            firstCardRef.requestFocus();
        }
        vscroll.scrollTo(0, 0);
    }

    @Override
    public void onBackPressed() {
        // Atrás cierra el panel abierto; un launcher en sí no se cierra con Atrás.
        if (currentPanel != null) currentPanel.dismiss();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (currentPanel == null) showSettingsMenu();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    // ---------- Medidas ----------

    private void applyMetrics() {
        sizeIdx = Math.max(0, Math.min(2, prefs.getInt(KEY_SIZE, 1)));
        dynBg = prefs.getBoolean(KEY_DYN, true);
        tileW = dp(TILE_DP[sizeIdx]);
        tileH = tileW * 9 / 16;
        circleD = (int) (tileH * 1.1f);
        circleW = circleD + dp(24);
        iconPx = (int) (circleD * 0.62f);
        labelH = dp(32);
        cornerPx = dp(12);
        ringPx = Math.max(2, dp(2));
        ringGap = dp(3);
        circleTop = ringGap + ringPx;
        tileRing.setStrokeWidth(ringPx);
        tileText.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
    }

    // ---------- Interfaz base ----------

    private View buildRoot() {
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(56), dp(24), dp(56), dp(16));

        // Barra superior: pestañas a la izquierda; Wi-Fi, Ajustes y reloj a la derecha.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView tabsScroll = new HorizontalScrollView(this);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tabsScroll.addView(tabsRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Burbuja de las categorías: todas juntas; si no entran, se desplazan por dentro.
        LinearLayout tabsBubble = new LinearLayout(this);
        tabsBubble.setOrientation(LinearLayout.HORIZONTAL);
        tabsBubble.setBackground(bubbleBackground());
        tabsBubble.setPadding(dp(6), dp(5), dp(6), dp(5));
        tabsBubble.addView(tabsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout tabsHolder = new FrameLayout(this);
        tabsHolder.addView(tabsBubble, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START));
        top.addView(tabsHolder, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Burbuja de Wi-Fi y Ajustes, juntos.
        LinearLayout rightBubble = new LinearLayout(this);
        rightBubble.setOrientation(LinearLayout.HORIZONTAL);
        rightBubble.setGravity(Gravity.CENTER_VERTICAL);
        rightBubble.setBackground(bubbleBackground());
        rightBubble.setPadding(dp(5), dp(5), dp(5), dp(5));

        wifiBtn = new FocusTextView(this);
        wifiBtn.tabStyle = true;
        wifiBtn.idleColor = TEXT_PRIMARY;
        wifiBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_connections, 0, 0, 0);
        mutateIcon(wifiBtn);
        wifiBtn.setGravity(Gravity.CENTER);
        wifiBtn.setPadding(dp(8), 0, dp(8), 0);
        wifiBtn.setBackground(tabState.newDrawable());
        wifiBtn.setOnClickListener(v -> showConnections());
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        wlp.rightMargin = dp(4);
        rightBubble.addView(wifiBtn, wlp);

        FocusTextView settings = new FocusTextView(this);
        settings.tabStyle = true;
        settings.idleColor = TEXT_PRIMARY;
        settings.setText("Ajustes");
        settings.setTextSize(14);
        settings.setTypeface(medium);
        settings.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_gear, 0, 0, 0);
        mutateIcon(settings);
        settings.setCompoundDrawablePadding(dp(8));
        settings.setGravity(Gravity.CENTER_VERTICAL);
        settings.setPadding(dp(14), 0, dp(18), 0);
        settings.setBackground(tabState.newDrawable());
        settings.setOnClickListener(v -> showSettingsMenu());
        rightBubble.addView(settings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));

        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rblp.leftMargin = dp(32);
        rblp.rightMargin = dp(16);
        top.addView(rightBubble, rblp);

        TextClock time = new TextClock(this);
        time.setFormat24Hour("HH:mm");
        time.setFormat12Hour("HH:mm");
        time.setTextColor(TEXT_PRIMARY);
        time.setTextSize(20);
        time.setTypeface(medium);
        top.addView(time);

        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Zona de filas (scroll vertical solo si hay muchas).
        vscroll = new ScrollView(this);
        vscroll.setVerticalScrollBarEnabled(false);
        vscroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        vscroll.setClipToPadding(false);
        vscroll.setPadding(0, dp(20), 0, dp(12));
        rowsContainer = new LinearLayout(this);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        vscroll.addView(rowsContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(vscroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return root;
    }

    // ---------- Pestañas ----------

    private void buildTabs() {
        tabsRow.removeAllViews();
        tabViews.clear();
        addTab("Inicio", "");
        for (Cat c : cats) addTab(c.name, c.id);
    }

    private void addTab(String label, final String id) {
        boolean active = id.equals(currentTabId);
        FocusTextView t = new FocusTextView(this);
        t.setText(label);
        t.setTextSize(16);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.tabStyle = true;
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(260));
        t.setTextColor(active ? TEXT_PRIMARY : TEXT_SECONDARY);
        t.setPadding(dp(20), 0, dp(20), 0);
        t.setMinHeight(dp(40));
        t.setGravity(Gravity.CENTER);
        t.setBackground(tabState.newDrawable());
        t.setSelected(active);
        t.setTag("tab:" + id);
        t.setOnClickListener(v -> {
            if (!id.equals(currentTabId)) {
                currentTabId = id;
                pendingTab = id;
                rebuild(true);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        tabsRow.addView(t, lp);
        tabViews.put(id, t);
    }

    // ---------- Construcción de filas ----------

    private void rebuild(boolean force) {
        loadState();
        Map<String, Entry> inst = queryInstalled();
        List<Entry> ordered = orderedEntries(inst);
        Set<String> hid = new HashSet<>(hidden);
        List<Entry> all = new ArrayList<>();
        for (Entry e : ordered) if (!hid.contains(e.pkg)) all.add(e);
        List<Entry> recents = new ArrayList<>();
        for (String p : recent) if (inst.containsKey(p) && !hid.contains(p)) recents.add(inst.get(p));

        boolean tabOk = currentTabId.length() == 0;
        for (Cat c : cats) if (c.id.equals(currentTabId)) tabOk = true;
        if (!tabOk) currentTabId = "";

        String sig = join(order) + "#" + prefs.getString(KEY_CATS, "") + "#"
                + prefs.getString(KEY_ASSIGN, "") + "#" + prefs.getInt(KEY_SIZE, 1)
                + "#" + join(recent) + "#" + currentTabId + "#" + join(hidden);
        if (!force && sig.equals(signature) && rowsContainer.getChildCount() > 0) return;
        signature = sig;

        int oldIconPx = iconPx;
        applyMetrics();
        if (iconPx != oldIconPx) {
            iconCache.clear();
            loading.clear();
        }

        // Recordar dónde estaba el foco.
        String keepFocus = pendingFocus;
        String keepTab = pendingTab;
        pendingFocus = null;
        pendingTab = null;
        View f = getCurrentFocus();
        if (keepFocus == null && keepTab == null && f != null) {
            if (f instanceof TileView && !((TileView) f).recent) {
                keepFocus = ((TileView) f).pkg;
            } else if (f.getTag() instanceof String && ((String) f.getTag()).startsWith("tab:")) {
                keepTab = ((String) f.getTag()).substring(4);
            }
        }

        buildTabs();
        rowsContainer.removeAllViews();
        allTiles.clear();
        firstCardRef = null;
        tilesDimmed = false;

        boolean home = currentTabId.length() == 0;
        Set<String> catIds = new HashSet<>();
        for (Cat c : cats) catIds.add(c.id);

        if (home && !recents.isEmpty()) addSection("Recientes", recents, true);
        for (Cat c : cats) {
            if (!home && !c.id.equals(currentTabId)) continue;
            List<Entry> items = new ArrayList<>();
            for (Entry e : all) if (c.id.equals(assign.get(e.pkg))) items.add(e);
            addSection(c.name, items, false);
        }
        if (home) {
            List<Entry> rest = new ArrayList<>();
            for (Entry e : all) {
                String id = assign.get(e.pkg);
                if (id == null || !catIds.contains(id)) rest.add(e);
            }
            if (!rest.isEmpty() || cats.isEmpty()) addSection("Apps", rest, false);
        }

        View target = null;
        if (keepTab != null) target = tabViews.get(keepTab);
        if (target == null && keepFocus != null) {
            for (TileView t : allTiles) {
                if (!t.recent && t.pkg.equals(keepFocus)) {
                    target = t;
                    break;
                }
            }
        }
        if (target == null) target = firstCardRef;
        if (target == null) target = tabViews.get(currentTabId);
        if (target != null) target.requestFocus();
    }

    private void addSection(String title, List<Entry> items, boolean isRecent) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT_SECONDARY);
        t.setTextSize(15);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(isRecent ? dp(8) : dp(20), dp(4), 0, dp(2));
        section.addView(t);

        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Vacía. Mantené OK sobre una app y elegí «Mover a otra categoría».");
            empty.setTextColor(TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(dp(8), dp(6), 0, dp(16));
            section.addView(empty);
        } else {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hs.setClipToPadding(false);
            hs.setPadding(dp(8), dp(6), dp(8), dp(6));
            RowLayout row = new RowLayout(this);
            for (int i = 0; i < items.size(); i++) {
                TileView tile = makeTile(items.get(i), items, i, isRecent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = isRecent ? dp(14) : dp(2);
                row.addView(tile, lp);
            }
            hs.addView(row, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            section.addView(hs, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        rowsContainer.addView(section, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TileView makeTile(final Entry e, final List<Entry> rowItems, final int index, boolean isRecent) {
        TileView v = new TileView(e, isRecent);
        allTiles.add(v);
        if (firstCardRef == null) firstCardRef = v;
        if (v.icon == null && loading.add(e.pkg)) loadIconAsync(e);
        final boolean rec = isRecent;
        v.setOnClickListener(x -> launch(e));
        v.setOnLongClickListener(x -> {
            if (rec) showRecentMenu(e);
            else showAppMenu(e, rowItems, index);
            return true;
        });
        return v;
    }

    /** Una tarjeta = una sola vista dibujada a mano: círculo (apps) o banner 16:9 (recientes). */
    private class TileView extends View {
        final String pkg;
        final String shownLabel;
        final float labelW;
        final boolean recent;
        Bitmap icon;
        int tint;
        private final RectF rect = new RectF();
        private final Rect dst = new Rect();

        TileView(Entry e, boolean isRecent) {
            super(MainActivity.this);
            pkg = e.pkg;
            recent = isRecent;
            icon = iconCache.get(e.pkg);
            Integer t = tintCache.get(e.pkg);
            tint = t != null ? t : 0;
            int maxW = (recent ? tileW : circleW) - dp(30);
            shownLabel = TextUtils.ellipsize(e.label, tileText, maxW, TextUtils.TruncateAt.END).toString();
            labelW = tileText.measureText(shownLabel);
            setFocusable(true);
            setClickable(true);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            if (recent) setMeasuredDimension(tileW, tileH + labelH);
            else setMeasuredDimension(circleW, circleTop + circleD + labelH);
        }

        private void drawIcon(Canvas c, float cx, float cy, int size, boolean dim) {
            if (icon == null) return;
            iconPaint.setAlpha(255);
            iconPaint.setColorFilter(dim ? dimFilter : null);
            int l = (int) (cx - size / 2f);
            int t = (int) (cy - size / 2f);
            dst.set(l, t, l + size, t + size);
            c.drawBitmap(icon, null, dst, iconPaint);
            iconPaint.setColorFilter(null);
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean f = isFocused();
            boolean dim = tilesDimmed && !f;
            // Color sólido tomado del contorno del ícono. Las apagadas se oscurecen, sin transparencia.
            int base = tint != 0 ? (0xFF000000 | tint) : 0xFF3B4663;
            tileFill.setColor(dim ? blend(base, 0xFF000000, 0.6f) : base);
            int w = getWidth();
            float pillTop;
            if (recent) {
                rect.set(0, 0, tileW, tileH);
                c.drawRoundRect(rect, cornerPx, cornerPx, tileFill);
                if (f) {
                    tileRing.setColor(isLight(base) ? TEXT_DARK : Color.WHITE);
                    float h = ringPx / 2f;
                    rect.set(h, h, tileW - h, tileH - h);
                    c.drawRoundRect(rect, cornerPx, cornerPx, tileRing);
                }
                drawIcon(c, w / 2f, tileH / 2f, (int) (iconPx * 0.86f), dim);
                pillTop = tileH + dp(6);
            } else {
                float r = circleD / 2f;
                float cx = w / 2f;
                float cy = circleTop + r;
                c.drawCircle(cx, cy, r, tileFill);
                if (f) {
                    // Aro blanco por fuera del círculo, con un espacio, como en Google TV.
                    tileRing.setColor(Color.WHITE);
                    c.drawCircle(cx, cy, r + ringGap + ringPx / 2f, tileRing);
                }
                drawIcon(c, cx, cy, iconPx, dim);
                pillTop = circleTop + circleD + ringGap + ringPx + dp(4);
            }
            if (f) {
                // Nombre de la app seleccionada, en una píldora redondeada.
                float pw = Math.min(w - dp(4), labelW + dp(22));
                float ph = dp(22);
                float left = (w - pw) / 2f;
                tileFill.setColor(0xFFF1EFF9);
                rect.set(left, pillTop, left + pw, pillTop + ph);
                c.drawRoundRect(rect, ph / 2f, ph / 2f, tileFill);
                c.drawText(shownLabel, w / 2f,
                        pillTop + ph / 2f - (tileText.descent() + tileText.ascent()) / 2f, tileText);
            }
        }

        @Override
        protected void onFocusChanged(boolean gain, int direction, Rect previouslyFocusedRect) {
            super.onFocusChanged(gain, direction, previouslyFocusedRect);
            if (gain) {
                setTilesDimmed(true);
                tintBackground(tint);
            }
            invalidate();
        }
    }

    /**
     * Fila horizontal que NO deja que el foco se escape a otra fila al llegar al borde:
     * izquierda/derecha solo se mueven dentro de la propia fila.
     */
    private class RowLayout extends LinearLayout {
        RowLayout(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
        }

        @Override
        public View focusSearch(View focused, int direction) {
            if (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) {
                int i = indexOfChild(focused);
                if (i >= 0) {
                    int j = direction == View.FOCUS_RIGHT ? i + 1 : i - 1;
                    return (j >= 0 && j < getChildCount()) ? getChildAt(j) : focused;
                }
            }
            return super.focusSearch(focused, direction);
        }
    }

    /** Botón/pestaña de texto enfocable. En modo pestaña, enfocada = píldora blanca con letra oscura. */
    private class FocusTextView extends TextView {
        boolean tabStyle;
        int idleColor = TEXT_SECONDARY;

        FocusTextView(Context c) {
            super(c);
            setFocusable(true);
            setClickable(true);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (tabStyle) {
                int color = isFocused() ? TEXT_DARK : (isSelected() ? TEXT_PRIMARY : idleColor);
                setTextColor(color);
                Drawable[] cd = getCompoundDrawables();
                if (cd[0] != null) cd[0].setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
        }

        @Override
        protected void onFocusChanged(boolean gain, int direction, Rect previouslyFocusedRect) {
            super.onFocusChanged(gain, direction, previouslyFocusedRect);
            if (gain) {
                setTilesDimmed(false);
                tintBackground(0);
            }
        }
    }

    /** Cuando hay una app enfocada, las demás se apagan; al salir de las filas vuelven a la normalidad. */
    private void setTilesDimmed(boolean v) {
        if (v == tilesDimmed) return;
        tilesDimmed = v;
        for (TileView t : allTiles) t.invalidate();
    }

    // ---------- Íconos y color ----------

    private void loadIconAsync(final Entry e) {
        final int size = iconPx;
        pendingIcons.incrementAndGet();
        io.execute(() -> {
            try {
                final Bitmap b = loadIconBitmap(e, size);
                final int tint = edgeColor(b);
                runOnUiThread(() -> {
                    if (size != iconPx) return; // cambió el tamaño mientras cargaba
                    iconCache.put(e.pkg, b);
                    tintCache.put(e.pkg, tint);
                    for (OptionRow r : panelRows) {
                        if (e.pkg.equals(r.o.pkg)) {
                            r.icon = b;
                            r.invalidate();
                        }
                    }
                    for (TileView t : allTiles) {
                        if (t.pkg.equals(e.pkg)) {
                            t.icon = b;
                            t.tint = tint;
                            t.invalidate();
                            if (t.isFocused()) {
                                lastTint = -1;
                                tintBackground(tint);
                            }
                        }
                    }
                });
            } catch (Throwable ignored) {
                // Si un ícono falla, la tarjeta queda sin ícono pero con nombre.
            } finally {
                // Al terminar una tanda que tuvo que leer apps del sistema, soltar esos recursos ya.
                if (pendingIcons.decrementAndGet() == 0 && heavyLoad.getAndSet(false)) releaseSystemResources();
            }
        });
    }

    /**
     * Devuelve el ícono al tamaño exacto. Primero mira la carpeta de caché (un archivito por app);
     * si no está, lo pide al sistema en baja resolución y lo guarda como maestro para la próxima.
     */
    private Bitmap loadIconBitmap(Entry e, int size) {
        PackageManager pm = getPackageManager();
        long stamp = 0;
        try {
            stamp = pm.getPackageInfo(e.pkg, 0).lastUpdateTime; // si la app se actualiza, se regenera
        } catch (Exception ignored) {
        }
        // Un solo archivo "maestro" por app, al tamaño más grande. Cambiar el tamaño de las tarjetas
        // solo lo reescala: no vuelve a abrir ninguna app del sistema.
        int master = Math.max(size, masterPx());
        File dir = new File(getCacheDir(), "icons");
        File f = new File(dir, e.pkg + "__m" + master + "__" + stamp + ".png");
        Bitmap m = null;
        if (f.exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            m = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        }
        if (m == null) {
            Drawable d = lowResIcon(pm, e.cn, master);
            m = Bitmap.createBitmap(master, master, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(m);
            d.setBounds(0, 0, master, master);
            d.draw(cv);
            saveIcon(dir, f, e.pkg, m);
            heavyLoad.set(true);
            // Nunca más de ~8 apps abiertas a la vez: se suelta lo leído antes de seguir.
            if (++heavyInBatch >= 8) {
                heavyInBatch = 0;
                releaseSystemResources();
            }
        }
        if (m.getWidth() == size) return m;
        Bitmap out = Bitmap.createScaledBitmap(m, size, size, true);
        if (out != m) m.recycle();
        return out;
    }

    /** Libera los recursos de las apps que se abrieron para sacar íconos (se llama desde el hilo de carga). */
    private void releaseSystemResources() {
        System.gc();
        System.runFinalization();
    }

    /** Tamaño del ícono de la opción "Grande": es el tamaño del archivo maestro. */
    private int masterPx() {
        int w = dp(TILE_DP[2]);
        int h = w * 9 / 16;
        int d = (int) (h * 1.1f);
        return (int) (d * 0.62f);
    }

    /** Pide el ícono con una densidad parecida al tamaño que necesitamos, y no la más grande. */
    private Drawable lowResIcon(PackageManager pm, ComponentName cn, int sizePx) {
        try {
            ActivityInfo ai = pm.getActivityInfo(cn, 0);
            int res = ai.icon != 0 ? ai.icon : ai.applicationInfo.icon;
            if (res != 0) {
                Resources r = pm.getResourcesForApplication(ai.applicationInfo);
                int dpi = Math.max(120, Math.min(640, Math.round(sizePx * 160f / 48f)));
                Drawable d = r.getDrawableForDensity(res, dpi, null);
                if (d != null) return d;
            }
        } catch (Throwable ignored) {
        }
        try {
            return pm.getActivityIcon(cn);
        } catch (Throwable t) {
            return pm.getDefaultActivityIcon();
        }
    }

    private void saveIcon(File dir, File f, String pkg, Bitmap b) {
        try {
            if (!dir.exists()) dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) {
                for (File o : old) if (o.getName().startsWith(pkg + "__")) o.delete();
            }
            FileOutputStream out = new FileOutputStream(f);
            try {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // Si no se puede guardar, se sigue funcionando sin caché en disco.
        }
    }

    /** Color promedio del ícono (ignora lo transparente), suavizado hacia un azul oscuro. */
    private int averageColor(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 8, 8, true);
        int[] px = new int[64];
        s.getPixels(px, 0, 8, 0, 0, 8, 8);
        if (s != b) s.recycle();
        long r = 0, g = 0, bl = 0;
        int n = 0;
        for (int p : px) {
            if ((p >>> 24) < 160) continue;
            r += (p >> 16) & 255;
            g += (p >> 8) & 255;
            bl += p & 255;
            n++;
        }
        if (n == 0) return 0;
        int avg = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (bl / n);
        return avg;
    }

    private boolean isLight(int c) {
        float lum = 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255);
        return lum > 190f;
    }

    /**
     * Color del contorno del ícono: desde cada borde se entra hasta el primer píxel opaco
     * y se toma el color más frecuente de ese contorno (blanco en YouTube, celeste en Prime Video).
     * Si el ícono no tiene contorno opaco, se usa el color promedio.
     */
    private int edgeColor(Bitmap b) {
        final int n = 16;
        Bitmap sm = Bitmap.createScaledBitmap(b, n, n, true);
        int[] px = new int[n * n];
        sm.getPixels(px, 0, n, 0, 0, n, n);
        if (sm != b) sm.recycle();
        Map<Integer, int[]> buckets = new HashMap<>();
        int[] best = null;
        for (int i = 0; i < n; i++) {
            for (int side = 0; side < 4; side++) {
                int p = 0;
                boolean found = false;
                for (int k = 0; k < n && !found; k++) {
                    switch (side) {
                        case 0: p = px[i * n + k]; break;               // fila i desde la izquierda
                        case 1: p = px[i * n + (n - 1 - k)]; break;     // fila i desde la derecha
                        case 2: p = px[k * n + i]; break;               // columna i desde arriba
                        default: p = px[(n - 1 - k) * n + i];           // columna i desde abajo
                    }
                    if ((p >>> 24) >= 200) found = true;
                }
                if (!found) continue;
                int r = (p >> 16) & 255, g = (p >> 8) & 255, bl = p & 255;
                int key = ((r >> 4) << 8) | ((g >> 4) << 4) | (bl >> 4);
                int[] v = buckets.get(key);
                if (v == null) {
                    v = new int[4];
                    buckets.put(key, v);
                }
                v[0]++;
                v[1] += r;
                v[2] += g;
                v[3] += bl;
                if (best == null || v[0] > best[0]) best = v;
            }
        }
        if (best == null) return averageColor(b);
        return 0xFF000000 | ((best[1] / best[0]) << 16) | ((best[2] / best[0]) << 8) | (best[3] / best[0]);
    }

    private int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /**
     * Tiñe el fondo con el color de la app enfocada (0 = sin tinte), de a poco:
     * el tinte es suave, se concentra hacia abajo (donde están las apps) y el cambio
     * de color es una transición corta, no un salto.
     */
    private void tintBackground(int color) {
        if (bgGradient == null) return;
        if (!dynBg) color = 0;
        if (color == lastTint) return;
        lastTint = color;
        int[] base = BG_COLORS[bgIdx];
        final int t0, t1;
        if (color == 0) {
            t0 = base[0];
            t1 = base[1];
        } else {
            int c = color | 0xFF000000;
            // Apagar un poco el color; si es muy claro (blanco de YouTube), apagarlo más.
            c = blend(c, 0xFF222B42, isLight(c) ? 0.6f : 0.3f);
            t0 = blend(base[0], c, 0.04f);
            t1 = blend(base[1], c, 0.20f);
        }
        if (bgAnim != null) bgAnim.cancel();
        final int[] from = curBg != null ? curBg.clone() : base.clone();
        bgAnim = ValueAnimator.ofFloat(0f, 1f);
        bgAnim.setDuration(180);
        bgAnim.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            int[] cur = {blend(from[0], t0, f), blend(from[1], t1, f)};
            curBg = cur;
            bgGradient.setColors(cur);
        });
        bgAnim.start();
    }

    // ---------- Datos ----------

    private void loadState() {
        cats.clear();
        for (String line : readLines(KEY_CATS)) {
            int i = line.indexOf('|');
            if (i > 0) cats.add(new Cat(line.substring(0, i), line.substring(i + 1)));
        }
        assign.clear();
        for (String line : readLines(KEY_ASSIGN)) {
            int i = line.lastIndexOf('|');
            if (i > 0) assign.put(line.substring(0, i), line.substring(i + 1));
        }
        order = readLines(KEY_ORDER);
        recent = readLines(KEY_RECENT);
        hidden = readLines(KEY_HIDDEN);
    }

    private List<String> readLines(String key) {
        List<String> out = new ArrayList<>();
        String s = prefs.getString(key, "");
        if (s.length() == 0) return out;
        for (String l : s.split("\n")) if (l.length() > 0) out.add(l);
        return out;
    }

    private String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) sb.append(s).append('\n');
        return sb.toString();
    }

    private void saveCats() {
        StringBuilder sb = new StringBuilder();
        for (Cat c : cats) sb.append(c.id).append('|').append(c.name).append('\n');
        prefs.edit().putString(KEY_CATS, sb.toString()).apply();
    }

    private void saveAssign() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> en : assign.entrySet()) {
            sb.append(en.getKey()).append('|').append(en.getValue()).append('\n');
        }
        prefs.edit().putString(KEY_ASSIGN, sb.toString()).apply();
    }

    private void saveOrder() {
        prefs.edit().putString(KEY_ORDER, join(order)).apply();
    }

    private void saveHidden() {
        prefs.edit().putString(KEY_HIDDEN, join(hidden)).apply();
    }

    private void saveRecent() {
        prefs.edit().putString(KEY_RECENT, join(recent)).apply();
    }

    private Map<String, Entry> queryInstalled() {
        PackageManager pm = getPackageManager();
        Map<String, Entry> map = new LinkedHashMap<>();
        collect(pm, map, Intent.CATEGORY_LEANBACK_LAUNCHER);
        collect(pm, map, Intent.CATEGORY_LAUNCHER);
        int before = labelStore.size();
        labelStore.keySet().retainAll(map.keySet()); // olvidar apps desinstaladas
        if (labelStore.size() != before) labelsDirty = true;
        if (labelsDirty) saveLabelStore();
        return map;
    }

    /** Fecha del archivo de la app: si cambia (actualización), se vuelve a leer el nombre. */
    private long stampOf(ResolveInfo ri) {
        String dir = ri.activityInfo.applicationInfo.sourceDir;
        return dir != null ? new File(dir).lastModified() : 0;
    }

    private void loadLabelStore() {
        labelStore.clear();
        String loc = Locale.getDefault().toString();
        if (!loc.equals(prefs.getString(KEY_LABELS_LOC, ""))) {
            // Cambió el idioma del sistema: los nombres guardados ya no sirven.
            labelsDirty = true;
            return;
        }
        for (String line : readLines(KEY_LABELS)) {
            int a = line.indexOf('|');
            int b = a < 0 ? -1 : line.indexOf('|', a + 1);
            if (a > 0 && b > a) {
                labelStore.put(line.substring(0, a),
                        new String[]{line.substring(a + 1, b), line.substring(b + 1)});
            }
        }
    }

    private void saveLabelStore() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String[]> en : labelStore.entrySet()) {
            sb.append(en.getKey()).append('|').append(en.getValue()[0]).append('|')
                    .append(en.getValue()[1]).append('\n');
        }
        prefs.edit().putString(KEY_LABELS, sb.toString())
                .putString(KEY_LABELS_LOC, Locale.getDefault().toString()).apply();
        labelsDirty = false;
    }

    private void collect(PackageManager pm, Map<String, Entry> map, String category) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || map.containsKey(pkg)) continue;
            Entry e = new Entry();
            e.pkg = pkg;
            e.cn = new ComponentName(pkg, ri.activityInfo.name);
            String label = labelCache.get(pkg);
            if (label == null) {
                String stamp = String.valueOf(stampOf(ri));
                String[] st = labelStore.get(pkg);
                if (st != null && st[0].equals(stamp)) {
                    label = st[1]; // guardado: no hace falta abrir el APK de la app
                } else {
                    label = String.valueOf(ri.loadLabel(pm)).replace('\n', ' ');
                    labelStore.put(pkg, new String[]{stamp, label});
                    labelsDirty = true;
                }
                labelCache.put(pkg, label);
            }
            e.label = label;
            map.put(pkg, e);
        }
    }

    /** Devuelve las apps en el orden guardado; las nuevas van al final (A-Z). */
    private List<Entry> orderedEntries(Map<String, Entry> inst) {
        List<String> ord = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String p : order) {
            if (inst.containsKey(p) && seen.add(p)) ord.add(p);
        }
        List<Entry> fresh = new ArrayList<>();
        for (Entry e : inst.values()) if (!seen.contains(e.pkg)) fresh.add(e);
        Collections.sort(fresh, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return a.label.toLowerCase().compareTo(b.label.toLowerCase());
            }
        });
        for (Entry e : fresh) ord.add(e.pkg);
        if (!ord.equals(order)) {
            order = ord;
            saveOrder();
        }
        List<Entry> out = new ArrayList<>();
        for (String p : ord) out.add(inst.get(p));
        return out;
    }

    // ---------- Acciones sobre apps ----------

    private void launch(Entry e) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.setComponent(e.cn);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
            recent.remove(e.pkg);
            recent.add(0, e.pkg);
            while (recent.size() > MAX_RECENT) recent.remove(recent.size() - 1);
            saveRecent();
            markAutoPending(e.pkg);
        } catch (Exception ex) {
            toast("No se pudo abrir la app");
        }
    }

    private void showAppMenu(final Entry e, final List<Entry> rowItems, final int index) {
        String[] items = {"Mover a otra categoría", "Mover a la derecha", "Mover a la izquierda",
                "Ocultar app", "Información de la app", "Forzar cierre", "Desinstalar"};
        showMenu(e.label, items, (d, which) -> {
            switch (which) {
                case 0: chooseCategoryFor(e); break;
                case 1: moveInRow(e, rowItems, index, 1); break;
                case 2: moveInRow(e, rowItems, index, -1); break;
                case 3: hideApp(e, rowItems, index); break;
                case 4: openAppInfo(e.pkg); break;
                case 5: forceClose(e); break;
                default: uninstall(e.pkg);
            }
        });
    }

    private void showRecentMenu(final Entry e) {
        String[] items = {"Quitar de Recientes", "Ocultar app", "Información de la app",
                "Forzar cierre", "Desinstalar"};
        showMenu(e.label, items, (d, which) -> {
            if (which == 0) {
                recent.remove(e.pkg);
                saveRecent();
                rebuild(true);
            } else if (which == 1) {
                hideApp(e, null, -1);
            } else if (which == 2) {
                openAppInfo(e.pkg);
            } else if (which == 3) {
                forceClose(e);
            } else {
                uninstall(e.pkg);
            }
        });
    }

    private void hideApp(Entry e, List<Entry> rowItems, int index) {
        if (!hidden.contains(e.pkg)) hidden.add(e.pkg);
        saveHidden();
        if (recent.remove(e.pkg)) saveRecent();
        if (rowItems != null) {
            if (index + 1 < rowItems.size()) pendingFocus = rowItems.get(index + 1).pkg;
            else if (index - 1 >= 0) pendingFocus = rowItems.get(index - 1).pkg;
        }
        toast("«" + e.label + "» oculta. Para mostrarla: Ajustes > Apps ocultas");
        rebuild(true);
    }

    private void showHiddenApps() {
        Map<String, Entry> inst = queryInstalled();
        final List<Entry> list = new ArrayList<>();
        for (String p : hidden) if (inst.containsKey(p)) list.add(inst.get(p));
        if (list.isEmpty()) {
            toast("No hay apps ocultas");
            return;
        }
        List<Opt> ho = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Opt x = valueOpt(i, list.get(i).label, "Mostrar");
            x.pkg = list.get(i).pkg;
            ho.add(x);
        }
        showOptions("Apps ocultas", ho, (x, r) -> {
            Entry e = list.get(x.id);
            hidden.remove(e.pkg);
            saveHidden();
            pendingFocus = e.pkg;
            rebuild(true);
        });
        for (Entry e : list) {
            if (!iconCache.containsKey(e.pkg) && loading.add(e.pkg)) loadIconAsync(e);
        }
    }

    private void showHelp() {
        showMessage("Cómo se usa",
                "\u2022  OK: abrir la app.\n"
                + "\u2022  Mantener OK sobre una app: mover, cambiar de categoría, ocultar, ver información o desinstalar.\n"
                + "\u2022  Pestañas de arriba: elegí una para ver solo esa categoría. El botón Home vuelve a Inicio.\n"
                + "\u2022  Ajustes: categorías, tamaño de tarjetas, fondo y apps ocultas.");
    }

    private void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            toast("No se pudo abrir la información");
        }
    }

    private void uninstall(String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            toast("No se pudo desinstalar");
        }
    }

    private void moveInRow(Entry e, List<Entry> rowItems, int index, int dir) {
        int j = index + dir;
        if (j < 0 || j >= rowItems.size()) {
            toast(dir < 0 ? "Ya está primera" : "Ya está última");
            return;
        }
        int a = order.indexOf(e.pkg);
        int b = order.indexOf(rowItems.get(j).pkg);
        if (a < 0 || b < 0) return;
        Collections.swap(order, a, b);
        saveOrder();
        pendingFocus = e.pkg;
        rebuild(true);
    }

    private void chooseCategoryFor(final Entry e) {
        final List<String> names = new ArrayList<>();
        for (Cat c : cats) names.add(c.name);
        names.add("Apps (sin categoría)");
        names.add("+ Nueva categoría…");
        showMenu("Mover " + e.label + " a…", names.toArray(new String[0]), (d, which) -> {
            if (which < cats.size()) {
                assign.put(e.pkg, cats.get(which).id);
                saveAssign();
                pendingFocus = e.pkg;
                rebuild(true);
            } else if (which == cats.size()) {
                assign.remove(e.pkg);
                saveAssign();
                pendingFocus = e.pkg;
                rebuild(true);
            } else {
                askCategoryName("Nueva categoría", "", name -> {
                    Cat c = new Cat("c" + System.currentTimeMillis(), name);
                    cats.add(c);
                    saveCats();
                    assign.put(e.pkg, c.id);
                    saveAssign();
                    pendingFocus = e.pkg;
                    rebuild(true);
                });
            }
        });
    }

    // ---------- Conexiones ----------

    private void showConnections() {
        List<Opt> o = new ArrayList<>();
        o.add(header("Accesos directos"));
        o.add(valueOpt(ID_WIFI, "Wi-Fi", ""));
        o.add(valueOpt(ID_BT, "Bluetooth", ""));
        o.add(header("Estado ahora"));
        Opt wifiSt = info("Wi-Fi");
        Opt btSt = info("Bluetooth");
        Opt vpnSt = info("VPN");
        o.add(wifiSt);
        o.add(btSt);
        o.add(vpnSt);
        Panel p = showOptions("Conexiones", o, (opt, row) -> {
            if (opt.id == ID_WIFI) openSettingsAction(Settings.ACTION_WIFI_SETTINGS);
            else if (opt.id == ID_BT) openSettingsAction(Settings.ACTION_BLUETOOTH_SETTINGS);
        });
        OptionRow rw = null, rb = null, rv = null;
        for (OptionRow r : p.rows) {
            if (r.o == wifiSt) rw = r;
            else if (r.o == btSt) rb = r;
            else if (r.o == vpnSt) rv = r;
        }
        if (rw == null || rb == null || rv == null) return;
        final ConnWatcher w = new ConnWatcher(rw, rb, rv);
        p.onDismiss = w::stop;
        w.start();
    }

    /** Mira Wi-Fi, Bluetooth y VPN cada 1,5 s, pero SOLO mientras el panel de Conexiones está abierto. */
    private class ConnWatcher implements Runnable {
        final OptionRow wifi, bt, vpn;
        boolean active;
        boolean proxiesAsked;
        BluetoothAdapter adapter;
        final Map<Integer, BluetoothProfile> proxies = new HashMap<>();

        ConnWatcher(OptionRow wifi, OptionRow bt, OptionRow vpn) {
            this.wifi = wifi;
            this.bt = bt;
            this.vpn = vpn;
        }

        void start() {
            active = true;
            cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            try {
                adapter = BluetoothAdapter.getDefaultAdapter();
            } catch (Throwable t) {
                adapter = null;
            }
            ui.post(this);
        }

        private void askProxies() {
            proxiesAsked = true;
            final int[] profiles = {BluetoothProfile.HEADSET, BluetoothProfile.A2DP, 4}; // 4 = teclados y controles (HID)
            for (int pr : profiles) {
                try {
                    adapter.getProfileProxy(MainActivity.this, new BluetoothProfile.ServiceListener() {
                        @Override
                        public void onServiceConnected(int profile, BluetoothProfile proxy) {
                            if (active) proxies.put(profile, proxy);
                            else adapter.closeProfileProxy(profile, proxy);
                        }

                        @Override
                        public void onServiceDisconnected(int profile) {
                            proxies.remove(profile);
                        }
                    }, pr);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void run() {
            if (!active) return;
            boolean wifiOn = false, vpnOn = false;
            try {
                for (Network n : cm.getAllNetworks()) {
                    NetworkInfo ni = cm.getNetworkInfo(n);
                    NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                    if (ni == null || !ni.isConnected() || nc == null) continue;
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifiOn = true;
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) vpnOn = true;
                }
            } catch (Throwable ignored) {
            }
            wifi.setInfo(wifiOn ? "Conectado" : "Desconectado", wifiOn);
            vpn.setInfo(vpnOn ? "Conectada" : "Desconectada", vpnOn);

            String s;
            boolean good = false;
            try {
                if (adapter == null) {
                    s = "No disponible";
                } else if (!adapter.isEnabled()) {
                    s = "Apagado";
                } else {
                    if (!proxiesAsked) askProxies();
                    LinkedHashSet<String> names = new LinkedHashSet<>();
                    for (BluetoothProfile pr : proxies.values()) {
                        for (BluetoothDevice d : pr.getConnectedDevices()) {
                            String nm = d.getName();
                            names.add(nm != null ? nm : d.getAddress());
                        }
                    }
                    if (names.isEmpty()) {
                        s = "Sin dispositivos";
                    } else {
                        s = TextUtils.join(", ", names);
                        good = true;
                    }
                }
            } catch (Throwable t) {
                s = "No disponible";
            }
            bt.setInfo(s, good);
            ui.postDelayed(this, 1500);
        }

        void stop() {
            active = false;
            ui.removeCallbacks(this);
            if (adapter != null) {
                for (Map.Entry<Integer, BluetoothProfile> en : proxies.entrySet()) {
                    try {
                        adapter.closeProfileProxy(en.getKey(), en.getValue());
                    } catch (Throwable ignored) {
                    }
                }
            }
            proxies.clear();
        }
    }

    private void openSettingsAction(String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            try {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ex2) {
                toast("No se pudo abrir esa pantalla");
            }
        }
    }

    // ---------- Forzar cierre y cierre automático ----------

    /** Forzar cierre manual: en silencio, por el ADB local (am force-stop). Solo avisa si no se pudo. */
    private void forceClose(final Entry e) {
        AdbCloser.closeAsync(getApplicationContext(), Collections.singletonList(e.pkg),
                () -> ui.post(() -> toast("No se pudo cerrar «" + e.label
                        + "». Probá Ajustes > Memoria > Probar conexión ADB local")));
    }

    /**
     * Qué NO se puede marcar nunca: este launcher, el sistema, Ajustes, droidlogic, el control remoto y Bluetooth.
     * Sí se pueden elegir las apps instaladas por el usuario (incluidas las VPN) y unos pocos auxiliares
     * seguros del sistema (WebView y similares).
     */
    private boolean isProtected(String pkg) {
        if (AdbCloser.neverClose(getPackageName(), pkg)) return true;
        if (pkg.equals(imeCache)) return false; // el teclado activo se puede elegir
        if (SAFE_HELPERS.contains(pkg)) return false;
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
        } catch (Exception ex) {
            return true;
        }
    }

    /**
     * Al abrir cualquier app quedan pendientes TODOS los marcados (apps, VPN, WebView, auxiliares...):
     * si no estaban abiertos, el force-stop simplemente no hace nada.
     */
    private void markAutoPending(String launched) {
        if (!prefs.getBoolean(KEY_AUTO_ON, false)) return;
        List<String> chosen = readLines(KEY_AUTO_PKGS);
        if (chosen.isEmpty()) return;
        List<String> pend = readLines(KEY_AUTO_PENDING);
        boolean changed = false;
        for (String p : chosen) {
            if (!pend.contains(p)) {
                pend.add(p);
                changed = true;
            }
        }
        if (changed) saveLines(KEY_AUTO_PENDING, pend);
    }

    /**
     * Cada paquete pendiente tiene su propio tiempo (el suyo, o el "por defecto"). Se agrupan por tiempo y
     * cada grupo usa un único aviso programado. Solo corre con el launcher a la vista: en reposo no gasta nada.
     */
    private void scheduleAutoClose() {
        cancelAutoTimers();
        if (!prefs.getBoolean(KEY_AUTO_ON, false)) return;
        List<String> pend = readLines(KEY_AUTO_PENDING);
        if (pend.isEmpty()) return;
        Map<String, Integer> custom = readCustom();
        int def = prefs.getInt(KEY_AUTO_SEC, 15);
        Map<Integer, List<String>> groups = new HashMap<>();
        for (String p : pend) {
            Integer c = custom.get(p);
            int sec = c != null ? c : def;
            List<String> g = groups.get(sec);
            if (g == null) {
                g = new ArrayList<>();
                groups.put(sec, g);
            }
            g.add(p);
        }
        for (Map.Entry<Integer, List<String>> en : groups.entrySet()) {
            final List<String> group = en.getValue();
            Runnable r = () -> runAutoClose(group);
            autoTimers.add(r);
            ui.postDelayed(r, en.getKey() * 1000L);
        }
    }

    private void cancelAutoTimers() {
        for (Runnable r : autoTimers) ui.removeCallbacks(r);
        autoTimers.clear();
    }

    private void runAutoClose(List<String> group) {
        if (currentPanel != null) {
            scheduleAutoClose(); // hay un panel abierto: esperar otro rato
            return;
        }
        refreshIme();
        List<String> pend = readLines(KEY_AUTO_PENDING);
        pend.removeAll(group);
        saveLines(KEY_AUTO_PENDING, pend);
        List<String> chosen = readLines(KEY_AUTO_PKGS);
        List<String> todo = new ArrayList<>();
        for (String p : group) if (chosen.contains(p) && !isProtected(p)) todo.add(p);
        if (!todo.isEmpty()) AdbCloser.closeAsync(getApplicationContext(), todo, null);
    }

    // ---------- Tiempo personalizado ----------

    private Map<String, Integer> readCustom() {
        Map<String, Integer> m = new HashMap<>();
        for (String line : readLines(KEY_AUTO_CUSTOM)) {
            int i = line.lastIndexOf('|');
            if (i <= 0) continue;
            try {
                m.put(line.substring(0, i), Integer.parseInt(line.substring(i + 1)));
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    private void setCustom(String pkg, int sec) {
        Map<String, Integer> m = readCustom();
        if (sec <= 0) m.remove(pkg);
        else m.put(pkg, sec);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> en : m.entrySet()) {
            sb.append(en.getKey()).append('|').append(en.getValue()).append('\n');
        }
        prefs.edit().putString(KEY_AUTO_CUSTOM, sb.toString()).apply();
    }

    private String customCountLabel() {
        List<String> chosen = readLines(KEY_AUTO_PKGS);
        int n = 0;
        for (String k : readCustom().keySet()) if (chosen.contains(k)) n++;
        return n == 0 ? "Ninguno" : String.valueOf(n);
    }

    /** Lista de los marcados en "Apps a cerrar", cada uno con su tiempo (o "Por defecto"). */
    private void showCustomTimes() {
        List<String> chosen = readLines(KEY_AUTO_PKGS);
        if (chosen.isEmpty()) {
            toast("Primero marcá apps en «Apps a cerrar»");
            return;
        }
        PackageManager pm = getPackageManager();
        Map<String, Entry> inst = queryInstalled();
        Map<String, Integer> custom = readCustom();
        final List<String[]> items = new ArrayList<>(); // {paquete, nombre}
        for (String p : chosen) {
            Entry e = inst.get(p);
            items.add(new String[]{p, e != null ? e.label : labelFor(pm, p)});
        }
        Collections.sort(items, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return a[1].toLowerCase().compareTo(b[1].toLowerCase());
            }
        });
        List<Opt> co = new ArrayList<>();
        List<Entry> toLoad = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            String pkg = items.get(i)[0];
            Integer c = custom.get(pkg);
            Opt x = valueOpt(i, items.get(i)[1], c != null ? fmtSecs(c) : "Por defecto");
            Entry e = inst.get(pkg);
            if (e != null) {
                x.pkg = pkg;
                toLoad.add(e);
            }
            co.add(x);
        }
        showOptions("Tiempo personalizado", co,
                (x, r) -> pickCustomTime(items.get(x.id)[0], items.get(x.id)[1]));
        for (Entry e : toLoad) {
            if (!iconCache.containsKey(e.pkg) && loading.add(e.pkg)) loadIconAsync(e);
        }
    }

    private void pickCustomTime(final String pkg, String label) {
        Integer cur = readCustom().get(pkg);
        List<Opt> t = new ArrayList<>();
        for (int i = 0; i < CUSTOM_SECS.length; i++) {
            Opt x = action(i, fmtSecs(CUSTOM_SECS[i]));
            x.selected = cur != null && cur == CUSTOM_SECS[i];
            t.add(x);
        }
        Opt d = action(CUSTOM_SECS.length, "Por defecto (" + fmtSecs(prefs.getInt(KEY_AUTO_SEC, 15)) + ")");
        d.selected = cur == null;
        t.add(d);
        showOptions(label, t, (x, r) -> {
            setCustom(pkg, x.id < CUSTOM_SECS.length ? CUSTOM_SECS[x.id] : 0);
            showCustomTimes(); // volver a la lista para seguir asignando
        });
    }

    private String labelFor(PackageManager pm, String pkg) {
        try {
            return helperLabel(pm, pm.getApplicationInfo(pkg, 0));
        } catch (Exception e) {
            return pkg;
        }
    }

    // ---------- Teclado activo ----------

    /** Paquete del teclado configurado ahora en el sistema (por ejemplo com.google.android.leanback.ime). */
    private void refreshIme() {
        imeCache = null;
        try {
            String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (id != null) {
                int i = id.indexOf('/');
                imeCache = i > 0 ? id.substring(0, i) : id;
            }
        } catch (Throwable ignored) {
        }
    }

    /** Todos los paquetes que son teclados (para no ofrecer los que no están en uso). */
    private Set<String> imePackages() {
        Set<String> out = new LinkedHashSet<>();
        try {
            for (ResolveInfo ri : getPackageManager().queryIntentServices(new Intent("android.view.InputMethod"), 0)) {
                out.add(ri.serviceInfo.packageName);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private String fmtSecs(int s) {
        return s >= 60 ? (s / 60) + " min" : s + " s";
    }

    private void saveLines(String key, Collection<String> items) {
        prefs.edit().putString(key, join(new ArrayList<>(items))).apply();
    }

    private void showAutoTime() {
        int cur = prefs.getInt(KEY_AUTO_SEC, 15);
        List<Opt> t = new ArrayList<>();
        for (int i = 0; i < AUTO_SECS.length; i++) {
            Opt x = action(i, fmtSecs(AUTO_SECS[i]));
            x.selected = AUTO_SECS[i] == cur;
            t.add(x);
        }
        showOptions("Tiempo por defecto", t,
                (x, r) -> prefs.edit().putInt(KEY_AUTO_SEC, AUTO_SECS[x.id]).apply());
    }

    private void showAutoApps() {
        PackageManager pm = getPackageManager();
        refreshIme();
        final String ime = imeCache;
        Set<String> imes = imePackages();
        Map<String, Entry> inst = queryInstalled();
        final List<Entry> apps = new ArrayList<>();
        for (Entry e : inst.values()) if (!isProtected(e.pkg)) apps.add(e);
        Collections.sort(apps, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return a.label.toLowerCase().compareTo(b.label.toLowerCase());
            }
        });
        // Auxiliares: paquetes activados sin ícono en el launcher. Los teclados que no están en uso no se ofrecen.
        final List<String[]> helpers = new ArrayList<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            String pkg = ai.packageName;
            if (!ai.enabled || inst.containsKey(pkg) || pkg.equals(ime) || imes.contains(pkg)) continue;
            if (isProtected(pkg)) continue;
            helpers.add(new String[]{pkg, helperLabel(pm, ai)});
        }
        Collections.sort(helpers, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return a[1].toLowerCase().compareTo(b[1].toLowerCase());
            }
        });
        // El teclado activo va al final de los auxiliares.
        String[] imeRow = null;
        if (ime != null && !inst.containsKey(ime) && !isProtected(ime)) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(ime, 0);
                if (ai.enabled) imeRow = new String[]{ime, helperLabel(pm, ai)};
            } catch (Exception ignored) {
            }
        }
        if (apps.isEmpty() && helpers.isEmpty() && imeRow == null) {
            toast("No hay nada que se pueda marcar");
            return;
        }
        final Set<String> chosen = new LinkedHashSet<>(readLines(KEY_AUTO_PKGS));
        final List<String> pk = new ArrayList<>(); // posición -> paquete
        List<Opt> ao = new ArrayList<>();
        ao.add(header("Apps"));
        for (Entry e : apps) {
            Opt x = toggleOpt(pk.size(), e.label, chosen.contains(e.pkg));
            x.pkg = e.pkg;
            x.sub = autoNote(pm, e.pkg);
            ao.add(x);
            pk.add(e.pkg);
        }
        if (!helpers.isEmpty() || imeRow != null) {
            ao.add(header("Procesos y servicios auxiliares"));
            for (String[] h : helpers) {
                Opt x = toggleOpt(pk.size(), h[1], chosen.contains(h[0]));
                x.sub = autoNote(pm, h[0]);
                ao.add(x);
                pk.add(h[0]);
            }
            if (imeRow != null) {
                Opt x = toggleOpt(pk.size(), imeRow[1], chosen.contains(imeRow[0]));
                x.sub = autoNote(pm, imeRow[0]);
                ao.add(x);
                pk.add(imeRow[0]);
            }
        }
        showOptions("Apps que se cierran solas", ao, (x, r) -> {
            String pkg = pk.get(x.id);
            if (!chosen.remove(pkg)) {
                chosen.add(pkg);
            } else {
                setCustom(pkg, 0); // desmarcado: se olvida su tiempo propio
            }
            saveLines(KEY_AUTO_PKGS, chosen);
            if (r != null) r.toggle();
        });
        for (Entry e : apps) {
            if (!iconCache.containsKey(e.pkg) && loading.add(e.pkg)) loadIconAsync(e);
        }
    }

    private String helperLabel(PackageManager pm, ApplicationInfo ai) {
        String l = labelCache.get(ai.packageName);
        if (l == null) {
            try {
                l = String.valueOf(ai.loadLabel(pm));
            } catch (Throwable t) {
                l = ai.packageName;
            }
            labelCache.put(ai.packageName, l);
        }
        return l + " (" + ai.packageName + ")";
    }

    /** Aviso corto de qué pasa al cerrar ese paquete (y qué subprocesos suyos se cortan con él). */
    private String autoNote(PackageManager pm, String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        String note;
        if (pkg.equals(imeCache)) {
            note = "Teclado activo: tarda un instante en el próximo cuadro de texto; se levanta solo.";
        } else if (p.contains("vpn")) {
            note = "Corta la VPN si está activa.";
        } else if (p.equals("com.android.chrome") || p.contains("webview")) {
            note = "Las vistas web tardan un poco más al reabrir.";
        } else if (p.contains("browser") || p.contains("tvweb")) {
            note = "El navegador tarda un poco más en abrir la próxima vez.";
        } else if (p.equals("com.android.providers.media")) {
            note = "Se reabre solo; los exploradores tardan un toque más en listar.";
        } else if (p.equals("com.android.packageinstaller")) {
            note = "No lo cierres mientras se instala algo; se reabre solo.";
        } else if (p.equals("com.android.keychain")) {
            note = "Guarda certificados: OpenVPN puede tardar más en reconectar.";
        } else if (SAFE_HELPERS.contains(p)) {
            note = "Se reabre solo cuando algo lo pide; sin efecto visible.";
        } else if (p.contains("file") || p.contains("explorer") || p.contains("manager")) {
            note = "Solo tarda un toque más en abrir la próxima vez.";
        } else {
            note = "Se reabre desde cero; tarda un toque más.";
        }
        String procs = subProcs(pm, pkg);
        return procs.isEmpty() ? note : "Cierra también " + procs + ". " + note;
    }

    /** Subprocesos propios del paquete (":webview_service", ":openvpn"...) leídos de su manifiesto; sin abrir la app. */
    private String subProcs(PackageManager pm, String pkg) {
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SERVICES);
            List<String> names = new ArrayList<>();
            if (pi.services != null) {
                for (ServiceInfo si : pi.services) {
                    String pn = si.processName;
                    if (pn == null || !pn.startsWith(pkg + ":")) continue;
                    String n = pn.substring(pkg.length());
                    if (n.contains("sandboxed_process") || n.contains("privileged_process")) continue;
                    if (!names.contains(n)) names.add(n);
                }
            }
            if (names.isEmpty()) return "";
            Collections.sort(names, new Comparator<String>() {
                @Override
                public int compare(String a, String b) {
                    int sa = (a.contains("webview") || a.contains("vpn")) ? 0 : 1;
                    int sb = (b.contains("webview") || b.contains("vpn")) ? 0 : 1;
                    return sa != sb ? sa - sb : a.compareTo(b);
                }
            });
            String out = names.get(0);
            if (names.size() > 1) out += ", " + names.get(1);
            if (names.size() > 2) out += " y " + (names.size() - 2) + " más";
            return out;
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------- Ajustes ----------

    private static final int ID_NEWCAT = 1, ID_RENAME = 2, ID_MOVECAT = 3, ID_DELCAT = 4,
            ID_SIZE = 5, ID_BG = 6, ID_DYN = 7, ID_HIDDEN = 8, ID_HELP = 9, ID_ANDROID = 10,
            ID_AUTO = 11, ID_AUTO_TIME = 12, ID_AUTO_APPS = 13, ID_ADBTEST = 14, ID_AUTO_CUSTOM = 15, ID_WIFI = 21, ID_BT = 22;

    private void showSettingsMenu() {
        Map<String, Entry> inst = queryInstalled();
        int hiddenCount = 0;
        for (String p : hidden) if (inst.containsKey(p)) hiddenCount++;

        List<Opt> o = new ArrayList<>();
        o.add(header("Categorías"));
        o.add(action(ID_NEWCAT, "Nueva categoría"));
        o.add(action(ID_RENAME, "Renombrar categoría"));
        o.add(action(ID_MOVECAT, "Subir / bajar categoría"));
        o.add(action(ID_DELCAT, "Eliminar categoría"));
        o.add(header("Apariencia"));
        o.add(valueOpt(ID_SIZE, "Tamaño de tarjetas", SIZE_NAMES[sizeIdx]));
        o.add(valueOpt(ID_BG, "Fondo", BG_NAMES[bgIdx]));
        o.add(toggleOpt(ID_DYN, "Fondo que cambia con la app", dynBg));
        o.add(header("Apps"));
        o.add(valueOpt(ID_HIDDEN, "Apps ocultas", String.valueOf(hiddenCount)));
        o.add(header("Memoria"));
        o.add(toggleOpt(ID_AUTO, "Cierre automático de apps", prefs.getBoolean(KEY_AUTO_ON, false)));
        o.add(valueOpt(ID_AUTO_TIME, "Tiempo por defecto", fmtSecs(prefs.getInt(KEY_AUTO_SEC, 15))));
        o.add(valueOpt(ID_AUTO_CUSTOM, "Tiempo personalizado", customCountLabel()));
        o.add(valueOpt(ID_AUTO_APPS, "Apps a cerrar", String.valueOf(readLines(KEY_AUTO_PKGS).size())));
        o.add(action(ID_ADBTEST, "Probar conexión ADB local"));
        o.add(header("Ayuda"));
        o.add(action(ID_HELP, "Cómo se usa"));
        o.add(valueOpt(ID_ANDROID, "Ajustes de Android", ""));

        showOptions("Ajustes", o, (opt, row) -> {
            switch (opt.id) {
                case ID_NEWCAT:
                    askCategoryName("Nueva categoría", "", name -> {
                        cats.add(new Cat("c" + System.currentTimeMillis(), name));
                        saveCats();
                        rebuild(true);
                    });
                    break;
                case ID_RENAME:
                    pickCategory("Renombrar…", c -> askCategoryName("Nuevo nombre", c.name, name -> {
                        c.name = name;
                        saveCats();
                        rebuild(true);
                    }));
                    break;
                case ID_MOVECAT:
                    pickCategory("Mover categoría…", this::moveCategoryDialog);
                    break;
                case ID_DELCAT:
                    pickCategory("Eliminar…", this::confirmDeleteCategory);
                    break;
                case ID_SIZE: {
                    List<Opt> so = new ArrayList<>();
                    for (int i = 0; i < SIZE_NAMES.length; i++) {
                        Opt x = action(i, SIZE_NAMES[i]);
                        x.selected = i == sizeIdx;
                        so.add(x);
                    }
                    showOptions("Tamaño de tarjetas", so, (x, r) -> {
                        prefs.edit().putInt(KEY_SIZE, x.id).apply();
                        rebuild(true);
                    });
                    break;
                }
                case ID_BG:
                    showBackgroundMenu();
                    break;
                case ID_DYN:
                    dynBg = !dynBg;
                    prefs.edit().putBoolean(KEY_DYN, dynBg).apply();
                    lastTint = -1;
                    tintBackground(0);
                    if (row != null) row.toggle();
                    break;
                case ID_HIDDEN:
                    showHiddenApps();
                    break;
                case ID_AUTO: {
                    boolean autoOn = !prefs.getBoolean(KEY_AUTO_ON, false);
                    prefs.edit().putBoolean(KEY_AUTO_ON, autoOn).apply();
                    if (!autoOn) prefs.edit().putString(KEY_AUTO_PENDING, "").apply();
                    if (row != null) row.toggle();
                    break;
                }
                case ID_AUTO_TIME:
                    showAutoTime();
                    break;
                case ID_AUTO_CUSTOM:
                    showCustomTimes();
                    break;
                case ID_AUTO_APPS:
                    showAutoApps();
                    break;
                case ID_ADBTEST:
                    toast("Probando la conexión ADB local…");
                    AdbCloser.testAsync(getApplicationContext(), ok -> ui.post(() -> toast(ok
                            ? "ADB local listo: el cierre automático va a funcionar"
                            : "No se pudo. Revisá que la depuración ADB por red esté activada y aceptá el aviso en pantalla")));
                    break;
                case ID_HELP:
                    showHelp();
                    break;
                default:
                    try {
                        Intent i = new Intent(Settings.ACTION_SETTINGS);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Exception ex) {
                        toast("No se pudo abrir Ajustes");
                    }
            }
        });
    }

    private void showBackgroundMenu() {
        List<Opt> bo = new ArrayList<>();
        for (int i = 0; i < BG_NAMES.length; i++) {
            Opt x = action(i, BG_NAMES[i]);
            x.swatch = true;
            x.swA = BG_COLORS[i][0];
            x.swB = BG_COLORS[i][1];
            x.selected = i == bgIdx;
            bo.add(x);
        }
        showOptions("Fondo", bo, (x, r) -> {
            prefs.edit().putString(KEY_BG, "p" + x.id).apply();
            applyBackground();
        });
    }

    private void pickCategory(String title, final CatCb cb) {
        if (cats.isEmpty()) {
            toast("Todavía no hay categorías. Creá una primero.");
            return;
        }
        String[] names = new String[cats.size()];
        for (int i = 0; i < cats.size(); i++) names[i] = cats.get(i).name;
        showMenu(title, names, (d, which) -> cb.on(cats.get(which)));
    }

    private void moveCategoryDialog(final Cat c) {
        showMenu(c.name, new String[]{"Subir", "Bajar"}, (d, which) -> {
            int i = cats.indexOf(c);
            int j = which == 0 ? i - 1 : i + 1;
            if (j < 0 || j >= cats.size()) {
                toast(which == 0 ? "Ya es la primera" : "Ya es la última");
                return;
            }
            Collections.swap(cats, i, j);
            saveCats();
            rebuild(true);
        });
    }

    private void confirmDeleteCategory(final Cat c) {
        showMenu("¿Eliminar «" + c.name + "»? Sus apps vuelven a «Apps».",
                new String[]{"Eliminar", "Cancelar"}, (d, which) -> {
                    if (which != 0) return;
                    cats.remove(c);
                    saveCats();
                    List<String> drop = new ArrayList<>();
                    for (Map.Entry<String, String> en : assign.entrySet()) {
                        if (en.getValue().equals(c.id)) drop.add(en.getKey());
                    }
                    for (String p : drop) assign.remove(p);
                    saveAssign();
                    rebuild(true);
                });
    }

    private void askCategoryName(final String title, final String current, final StringCb cb) {
        final List<String> opts = new ArrayList<>();
        Collections.addAll(opts, PRESET_NAMES);
        opts.add("Escribir otro nombre…");
        showMenu(title, opts.toArray(new String[0]), (d, which) -> {
            if (which < PRESET_NAMES.length) cb.on(PRESET_NAMES[which]);
            else showInput(title, current, cb);
        });
    }

    private String clean(String s) {
        s = s.replace('|', ' ').replace('\n', ' ').trim();
        return s.length() > 24 ? s.substring(0, 24) : s;
    }

    // ---------- Fondo ----------

    private void applyBackground() {
        int idx = 0;
        try {
            idx = Integer.parseInt(prefs.getString(KEY_BG, "p0").substring(1));
        } catch (Exception ignored) {
        }
        if (idx < 0 || idx >= BG_COLORS.length) idx = 0;
        bgIdx = idx;
        bgGradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR, BG_COLORS[idx].clone());
        root.setBackground(bgGradient);
        lastTint = 0;
        curBg = BG_COLORS[idx].clone();
        if (bgAnim != null) bgAnim.cancel();
    }

    // ---------- Red ----------

    private void openWifiSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_WIFI_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            try {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ex2) {
                toast("No se pudo abrir los ajustes de red");
            }
        }
    }

    // ---------- Paneles propios (no se parecen a los de Android) ----------

    private static final int K_ACTION = 0, K_TOGGLE = 1, K_VALUE = 2, K_HEADER = 3;
    private static final int ACCENT = 0xFF3DDC97;

    private static class Opt {
        int id;
        int kind;
        String label;
        String value;
        String pkg;
        boolean on;
        boolean selected;
        boolean info;
        String sub;
        boolean swatch;
        int swA, swB;

        Opt(int id, int kind, String label) {
            this.id = id;
            this.kind = kind;
            this.label = label;
        }
    }

    private interface PanelCb { void on(Opt o, OptionRow row); }

    private Opt header(String t) { return new Opt(-1, K_HEADER, t); }

    private Opt action(int id, String t) { return new Opt(id, K_ACTION, t); }

    private Opt valueOpt(int id, String t, String v) {
        Opt o = new Opt(id, K_VALUE, t);
        o.value = v;
        return o;
    }

    private Opt toggleOpt(int id, String t, boolean on) {
        Opt o = new Opt(id, K_TOGGLE, t);
        o.on = on;
        return o;
    }

    /** Fila de solo lectura (estado): no se enfoca, muestra un valor a la derecha. */
    private Opt info(String t) {
        Opt o = new Opt(-2, K_VALUE, t);
        o.info = true;
        o.value = "…";
        return o;
    }

    private void initPanelPaints(Typeface medium) {
        float sd = getResources().getDisplayMetrics().scaledDensity;
        pOptTitle.setColor(TEXT_PRIMARY);
        pOptTitle.setTypeface(medium);
        pOptTitle.setTextSize(16 * sd);
        pOptVal.setColor(TEXT_SECONDARY);
        pOptVal.setTypeface(medium);
        pOptVal.setTextSize(14 * sd);
        pOptVal.setTextAlign(Paint.Align.RIGHT);
        pOptHead.setColor(0x99FFFFFF);
        pOptHead.setTypeface(medium);
        pOptHead.setTextSize(11 * sd);
        pOptHead.setLetterSpacing(0.14f);
        pOptState.setTypeface(medium);
        pOptState.setTextSize(11 * sd);
        pOptState.setTextAlign(Paint.Align.RIGHT);
        pOptSub.setColor(0x99FFFFFF);
        pOptSub.setTextSize(12 * sd);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        pLine.setStrokeWidth(Math.max(2, dp(2)));
    }

    /** Una fila de panel = una sola vista dibujada a mano (título, interruptor, valor, ícono o muestra de color). */
    private class OptionRow extends View {
        final Opt o;
        boolean on;
        Bitmap icon;
        String shownTitle = "";
        String shownSub;
        String headText;
        Paint swPaint;
        private final RectF rect = new RectF();
        private final Rect dst = new Rect();

        OptionRow(Opt opt) {
            super(MainActivity.this);
            o = opt;
            on = opt.on;
            boolean head = opt.kind == K_HEADER;
            setFocusable(!head && !opt.info);
            setClickable(!head && !opt.info);
            if (head) headText = opt.label.toUpperCase();
            if (opt.swatch) {
                swPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                swPaint.setShader(new LinearGradient(0, 0, dp(44), dp(28), opt.swA, opt.swB,
                        Shader.TileMode.CLAMP));
            }
            if (opt.pkg != null) icon = iconCache.get(opt.pkg);
        }

        void toggle() {
            on = !on;
            invalidate();
        }

        /** Cambia el valor de una fila de estado en vivo. */
        void setInfo(String v, boolean good) {
            if (v.length() > 30) v = v.substring(0, 29) + "…";
            o.value = v;
            on = good;
            int w = getWidth();
            if (w > 0) {
                int avail = Math.max(dp(40), w - leftInset() - rightReserve());
                shownTitle = TextUtils.ellipsize(o.label, pOptTitle, avail, TextUtils.TruncateAt.END).toString();
            }
            invalidate();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthSpec),
                    o.kind == K_HEADER ? dp(34) : (o.info ? dp(48) : (o.sub != null ? dp(66) : dp(56))));
        }

        private int leftInset() {
            return dp(18) + ((o.swatch || o.pkg != null) ? dp(58) : 0);
        }

        private int rightReserve() {
            if (o.info) return dp(30) + (o.value != null ? (int) pOptVal.measureText(o.value) : 0);
            switch (o.kind) {
                case K_TOGGLE:
                    return dp(18 + 50 + 12) + (int) pOptState.measureText("ACTIVADO") + dp(16);
                case K_VALUE:
                    return dp(20 + 16 + 12) + (o.value != null ? (int) pOptVal.measureText(o.value) : 0);
                default:
                    return o.selected ? dp(60) : dp(18);
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (o.kind == K_HEADER) return;
            int avail = Math.max(dp(40), w - leftInset() - rightReserve());
            shownTitle = TextUtils.ellipsize(o.label, pOptTitle, avail, TextUtils.TruncateAt.END).toString();
            if (o.sub != null) {
                shownSub = TextUtils.ellipsize(o.sub, pOptSub, Math.max(dp(40), w - leftInset() - dp(100)),
                        TextUtils.TruncateAt.END).toString();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            if (o.kind == K_HEADER) {
                c.drawText(headText, dp(6), h - dp(8), pOptHead);
                return;
            }
            boolean f = isFocused();
            tileRing.setColor(Color.WHITE);
            float r14 = dp(14);
            tileFill.setColor(o.info ? 0x0DFFFFFF : (f ? 0x40FFFFFF : 0x14FFFFFF));
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, r14, r14, tileFill);
            if (f) {
                float hh = ringPx / 2f;
                rect.set(hh, hh, w - hh, h - hh);
                c.drawRoundRect(rect, r14, r14, tileRing);
            }

            float cy = h / 2f;
            float x = dp(18);
            if (o.swatch) {
                float top = cy - dp(14);
                c.save();
                c.translate(x, top);
                rect.set(0, 0, dp(44), dp(28));
                c.drawRoundRect(rect, dp(8), dp(8), swPaint);
                pLine.setColor(0x55FFFFFF);
                pLine.setStrokeWidth(Math.max(1, dp(1)));
                c.drawRoundRect(rect, dp(8), dp(8), pLine);
                c.restore();
                pLine.setStrokeWidth(Math.max(2, dp(2)));
                x += dp(58);
            } else if (o.pkg != null) {
                if (icon != null) {
                    int s = dp(36);
                    int left = (int) x + dp(4);
                    int top = (int) (cy - s / 2f);
                    dst.set(left, top, left + s, top + s);
                    iconPaint.setAlpha(255);
                    iconPaint.setColorFilter(null);
                    c.drawBitmap(icon, null, dst, iconPaint);
                }
                x += dp(58);
            }

            float base = cy - (pOptTitle.descent() + pOptTitle.ascent()) / 2f;
            if (o.sub != null && shownSub != null) {
                base = cy - dp(2);
                c.drawText(shownSub, x, cy + dp(17), pOptSub);
            }
            c.drawText(shownTitle, x, base, pOptTitle);

            float right = w - dp(18);
            if (o.info) {
                pOptVal.setColor(on ? ACCENT : TEXT_SECONDARY);
                float ib = cy - (pOptVal.descent() + pOptVal.ascent()) / 2f;
                c.drawText(o.value != null ? o.value : "", right, ib, pOptVal);
                pOptVal.setColor(TEXT_SECONDARY);
            } else if (o.kind == K_TOGGLE) {
                float tw = dp(50), th = dp(28);
                float tl = right - tw;
                tileFill.setColor(on ? ACCENT : 0x55FFFFFF);
                rect.set(tl, cy - th / 2f, right, cy + th / 2f);
                c.drawRoundRect(rect, th / 2f, th / 2f, tileFill);
                tileFill.setColor(Color.WHITE);
                c.drawCircle(on ? right - dp(14) : tl + dp(14), cy, dp(11), tileFill);
                pOptState.setColor(on ? ACCENT : 0x99FFFFFF);
                float sb = cy - (pOptState.descent() + pOptState.ascent()) / 2f;
                c.drawText(on ? "ACTIVADO" : "APAGADO", tl - dp(12), sb, pOptState);
            } else if (o.kind == K_VALUE) {
                float x2 = w - dp(20);
                pLine.setColor(0xB3FFFFFF);
                c.drawLine(x2 - dp(6), cy - dp(6), x2, cy, pLine);
                c.drawLine(x2, cy, x2 - dp(6), cy + dp(6), pLine);
                if (o.value != null && o.value.length() > 0) {
                    float vb = cy - (pOptVal.descent() + pOptVal.ascent()) / 2f;
                    c.drawText(o.value, x2 - dp(16), vb, pOptVal);
                }
            } else if (o.selected) {
                float cx = w - dp(30);
                tileFill.setColor(ACCENT);
                c.drawCircle(cx, cy, dp(12), tileFill);
                pLine.setColor(0xFF0B1220);
                c.drawLine(cx - dp(5), cy, cx - dp(1), cy + dp(4), pLine);
                c.drawLine(cx - dp(1), cy + dp(4), cx + dp(5), cy - dp(4), pLine);
            }
        }
    }

    private int[] panelMetrics() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = Math.max(dm.widthPixels, dm.heightPixels);
        int sh = Math.min(dm.widthPixels, dm.heightPixels);
        int w = Math.min(dp(820), (int) (sw * 0.74f));
        int maxH = Math.min(w * 9 / 16, (int) (sh * 0.88f));
        return new int[]{w, maxH};
    }

    private Drawable panelBackground() {
        int[] b = BG_COLORS[bgIdx];
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{blend(b[0], 0xFFFFFFFF, 0.07f), blend(b[1], 0xFFFFFFFF, 0.07f)});
        g.setCornerRadius(dp(26));
        g.setStroke(Math.max(1, dp(1)), 0x24FFFFFF);
        return g;
    }

    /** Panel que vive DENTRO de la pantalla del launcher (no es una ventana aparte). */
    private class Panel {
        final FrameLayout layer = new FrameLayout(MainActivity.this);
        final List<OptionRow> rows = new ArrayList<>();
        View prevFocus;
        boolean shown;
        Runnable onDismiss;

        void show() {
            if (currentPanel != null) currentPanel.dismiss();
            prevFocus = getCurrentFocus();
            currentPanel = this;
            shown = true;
            root.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            screenRoot.addView(layer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        void dismiss() {
            if (!shown) return;
            shown = false;
            if (onDismiss != null) onDismiss.run();
            screenRoot.removeView(layer);
            panelRows.removeAll(rows);
            root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            if (currentPanel == this) currentPanel = null;
            View pf = prevFocus;
            if (pf != null && pf.isAttachedToWindow()) pf.requestFocus();
            else if (firstCardRef != null) firstCardRef.requestFocus();
        }
    }

    /** Marco del panel: flotante, 16:9 como máximo, con el color del fondo del launcher. */
    private Panel panelDialog(String title, View body, int h) {
        int[] m = panelMetrics();
        final Panel p = new Panel();

        View scrim = new View(this);
        scrim.setBackgroundColor(0xB3000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> p.dismiss());
        p.layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(20), dp(24), dp(18));
        box.setBackground(panelBackground());

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT_PRIMARY);
        t.setTextSize(22);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(t);

        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        llp.topMargin = dp(12);
        llp.bottomMargin = dp(10);
        box.addView(line, llp);

        box.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        p.layer.addView(box, new FrameLayout.LayoutParams(m[0], h, Gravity.CENTER));
        return p;
    }

    private Panel showOptions(String title, List<Opt> opts, final PanelCb cb) {
        int[] m = panelMetrics();
        int content = dp(120);
        for (Opt o : opts) content += o.kind == K_HEADER ? dp(34) : dp(64);
        int h = Math.max((int) (m[1] * 0.6f), Math.min(m[1], content));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(dp(4), dp(4), dp(4), dp(4));
        sv.addView(list);

        final Panel d = panelDialog(title, sv, h);
        View focusTarget = null;
        for (final Opt o : opts) {
            final OptionRow r = new OptionRow(o);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = o.kind == K_HEADER ? 0 : dp(8);
            list.addView(r, lp);
            panelRows.add(r);
            d.rows.add(r);
            if (o.kind == K_HEADER || o.info) continue;
            r.setOnClickListener(v -> {
                if (o.kind != K_TOGGLE) d.dismiss();
                cb.on(o, r);
            });
            if (o.selected) focusTarget = r;
            else if (focusTarget == null) focusTarget = r;
        }
        d.show();
        if (focusTarget != null) focusTarget.requestFocus();
        return d;
    }

    /** Lista simple de opciones con el mismo estilo (para los menús cortos). */
    private void showMenu(String title, String[] items, final DialogInterface.OnClickListener l) {
        List<Opt> opts = new ArrayList<>();
        for (int i = 0; i < items.length; i++) opts.add(action(i, items[i]));
        showOptions(title, opts, (o, row) -> l.onClick(null, o.id));
    }

    private void showMessage(String title, String text) {
        int[] m = panelMetrics();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(15);
        tv.setLineSpacing(0, 1.2f);
        tv.setPadding(dp(6), 0, dp(6), dp(14));
        col.addView(tv);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        final Panel d = panelDialog(title, sv, (int) (m[1] * 0.85f));
        OptionRow ok = new OptionRow(action(0, "Entendido"));
        ok.setOnClickListener(v -> d.dismiss());
        col.addView(ok, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
        ok.requestFocus();
    }

    private void showInput(String title, String current, final StringCb cb) {
        int[] m = panelMetrics();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setHint("Nombre");
        et.setHintTextColor(TEXT_SECONDARY);
        et.setTextColor(TEXT_PRIMARY);
        et.setTextSize(18);
        et.setText(current);
        et.setPadding(dp(18), dp(12), dp(18), dp(12));
        et.setBackground(shape(0x1FFFFFFF, false, 14));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.bottomMargin = dp(12);
        col.addView(et, elp);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        final Panel d = panelDialog(title, sv, (int) (m[1] * 0.85f));

        OptionRow save = new OptionRow(action(0, "Guardar"));
        save.setOnClickListener(v -> {
            String n = clean(et.getText().toString());
            d.dismiss();
            if (n.length() > 0) cb.on(n);
        });
        OptionRow cancel = new OptionRow(action(1, "Cancelar"));
        cancel.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        col.addView(save, rlp);
        col.addView(cancel, rlp);
        d.show();
        et.requestFocus();
    }

    private Drawable selectorBackground(int radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, shape(0x4DFFFFFF, true, radiusDp));
        s.addState(new int[]{android.R.attr.state_selected}, shape(0x33FFFFFF, false, radiusDp));
        s.addState(new int[]{}, shape(0x00000000, false, radiusDp));
        return s;
    }

    private void mutateIcon(TextView t) {
        Drawable[] cd = t.getCompoundDrawables();
        if (cd[0] != null) cd[0].mutate();
    }

    private Drawable bubbleBackground() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x66121828);
        g.setCornerRadius(dp(40));
        g.setStroke(Math.max(1, dp(1)), 0x22FFFFFF);
        return g;
    }

    private Drawable tabSelector() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, shape(0xFFEDEAF7, false, 40));
        s.addState(new int[]{android.R.attr.state_selected}, shape(0x4DFFFFFF, false, 40));
        s.addState(new int[]{}, shape(0x00000000, false, 40));
        return s;
    }

    private GradientDrawable shape(int fill, boolean ring, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (ring) g.setStroke(Math.max(2, dp(2)), Color.WHITE);
        return g;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
