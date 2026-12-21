package cn.llsgllsg.uno.plugin;

/**
 * The four seats around a table, in clockwise order (as seen from above with north up).
 */
public enum Seat {
    NORTH("北", 0, -1),
    EAST("东", 1, 0),
    SOUTH("南", 0, 1),
    WEST("西", -1, 0);

    public final String cn;
    public final int dx;
    public final int dz;

    Seat(String cn, int dx, int dz) {
        this.cn = cn;
        this.dx = dx;
        this.dz = dz;
    }

    public Seat clockwise() {
        return values()[(ordinal() + 1) % 4];
    }

    public static Seat parse(String s) {
        if (s == null) return null;
        return switch (s.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "n", "north", "北" -> NORTH;
            case "e", "east", "东" -> EAST;
            case "s", "south", "南" -> SOUTH;
            case "w", "west", "西" -> WEST;
            default -> null;
        };
    }
}
