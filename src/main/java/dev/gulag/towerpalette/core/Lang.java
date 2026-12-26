package dev.gulag.towerpalette.core;

/** Inglese o italiano. I due testi stanno uno accanto all'altro dove servono: nessuna chiave da tenere allineata. */
public final class Lang {
    /** Lingua di questo client, scelta nelle impostazioni. */
    private static volatile boolean client;
    /** Sul thread del server vale la lingua di chi ha mandato la richiesta. */
    private static final ThreadLocal<Boolean> REQUEST = new ThreadLocal<>();

    private Lang() {}

    public static void client(boolean italian) { client = italian; }

    public static void request(boolean italian) { REQUEST.set(italian); }

    public static boolean italian() {
        Boolean request = REQUEST.get();
        return request != null ? request : client;
    }

    public static String t(String english, String italian) { return italian() ? italian : english; }
}
