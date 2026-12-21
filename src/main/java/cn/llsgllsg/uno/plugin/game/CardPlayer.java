package cn.llsgllsg.uno.plugin.game;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Port of the UNO {@code CardPlayer}. A bot is simply a CardPlayer with a non-null {@link #bot}.
 */
public class CardPlayer {

    public UUID uuid;
    public String name;
    public ArrayList<Card> hand = new ArrayList<>();
    public boolean hasShoutedUno = false;
    public int swapGeneration = 0;
    /** Non-null when this seat is controlled by the built-in AI. */
    public AutoPlayer bot = null;
    /**
     * True when the human player of this seat is offline and an AI is playing in their place.
     * Unlike an ordinary bot, the seat is not persisted as a bot: the human may come back.
     */
    public boolean takeover = false;

    public CardPlayer(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public boolean isBot() {
        return bot != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        return uuid.equals(((CardPlayer) o).uuid);
    }

    @Override
    public int hashCode() {
        return uuid.hashCode();
    }

    @Override
    public String toString() {
        return name + "(" + uuid + ")";
    }
}
