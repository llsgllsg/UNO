package cn.llsgllsg.uno.plugin.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Port of the UNO {@code AutoPlayer} (AI opponent / offline player fallback).
 */
public class AutoPlayer {

    /** Avoid winning, i.e. never play when on the last card. */
    public boolean noWin;

    /** Avoid playing / passing forward a draw card to a human player, unless forced. */
    public boolean noHumanDraw;

    /** Strategy for handling 7/0 cards. */
    public SevenZeroStrategy sevenZeroStrategy;

    /** The possibility that the bot will not shout 'UNO' when it should (0~1). */
    public float forgetChance;

    /** Reduce thinking delay. 0: Norm, 1: Faster, 2: Fastest */
    public byte noDelay;

    /** If the bot can initiate a game. */
    public boolean startGame;

    public enum SevenZeroStrategy {
        /** Try to use 7/0 cards when it can bring itself advantage. */
        SMART,
        /** Treat 7/0 cards like other number cards. */
        RANDOM,
        /** Use a 7/0 cards whenever it's playable. */
        PREFER,
        /** Avoid playing 7/0 cards, unless impossible due to the force play rule. */
        NEVER;

        public static SevenZeroStrategy fromOrdinal(int ordinal) {
            if (ordinal < 0 || ordinal >= values().length) return SMART;
            return values()[ordinal];
        }
    }

    public AutoPlayer() {
        this(false, false, 0.2f, (byte) 0, false, SevenZeroStrategy.SMART);
    }

    public AutoPlayer(boolean noWin, boolean noHumanDraw, float forgetChance, byte noDelay,
                      boolean startGame, SevenZeroStrategy sevenZeroStrategy) {
        this.noWin = noWin;
        this.noHumanDraw = noHumanDraw;
        this.forgetChance = forgetChance;
        this.noDelay = noDelay;
        this.startGame = startGame;
        this.sevenZeroStrategy = sevenZeroStrategy;
    }

    public AutoPlayer copy() {
        return new AutoPlayer(noWin, noHumanDraw, forgetChance, noDelay, startGame, sevenZeroStrategy);
    }

    /**
     * @param humanOnline tests whether a seat is currently controlled by an online human.
     * @param trace       logs decisions to stdout (debugging).
     */
    public ActionReport playAtGame(CardGame game, CardPlayer realPlayer,
                                   Predicate<UUID> humanOnline, TableRuleConfig rules, boolean trace) {
        CardPlayer nextPlayer = game.players.get(
                Math.floorMod(game.currentPlayerIndex + (game.isAntiClockwise ? -1 : 1), game.players.size()));
        boolean canPlayDrawCard = !noHumanDraw || !humanOnline.test(nextPlayer.uuid);

        if (trace) {
            System.out.println("AP: Player=" + realPlayer.name + " hand=" + realPlayer.hand
                    + " top=" + game.topCard + " phase=" + game.currentPlayerPhase
                    + " drawCount=" + game.drawCount + " force=" + game.forcePlayCard
                    + " strategy=" + sevenZeroStrategy + " canPlayDrawCard=" + canPlayDrawCard);
        }

        // Phase A: DISCARD_DRAWN + forcePlayCard set
        if (game.currentPlayerPhase == CardGame.PlayerPhase.DISCARD_DRAWN && game.forcePlayCard != null) {
            Card forceCard = game.forcePlayCard;
            Card.Suit wildSuit = pickBestWildColor(realPlayer, forceCard);
            UUID swapTarget = pickSwapTarget(game, realPlayer, forceCard, rules);
            boolean shout = shouldShoutUno(realPlayer, forceCard, game, rules, swapTarget);
            return game.playCard(realPlayer, forceCard, wildSuit, shout, rules, swapTarget);
        }

        // Phase B: DISCARD_HAND + drawCount > 0
        if (game.currentPlayerPhase == CardGame.PlayerPhase.DISCARD_HAND && game.drawCount > 0) {
            if (!rules.stackingEnabled()) {
                return game.playNoCard(realPlayer, rules);
            }
            List<Card> stackable = getPlayableCards(game, realPlayer, rules);
            if (noWin && realPlayer.hand.size() == 1) stackable.clear();
            if (!canPlayDrawCard) stackable.clear();
            if (!stackable.isEmpty()) {
                Card card = stackable.get(0);
                Card.Suit wildSuit = pickBestWildColor(realPlayer, card);
                boolean shout = shouldShoutUno(realPlayer, card, game, rules, null);
                CardPlayer swapPartner = null;
                if (rules.sevenRuleEnabled() && card.family == Card.Family.NUMBER && card.number == 7) {
                    // Playing a draw card never hits the 7 rule (DRAW family), kept for safety.
                    UUID target = pickSwapTarget(game, realPlayer, card, rules);
                    swapPartner = target == null ? null : game.deAmputate(target);
                }
                return game.playCard(realPlayer, card, wildSuit, shout, rules,
                        swapPartner == null ? null : swapPartner.uuid);
            }
            return game.playNoCard(realPlayer, rules);
        }

        // Phase C: normal play
        List<Card> playable = getPlayableCards(game, realPlayer, rules);
        List<Card> candidates = applyConstraints(playable, realPlayer, rules, canPlayDrawCard);
        if (!candidates.isEmpty()) {
            Card bestCard = chooseBestCard(candidates, game, realPlayer, rules);
            Card.Suit wildSuit = pickBestWildColor(realPlayer, bestCard);
            UUID swapTarget = pickSwapTarget(game, realPlayer, bestCard, rules);
            boolean shout = shouldShoutUno(realPlayer, bestCard, game, rules, swapTarget);
            return game.playCard(realPlayer, bestCard, wildSuit, shout, rules, swapTarget);
        }
        return game.playNoCard(realPlayer, rules);
    }

    public ActionReport playAtGame(CardGame game, CardPlayer realPlayer,
                                   Predicate<UUID> humanOnline, TableRuleConfig rules) {
        return playAtGame(game, realPlayer, humanOnline, rules, false);
    }

    // --- Card filtering ---

    private List<Card> getPlayableCards(CardGame game, CardPlayer player, TableRuleConfig rules) {
        List<Card> result = new ArrayList<>();
        for (Card c : player.hand) {
            if (!c.canPlayOn(game.topCard)) continue;
            if (c.isWildDrawFour() && !game.wildDrawFourLegal(player, c, rules)) continue;
            result.add(c);
        }
        return result;
    }

    private List<Card> applyConstraints(List<Card> playable, CardPlayer player, TableRuleConfig rules,
                                        boolean canPlayDrawCard) {
        List<Card> result = new ArrayList<>(playable);
        if (noWin && player.hand.size() == 1) {
            result.clear();
            return result;
        }
        if (!canPlayDrawCard) {
            result.removeIf(c -> c.family == Card.Family.DRAW);
        }
        if (sevenZeroStrategy == SevenZeroStrategy.NEVER) {
            if (rules.sevenRuleEnabled()) {
                result.removeIf(c -> c.family == Card.Family.NUMBER && c.number == 7);
            }
            if (rules.zeroRuleEnabled()) {
                result.removeIf(c -> c.family == Card.Family.NUMBER && c.number == 0);
            }
        }
        return result;
    }

    // --- Card scoring ---

    private Card chooseBestCard(List<Card> candidates, CardGame game, CardPlayer realPlayer,
                                TableRuleConfig rules) {
        Card best = null;
        int bestScore = Integer.MIN_VALUE;
        List<Card> tied = new ArrayList<>();
        for (Card card : candidates) {
            int score = scoreCard(card, game, realPlayer, rules);
            if (score > bestScore) {
                bestScore = score;
                best = card;
                tied.clear();
                tied.add(card);
            } else if (score == bestScore) {
                tied.add(card);
            }
        }
        if (tied.size() > 1) {
            return tied.get(new Random().nextInt(tied.size()));
        }
        return best;
    }

    private int scoreCard(Card card, CardGame game, CardPlayer realPlayer, TableRuleConfig rules) {
        int score = 0;
        if (card.suit == Card.Suit.WILD) {
            score += (card.family == Card.Family.DRAW) ? -10 : 0;
        } else {
            switch (card.family) {
                case SKIP, REVERSE -> score += 20;
                case DRAW -> score += 15;
                case NUMBER -> score += 10;
            }
        }
        if (card.suit != Card.Suit.WILD) {
            int remaining = countSuitInHand(realPlayer.hand, card.suit) - 1;
            score += remaining * 3;
        }
        if (card.family == Card.Family.NUMBER) {
            if (card.number == 7 && rules.sevenRuleEnabled()) {
                switch (sevenZeroStrategy) {
                    case SMART -> score += evaluateSevenSwap(game, realPlayer);
                    case PREFER -> score += 25;
                    default -> {
                    }
                }
            }
            if (card.number == 0 && rules.zeroRuleEnabled()) {
                switch (sevenZeroStrategy) {
                    case SMART -> score += evaluateZeroRotate(game, realPlayer);
                    case PREFER -> score += 25;
                    default -> {
                    }
                }
            }
        }
        return score;
    }

    private int countSuitInHand(List<Card> hand, Card.Suit suit) {
        int count = 0;
        for (Card c : hand) {
            if (c.suit == suit) count++;
        }
        return count;
    }

    private int evaluateSevenSwap(CardGame game, CardPlayer realPlayer) {
        int mySize = realPlayer.hand.size() - 1;
        int minSize = mySize;
        boolean found = false;
        for (CardPlayer p : game.players) {
            if (p.equals(realPlayer)) continue;
            if (p.hand.size() < minSize) {
                minSize = p.hand.size();
                found = true;
            }
        }
        if (!found) return -30;
        return 5 + (mySize - minSize) * 3;
    }

    private int evaluateZeroRotate(CardGame game, CardPlayer realPlayer) {
        int botIndex = game.players.indexOf(realPlayer);
        int n = game.players.size();
        int srcIndex = game.isAntiClockwise ? (botIndex + 1) % n : Math.floorMod(botIndex - 1, n);
        int srcHandSize = game.players.get(srcIndex).hand.size();
        int mySize = realPlayer.hand.size() - 1;
        int diff = mySize - srcHandSize;
        if (diff > 0) return 5 + diff * 2;
        return -10;
    }

    // --- Auxiliary decisions ---

    private Card.Suit pickBestWildColor(CardPlayer player, Card card) {
        if (card.suit != Card.Suit.WILD) return null;
        int[] counts = new int[4];
        boolean skipped = false;
        for (Card c : player.hand) {
            if (!skipped && c.equals(card)) {
                skipped = true;
                continue;
            }
            if (c.suit != Card.Suit.WILD) {
                counts[c.suit.ordinal()]++;
            }
        }
        int bestIdx = 0;
        for (int i = 1; i < 4; i++) {
            if (counts[i] > counts[bestIdx]) bestIdx = i;
        }
        return Card.Suit.values()[bestIdx];
    }

    private UUID pickSwapTarget(CardGame game, CardPlayer realPlayer, Card card, TableRuleConfig rules) {
        if (card.family != Card.Family.NUMBER || card.number != 7 || !rules.sevenRuleEnabled()) {
            return null;
        }
        if (sevenZeroStrategy == SevenZeroStrategy.RANDOM) {
            List<CardPlayer> others = new ArrayList<>();
            for (CardPlayer p : game.players) {
                if (!p.equals(realPlayer)) others.add(p);
            }
            if (others.isEmpty()) return realPlayer.uuid;
            return others.get(new Random().nextInt(others.size())).uuid;
        }
        CardPlayer bestTarget = null;
        int minSize = Integer.MAX_VALUE;
        for (CardPlayer p : game.players) {
            if (p.equals(realPlayer)) continue;
            if (p.hand.size() < minSize) {
                minSize = p.hand.size();
                bestTarget = p;
            }
        }
        return bestTarget != null ? bestTarget.uuid : realPlayer.uuid;
    }

    private boolean shouldShoutUno(CardPlayer realPlayer, Card card, CardGame game,
                                    TableRuleConfig rules, UUID swapTarget) {
        int predictedSize;
        if (card.family == Card.Family.NUMBER && card.number == 7
                && rules.sevenRuleEnabled() && swapTarget != null) {
            CardPlayer target = game.deAmputate(swapTarget);
            predictedSize = target != null ? target.hand.size() : realPlayer.hand.size() - 1;
        } else if (card.family == Card.Family.NUMBER && card.number == 0 && rules.zeroRuleEnabled()) {
            int botIndex = game.players.indexOf(realPlayer);
            int n = game.players.size();
            int srcIndex = game.isAntiClockwise ? (botIndex + 1) % n : Math.floorMod(botIndex - 1, n);
            predictedSize = game.players.get(srcIndex).hand.size();
        } else {
            predictedSize = realPlayer.hand.size() - 1;
        }
        if (predictedSize <= 1) {
            return new Random().nextFloat() >= forgetChance;
        }
        return false;
    }

    public String describe() {
        return (noWin ? "不赢" : "正常") + "/" + sevenZeroStrategy + "/忘喊" + Math.round(forgetChance * 100) + "%/延迟"
                + noDelay + "/" + (startGame ? "自动开局" : "不自动开局");
    }
}
