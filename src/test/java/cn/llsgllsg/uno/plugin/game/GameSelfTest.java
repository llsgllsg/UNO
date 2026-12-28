package cn.llsgllsg.uno.plugin.game;

import cn.llsgllsg.uno.plugin.game.Card.Family;
import cn.llsgllsg.uno.plugin.game.Card.Suit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-logic self test for the ported game layer (no Bukkit needed).
 * Run: java -cp target/classes;target/test-classes cn.llsgllsg.uno.plugin.game.GameSelfTest
 */
public final class GameSelfTest {

    private static int checks = 0;

    private static void check(boolean cond, String message) {
        checks++;
        if (!cond) {
            throw new AssertionError("CHECK FAILED: " + message);
        }
    }

    private static void eq(Object actual, Object expected, String message) {
        checks++;
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError("CHECK FAILED: " + message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void main(String[] args) {
        testDeck();
        testDeckFaces();
        testRuleMask();
        testSkipAndReverse();
        testDrawStacking();
        testWildAndColor();
        testSevenSwap();
        testZeroRotate();
        testUnoShoutAndDoubt();
        testCutIn();
        testPenaltyEdgeCases();
        testForcePlayAndDrawUntilMatch();
        testWildDrawFourRestriction();
        testDeckExhaustionPanic();
        testInvalidPlays();
        int simulated = testSimulations();
        System.out.println("ALL TESTS PASSED (" + checks + " checks, " + simulated + " simulated games)");
    }

    // ------------------------------------------------------------------ basics

    private static void testDeck() {
        ArrayList<Card> deck = Card.createDeck();
        eq(deck.size(), 108, "deck size");
        Map<String, Integer> counts = new HashMap<>();
        for (Card c : deck) counts.merge(c.serialize(), 1, Integer::sum);
        for (Suit s : new Suit[]{Suit.RED, Suit.YELLOW, Suit.GREEN, Suit.BLUE}) {
            eq(counts.get(new Card(Family.NUMBER, s, 0).serialize()), 1, "one zero of " + s);
            for (int i = 1; i <= 9; i++) eq(counts.get(new Card(Family.NUMBER, s, i).serialize()), 2, "two of " + s + i);
            eq(counts.get(new Card(Family.SKIP, s, -101).serialize()), 2, "two skips of " + s);
            eq(counts.get(new Card(Family.REVERSE, s, -102).serialize()), 2, "two reverses of " + s);
            eq(counts.get(new Card(Family.DRAW, s, -2).serialize()), 2, "two draw2 of " + s);
        }
        eq(counts.get(new Card(Family.NUMBER, Suit.WILD, -1).serialize()), 4, "four wilds");
        eq(counts.get(new Card(Family.DRAW, Suit.WILD, -4).serialize()), 4, "four wild draw4");
        // serialize / parse round trip
        for (Card c : deck) {
            Card p = Card.parse(c.serialize());
            eq(p, c, "serialize roundtrip " + c);
        }
    }

    private static void testDeckFaces() {
        Set<String> ids = new HashSet<>();
        for (Card c : Card.createDeck()) {
            ids.add(c.faceId());
            int id = c.modelId();
            check(id >= 1 && id <= 54, "modelId range " + c + " -> " + id);
            check(c.displayName() != null && !c.displayName().isEmpty(), "displayName " + c);
        }
        eq(ids.size(), 54, "54 distinct faces");
        eq(Card.FACE_IDS.size(), 54, "FACE_IDS size");
        for (int i = 0; i < Card.FACE_IDS.size(); i++) {
            String face = Card.FACE_IDS.get(i);
            Card c = new Card(Family.NUMBER, Suit.RED, 0);
            // ensure FACE_IDS ordering is stable & unique
            check(!Card.FACE_IDS.subList(0, i).contains(face), "FACE_IDS unique at " + i);
            eq(c.modelId(), 1, "red_0 is model 1");
        }
        eq(Card.MODEL_BACK, 55, "back model id");
        eq(Card.MODEL_HAND_ICON, 56, "hand icon model id");
        // equivalence semantics
        Card top = new Card(Family.NUMBER, Suit.RED, 5);
        Card wildHand = new Card(Family.NUMBER, Suit.WILD, -1);
        check(wildHand.canPlayOn(top), "wild can be played on anything");
        Card wildBlue = wildHand.withEquivSuit(Suit.BLUE);
        check(new Card(Family.NUMBER, Suit.BLUE, 9).canPlayOn(wildBlue), "can play chosen color on wild");
        check(!new Card(Family.NUMBER, Suit.YELLOW, 9).canPlayOn(wildBlue), "cannot play other color on wild");
        check(!new Card(Family.NUMBER, Suit.GREEN, 5).canPlayOn(wildBlue), "wild has no number to match");
        // draw card stacking semantics
        Card topDraw2 = draw2(Suit.RED);
        check(draw2(Suit.RED).canPlayOn(topDraw2), "same +2 stacks");
        check(draw2(Suit.BLUE).canPlayOn(topDraw2), "any +2 stacks on +2");
        check(wild4().canPlayOn(topDraw2), "+4 can stack on +2");
        check(!skipCard(Suit.RED).canPlayOn(topDraw2), "skip cannot answer a draw card");
        Card frozenTake = topDraw2.withPenaltyResolved();
        check(number(9, Suit.RED).canPlayOn(frozenTake), "after accepting the draw, same color plays");
        check(!number(9, Suit.BLUE).canPlayOn(frozenTake), "after accepting the draw, other color number cannot play");
        check(skipCard(Suit.RED).canPlayOn(frozenTake), "after accepting the draw, red skip plays");
        check(!draw2(Suit.BLUE).canPlayOn(frozenTake), "after accepting the draw, another color +2 cannot match by number");
        check(draw2(Suit.RED).canPlayOn(frozenTake), "after accepting the draw, a same color +2 can still be played");
        Card wild4Chosen = wild4().withEquivSuit(Suit.BLUE);
        check(!number(9, Suit.BLUE).canPlayOn(wild4Chosen), "right after wild+4 only a draw card answers");
        check(wild4().canPlayOn(wild4Chosen), "wild+4 stacks on wild+4");
        check(!draw2(Suit.BLUE).canPlayOn(wild4Chosen), "+2 cannot stack on +4");
        Card wild4Taken = wild4Chosen.withPenaltyResolved();
        check(number(9, Suit.BLUE).canPlayOn(wild4Taken), "after accepting wild+4 draw, chosen color plays");
        check(!number(9, Suit.RED).canPlayOn(wild4Taken), "after accepting wild+4 draw, other color cannot play");
        check(wild4().canPlayOn(wild4Taken), "a wild+4 may still be played as a wild on the resolved color");
    }

    private static void testRuleMask() {
        TableRuleConfig d = TableRuleConfig.DEFAULT;
        eq(TableRuleConfig.fromMask(d.toMask()), d, "default mask roundtrip");
        for (int i = 0; i < TableRuleConfig.KEYS.length; i++) {
            TableRuleConfig t = d.withToggle(i);
            check(!t.equals(d), "toggle " + i + " changes config");
            eq(TableRuleConfig.fromMask(t.toMask()), t, "mask roundtrip after toggle " + i);
            for (int b = 0; b < TableRuleConfig.KEYS.length; b++) {
                if (b != i) eq(t.get(b), d.get(b), "other rule unchanged " + b);
            }
        }
    }

    // ----------------------------------------------------------- test helpers

    private static Card number(int n, Suit s) {
        return new Card(Family.NUMBER, s, n);
    }

    private static Card skipCard(Suit s) {
        return new Card(Family.SKIP, s, -101);
    }

    private static Card reverseCard(Suit s) {
        return new Card(Family.REVERSE, s, -102);
    }

    private static Card draw2(Suit s) {
        return new Card(Family.DRAW, s, -2);
    }

    private static Card wild() {
        return new Card(Family.NUMBER, Suit.WILD, -1);
    }

    private static Card wild4() {
        return new Card(Family.DRAW, Suit.WILD, -4);
    }

    @SafeVarargs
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
        for (int i = 0; i < 60; i++) g.deck.add(number(1 + (i % 9), Suit.values()[i % 4]));
        g.discardDeck = new ArrayList<>();
        return g;
    }

    private static boolean hasShard(ActionReport r, Shard.Kind kind) {
        for (Shard s : r.shards) if (s.kind == kind) return true;
        return false;
    }

    private static void noRejection(ActionReport r, String where) {
        for (Shard s : r.shards) {
            if (s.kind == Shard.Kind.REJECTION) throw new AssertionError("unexpected rejection at " + where + ": " + s.text);
        }
    }

    // ---------------------------------------------------------------- scenarios

    private static void testSkipAndReverse() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        // skip in a 3-player game: 0 plays skip on RED 5; player 1 is skipped; next is 2
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(skipCard(Suit.RED), number(3, Suit.GREEN)),
                List.of(number(2, Suit.RED)),
                List.of(number(7, Suit.RED)));
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "skip");
        check(hasShard(r, Shard.Kind.SKIP), "skip shard emitted");
        eq(g.currentPlayerIndex, 2, "player 1 skipped -> current is 2");
        check(g.topCard.family == Family.SKIP && g.topCard.suit == Suit.RED, "top is RED SKIP");

        // reverse with 3 players: 0 plays reverse -> direction flips, next is 2
        CardGame g2 = setup(rules, number(5, Suit.RED), 0,
                List.of(reverseCard(Suit.RED), number(3, Suit.GREEN)),
                List.of(number(2, Suit.RED)),
                List.of(number(7, Suit.RED)));
        p0 = g2.players.get(0);
        r = g2.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "reverse3");
        check(g2.isAntiClockwise, "direction is now anticlockwise");
        check(hasShard(r, Shard.Kind.REVERSE), "reverse shard emitted");
        eq(g2.currentPlayerIndex, 2, "3p reverse -> current is 2");

        // reverse with 2 players: acts like a skip, direction does not flip
        CardGame g3 = setup(rules, number(5, Suit.RED), 0,
                List.of(reverseCard(Suit.RED), number(3, Suit.GREEN)),
                List.of(number(2, Suit.RED)));
        p0 = g3.players.get(0);
        r = g3.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "reverse2");
        check(!g3.isAntiClockwise, "2p reverse keeps direction");
        eq(g3.currentPlayerIndex, 0, "2p reverse -> same player again");
        check(!hasShard(r, Shard.Kind.REVERSE), "2p reverse emits no reverse shard");
    }

    private static void testDrawStacking() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        CardPlayer p0;
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(3, Suit.GREEN)),
                List.of(draw2(Suit.BLUE), number(2, Suit.BLUE)),
                List.of(number(9, Suit.YELLOW), number(7, Suit.YELLOW)));
        p0 = g.players.get(0);
        ActionReport r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "draw2");
        eq(g.drawCount, 2, "drawCount after red +2");
        eq(g.currentPlayerIndex, 1, "next player after +2");
        p0 = g.players.get(1);
        r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "draw2 stack");
        eq(g.drawCount, 4, "stacked drawCount");
        eq(g.currentPlayerIndex, 2, "next player after stacked +2");
        // Player 2 has no draw card -> draw 4
        CardPlayer p2 = g.players.get(2);
        int handBefore = p2.hand.size();
        r = g.playNoCard(p2, rules);
        noRejection(r, "take stacked penalty");
        eq(p2.hand.size(), handBefore + 4, "drew 4");
        eq(g.drawCount, 0, "drawCount reset after drawing");
        eq(g.currentPlayerPhase, CardGame.PlayerPhase.DISCARD_HAND, "taking a penalty ends the turn");
        eq(g.currentPlayerIndex, 0, "turn passes on after the penalty draw");
        check(hasShard(r, Shard.Kind.DRAW), "draw shard");
        // drawn top equivalence is reset to NUMBER so color plays are possible again
        eq(g.topCard.getEquivFamily(), Family.NUMBER, "equivalence reset after penalty draw");
        // the resolved +2 is a plain BLUE card now: a different-colored +2 is NOT playable on it
        CardGame gRes = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(8, Suit.GREEN)),
                List.of(draw2(Suit.BLUE), number(2, Suit.BLUE)));
        CardPlayer r0 = gRes.players.get(0);
        gRes.playCard(r0, r0.hand.get(0), null, false, rules, null);
        CardPlayer r1 = gRes.players.get(1);
        noRejection(gRes.playNoCard(r1, rules), "penalty draw");
        eq(gRes.currentPlayerIndex, 0, "penalty draw consumed the turn");
        ActionReport wrongColor = gRes.playCard(r0, r0.hand.get(0), null, false, rules, null);
        check(hasShard(wrongColor, Shard.Kind.REJECTION), "+2 of another color cannot use the resolved +2 by number");

        // stacking disabled: drawCount > 0 blocks playing cards
        TableRuleConfig ns = TableRuleConfig.DEFAULT.withToggle(0);
        check(!ns.stackingEnabled(), "toggle 0 disables stacking");
        CardGame g2 = setup(ns, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(3, Suit.GREEN)),
                List.of(draw2(Suit.BLUE), number(2, Suit.BLUE)));
        p0 = g2.players.get(0);
        g2.playCard(p0, p0.hand.get(0), null, false, ns, null);
        p0 = g2.players.get(1);
        ActionReport blocked = g2.playCard(p0, p0.hand.get(0), null, false, ns, null);
        check(hasShard(blocked, Shard.Kind.REJECTION), "must draw first when stacking disabled");
        eq(blocked.shards.get(0).text, "你必须先摸牌。", "exact rejection text");
        noRejection(g2.playNoCard(p0, ns), "draw 2 without stacking");
        eq(p0.hand.size(), 4, "drew 2 with stacking off");
        eq(g2.currentPlayerIndex, 0, "turn passes after penalty with stacking off");

        // stacking: pending penalty only allows other draw cards, never a color/number play
        CardGame g3 = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(3, Suit.GREEN)),
                List.of(wild(), number(2, Suit.RED)),
                List.of(number(9, Suit.YELLOW)));
        p0 = g3.players.get(0);
        g3.playCard(p0, p0.hand.get(0), null, false, rules, null);
        CardPlayer q1 = g3.players.get(1);
        ActionReport wildDuringPenalty = g3.playCard(q1, q1.hand.get(0), Suit.GREEN, false, rules, null);
        check(hasShard(wildDuringPenalty, Shard.Kind.REJECTION), "wild cannot dodge a pending +2");
        eq(wildDuringPenalty.shards.get(0).text, "现在必须打出可叠加的抽牌，或者摸牌。", "stacking-only text");
        ActionReport numberDuringPenalty = g3.playCard(q1, q1.hand.get(1), null, false, rules, null);
        check(hasShard(numberDuringPenalty, Shard.Kind.REJECTION), "matching number cannot dodge a pending +2");

        // +4 can stack on +2; the accumulated penalty is 6 and the turn then ends
        CardGame g4 = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(8, Suit.GREEN)),
                List.of(wild4(), number(8, Suit.GREEN)),
                List.of(number(9, Suit.YELLOW)));
        p0 = g4.players.get(0);
        g4.playCard(p0, p0.hand.get(0), null, false, rules, null);
        CardPlayer s1 = g4.players.get(1);
        ActionReport stack4 = g4.playCard(s1, s1.hand.get(0), Suit.GREEN, false, rules, null);
        noRejection(stack4, "+4 stacks on +2");
        eq(g4.drawCount, 6, "accumulated penalty 2+4");
        eq(g4.currentPlayerIndex, 2, "third player has to answer the penalty");
        CardPlayer s2 = g4.players.get(2);
        noRejection(g4.playNoCard(s2, rules), "take 6");
        eq(s2.hand.size(), 7, "drew 6 cards");
        eq(g4.currentPlayerIndex, 0, "after the 6-card draw the turn goes to player 0");
        eq(g4.topCard.getEquivSuit(), Suit.GREEN, "top color is the chosen +4 color");
    }

    private static void testWildAndColor() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(wild(), number(3, Suit.GREEN)),
                List.of(number(2, Suit.BLUE), number(4, Suit.BLUE)),
                List.of(number(7, Suit.RED), number(8, Suit.GREEN)));
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "wild without color rejected");
        eq(p0.hand.size(), 2, "hand unchanged after rejection");
        eq(g.currentPlayerIndex, 0, "turn unchanged after rejection");
        r = g.playCard(p0, p0.hand.get(0), Suit.WILD, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "wild with WILD selection rejected");
        r = g.playCard(p0, p0.hand.get(0), Suit.BLUE, false, rules, null);
        noRejection(r, "wild with BLUE");
        eq(g.topCard.getEquivSuit(), Suit.BLUE, "wild top equivalent suit");
        eq(g.currentPlayerIndex, 1, "next player after wild");
        // Player 1 can now play a BLUE card
        CardPlayer p1 = g.players.get(1);
        r = g.playCard(p1, p1.hand.get(0), null, false, rules, null);
        noRejection(r, "play blue on wild");
        eq(g.topCard, number(2, Suit.BLUE), "top card is blue 2");
        // Wild draw four with free use disabled and a playable card in hand must be rejected
        CardGame g2 = setup(rules, number(5, Suit.RED), 0,
                List.of(wild4(), number(3, Suit.RED)),
                List.of(number(2, Suit.BLUE)));
        p0 = g2.players.get(0);
        r = g2.playCard(p0, p0.hand.get(0), Suit.GREEN, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "wild+4 rejected while another playable card exists");
        eq(g2.currentPlayerIndex, 0, "turn unchanged");
        // Official rule: only holding a card of the CURRENT color blocks Wild Draw Four.
        CardGame g2b = setup(rules, number(5, Suit.RED), 0,
                List.of(wild4(), number(3, Suit.BLUE)),
                List.of(number(2, Suit.BLUE)));
        CardPlayer b0 = g2b.players.get(0);
        r = g2b.playCard(b0, b0.hand.get(0), Suit.GREEN, false, rules, null);
        noRejection(r, "wild+4 allowed when the other playable card is of a different color");
        eq(g2b.drawCount, 4, "wild+4 sets drawCount 4");
        // The player hit by +4 draws four and the turn ends.
        CardPlayer g2bP1 = g2b.players.get(1);
        int before4 = g2bP1.hand.size();
        r = g2b.playNoCard(g2bP1, rules);
        noRejection(r, "wild+4 penalty draw");
        eq(g2bP1.hand.size(), before4 + 4, "wild+4 makes the next player draw 4");
        eq(g2b.currentPlayerIndex, 0, "+4 penalty draw ends the victim's turn");
        eq(g2b.topCard.getEquivSuit(), Suit.GREEN, "top plays as the chosen color after +4");
        // With free use enabled, wild+4 is allowed
        TableRuleConfig free = rules.withToggle(6);
        check(free.wildDrawFourFreeUse(), "toggle 6 enables wild draw4 free use");
        r = g2.playCard(p0, p0.hand.get(0), Suit.GREEN, false, free, null);
        noRejection(r, "wild+4 allowed with free use");
        eq(g2.drawCount, 4, "wild+4 sets drawCount 4");
        eq(g2.topCard.getEquivSuit(), Suit.GREEN, "wild+4 color");
    }

    private static void testSevenSwap() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT.withToggle(2);
        check(rules.sevenRuleEnabled(), "toggle 2 enables seven rule");
        List<Card> h0 = List.of(number(7, Suit.RED), number(3, Suit.GREEN), number(4, Suit.GREEN));
        List<Card> h1 = List.of(number(2, Suit.YELLOW));
        List<Card> h2 = List.of(number(6, Suit.BLUE), number(8, Suit.BLUE));
        CardGame g = setup(rules, number(5, Suit.RED), 0, h0, h1, h2);
        CardPlayer p0 = g.players.get(0);
        // 7 without target -> rejected, nothing changes
        ActionReport r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "7 without swap target rejected");
        eq(p0.hand.size(), 3, "hand unchanged after rejected 7");
        eq(g.currentPlayerIndex, 0, "turn unchanged after rejected 7");
        eq(g.topCard, number(5, Suit.RED), "top unchanged after rejected 7");
        // 7 with self target -> rejected
        r = g.playCard(p0, p0.hand.get(0), null, false, rules, p0.uuid);
        check(hasShard(r, Shard.Kind.REJECTION), "7 with self target rejected");
        // 7 with target player 1 -> hands swapped
        r = g.playCard(p0, p0.hand.get(0), null, false, rules, g.players.get(1).uuid);
        noRejection(r, "7 swap");
        check(hasShard(r, Shard.Kind.HAND_SWAP), "hand swap shard emitted");
        eq(g.players.get(0).hand, List.of(number(2, Suit.YELLOW)), "p0 got p1's hand");
        eq(g.players.get(1).hand, List.of(number(3, Suit.GREEN), number(4, Suit.GREEN)), "p1 got p0's remainder");
        check(g.players.get(0).swapGeneration == g.roundId, "swapGeneration updated p0");
        check(g.players.get(1).swapGeneration == g.roundId, "swapGeneration updated p1");
        eq(g.currentPlayerIndex, 1, "turn advances after swap");
    }

    private static void testZeroRotate() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT.withToggle(3);
        check(rules.zeroRuleEnabled(), "toggle 3 enables zero rule");
        List<Card> h0 = List.of(number(0, Suit.RED), number(3, Suit.GREEN));
        List<Card> h1 = List.of(number(2, Suit.YELLOW), number(9, Suit.YELLOW));
        List<Card> h2 = List.of(number(6, Suit.BLUE), number(8, Suit.BLUE), number(5, Suit.BLUE));
        CardGame g = setup(rules, number(5, Suit.RED), 0, h0, h1, h2);
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        noRejection(r, "zero rotate");
        check(hasShard(r, Shard.Kind.HAND_ROTATE), "hand rotate shard emitted");
        // clockwise: player i receives the hand of player (i-1 mod n)
        eq(g.players.get(0).hand, List.of(number(6, Suit.BLUE), number(8, Suit.BLUE), number(5, Suit.BLUE)), "p0 got p2's hand");
        eq(g.players.get(1).hand, List.of(number(3, Suit.GREEN)), "p1 got p0's remainder");
        eq(g.players.get(2).hand, List.of(number(2, Suit.YELLOW), number(9, Suit.YELLOW)), "p2 got p1's hand");
        eq(g.currentPlayerIndex, 1, "turn advances after rotate");

        // disabled by default: 0 card is just a number card
        TableRuleConfig noZero = TableRuleConfig.DEFAULT;
        CardGame g2 = setup(noZero, number(5, Suit.RED), 0, h0, h1, h2);
        p0 = g2.players.get(0);
        r = g2.playCard(p0, p0.hand.get(0), null, false, noZero, null);
        noRejection(r, "zero without rule");
        check(!hasShard(r, Shard.Kind.HAND_ROTATE), "no rotate shard when rule off");
        eq(g2.players.get(0).hand, List.of(number(3, Suit.GREEN)), "hand untouched when rule off");
    }

    private static void testUnoShoutAndDoubt() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT.withToggle(4).withToggle(5);
        // shout with 1 card -> fine
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(number(3, Suit.RED)),
                List.of(number(2, Suit.BLUE), number(7, Suit.BLUE)),
                List.of(number(6, Suit.GREEN), number(9, Suit.GREEN)));
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.shoutUno(p0);
        check(r != null && hasShard(r, Shard.Kind.UNO_SHOUT), "valid shout shard");
        check(p0.hasShoutedUno, "hasShoutedUno set");
        check(g.shoutUno(p0) == null, "second shout returns null");
        // shout with >1 card -> penalty draw 2
        CardGame g2 = setup(rules, number(5, Suit.RED), 1,
                List.of(number(3, Suit.RED)),
                List.of(number(2, Suit.BLUE), number(7, Suit.BLUE)),
                List.of(number(8, Suit.GREEN)));
        CardPlayer p1 = g2.players.get(1);
        r = g2.shoutUno(p1);
        noRejection(r, "penalty shout");
        check(hasShard(r, Shard.Kind.UNO_SHOUT_PENALTY), "penalty shard");
        eq(p1.hand.size(), 4, "penalty draw 2");
        check(p1.hasShoutedUno, "hasShoutedUno after penalty");

        // doubt: target with 1 card, not shouted, not current
        CardGame g3 = setup(rules, number(5, Suit.RED), 0,
                List.of(number(3, Suit.RED), number(4, Suit.RED)),
                List.of(number(2, Suit.BLUE), number(7, Suit.BLUE)),
                List.of(number(6, Suit.GREEN)));
        CardPlayer src = g3.players.get(0);
        CardPlayer target = g3.players.get(2);
        r = g3.doubtUno(src, target.uuid);
        noRejection(r, "doubt");
        check(hasShard(r, Shard.Kind.UNO_DOUBT), "doubt shard");
        eq(target.hand.size(), 3, "doubted player draws 2");
        check(target.hasShoutedUno, "doubted player flagged as shouted");
        // doubt again -> rejected ("已经喊过")
        r = g3.doubtUno(src, target.uuid);
        check(hasShard(r, Shard.Kind.REJECTION), "doubting announced player rejected");
        // doubt current player rejected
        r = g3.doubtUno(src, g3.players.get(0).uuid);
        check(hasShard(r, Shard.Kind.REJECTION), "doubting current player rejected");
        // doubt player with many cards rejected
        r = g3.doubtUno(src, g3.players.get(1).uuid);
        check(hasShard(r, Shard.Kind.REJECTION), "doubting >1-card player rejected");
    }

    private static void testCutIn() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        Card top = number(5, Suit.RED);
        CardGame g = setup(rules, top, 0,
                List.of(number(3, Suit.RED), number(4, Suit.RED)),
                List.of(number(2, Suit.BLUE), number(7, Suit.BLUE)),
                List.of(number(5, Suit.RED), number(6, Suit.GREEN)));
        CardPlayer p2 = g.players.get(2);
        ActionReport r = g.playCard(p2, p2.hand.get(0), null, false, rules, null);
        noRejection(r, "cut-in");
        check(hasShard(r, Shard.Kind.PLAY), "play shard emitted");
        Shard playShard = null;
        for (Shard s : r.shards) if (s.kind == Shard.Kind.PLAY) playShard = s;
        check(playShard != null && playShard.flag, "play shard flagged as cut");
        // after cut-in by player 2, turn should resume at player 0
        eq(g.currentPlayerIndex, 0, "after cut-in by 2, next is 0");
        eq(g.topCard, number(5, Suit.RED), "new top card");
        // cut-in disabled
        TableRuleConfig noCut = rules.withToggle(1);
        check(!noCut.jumpInEnabled(), "toggle 1 disables jump-in");
        CardGame g2 = setup(noCut, top, 0,
                List.of(number(3, Suit.RED)),
                List.of(number(2, Suit.BLUE)),
                List.of(number(5, Suit.RED)));
        CardPlayer q2 = g2.players.get(2);
        r = g2.playCard(q2, q2.hand.get(0), null, false, noCut, null);
        check(hasShard(r, Shard.Kind.REJECTION), "cut-in rejected when rule off");
    }

    private static void testPenaltyEdgeCases() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;

        // Last card +4: the next player must still draw the four penalty cards.
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(wild4()),
                List.of(number(2, Suit.BLUE), number(4, Suit.BLUE)));
        CardPlayer a0 = g.players.get(0), a1 = g.players.get(1);
        ActionReport r = g.playCard(a0, a0.hand.get(0), Suit.GREEN, false, rules, null);
        noRejection(r, "last-card +4");
        check(hasShard(r, Shard.Kind.GAME_WON), "last-card +4 wins");
        check(r.shouldDestroyGame, "game ends after the last-card +4");
        eq(a1.hand.size(), 6, "next player draws 4 when the last card is +4");
        eq(g.drawCount, 0, "penalty consumed after the last-card +4");
        eq(g.topCard.getEquivFamily(), Family.NUMBER, "top card resolved after the last-card +4");

        // Last card +2 behaves the same way.
        CardGame g2 = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED)),
                List.of(number(2, Suit.BLUE)));
        CardPlayer b0 = g2.players.get(0), b1 = g2.players.get(1);
        r = g2.playCard(b0, b0.hand.get(0), null, false, rules, null);
        noRejection(r, "last-card +2");
        check(r.shouldDestroyGame, "last-card +2 wins");
        eq(b1.hand.size(), 3, "next player draws 2 when the last card is +2");
        eq(g2.drawCount, 0, "penalty consumed after the last-card +2");
        eq(g2.topCard.getEquivFamily(), Family.NUMBER, "top card resolved after the last-card +2");

        // A pending penalty cannot be escaped by jumping in with an identical +2.
        CardGame g3 = setup(rules, number(5, Suit.RED), 0,
                List.of(draw2(Suit.RED), number(3, Suit.GREEN)),
                List.of(number(2, Suit.BLUE)),
                List.of(draw2(Suit.RED), number(8, Suit.GREEN), number(6, Suit.YELLOW)));
        CardPlayer c0 = g3.players.get(0), c1 = g3.players.get(1), c2 = g3.players.get(2);
        noRejection(g3.playCard(c0, c0.hand.get(0), null, false, rules, null), "red +2");
        eq(g3.drawCount, 2, "pending +2");
        eq(g3.currentPlayerIndex, 1, "turn moves to the victim");
        ActionReport cut = g3.playCard(c2, c2.hand.get(0), null, false, rules, null);
        check(hasShard(cut, Shard.Kind.REJECTION), "identical +2 cannot jump in during a pending penalty");
        eq(g3.currentPlayerIndex, 1, "turn unchanged after the blocked jump-in");
        eq(g3.drawCount, 2, "penalty unchanged after the blocked jump-in");
        eq(c2.hand.size(), 3, "cutter hand untouched");
        ActionReport dodge = g3.playCard(c1, c1.hand.get(0), null, false, rules, null);
        check(hasShard(dodge, Shard.Kind.REJECTION), "victim must draw or stack, not play a plain card");
        // Drawing the penalty ends the turn and moves on.
        ActionReport pay = g3.playNoCard(c1, rules);
        noRejection(pay, "victim draws the penalty");
        eq(c1.hand.size(), 3, "victim drew two cards");
        eq(g3.currentPlayerIndex, 2, "turn moves on after paying");

        // No stacking rule: the victim may only draw.
        TableRuleConfig noStack = rules.withToggle(0);
        CardGame g4 = setup(noStack, number(5, Suit.RED), 0,
                List.of(wild4(), number(3, Suit.GREEN)),
                List.of(wild4(), number(1, Suit.GREEN)));
        CardPlayer d0 = g4.players.get(0), d1 = g4.players.get(1);
        noRejection(g4.playCard(d0, d0.hand.get(0), Suit.BLUE, false, noStack, null), "+4 with stacking off");
        eq(g4.drawCount, 4, "pending +4");
        ActionReport blocked = g4.playCard(d1, d1.hand.get(0), Suit.RED, false, noStack, null);
        check(hasShard(blocked, Shard.Kind.REJECTION), "cannot stack when stacking rule is off");
        eq(g4.drawCount, 4, "penalty stays pending");
    }

    private static void testForcePlayAndDrawUntilMatch() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT.withToggle(5);
        check(rules.forcePlay(), "toggle 5 enables forcePlay");
        // forcePlay: top 5 RED, player 0 has no RED -> draws; if drawn card playable -> forcePlayCard set
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(number(2, Suit.BLUE), number(3, Suit.BLUE)),
                List.of(number(9, Suit.RED)));
        // place a playable card on top of the deck (drawn from the end)
        g.deck.add(number(7, Suit.RED));
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playNoCard(p0, rules);
        noRejection(r, "draw");
        eq(p0.hand.size(), 3, "drew one");
        eq(g.forcePlayCard, number(7, Suit.RED), "forcePlayCard set to drawn playable card");
        eq(g.currentPlayerPhase, CardGame.PlayerPhase.DISCARD_DRAWN, "phase");
        // passing is rejected when forcePlayCard != null
        r = g.playNoCard(p0, rules);
        check(hasShard(r, Shard.Kind.REJECTION), "cannot pass when forced to play");
        // playing another card is rejected
        r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "must play the forced card");
        // playing the forced card is allowed
        r = g.playCard(p0, g.forcePlayCard, null, false, rules, null);
        noRejection(r, "play forced card");
        eq(g.topCard, number(7, Suit.RED), "forced card is now top");

        // forcePlay disabled: after drawing, no forced card -> may pass
        TableRuleConfig noForce = TableRuleConfig.DEFAULT;
        CardGame g2 = setup(noForce, number(5, Suit.RED), 0,
                List.of(number(2, Suit.BLUE), number(3, Suit.BLUE)),
                List.of(number(9, Suit.RED)));
        g2.deck.add(number(7, Suit.RED));
        p0 = g2.players.get(0);
        r = g2.playNoCard(p0, noForce);
        noRejection(r, "draw without forcePlay");
        check(g2.forcePlayCard == null, "no forced play");
        r = g2.playNoCard(p0, noForce);
        noRejection(r, "pass after draw without forcePlay");

        // drawUntilMatch: on by default — keep drawing until a playable card appears
        check(TableRuleConfig.DEFAULT.drawUntilMatch(), "drawUntilMatch is on by default");
        check(!TableRuleConfig.DEFAULT.withToggle(4).drawUntilMatch(), "toggle 4 turns drawUntilMatch off");
        TableRuleConfig dum = TableRuleConfig.DEFAULT.withToggle(5);
        check(dum.drawUntilMatch(), "default rules keep drawUntilMatch");
        CardGame g3 = setup(dum, number(5, Suit.RED), 0,
                List.of(number(2, Suit.BLUE), number(3, Suit.BLUE)),
                List.of(number(9, Suit.RED)));
        g3.deck.clear();
        g3.deck.add(number(7, Suit.RED));      // drawn last (matches)
        g3.deck.add(number(9, Suit.YELLOW));   // drawn second (no match)
        g3.deck.add(number(8, Suit.GREEN));    // drawn first (no match)
        p0 = g3.players.get(0);
        r = g3.playNoCard(p0, dum);
        noRejection(r, "drawUntilMatch");
        eq(p0.hand.size(), 5, "drew 3 cards until matching");
        eq(g3.forcePlayCard, number(7, Suit.RED), "forced card is matching drawn card");
    }

    private static void testWildDrawFourRestriction() {
        // With free use OFF, WD4 is playable only when nothing else can be played.
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(wild4()),
                List.of(number(2, Suit.BLUE)));
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playCard(p0, p0.hand.get(0), Suit.BLUE, false, rules, null);
        noRejection(r, "wild+4 allowed when no other playable card");
        check(p0.hand.isEmpty(), "winner hand empty");
        check(r.shouldDestroyGame, "shouldDestroyGame set on win");
        check(hasShard(r, Shard.Kind.GAME_WON), "GAME_WON shard");
        Shard won = null;
        for (Shard s : r.shards) if (s.kind == Shard.Kind.GAME_WON) won = s;
        check(won != null && won.a.equals(p0.uuid), "winner uuid");
        // The last-card +4 penalty is drawn before the round settles, so the final hand size is 5.
        check(won.sizes != null && won.sizes.get(g.players.get(1).uuid) == 5,
                "other hand size recorded after the +4 penalty");
        int fireworks = 0;
        for (Effect e : r.effects) if (e.kind == Effect.Kind.FIREWORK) fireworks++;
        eq(fireworks, 5, "five fireworks on win");
    }

    private static void testDeckExhaustionPanic() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        TableRuleConfig noStack = TableRuleConfig.DEFAULT.withToggle(0);
        CardGame g = setup(noStack, number(5, Suit.RED), 0,
                List.of(number(2, Suit.BLUE)),
                List.of(number(9, Suit.RED)));
        g.deck.clear();
        g.discardDeck.clear();
        CardPlayer p0 = g.players.get(0);
        ActionReport r = g.playNoCard(p0, noStack);
        check(!r.isFail(), "panic is a system shard, not a rejection");
        check(r.shouldDestroyGame, "panic destroys game");
        check(hasShard(r, Shard.Kind.SYSTEM), "panic system shard");
        eq(r.shards.get(r.shards.size() - 1).text, "牌堆已耗尽，游戏结束。", "panic text");

        // empty hand wins even though there is no card left to draw
        CardGame g2 = setup(rules, number(5, Suit.RED), 0,
                List.of(number(3, Suit.RED)),
                List.of(number(9, Suit.BLUE)));
        CardPlayer q = g2.players.get(0);
        r = g2.playCard(q, q.hand.get(0), null, false, rules, null);
        noRejection(r, "win without deck");
        check(r.shouldDestroyGame, "win destroys game");
    }

    private static void testInvalidPlays() {
        TableRuleConfig rules = TableRuleConfig.DEFAULT;
        CardGame g = setup(rules, number(5, Suit.RED), 0,
                List.of(number(3, Suit.BLUE), number(4, Suit.RED)),
                List.of(number(2, Suit.BLUE)));
        CardPlayer p0 = g.players.get(0);
        CardPlayer p1 = g.players.get(1);
        // card not in hand
        ActionReport r = g.playCard(p0, number(8, Suit.RED), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "card not in hand rejected");
        // wrong turn
        r = g.playCard(p1, p1.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "out-of-turn rejected");
        eq(r.shards.get(0).text, "现在还没轮到你。", "turn rejection text");
        // unplayable card
        r = g.playCard(p0, p0.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "unplayable card rejected");
        eq(r.shards.get(0).text, "这张牌不能回应上张牌。", "unplayable text");
        // not a participant
        CardPlayer outsider = new CardPlayer(UUID.randomUUID(), "X");
        outsider.hand.add(number(4, Suit.RED));
        r = g.playCard(outsider, outsider.hand.get(0), null, false, rules, null);
        check(hasShard(r, Shard.Kind.REJECTION), "outsider rejected");
        // pass out of turn
        r = g.playNoCard(p1, rules);
        check(hasShard(r, Shard.Kind.REJECTION), "pass out of turn rejected");
        // failed reports keep the state untouched
        eq(p0.hand.size(), 2, "hand untouched");
        eq(g.currentPlayerIndex, 0, "current unchanged");
        eq(g.topCard, number(5, Suit.RED), "top unchanged");
    }

    // --------------------------------------------------------------- simulation

    private static void checkInvariants(CardGame g, String where) {
        int total = g.deck.size() + g.discardDeck.size() + (g.topCard != null ? 1 : 0);
        for (CardPlayer p : g.players) total += p.hand.size();
        if (total != 108) {
            throw new AssertionError("card conservation broken at " + where + ": total=" + total);
        }
        if (g.currentPlayerIndex < 0 || g.currentPlayerIndex >= g.players.size()) {
            throw new AssertionError("currentPlayerIndex out of range at " + where + ": " + g.currentPlayerIndex);
        }
    }

    private static int testSimulations() {
        Random rnd = new Random(20261220L);
        int games = 0;
        // default rules, 3 bots
        for (int round = 0; round < 60; round++) {
            TableRuleConfig rules = round % 3 == 0 ? TableRuleConfig.DEFAULT
                    : TableRuleConfig.DEFAULT.withToggle(rnd.nextInt(7)).withToggle(rnd.nextInt(7));
            if (round % 7 == 0) rules = TableRuleConfig.DEFAULT.withToggle(2).withToggle(3); // seven + zero
            int n = 2 + rnd.nextInt(3);
            simulateOne(rules, n, rnd, round);
            games++;
        }
        System.out.println("Simulated " + games + " games OK");
        return games;
    }

    private static void simulateOne(TableRuleConfig rules, int n, Random rnd, int tag) {
        List<CardPlayer> players = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CardPlayer p = new CardPlayer(UUID.randomUUID(), "B" + i);
            AutoPlayer bot = new AutoPlayer(false, false, 0.2f, (byte) 0, false,
                    AutoPlayer.SevenZeroStrategy.values()[rnd.nextInt(4)]);
            p.bot = bot;
            players.add(p);
        }
        CardGame g = new CardGame(players);
        ActionReport start = g.initiate(players.get(0), 7, rules);
        noRejection(start, "initiate");
        eq(g.topCard.getEquivFamily(), Family.NUMBER, "first card is plain number");
        check(g.topCard.suit != Suit.WILD, "first card not wild");
        for (CardPlayer p : players) eq(p.hand.size(), 7, "7 initial cards");
        checkInvariants(g, "initiate");
        int steps = 0;
        boolean won = false;
        while (true) {
            steps++;
            if (steps > 6000) {
                throw new AssertionError("game did not terminate in 6000 steps (tag=" + tag + ", n=" + n + ")");
            }
            CardPlayer cur = g.getCurrentPlayer();
            ActionReport r = cur.bot.playAtGame(g, cur, u -> false, rules, false);
            if (r == null) throw new AssertionError("null report at " + steps);
            for (Shard s : r.shards) {
                if (s.kind == Shard.Kind.REJECTION) {
                    throw new AssertionError("AI rejected at step " + steps + " tag=" + tag + ": " + s.text
                            + " hand=" + cur.hand + " top=" + g.topCard + " drawCount=" + g.drawCount
                            + " phase=" + g.currentPlayerPhase + " rules=" + rules);
                }
            }
            if (r.shouldDestroyGame) {
                check(hasShard(r, Shard.Kind.GAME_WON), "game over must be a win (tag=" + tag + ")");
                for (CardPlayer p : players) {
                    if (p.hand.isEmpty()) won = true;
                }
                check(won, "a winner exists (tag=" + tag + ")");
                checkInvariants(g, "win");
                break;
            }
            checkInvariants(g, "step " + steps + " tag=" + tag);
            // deck must never run dry mid-game with 108 cards; make it explicit
            if (g.deck.isEmpty() && g.discardDeck.isEmpty()) {
                throw new AssertionError("both deck and discard empty at step " + steps + " tag=" + tag);
            }
        }
    }
}
