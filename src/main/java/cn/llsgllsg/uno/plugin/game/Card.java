package cn.llsgllsg.uno.plugin.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Port of the UNO {@code Card} class. Pure logic, no server dependency.
 */
public class Card implements Comparable<Card> {

    public enum Suit {
        RED(0xD32F2F, "红"),
        YELLOW(0xE0A800, "黄"),
        GREEN(0x2E9B3B, "绿"),
        BLUE(0x2A6FD6, "蓝"),
        WILD(0x1E1A19, "转色");

        public final int rgb;
        public final String cn;

        Suit(int rgb, String cn) {
            this.rgb = rgb;
            this.cn = cn;
        }

        public String hex() {
            return String.format("#%02x%02x%02x", (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
        }

        public static Suit parse(String s) {
            if (s == null) return null;
            return switch (s.trim().toLowerCase(java.util.Locale.ROOT)) {
                case "red", "r", "红", "红石" -> RED;
                case "yellow", "y", "黄", "黄金" -> YELLOW;
                case "green", "g", "绿", "宝石" -> GREEN;
                case "blue", "b", "蓝", "钻石" -> BLUE;
                default -> null;
            };
        }
    }

    public enum Family {
        NUMBER, SKIP, REVERSE, DRAW
    }

    public Family family;
    public Suit suit;
    public int number;
    public Card equivCard;

    public Card(Family family, Suit suit, int number, Card equivCard) {
        this.family = family;
        this.suit = suit;
        this.number = number;
        this.equivCard = equivCard;
    }

    public Card(Family family, Suit suit, int number) {
        this(family, suit, number, null);
    }

    public static ArrayList<Card> createDeck() {
        ArrayList<Card> deck = new ArrayList<>();
        for (Suit suit : Suit.values()) {
            if (suit == Suit.WILD) continue;
            for (int i = 0; i <= 9; i++) deck.add(new Card(Family.NUMBER, suit, i));
            for (int i = 1; i <= 9; i++) deck.add(new Card(Family.NUMBER, suit, i));
        }
        for (Suit suit : Suit.values()) {
            if (suit == Suit.WILD) continue;
            for (int i = 0; i < 2; i++) {
                deck.add(new Card(Family.SKIP, suit, -101));
                deck.add(new Card(Family.REVERSE, suit, -102));
                deck.add(new Card(Family.DRAW, suit, -2));
            }
        }
        for (int i = 0; i < 4; i++) {
            deck.add(new Card(Family.NUMBER, Suit.WILD, -1));
            deck.add(new Card(Family.DRAW, Suit.WILD, -4));
        }
        return deck;
    }

    public boolean canPlayOn(Card topCard) {
        if (equivCard != null) return equivCard.canPlayOn(topCard);
        if (topCard.equivCard != null) return canPlayOn(topCard.equivCard);

        if (topCard.family == Family.DRAW) {
            // A pending draw penalty can only be stacked with another draw card:
            // +2 on +2, +4 on +4, and +4 on +2.
            if (family != Family.DRAW) return false;
            if (number == topCard.number) return true;
            return number == -4 && topCard.number == -2;
        }
        if (suit == Suit.WILD) {
            // Wild cards can be played on any card.
            return true;
        }
        return suit == topCard.suit || number == topCard.number;
    }

    public Card withEquivFamily(Family equivFamily) {
        return new Card(family, suit, number, new Card(equivFamily, getEquivSuit(), number));
    }

    public Card withEquivSuit(Suit equivSuit) {
        return new Card(family, suit, number, new Card(getEquivFamily(), equivSuit, number));
    }

    /**
     * After the penalty of a Draw 2 / Wild Draw 4 has been drawn, the card stays on top
     * but behaves as a plain colored card (its color is the chosen color for Wild Draw 4).
     * The number is replaced with a sentinel that no real card carries, so a +2 / +4 can
     * never be played "by number" regardless of its color.
     */
    public static final int RESOLVED_DRAW_NUMBER = -1000;

    public Card withPenaltyResolved() {
        return new Card(family, suit, number,
                new Card(Family.NUMBER, getEquivSuit(), RESOLVED_DRAW_NUMBER));
    }

    public Family getEquivFamily() {
        return equivCard == null ? family : equivCard.family;
    }

    public Suit getEquivSuit() {
        return equivCard == null ? suit : equivCard.suit;
    }

    public Card eraseEquiv() {
        return new Card(family, suit, number);
    }

    public boolean isWildDrawFour() {
        return suit == Suit.WILD && family == Family.DRAW;
    }

    /** Chinese display name, e.g. "红 7", "蓝 跳过", "转色", "转色 +4", "转色→红". */
    public String displayName() {
        if (equivCard != null) {
            if (suit == Suit.WILD) {
                return family == Family.DRAW ? "转色 +4→" + equivCard.suit.cn : "转色→" + equivCard.suit.cn;
            }
        }
        if (suit == Suit.WILD) {
            return family == Family.DRAW ? "转色 +4" : "转色";
        }
        return suit.cn + " " + switch (family) {
            case NUMBER -> String.valueOf(number);
            case SKIP -> "跳过";
            case REVERSE -> "反转";
            case DRAW -> "+" + (-number);
        };
    }

    /** The color used to draw this card (wild cards take the chosen color when present). */
    public Suit displaySuit() {
        if (suit == Suit.WILD) return equivCard != null ? equivCard.suit : Suit.WILD;
        return suit;
    }

    /** Stable face identifier also used by the resource pack generator. */
    public String faceId() {
        if (suit == Suit.WILD) return family == Family.DRAW ? "wild_draw4" : "wild";
        String s = suit.name().toLowerCase(java.util.Locale.ROOT);
        return switch (family) {
            case NUMBER -> s + "_" + number;
            case SKIP -> s + "_skip";
            case REVERSE -> s + "_reverse";
            case DRAW -> s + "_draw2";
        };
    }

    /** All face ids in the fixed order used by custom model data 1..54. */
    public static final List<String> FACE_IDS;

    static {
        List<String> ids = new ArrayList<>();
        for (Suit suit : new Suit[]{Suit.RED, Suit.YELLOW, Suit.GREEN, Suit.BLUE}) {
            String s = suit.name().toLowerCase(java.util.Locale.ROOT);
            for (int i = 0; i <= 9; i++) ids.add(s + "_" + i);
            ids.add(s + "_skip");
            ids.add(s + "_reverse");
            ids.add(s + "_draw2");
        }
        ids.add("wild");
        ids.add("wild_draw4");
        FACE_IDS = List.copyOf(ids);
    }

    public static final int MODEL_BACK = 55;
    public static final int MODEL_HAND_ICON = 56;

    /** Custom model data value (1..54) for this card face. */
    public int modelId() {
        return FACE_IDS.indexOf(faceId()) + 1;
    }

    public String serialize() {
        return suit.name() + ":" + family.name() + ":" + number;
    }

    public static Card parse(String s) {
        String[] p = s.split(":");
        return new Card(Family.valueOf(p[1]), Suit.valueOf(p[0]), Integer.parseInt(p[2]));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Card card = (Card) o;
        return number == card.number && family == card.family && suit == card.suit;
    }

    @Override
    public int hashCode() {
        return suit.ordinal() << 16 | family.ordinal() << 8 | (number + 128);
    }

    @Override
    public int compareTo(Card o) {
        return Integer.compare(hashCode(), o.hashCode());
    }

    @Override
    public String toString() {
        String base = suit.name() + "_" + family.name() + (family == Family.NUMBER ? "_" + number : "");
        if (equivCard != null) {
            base += "(equiv=" + equivCard.suit.name() + "_" + equivCard.family.name() + ")";
        }
        return base;
    }

    public static boolean sameCard(Card a, Card b) {
        return Objects.equals(a, b);
    }
}
