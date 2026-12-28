package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Self test for the config upgrader and the hand hint logic. Needs the Paper API on the
 * classpath (YamlConfiguration / Menus refer to Bukkit types), but no running server.
 */
public final class ConfigMigratorSelfTest {

    private static int checks = 0;

    private static void check(boolean cond, String message) {
        checks++;
        if (!cond) throw new AssertionError("CHECK FAILED: " + message);
    }

    private static void eq(Object actual, Object expected, String message) {
        checks++;
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError("CHECK FAILED: " + message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void main(String[] args) throws Exception {
        testDeriveTemplate();
        testPerLanguageConfigKept();
        testLegacyWholePackConfig();
        testShaSectionKept();
        testHintLogic();
        System.out.println("CONFIG + HINT TESTS PASSED (" + checks + " checks)");
    }

    private static String template() throws Exception {
        try (InputStream in = ConfigMigratorSelfTest.class.getResourceAsStream("/config.yml")) {
            check(in != null, "bundled config.yml is on the classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static YamlConfiguration load(String text) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(text);
        return y;
    }

    private static void testDeriveTemplate() {
        eq(ConfigMigrator.deriveTemplate("https://kyzdmcserver.cn-nb1.rains3.com/UNO-ResourcePack.zip"),
                "https://kyzdmcserver.cn-nb1.rains3.com/UNO-ResourcePack-{language}.zip", "OSS whole pack -> template");
        eq(ConfigMigrator.deriveTemplate("https://github.com/llsgllsg/UNO/releases/download/v1.2.0/UNO-ResourcePack-1.2.0.zip"),
                "https://github.com/llsgllsg/UNO/releases/latest/download/UNO-ResourcePack-{language}.zip",
                "pinned GitHub release -> latest template");
        eq(ConfigMigrator.deriveTemplate("https://example.com/a/UNO-ResourcePack-{language}.zip"),
                "https://example.com/a/UNO-ResourcePack-{language}.zip", "template with placeholder kept");
        eq(ConfigMigrator.deriveTemplate("https://example.com/a/1.zip"), null, "merged server pack ignored");
        eq(ConfigMigrator.deriveTemplate(null), null, "null -> default");
        eq(ConfigMigrator.deriveTemplate("not a url"), null, "garbage -> default");
    }

    private static void testPerLanguageConfigKept() throws Exception {
        String old = String.join("\n",
                "language: en_us",
                "auto-merge-resource-pack:",
                "  enabled: true",
                "resource-pack:",
                "  enabled: true",
                "  language: auto",
                "  url-template: \"https://example.com/uno/UNO-ResourcePack-{language}.zip\"",
                "  github-url-template: \"https://github.com/llsgllsg/UNO/releases/download/v1.2.0/UNO-ResourcePack-{language}.zip\"",
                "  retry-minutes: 15",
                "  send-to-players: true",
                "  force: true",
                "  prompt: \"custom prompt\"",
                "update-check:",
                "  enabled: false",
                "  interval-minutes: 10",
                "");
        YamlConfiguration before = load(old);
        eq(before.getInt("config-version", 1), 1, "old file has no config-version -> v1");
        String migrated = ConfigMigrator.migrateText(template(), before);
        YamlConfiguration after = load(migrated);
        eq(after.getInt("config-version"), 2, "migrated config-version");
        eq(after.getString("language"), "en_us", "language kept");
        check(after.getBoolean("auto-merge-resource-pack.enabled"), "auto-merge kept");
        eq(after.getString("resource-pack.url-template"),
                "https://example.com/uno/UNO-ResourcePack-{language}.zip", "custom url template kept");
        eq(after.getString("resource-pack.github-url-template"),
                ConfigMigrator.DEFAULT_GITHUB_URL_TEMPLATE, "old pinned GitHub template -> latest default");
        eq(after.getLong("resource-pack.retry-minutes"), 15L, "retry-minutes kept");
        check(after.getBoolean("resource-pack.send-to-players"), "send-to-players kept");
        check(after.getBoolean("resource-pack.force"), "force kept");
        eq(after.getString("resource-pack.prompt"), "custom prompt", "prompt kept");
        check(!after.getBoolean("update-check.enabled"), "update-check kept off");
        eq(after.getLong("update-check.interval-minutes"), 10L, "update interval kept");
        check(migrated.contains("# UNO 插件配置"), "template comments are kept");
        check(migrated.contains("config-version: 2"), "config-version line present in text");
    }

    private static void testLegacyWholePackConfig() throws Exception {
        String old = String.join("\n",
                "language: de_de",
                "auto-merge-resource-pack:",
                "  enabled: false",
                "resource-pack:",
                "  enabled: true",
                "  url: \"https://kyzdmcserver.cn-nb1.rains3.com/UNO-ResourcePack.zip\"",
                "  github-url: \"https://github.com/llsgllsg/UNO/releases/download/v1.2.0/UNO-ResourcePack-1.2.0.zip\"",
                "  sha1: \"0123456789abcdef0123456789abcdef01234567\"",
                "  retry-minutes: 30",
                "");
        YamlConfiguration before = load(old);
        String migrated = ConfigMigrator.migrateText(template(), before);
        YamlConfiguration after = load(migrated);
        eq(after.getInt("config-version"), 2, "legacy -> v2");
        eq(after.getString("language"), "de_de", "language kept");
        eq(after.getString("resource-pack.url-template"),
                "https://kyzdmcserver.cn-nb1.rains3.com/UNO-ResourcePack-{language}.zip",
                "legacy OSS url -> per-language template");
        eq(after.getString("resource-pack.github-url-template"),
                ConfigMigrator.DEFAULT_GITHUB_URL_TEMPLATE, "legacy GitHub url -> latest template");
        check(!after.contains("resource-pack.url"), "old url key removed");
        check(!after.contains("resource-pack.github-url"), "old github-url key removed");
        check(!after.contains("resource-pack.sha1"), "whole-pack sha1 removed (language SHA-1s are built in)");
        check(after.getBoolean("resource-pack.enabled"), "resource-pack.enabled kept");
    }

    private static void testShaSectionKept() throws Exception {
        String old = String.join("\n",
                "language: zh_cn",
                "resource-pack:",
                "  enabled: true",
                "  url-template: \"https://mirror.example/UNO-ResourcePack-{language}.zip\"",
                "  sha1:",
                "    zh_cn: \"deadbeef\"",
                "    en_us: \"cafebabe\"",
                "");
        YamlConfiguration before = load(old);
        String migrated = ConfigMigrator.migrateText(template(), before);
        YamlConfiguration after = load(migrated);
        eq(after.getString("resource-pack.sha1.zh_cn"), "deadbeef", "zh_cn sha override kept");
        eq(after.getString("resource-pack.sha1.en_us"), "cafebabe", "en_us sha override kept");
        eq(after.getString("resource-pack.url-template"),
                "https://mirror.example/UNO-ResourcePack-{language}.zip", "url template kept with sha section");
        eq(after.getInt("config-version"), 2, "version set");
    }

    private static Card number(int n, Card.Suit s) {
        return new Card(Card.Family.NUMBER, s, n);
    }

    private static Card draw2(Card.Suit s) {
        return new Card(Card.Family.DRAW, s, -2);
    }

    private static Card wild4() {
        return new Card(Card.Family.DRAW, Card.Suit.WILD, -4);
    }

    private static CardGame setup(TableRuleConfig rules, Card top, int current, List<Card>... hands) {
        List<CardPlayer> players = new ArrayList<>();
        for (int i = 0; i < hands.length; i++) {
            CardPlayer p = new CardPlayer(UUID.randomUUID(), "P" + i);
            p.hand = new ArrayList<>(hands[i]);
            players.add(p);
        }
        CardGame g = new CardGame(players);
        g.topCard = top;
        g.currentPlayerIndex = current;
        g.currentPlayerPhase = CardGame.PlayerPhase.DISCARD_HAND;
        g.drawCount = 0;
        g.isAntiClockwise = false;
        g.isSkipping = false;
        g.forcePlayCard = null;
        g.roundId = 0;
        g.deck = new ArrayList<>();
        for (int i = 0; i < 60; i++) g.deck.add(number(1 + (i % 9), Card.Suit.values()[i % 4]));
        g.discardDeck = new ArrayList<>();
        return g;
    }

    private static void testHintLogic() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        CardGame g = setup(rules, number(5, Card.Suit.RED), 0,
                List.of(draw2(Card.Suit.RED), number(3, Card.Suit.GREEN)),
                List.of(number(2, Card.Suit.BLUE), wild4()),
                List.of(draw2(Card.Suit.RED), number(8, Card.Suit.GREEN)));
        CardPlayer p0 = g.players.get(0), p1 = g.players.get(1), p2 = g.players.get(2);
        check(Menus.canPlayNow(g, p0, p0.hand.get(0), rules, true), "my turn +2 is playable");
        check(g.playCard(p0, p0.hand.get(0), null, false, rules, null).shards.stream()
                .noneMatch(s -> s.kind == cn.llsgllsg.uno.plugin.game.Shard.Kind.REJECTION), "+2 plays");
        eq(g.drawCount, 2, "pending +2");
        // Hint for the victim: only stackable draw cards, never a plain card.
        check(!Menus.canPlayNow(g, p1, p1.hand.get(0), rules, true), "victim's plain card is not playable");
        check(Menus.canPlayNow(g, p1, p1.hand.get(1), rules, true), "victim's +4 can stack on +2");
        // Hint for a bystander: the identical +2 must NOT be shown as 可抢出 during the penalty.
        check(!Menus.canPlayNow(g, p2, p2.hand.get(0), rules, false), "no cut-in hint during pending penalty");
        // Without a pending penalty the same card is a valid cut-in hint again.
        CardGame h = setup(rules, draw2(Card.Suit.RED), 0,
                List.of(number(3, Card.Suit.GREEN)),
                List.of(number(2, Card.Suit.BLUE)),
                List.of(draw2(Card.Suit.RED), number(8, Card.Suit.GREEN)));
        CardPlayer h2 = h.players.get(2);
        check(Menus.canPlayNow(h, h2, h2.hand.get(0), rules, false), "identical +2 cut-in hint when no penalty pending");
        // With stacking off, even a draw card is not playable during the penalty.
        TableRuleConfig noStack = rules.withToggle(0);
        CardGame k = setup(noStack, draw2(Card.Suit.RED), 0,
                List.of(number(3, Card.Suit.GREEN)),
                List.of(wild4(), number(2, Card.Suit.BLUE)));
        k.drawCount = 2;
        CardPlayer k1 = k.players.get(1);
        check(!Menus.canPlayNow(k, k1, k1.hand.get(0), noStack, true), "no stacking -> +4 hint is off");
    }
}
