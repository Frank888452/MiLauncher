package com.milauncher.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.List;

/**
 * Cierra apps desde la pantalla de información de Ajustes: toca «Forzar detención» y «Aceptar».
 * Solo recibe eventos de las pantallas de Ajustes (ver accessibility_config.xml) y solo trabaja
 * cuando el launcher le encarga una lista; el resto del tiempo no hace nada.
 */
public class CloseService extends AccessibilityService {

    static volatile CloseService instance;

    private static final String[] FORCE_TEXTS = {"Forzar detención", "Forzar detencion", "Force stop"};
    private static final String[] OK_TEXTS = {"Aceptar", "OK", "Aceptar "};

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private boolean running;
    private int step; // 0 = libre, 1 = buscando «Forzar detención», 2 = esperando la confirmación
    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            afterApp();
        }
    };

    /** Encarga cerrar estas apps. Devuelve false si el servicio no está activo. */
    static boolean enqueue(final List<String> pkgs) {
        final CloseService s = instance;
        if (s == null) return false;
        s.h.post(new Runnable() {
            @Override
            public void run() {
                s.add(pkgs);
            }
        });
        return true;
    }

    private void add(List<String> pkgs) {
        for (String p : pkgs) {
            String low = p.toLowerCase();
            if (p.equals(getPackageName()) || low.contains("vpn")) continue; // nunca estas
            if (!queue.contains(p)) queue.add(p);
        }
        if (!running) next();
    }

    private void next() {
        String pkg = queue.poll();
        if (pkg == null) {
            running = false;
            step = 0;
            performGlobalAction(GLOBAL_ACTION_HOME);
            return;
        }
        running = true;
        step = 1;
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
            h.removeCallbacks(timeout);
            h.postDelayed(timeout, 7000); // si algo no aparece, seguimos con la próxima
        } catch (Exception e) {
            afterApp();
        }
    }

    private void afterApp() {
        h.removeCallbacks(timeout);
        if (!running) return;
        step = 0;
        performGlobalAction(GLOBAL_ACTION_BACK);
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                next();
            }
        }, 700);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!running || step == 0) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        if (step == 2) {
            AccessibilityNodeInfo ok = null;
            List<AccessibilityNodeInfo> byId = root.findAccessibilityNodeInfosByViewId("android:id/button1");
            if (byId != null && !byId.isEmpty()) ok = byId.get(0);
            if (ok == null) ok = clickableByText(root, OK_TEXTS);
            if (ok != null) {
                step = 0;
                ok.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                h.removeCallbacks(timeout);
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        afterApp();
                    }
                }, 500);
            }
            return;
        }
        AccessibilityNodeInfo btn = clickableByText(root, FORCE_TEXTS);
        if (btn == null) return;
        if (btn.isEnabled()) {
            step = 2;
            btn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            h.removeCallbacks(timeout);
            h.postDelayed(timeout, 5000);
        } else {
            afterApp(); // el botón está apagado: la app no estaba abierta
        }
    }

    private AccessibilityNodeInfo clickableByText(AccessibilityNodeInfo root, String[] texts) {
        for (String t : texts) {
            List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(t);
            if (found == null) continue;
            for (AccessibilityNodeInfo n : found) {
                AccessibilityNodeInfo c = n;
                while (c != null && !c.isClickable()) c = c.getParent();
                if (c != null) return c;
            }
        }
        return null;
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        running = false;
        queue.clear();
        h.removeCallbacksAndMessages(null);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
