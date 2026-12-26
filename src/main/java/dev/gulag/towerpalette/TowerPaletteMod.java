package dev.gulag.towerpalette;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.gulag.towerpalette.server.TowerServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Parte comune. Cio' che cambia tra i loader sta in Platform e nelle classi d'ingresso, cio' che cambia tra le versioni di Minecraft in McVersion e PlatformScreen. */
public final class TowerPaletteMod {
    public static final String MOD_ID = "towerpalette";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    /** Un solo canale: richiesta JSON dal client, risposta JSON dal server con lo stesso "req". */
    public static final Identifier CHANNEL = new Identifier(MOD_ID, "rpc");
    public static final int MAX_REQUEST = 32000;
    public static final int MAX_RESPONSE = 900_000;

    private TowerPaletteMod() {}

    /** Richiesta arrivata da un client. Va chiamata sul thread del server. */
    public static void receive(ServerPlayerEntity player, String text) {
        JsonObject req;
        int id;
        try {
            req = JsonParser.parseString(text).getAsJsonObject();
            id = req.get("req").getAsInt();
        } catch (JsonParseException | IllegalStateException | NullPointerException | NumberFormatException e) {
            LOGGER.warn("Richiesta non valida da {}", player.getGameProfile().getName());
            return;
        }
        TowerServer.handle(player, req, response -> {
            response.addProperty("req", id);
            if (!player.isDisconnected()) Platform.sendToClient(player, response.toString());
        });
    }
}
