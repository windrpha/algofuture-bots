package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Assumption;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.RuleValues.Direction;
import com.algofuture.strategychat.domain.model.RuleValues.Entry;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.Market;
import com.algofuture.strategychat.domain.model.RuleValues.Pattern;
import com.algofuture.strategychat.domain.model.RuleValues.Sides;
import com.algofuture.strategychat.domain.model.RuleValues.Signal;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.RuleValues.Zone;
import com.algofuture.strategychat.domain.model.Rules;

import java.util.ArrayList;
import java.util.List;

/** The chat in English. */
public final class EnglishText extends ChatText {

    static final EnglishText INSTANCE = new EnglishText();

    private EnglishText() {
    }

    @Override public String greeting() { return "Tell me your strategy the way you would explain it to another trader: which candles you use, what you look for, how you get in and how you get out."; }
    @Override public String nonsense() { return "I couldn't find a strategy in your message. Example: \"The 3H candle from 5 to 8 sets the range; if it sweeps one side and the 1H candle closes back inside, I fade it; 1:2 RR.\""; }
    @Override public String opinion() { return "I don't give opinions on that: the test with real data will tell you. Describe your rules and we'll run it."; }
    @Override public String tooLong() { return "Your message is too long. Sum it up in the main rules."; }
    @Override public String callLimit() { return "Finish the rules in the panel on the right."; }
    @Override public String claudeFailed() { return "I couldn't read that. Try again or fill in the rules in the panel."; }
    @Override public String chatOff() { return "The chat is not available right now. You can fill in the rules in the panel."; }
    @Override public String ready() { return "Done. Check your rules; once frozen they can't be changed after seeing the result."; }
    @Override public String frozen() { return "Rules frozen. Their code is saved: the same code always gives the same result."; }
    @Override public String alreadyFrozen() { return "These rules are already frozen. To change anything, start a new strategy."; }
    @Override public String invalidAnswer() { return "That answer isn't valid for this question."; }
    @Override public String writeIt() { return "I couldn't find which level or signal you use. Write it, for example: \"the 5 to 8 range, and I enter when it sweeps and closes back inside\"."; }

    @Override
    public String unsupported(String part) {
        return "I can't test this yet: " + part + ". You can describe the strategy without that part.";
    }

    @Override
    public String question(Field field) {
        return switch (field) {
            case MARKET -> "Which market?";
            case STOP -> "Where does the stop go?";
            case TARGET -> "Where do you take profit?";
            case DIRECTION -> "Which way do you enter?";
            case TIMEFRAME -> "On which candle do you see the signal and enter?";
            case MA_TYPE -> "Which kind of moving average?";
            case TARGET_R -> "How many times the risk?";
            case STOP_VALUE -> "How big is the stop?";
            case TARGET_VALUE -> "How big is the target?";
            case LEVEL_DAYS -> "The high and low of how many days?";
            case FAST_MA -> "How many candles in the fast average?";
            case SLOW_MA -> "How many candles in the slow average?";
            case RSI_PERIOD -> "How many candles in the RSI?";
            case LEVEL_FROM -> "What time does the range start?";
            case LEVEL_TO -> "What time does the range end?";
            case SWEEP_MAX_BARS -> "Within how many candles at most must it close back inside, counting the one that breaks?";
            default -> writeIt();
        };
    }

    @Override
    public String label(Field field, String id) {
        return switch (field + ":" + id) {
            case "STOP:WICK" -> "Beyond the wick";
            case "STOP:RANGE", "TARGET:OPPOSITE_EXTREME" -> "Other side of the range";
            case "STOP:TICKS", "TARGET:TICKS" -> "Fixed ticks";
            case "STOP:POINTS", "TARGET:POINTS" -> "Fixed points";
            case "TARGET:R1" -> "1 to 1";
            case "TARGET:R2" -> "1 to 2";
            case "TARGET:R3" -> "1 to 3";
            case "DIRECTION:AGAINST_MOVE" -> "Against the sweep";
            case "DIRECTION:WITH_MOVE" -> "With the breakout";
            case "DIRECTION:LONG_ONLY" -> "Longs only";
            case "DIRECTION:SHORT_ONLY" -> "Shorts only";
            case "TIMEFRAME:M1" -> "1 min";
            case "TIMEFRAME:M5" -> "5 min";
            case "TIMEFRAME:M15" -> "15 min";
            case "TIMEFRAME:H1" -> "1 hour";
            case "TIMEFRAME:H4" -> "4 hours";
            case "TIMEFRAME:D1" -> "Daily";
            case "MA_TYPE:EMA" -> "EMA (exponential)";
            case "MA_TYPE:SMA" -> "SMA (simple)";
            default -> id;   // markets and numbers read the same in every language
        };
    }

    @Override
    public String assumption(Assumption a) {
        return switch (a.kind()) {
            case NEW_YORK -> "New York time";
            case WEEKDAYS -> "Monday to Friday";
            case ONE_POSITION -> "One position at a time";
            case ONE_TRADE -> "One trade per day";
            case EITHER_SIDE -> "A sweep of either side of the level counts";
            case SIGNAL_CLOSE -> "Entry at the close of the signal candle";
            case ONE_TICK -> "Stop 1 tick beyond";
            case CANDLE_START -> "Candles counted from " + time(a.from()) + ", the way TradingView builds them on CME";
            case WINDOW -> "Signal accepted from " + time(a.from()) + " to " + time(a.to());
            case EXIT -> "Exit at " + time(a.from()) + " if neither stop nor target is hit";
            case SAME_CANDLE -> "The sweeping candle itself closes back inside";
            case SAME_CANDLE_TOO -> "It also counts if the sweeping candle itself closes back inside";
        };
    }

    @Override
    protected String blockName(Field field) {
        return switch (field) {
            case MARKET -> "the market";
            case LEVEL -> "the level";
            case SIGNAL -> "the signal";
            case STOP -> "the stop";
            default -> "the target";
        };
    }

    @Override
    protected String progressLine(List<String> understood, int missing) {
        String got = understood.isEmpty() ? "" : "I got " + join(understood, "and") + ". ";
        return got + (missing == 1 ? "1 item missing." : missing + " items missing.");
    }

    @Override
    public List<String> summary(Rules r) {
        List<String> out = new ArrayList<>();
        String zone = switch (r.get(Field.ZONE, Zone.class)) {
            case CHICAGO -> "Chicago";
            case MEXICO_CITY -> "Mexico City";
            case null, default -> "New York";
        };
        if (r.has(Field.MARKET)) out.add("Market: " + r.get(Field.MARKET, Market.class).name() + ".");
        if (r.has(Field.TIMEFRAME)) {
            String start = r.has(Field.CANDLE_START) ? ", counted from " + time(r, Field.CANDLE_START) : "";
            out.add("Candle: " + timeframe(r.get(Field.TIMEFRAME, Timeframe.class)) + start + ".");
        }
        List<String> levels = levels(r).stream().map(l -> switch (l) {
            case PREVIOUS_CANDLE -> "of the previous candle";
            case PREVIOUS_DAY -> "of the previous day";
            case PREVIOUS_WEEK -> "of the previous week";
            case OVERNIGHT -> "of the overnight session";
            case TIME_RANGE -> "from " + time(r, Field.LEVEL_FROM) + " to " + time(r, Field.LEVEL_TO) + ", " + zone + " time";
            case N_DAY_HIGH_LOW -> "of the last " + r.get(Field.LEVEL_DAYS) + " days";
            case NONE -> "";
        }).filter(s -> !s.isEmpty()).toList();
        if (!levels.isEmpty()) {
            out.add((levels.size() == 1 ? "Level" : "Levels") + ": high and low " + join(levels, "and") + ".");
        }
        String signal = switch (r.get(Field.SIGNAL, Signal.class)) {
            case SWEEP_CLOSE_INSIDE -> "a candle breaks " + (r.is(Field.SIDES, Sides.ONE) ? "only one side" : "one side")
                    + " of the level and closes back inside" + sweepCandles(r);
            case BREAKOUT_CLOSE_OUTSIDE -> "a candle closes outside the level";
            case FVG -> "an FVG (gap between candles) forms";
            case CANDLE_PATTERN -> patterns(r) + " candle";
            case MA_CROSS -> r.get(Field.FAST_MA) + "/" + r.get(Field.SLOW_MA) + " " + r.get(Field.MA_TYPE) + " cross";
            case RSI -> "RSI(" + r.get(Field.RSI_PERIOD) + ")"
                    + (r.has(Field.RSI_BUY_BELOW) ? ", buy below " + number(r.get(Field.RSI_BUY_BELOW)) : "")
                    + (r.has(Field.RSI_SELL_ABOVE) ? ", sell above " + number(r.get(Field.RSI_SELL_ABOVE)) : "");
            case null -> null;
        };
        if (signal != null) {
            String window = r.has(Field.WINDOW_FROM) ? ", from " + time(r, Field.WINDOW_FROM) + " to " + time(r, Field.WINDOW_TO) : "";
            out.add("Signal: " + signal + window + ".");
        }
        String entry = switch (r.get(Field.ENTRY, Entry.class)) {
            case SIGNAL_CLOSE -> "at the close of the signal candle";
            case NEXT_OPEN -> "at the open of the next candle";
            case LIMIT_AT_LEVEL -> "with a limit order at the level";
            case null -> null;
        };
        String direction = switch (r.get(Field.DIRECTION, Direction.class)) {
            case AGAINST_MOVE -> ", against the move";
            case WITH_MOVE -> ", with the move";
            case LONG_ONLY -> ", longs only";
            case SHORT_ONLY -> ", shorts only";
            case null -> "";
        };
        if (entry != null) out.add("Entry: " + entry + direction + ".");
        int extra = r.has(Field.STOP_EXTRA_TICKS) ? r.get(Field.STOP_EXTRA_TICKS, Integer.class) : 0;
        String ticks = extra == 0 ? "" : extra == 1 ? "1 tick " : extra + " ticks ";
        String stop = switch (r.get(Field.STOP, StopType.class)) {
            case WICK -> ticks + "beyond the tip of the signal candle";
            case RANGE -> ticks + "beyond the other side of the level";
            case TICKS -> number(r.get(Field.STOP_VALUE)) + " ticks";
            case POINTS -> number(r.get(Field.STOP_VALUE)) + " points";
            case ATR -> number(r.get(Field.STOP_VALUE)) + " ATR";
            case NONE -> "no stop";
            case null -> null;
        };
        if (stop != null) out.add("Stop: " + stop + ".");
        String target = switch (r.get(Field.TARGET, TargetType.class)) {
            case FIXED_R -> number(r.get(Field.TARGET_R)) + " times the risk";
            case OPPOSITE_EXTREME -> "the opposite extreme of the level";
            case OPPOSITE_SIGNAL -> "until the opposite signal";
            case TICKS -> number(r.get(Field.TARGET_VALUE)) + " ticks";
            case POINTS -> number(r.get(Field.TARGET_VALUE)) + " points";
            case null -> null;
        };
        if (target != null) out.add("Target: " + target + ".");
        if (r.has(Field.EXIT_TIME)) {
            out.add("Exit: at " + time(r, Field.EXIT_TIME) + " if neither stop nor target was hit.");
        } else if (r.has(Field.EXIT_BARS)) {
            out.add("Exit: after " + r.get(Field.EXIT_BARS) + " candles if neither stop nor target was hit.");
        }
        if (r.has(Field.MAX_TRADES_PER_DAY)) {
            int n = r.get(Field.MAX_TRADES_PER_DAY, Integer.class);
            out.add(n == 1 ? "At most 1 trade per day." : "At most " + n + " trades per day.");
        }
        out.add(zone + " time.");
        return out;
    }

    /** Empty for the plain case: the sweeping candle itself closes back inside. */
    private static String sweepCandles(Rules r) {
        Integer min = r.get(Field.SWEEP_MIN_BARS, Integer.class), max = r.get(Field.SWEEP_MAX_BARS, Integer.class);
        if (max == null || max == 1) {
            return "";
        }
        String within = " within " + max + " candles, counting the one that breaks";
        if (min == null || min == 1) return within;
        return within + (min == 2 ? "; the breaking candle closes outside" : "; not before candle " + min);
    }

    private static String timeframe(Timeframe t) {
        return switch (t) {
            case M1 -> "1 minute";
            case M5 -> "5 minutes";
            case M15 -> "15 minutes";
            case M30 -> "30 minutes";
            case H1 -> "1 hour";
            case H2 -> "2 hours";
            case H3 -> "3 hours";
            case H4 -> "4 hours";
            case D1 -> "daily";
        };
    }

    private static String patterns(Rules r) {
        if (!(r.get(Field.PATTERNS) instanceof List<?> list)) {
            return "?";
        }
        return join(list.stream().map(p -> switch ((Pattern) p) {
            case MARUBOZU -> "marubozu";
            case ENGULFING -> "engulfing";
            case HAMMER -> "hammer";
            case SHOOTING_STAR -> "shooting star";
            case DOJI -> "doji";
            case PIN_BAR -> "pin bar";
        }).toList(), "or");
    }
}
