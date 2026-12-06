package com.balstore.app;

public class AppEntry {
    public String id = "";
    public String name = "";
    public String versionName = "";
    public String description = "";
    public String apk = "";
    public String icon = "";
    public long versionCode = 0;
    public long size = 0;
    public long updatedAt = 0;
    public long addedAt = 0;
    public int account = 0;   // 0 sin definir, 1 sin cuenta, 2 necesita cuenta
    public int vpn = 0;       // 0 sin definir, 1 sin VPN, 2 necesita VPN
    public int device = 0;    // 0 sin definir, 1 celular, 2 TV, 3 ambos
    public int rating = 0;    // 0 sin calificar, 1 a 10
    public int badge = 0;     // 0 sin aviso, 1 nueva, 2 actualizacion
}
