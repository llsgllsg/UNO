package cn.llsgllsg.uno.plugin.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Port of the UNO {@code CardGame}. Pure game logic (no server dependency).
 *
 * <p>Differences from the original: player lookups are by UUID (names are
 * resolved by the renderer), wild colour / 7-swap targets are validated up
 * front, and all messages are returned inside an {@link ActionReport}.</p>
 */
public class CardGame {

    public enum PlayerPhase {
        DISCARD_HAND, DISCARD_DRAWN
    }

    public record ValidatePlayResult(boolean ok, boolean isCut, String message) {
        public static ValidatePlayResult fail(String message) {
            return new ValidatePlayResult(false, false, message);
        }

        public static ValidatePlayResult pass(boolean isCut) {
            return new ValidatePlayResult(true, isCut, null);
        }
    }

    public final List<CardPlayer> players;
    public int currentPlayerIndex = -1;
    public int drawCount = 0;
    public boolean isSkipping = false;
    public PlayerPhase currentPlayerPhase = PlayerPhase.DISCARD_HAND;
    public boolean isAntiClockwise = false;
    public List<Card> deck = new ArrayList<>();
    public List<Card> discardDeck = new ArrayList<>();
    public Card topCard = null;
    public UUID topCardPlayer = null;
    public Card forcePlayCard = null;
    public int roundId = 0;

    private final Random random = new Random();

    public CardGame(List<CardPlayer> players) {
        this.players = new ArrayList<>(players);
    }

    public CardPlayer getCurrentPlayer() {
        if (currentPlayerIndex < 0 || currentPlayerIndex >= players.size()) return null;
        return players.get(currentPlayerIndex);
    }

    public boolean isPlayerInGame(UUID uuid) {
        return deAmputate(uuid) != null;
    }

    public int getPlayerIndex(UUID uuid) {
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).uuid.equals(uuid)) return i;
        }
        return -1;
    }

    /** Original UNO method name: find a player by UUID. */
    public CardPlayer deAmputate(UUID uuid) {
        int idx = getPlayerIndex(uuid);
        return idx < 0 ? null : players.get(idx);
    }

    // ------------------------------------------------------------------ start

    public ActionReport initiate(CardPlayer initiator, int initialCardCount, TableRuleConfig rules) {
        ActionReport report = ActionReport.builder();
        if (players.size() < 2) {
            report.reject("至少需要 2 名玩家才能开始游戏。");
            return report;
        }
        currentPlayerIndex = random.nextInt(players.size());
        drawCount = 0;
        isSkipping = false;
        currentPlayerPhase = PlayerPhase.DISCARD_HAND;
        isAntiClockwise = false;
        roundId = 0;

        deck = Card.createDeck();
        discardDeck = new ArrayList<>();
        Collections.shuffle(deck, random);
        for (CardPlayer p : players) {
            p.hand.clear();
            p.hasShoutedUno = false;
            p.swapGeneration = 0;
        }
        for (int i = 0; i < initialCardCount; i++) {
            for (CardPlayer p : players) {
                p.hand.add(deck.remove(deck.size() - 1));
            }
        }
        topCard = null;
        topCardPlayer = null;
        forcePlayCard = null;
        // First card must be a plain coloured number card.
        Card candidate = deck.remove(deck.size() - 1);
        while (candidate.family != Card.Family.NUMBER || candidate.suit == Card.Suit.WILD) {
            deck.add(candidate);
            Collections.shuffle(deck, random);
            candidate = deck.remove(deck.size() - 1);
        }
        topCard = candidate;

        report.shard(Shard.system("游戏开始！由 " + initiator.name + " 发起。"));
        report.sound("game.play", 0);
        report.sound("game.turn_notice", 500, players.get(currentPlayerIndex));
        return report;
    }

    // ------------------------------------------------------------------- play

    public ValidatePlayResult validatePlayCard(CardPlayer player, Card card, TableRuleConfig rules) {
        int playerIndex = players.indexOf(player);
        if (playerIndex == -1) return ValidatePlayResult.fail("你不在此对局中。");
        if (card == null || !player.hand.contains(card)) return ValidatePlayResult.fail("这张牌不在你的手牌中。");
        boolean isCut = rules.jumpInEnabled() && drawCount == 0 && topCard.equals(card)
                && playerIndex != currentPlayerIndex && topCard.suit != Card.Suit.WILD;
        if (!isCut && playerIndex != currentPlayerIndex) return ValidatePlayResult.fail("现在还没轮到你。");
        if (drawCount > 0) {
            // A draw penalty is pending: the player whose turn it is may only stack another
            // draw card (when stacking is enabled) or draw the accumulated penalty. Nobody
            // may jump in and redirect a pending penalty.
            if (!rules.stackingEnabled()) return ValidatePlayResult.fail("你必须先摸牌。");
            if (card.family != Card.Family.DRAW || !card.canPlayOn(topCard)) {
                return ValidatePlayResult.fail("现在必须打出可叠加的抽牌，或者摸牌。");
            }
        } else if (!card.canPlayOn(topCard)) {
            return ValidatePlayResult.fail("这张牌不能回应上张牌。");
        }
        if (currentPlayerPhase == PlayerPhase.DISCARD_DRAWN && forcePlayCard != null
                && !card.equals(forcePlayCard)) {
            return ValidatePlayResult.fail("按照规则，你只能打出刚抽到的牌。");
        }
        if (card.isWildDrawFour() && !wildDrawFourLegal(player, card, rules)) {
            return ValidatePlayResult.fail("按照规则，只有在手中没有与当前颜色相同的牌时，才可以打出这张牌。");
        }
        return ValidatePlayResult.pass(isCut);
    }

    /**
     * Official Wild Draw Four restriction: it may only be played when the player holds no card
     * of the color currently in play. When responding to a pending draw penalty, or when the
     * rule is enabled, it is always allowed.
     */
    public boolean wildDrawFourLegal(CardPlayer player, Card card, TableRuleConfig rules) {
        if (rules.wildDrawFourFreeUse()) return true;
        if (drawCount > 0) return true;
        if (topCard == null) return true;
        Card.Suit topColor = topCard.getEquivSuit();
        if (topColor == Card.Suit.WILD) return true;
        for (Card c : player.hand) {
            if (c.equals(card)) continue;
            if (c.suit == topColor) return false;
        }
        return true;
    }

    public ActionReport playCard(CardPlayer player, Card card, Card.Suit wildSelection, boolean shout,
                                 TableRuleConfig rules, UUID swapTarget) {
        ActionReport report = ActionReport.builder();
        ValidatePlayResult validation = validatePlayCard(player, card, rules);
        if (!validation.ok()) {
            report.reject(validation.message());
            return report;
        }
        if (card.suit == Card.Suit.WILD && (wildSelection == null || wildSelection == Card.Suit.WILD)) {
            report.reject("请选择转换后的颜色。");
            return report;
        }
        CardPlayer swapPartner = null;
        if (card.family == Card.Family.NUMBER && card.number == 7 && rules.sevenRuleEnabled()) {
            swapPartner = swapTarget == null ? null : deAmputate(swapTarget);
            if (swapPartner == null || swapPartner == player) {
                report.reject("按照规则，打出 7 时必须选择交换手牌的对象。");
                return report;
            }
        }
        boolean isCut = validation.isCut();
        int playerIndex = players.indexOf(player);
        if (isCut) {
            currentPlayerIndex = playerIndex;
        }

        doDiscardCard(player, card, report);
        topCardPlayer = player.uuid;
        roundId++;
        if (card.suit == Card.Suit.WILD) {
            topCard = topCard.withEquivSuit(wildSelection);
        }
        report.shard(Shard.play(player.uuid, topCard, isCut));

        if (player.hand.isEmpty()) {
            // Official rule: when the last card is a Draw Two / Wild Draw Four, the next player
            // must still draw the penalty before the round ends and this player wins.
            if (card.family == Card.Family.DRAW) {
                int penalty = drawCount - card.number;
                int victimIndex = Math.floorMod(
                        currentPlayerIndex + (isAntiClockwise ? -1 : 1), players.size());
                CardPlayer victim = players.get(victimIndex);
                if (penalty > 0 && victim != player && doDrawCard(victim, penalty, report)) {
                    report.shard(Shard.draw(victim.uuid, penalty));
                }
                drawCount = 0;
                topCard = topCard.withPenaltyResolved();
            }
            report.sound("game.win", 0);
            report.effect(Effect.glow(player.uuid, 120));
            report.effect(Effect.reward(player.uuid));
            for (int delay : new int[]{500, 1500, 2500, 3500, 4500}) {
                report.effect(Effect.firework(delay, player.uuid));
            }
            LinkedHashMap<UUID, Integer> otherSizes = new LinkedHashMap<>();
            for (CardPlayer p : players) {
                if (p != player) otherSizes.put(p.uuid, p.hand.size());
            }
            report.shard(Shard.gameWon(player.uuid, otherSizes));
            report.shouldDestroyGame = true;
            return report;
        }

        switch (card.family) {
            case SKIP -> isSkipping = true;
            case REVERSE -> {
                if (players.size() == 2) {
                    isSkipping = true;
                } else {
                    isAntiClockwise = !isAntiClockwise;
                    report.shard(Shard.reverse(isAntiClockwise));
                }
            }
            case DRAW -> drawCount -= card.number;
            default -> {
            }
        }

        if (card.family == Card.Family.NUMBER) {
            if (rules.sevenRuleEnabled() && card.number == 7) {
                // swapPartner was validated above.
                ArrayList<Card> temp = new ArrayList<>(player.hand);
                player.hand.clear();
                player.hand.addAll(swapPartner.hand);
                swapPartner.hand.clear();
                swapPartner.hand.addAll(temp);
                player.swapGeneration = roundId;
                swapPartner.swapGeneration = roundId;
                report.shard(Shard.handSwap(player.uuid, swapPartner.uuid));
                report.sound("game.swap_hand", 300);
            } else if (rules.zeroRuleEnabled() && card.number == 0) {
                rotateHands();
                report.shard(Shard.handRotate(isAntiClockwise));
                report.sound("game.swap_hand", 300);
            }
        }

        if (shout) {
            ActionReport shoutReport = shoutUno(player);
            if (shoutReport != null) report.combineWith(shoutReport);
        }
        advanceTurn(report);
        return report;
    }

    private void doDiscardCard(CardPlayer player, Card card, ActionReport report) {
        if (topCard != null) discardDeck.add(topCard.eraseEquiv());
        topCard = card;
        player.hand.remove(card);
        report.sound("game.play", 0);
    }

    private void rotateHands() {
        int n = players.size();
        List<List<Card>> snapshot = new ArrayList<>();
        for (CardPlayer p : players) snapshot.add(new ArrayList<>(p.hand));
        for (int i = 0; i < n; i++) {
            int srcIndex = isAntiClockwise ? (i + 1) % n : (i - 1 + n) % n;
            players.get(i).hand.clear();
            players.get(i).hand.addAll(snapshot.get(srcIndex));
            players.get(i).swapGeneration = roundId;
        }
    }

    public void advanceTurn(ActionReport report) {
        currentPlayerPhase = PlayerPhase.DISCARD_HAND;
        forcePlayCard = null;
        int n = players.size();
        int dir = isAntiClockwise ? -1 : 1;
        if (isSkipping) {
            int skippedIdx = Math.floorMod(currentPlayerIndex + dir, n);
            report.shard(Shard.skip(players.get(skippedIdx).uuid));
            currentPlayerIndex = skippedIdx;
            isSkipping = false;
        }
        currentPlayerIndex = Math.floorMod(currentPlayerIndex + dir, n);
        players.get(currentPlayerIndex).hasShoutedUno = false;
        report.sound("game.turn_notice", 500, players.get(currentPlayerIndex));
    }

    // ----------------------------------------------------------- draw / pass

    public ActionReport playNoCard(CardPlayer player, TableRuleConfig rules) {
        ActionReport report = ActionReport.builder();
        int playerIndex = players.indexOf(player);
        if (playerIndex == -1) {
            report.reject("你不在此对局中。");
            return report;
        }
        if (playerIndex != currentPlayerIndex) {
            report.reject("现在还没轮到你。");
            return report;
        }

        if (currentPlayerPhase == PlayerPhase.DISCARD_HAND) {
            int drawn;
            if (this.drawCount > 0) {
                // The player cannot (or chose not to) stack another draw card:
                // accept the accumulated penalty draw, then the turn is over.
                drawn = this.drawCount;
                if (!doDrawCard(player, drawn, report)) {
                    report.panic("牌堆已耗尽，游戏结束。");
                    return report;
                }
                this.topCard = topCard.withPenaltyResolved();
                this.drawCount = 0;
                forcePlayCard = null;
                roundId++;
                report.sound("game.turn_notice_again", 500 * (drawn > 1 ? drawn + 1 : 1), player);
                report.shard(Shard.draw(player.uuid, drawn));
                advanceTurn(report);
                return report;
            } else if (rules.drawUntilMatch()) {
                drawn = doDrawUntilMatch(player, report, rules);
                if (drawn == 0) {
                    report.panic("牌堆已耗尽，游戏结束。");
                    return report;
                }
                forcePlayCard = resolveForcePlay(player.hand.get(player.hand.size() - 1), player, rules);
            } else {
                drawn = 1;
                if (!doDrawCard(player, drawn, report)) {
                    report.panic("牌堆已耗尽，游戏结束。");
                    return report;
                }
                forcePlayCard = resolveForcePlay(player.hand.get(player.hand.size() - 1), player, rules);
            }
            currentPlayerPhase = PlayerPhase.DISCARD_DRAWN;
            roundId++;
            report.sound("game.turn_notice_again", 500 * (drawn > 1 ? drawn + 1 : 1), player);
            report.shard(Shard.draw(player.uuid, drawn));
            return report;
        } else {
            // DISCARD_DRAWN
            if (forcePlayCard != null) {
                report.reject("按照规则，你必须打出刚抽到的牌。");
                return report;
            }
            roundId++;
            report.sound("game.pass", 0);
            report.shard(Shard.pass(player.uuid, true));
            advanceTurn(report);
            return report;
        }
    }

    private boolean doDrawCard(CardPlayer cardPlayer, int count, ActionReport report) {
        if (deck.size() < count) {
            if (!discardDeck.isEmpty()) {
                Collections.shuffle(discardDeck, random);
                deck.addAll(discardDeck);
                discardDeck.clear();
            }
            if (deck.size() < count) return false;
        }
        for (int i = 0; i < count; i++) {
            cardPlayer.hand.add(deck.remove(deck.size() - 1));
        }
        fillDrawSfx(count, cardPlayer, report);
        return true;
    }

    private void fillDrawSfx(int drawCount, CardPlayer cardPlayer, ActionReport report) {
        for (int i = 0; i < drawCount; i++) {
            report.sound("game.draw", 200 * i);
        }
        if (drawCount > 1) {
            for (int i = drawCount - 1; i >= 0; i -= 4) {
                report.sound("game.draw_multi", 200 * i + 100);
                report.effect(Effect.particle(cardPlayer.uuid, 200 * i + 100, 5));
            }
        }
    }

    private int doDrawUntilMatch(CardPlayer cardPlayer, ActionReport report, TableRuleConfig rules) {
        int count = 0;
        while (true) {
            if (deck.isEmpty()) {
                if (discardDeck.isEmpty()) break;
                Collections.shuffle(discardDeck, random);
                deck.addAll(discardDeck);
                discardDeck.clear();
            }
            if (deck.isEmpty()) break;
            Card drawn = deck.remove(deck.size() - 1);
            cardPlayer.hand.add(drawn);
            count++;
            if (drawn.canPlayOn(topCard)) {
                if (drawn.isWildDrawFour() && !wildDrawFourLegal(cardPlayer, drawn, rules)) continue;
                break;
            }
        }
        fillDrawSfx(count, cardPlayer, report);
        return count;
    }

    private Card resolveForcePlay(Card drawn, CardPlayer player, TableRuleConfig rules) {
        if (!rules.forcePlay()) return null;
        if (!drawn.canPlayOn(topCard)) return null;
        if (drawn.isWildDrawFour() && !wildDrawFourLegal(player, drawn, rules)) return null;
        return drawn;
    }

    // ----------------------------------------------------- UNO shout / doubt

    public ActionReport shoutUno(CardPlayer realPlayer) {
        if (realPlayer.hasShoutedUno) return null;
        ActionReport report = ActionReport.builder();
        if (realPlayer.hand.size() <= 1) {
            realPlayer.hasShoutedUno = true;
            report.sound("game.uno_shout", 0);
            report.shard(Shard.unoShout(realPlayer.uuid));
            return report;
        }
        if (!doDrawCard(realPlayer, 2, report)) {
            report.panic("牌堆已耗尽，游戏结束。");
            return report;
        }
        realPlayer.hasShoutedUno = true;
        report.sound("game.uno_shout", 0);
        report.sound("game.uno_shout_invalid", 500);
        report.shard(Shard.unoShoutPenalty(realPlayer.uuid, 2));
        return report;
    }

    public ActionReport doubtUno(CardPlayer srcPlayer, UUID targetUuid) {
        ActionReport report = ActionReport.builder();
        CardPlayer target = targetUuid == null ? null : deAmputate(targetUuid);
        if (target == null) {
            report.reject("你不在此对局中。");
            return report;
        }
        if (target == getCurrentPlayer()) {
            report.reject("不能怀疑当前回合的玩家。");
            return report;
        }
        if (srcPlayer == target) {
            report.reject("不能怀疑自己。");
            return report;
        }
        if (target.hasShoutedUno) {
            report.reject("对方已经喊过 UNO 了。");
            return report;
        }
        if (target.hand.size() > 1) {
            report.reject("对方手牌多于 1 张，不能怀疑。");
            return report;
        }
        if (!doDrawCard(target, 2, report)) {
            report.panic("牌堆已耗尽，游戏结束。");
            return report;
        }
        target.hasShoutedUno = true;
        report.sound("game.doubt_success", 0);
        report.shard(Shard.unoDoubt(srcPlayer.uuid, target.uuid, 2));
        return report;
    }
}
