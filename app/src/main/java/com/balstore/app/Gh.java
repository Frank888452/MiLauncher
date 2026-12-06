package com.balstore.app;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class Gh {

    public interface Status {
        void say(String s);
    }

    interface Edit {
        void apply(JSONArray apps) throws Exception;
    }

    static String api(String path) {
        return "https://api.github.com/repos/" + Config.OWNER + "/" + Config.REPO + path;
    }

    static String errMsg(String what, Net.Resp r) {
        String m = r.body;
        try {
            m = new JSONObject(r.body).optString("message", r.body);
        } catch (Exception ignored) {
        }
        if (m != null && m.length() > 300) m = m.substring(0, 300);
        return what + " falló (HTTP " + r.code + "): " + m;
    }

    /** Devuelve null si el token sirve, o un texto con el problema. */
    public static String checkToken(String token) throws IOException {
        Net.Resp r = Net.send("GET", api(""), token, null);
        if (r.code == 200) return null;
        if (r.code == 401) return "El token no es válido o venció.";
        if (r.code == 404) {
            return "No encuentro el repositorio " + Config.OWNER + "/" + Config.REPO
                    + " con ese token. Revisá el nombre en Config.java y que el token tenga acceso a ese repo.";
        }
        return errMsg("Verificar token", r);
    }

    /** Devuelve el texto de apps.json ("" si todavia no existe). Lanza error si no hay conexion. */
    public static String fetchCatalogRaw() throws Exception {
        String url = "https://raw.githubusercontent.com/" + Config.OWNER + "/" + Config.REPO + "/"
                + Config.BRANCH + "/" + Config.CATALOG_FILE + "?t=" + System.currentTimeMillis();
        Net.Resp r = Net.get(url, null);
        if (r.code == 404) return "";
        if (r.code != 200) throw new IOException("El catálogo respondió HTTP " + r.code);
        return r.body;
    }

    public static List<AppEntry> fetchCatalog() throws Exception {
        return parse(fetchCatalogRaw());
    }

    static List<AppEntry> parse(String body) throws JSONException {
        List<AppEntry> list = new ArrayList<>();
        if (body == null || body.trim().length() == 0) return list;
        JSONArray arr = new JSONObject(body).optJSONArray("apps");
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            AppEntry a = new AppEntry();
            a.id = o.optString("id", "");
            a.name = o.optString("name", a.id);
            a.versionName = o.optString("versionName", "?");
            a.versionCode = o.optLong("versionCode", 0);
            a.description = o.optString("description", "");
            a.apk = o.optString("apk", "");
            a.icon = o.optString("icon", "");
            a.size = o.optLong("size", 0);
            // las entradas viejas sin fecha usan su posicion: las de mas abajo son mas recientes
            a.updatedAt = o.optLong("updatedAt", i);
            a.addedAt = o.optLong("addedAt", 0);
            a.account = o.optInt("account", 0);
            a.vpn = o.optInt("vpn", 0);
            a.device = o.optInt("device", 0);
            a.rating = o.optInt("rating", 0);
            a.badge = o.optInt("badge", 0);
            if (a.id.length() > 0) list.add(a);
        }
        // mas reciente primero (el sort es estable)
        Collections.sort(list, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry x, AppEntry y) {
                return Long.compare(y.updatedAt, x.updatedAt);
            }
        });
        return list;
    }

    /** Lee apps.json con la API, le aplica un cambio y lo vuelve a guardar. */
    static void editCatalog(String token, String message, Edit edit) throws Exception {
        String path = "/contents/" + Config.CATALOG_FILE;
        Net.Resp g = Net.send("GET", api(path + "?ref=" + Config.BRANCH), token, null);
        String sha = null;
        JSONObject root = new JSONObject();
        if (g.code == 200) {
            JSONObject o = new JSONObject(g.body);
            sha = o.getString("sha");
            String enc = o.optString("content", "");
            String text = new String(Base64.decode(enc, Base64.DEFAULT), "UTF-8").trim();
            if (text.length() > 0) root = new JSONObject(text);
        } else if (g.code != 404) {
            throw new IOException(errMsg("Leer el catálogo", g));
        }
        JSONArray arr = root.optJSONArray("apps");
        if (arr == null) {
            arr = new JSONArray();
            root.put("apps", arr);
        }
        edit.apply(arr);

        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("content", Base64.encodeToString(root.toString(2).getBytes("UTF-8"), Base64.NO_WRAP));
        body.put("branch", Config.BRANCH);
        if (sha != null) body.put("sha", sha);
        Net.Resp p = Net.send("PUT", api(path), token, body.toString());
        if (p.code != 200 && p.code != 201) throw new IOException(errMsg("Guardar el catálogo", p));
    }

    /** Sube el icono a icons/<paquete>.png dentro del repo del catalogo y devuelve su URL. */
    static String uploadIcon(String token, String pkg, long vc, byte[] png) throws Exception {
        String path = "/contents/icons/" + pkg + ".png";
        Net.Resp g = Net.send("GET", api(path + "?ref=" + Config.BRANCH), token, null);
        String sha = null;
        if (g.code == 200) sha = new JSONObject(g.body).optString("sha", null);
        JSONObject b = new JSONObject();
        b.put("message", "BalStore: icono " + pkg);
        b.put("content", Base64.encodeToString(png, Base64.NO_WRAP));
        b.put("branch", Config.BRANCH);
        if (sha != null) b.put("sha", sha);
        Net.Resp p = Net.send("PUT", api(path), token, b.toString());
        if (p.code != 200 && p.code != 201) throw new IOException(errMsg("Subir el ícono", p));
        return "https://raw.githubusercontent.com/" + Config.OWNER + "/" + Config.REPO + "/"
                + Config.BRANCH + "/icons/" + pkg + ".png?v=" + vc;
    }

    /**
     * Publica un APK. Si replaceId no es null, reemplaza esa entrada del catalogo
     * (aunque el paquete o el codigo de version no coincidan).
     */
    public static void publish(String token, final File apk, final String pkg, final String label,
                               final String vn, final long vc, final String desc,
                               final int account, final int vpn, final int device,
                               final int rating, final int badge,
                               byte[] iconPng, final String replaceId,
                               Net.Progress prog, Status st) throws Exception {
        final String tag = pkg + "-" + vc;
        String assetName = pkg + "-" + vc + ".apk";

        // 1) release (se crea o se reutiliza si ya existia esa version)
        st.say("Preparando el release…");
        Net.Resp r = Net.send("GET", api("/releases/tags/" + tag), token, null);
        JSONObject rel;
        if (r.code == 200) {
            rel = new JSONObject(r.body);
        } else if (r.code == 404) {
            JSONObject b = new JSONObject();
            b.put("tag_name", tag);
            b.put("name", label + " " + vn);
            b.put("body", "Subido con BalStore");
            Net.Resp c = Net.send("POST", api("/releases"), token, b.toString());
            if (c.code != 201) throw new IOException(errMsg("Crear el release", c));
            rel = new JSONObject(c.body);
        } else {
            throw new IOException(errMsg("Buscar el release", r));
        }

        // si ya habia un APK con el mismo nombre, se borra para reemplazarlo
        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (assetName.equals(a.optString("name"))) {
                    Net.send("DELETE", api("/releases/assets/" + a.getLong("id")), token, null);
                }
            }
        }

        // 2) subir el APK
        st.say("Subiendo APK… 0%");
        String upUrl = "https://uploads.github.com/repos/" + Config.OWNER + "/" + Config.REPO
                + "/releases/" + rel.getLong("id") + "/assets?name=" + assetName;
        Net.Resp up = Net.uploadFile(upUrl, token, apk, "application/vnd.android.package-archive", prog);
        if (up.code != 201) throw new IOException(errMsg("Subir el APK", up));
        final String url = new JSONObject(up.body).getString("browser_download_url");

        // 3) icono (si falla, no frena la publicacion)
        String iconTmp = "";
        if (iconPng != null && iconPng.length > 0) {
            st.say("Subiendo el ícono…");
            try {
                iconTmp = uploadIcon(token, pkg, vc, iconPng);
            } catch (Exception ignored) {
                iconTmp = "";
            }
        }
        final String iconUrl = iconTmp;

        // 4) actualizar apps.json
        st.say("Actualizando el catálogo…");
        editCatalog(token, "BalStore: " + label + " " + vn, new Edit() {
            @Override
            public void apply(JSONArray arr) throws Exception {
                String lookup = replaceId != null ? replaceId : pkg;
                int idx = -1;
                for (int i = 0; i < arr.length(); i++) {
                    if (lookup.equals(arr.getJSONObject(i).optString("id"))) idx = i;
                }
                if (idx < 0) {
                    for (int i = 0; i < arr.length(); i++) {
                        if (pkg.equals(arr.getJSONObject(i).optString("id"))) idx = i;
                    }
                }
                // evitar dos entradas con el mismo paquete
                for (int i = 0; i < arr.length(); i++) {
                    if (i != idx && pkg.equals(arr.getJSONObject(i).optString("id"))) {
                        throw new IOException("Ya hay otra app en la tienda con el paquete " + pkg);
                    }
                }
                JSONObject old = idx >= 0 ? arr.getJSONObject(idx) : null;
                String name = label;
                String icon = iconUrl;
                if (old != null) {
                    String on = old.optString("name", "");
                    if (on.length() > 0) name = on;
                    if (icon.length() == 0) icon = old.optString("icon", "");
                }
                long now = System.currentTimeMillis();
                JSONObject e = new JSONObject();
                e.put("id", pkg);
                e.put("name", name);
                e.put("versionName", vn);
                e.put("versionCode", vc);
                e.put("description", desc);
                e.put("apk", url);
                e.put("icon", icon);
                e.put("size", apk.length());
                e.put("updatedAt", now);
                e.put("addedAt", old != null ? old.optLong("addedAt", 0) : now);
                e.put("account", account);
                e.put("vpn", vpn);
                e.put("device", device);
                e.put("rating", rating);
                e.put("badge", badge);
                if (idx >= 0) arr.put(idx, e);
                else arr.put(e);
            }
        });
    }

    public static void updateMeta(String token, final String id, final String name, final String desc,
                                  final int account, final int vpn, final int device, final int rating) throws Exception {
        editCatalog(token, "BalStore: editar " + name, new Edit() {
            @Override
            public void apply(JSONArray arr) throws Exception {
                boolean found = false;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    if (id.equals(o.optString("id"))) {
                        o.put("name", name);
                        o.put("description", desc);
                        o.put("account", account);
                        o.put("vpn", vpn);
                        o.put("device", device);
                        o.put("rating", rating);
                        found = true;
                    }
                }
                if (!found) throw new IOException("No encontré esa app en el catálogo");
            }
        });
    }

    public static void remove(String token, final String id) throws Exception {
        editCatalog(token, "BalStore: quitar " + id, new Edit() {
            @Override
            public void apply(JSONArray arr) throws Exception {
                for (int i = arr.length() - 1; i >= 0; i--) {
                    if (id.equals(arr.getJSONObject(i).optString("id"))) arr.remove(i);
                }
            }
        });
    }
}
