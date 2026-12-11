package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Assumption;
import com.algofuture.strategychat.domain.model.Extraction.Change;
import com.algofuture.strategychat.domain.model.Extraction.Doubt;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.Question;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.Market;
import com.algofuture.strategychat.domain.model.RuleValues.Pattern;
import com.algofuture.strategychat.domain.model.RuleValues.Signal;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.RuleValues.Zone;
import com.algofuture.strategychat.domain.model.Rules;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatRulesTest {

    /** What Claude returns for the 8 AM sweep: "La vela de 3H de 5 a 8 marca el rango... RR 1:2". */
    public static final List<Change> EIGHT_AM_SWEEP = List.of(
            new Change("timeframe", "H1"), new Change("level", "TIME_RANGE"),
            new Change("levelFrom", "05:00"), new Change("levelTo", "08:00"),
            new Change("signal", "SWEEP_CLOSE_INSIDE"), new Change("sides", "ONE"),
            new Change("direction", "AGAINST_MOVE"), new Change("windowFrom", "08:00"),
            new Change("target", "FIXED_R"), new Change("targetR", "2"));

    private static Rules eightAmSweep() {
        ChangeConverter.Result r = ChangeConverter.convert(EIGHT_AM_SWEEP);
        assertTrue(r.invalid().isEmpty(), r.invalid().toString());
        return r.rules();
    }

    @Test
    void convertsEveryPairToItsType() {
        Rules r = eightAmSweep();
        assertEquals(LocalTime.of(5, 0), r.get(Field.LEVEL_FROM));
        assertEquals(2.0, r.get(Field.TARGET_R));
        assertEquals(TargetType.FIXED_R, r.get(Field.TARGET));
    }

    @Test
    void dropsUnknownFieldsAndValuesThatDoNotFit() {
        ChangeConverter.Result r = ChangeConverter.convert(List.of(
                new Change("market", "BTC"), new Change("noSuchField", "x"), new Change("levelFrom", "25:00"),
                new Change("targetR", "50"), new Change("maxTradesPerDay", "1.5"), new Change("market2", "NQ"),
                new Change("stop", "WICK")));
        assertEquals(List.of(Field.STOP), r.rules().fields());
        assertEquals(6, r.invalid().size());
    }

    @Test
    void aMarketTheMessageNeverNamesIsDropped() {
        Rules nq = Rules.empty().with(Field.MARKET, Market.NQ).with(Field.STOP, StopType.WICK);
        assertFalse(ChangeConverter.withoutInventedMarket(nq, "trail the stop at the 10-day low").has(Field.MARKET));
        assertTrue(ChangeConverter.withoutInventedMarket(nq, "trail the stop at the 10-day low").has(Field.STOP));
        assertTrue(ChangeConverter.withoutInventedMarket(nq, "CRT de 1 hora en el nasdaq").has(Field.MARKET));
        assertTrue(ChangeConverter.withoutInventedMarket(nq, "Solo ES.").has(Field.MARKET));
        assertTrue(ChangeConverter.withoutInventedMarket(nq, "en el micro del S&P").has(Field.MARKET));
        assertFalse(ChangeConverter.withoutInventedMarket(nq, "esta estrategia es buena").has(Field.MARKET));
    }

    @Test
    void severalPatternsAccumulate() {
        Rules r = ChangeConverter.convert(List.of(new Change("patterns", "HAMMER"),
                new Change("patterns", "SHOOTING_STAR"), new Change("patterns", "HAMMER"))).rules();
        assertEquals(List.of(Pattern.HAMMER, Pattern.SHOOTING_STAR), r.get(Field.PATTERNS));
    }

    @Test
    void pointsBecomeTicks_inTheStopAndTheTarget() {
        Rules r = ChangeConverter.normalize(Rules.empty()
                .with(Field.STOP, StopType.POINTS).with(Field.STOP_VALUE, 10.0)
                .with(Field.TARGET, TargetType.POINTS).with(Field.TARGET_VALUE, 12.0));
        assertEquals(StopType.TICKS, r.get(Field.STOP));
        assertEquals(40.0, r.get(Field.STOP_VALUE));
        assertEquals(TargetType.TICKS, r.get(Field.TARGET));
        assertEquals(48.0, r.get(Field.TARGET_VALUE));
        // without the distance yet, points stay points so the chat asks how many
        assertEquals(StopType.POINTS, ChangeConverter.normalize(Rules.empty().with(Field.STOP, StopType.POINTS)).get(Field.STOP));
    }

    @Test
    void previousDayOnADailyChartIsThePreviousCandle_andAveragesAreSorted() {
        Rules r = ChangeConverter.normalize(ChangeConverter.convert(List.of(new Change("timeframe", "D1"),
                new Change("level", "PREVIOUS_DAY"), new Change("fastMa", "21"), new Change("slowMa", "9"))).rules());
        assertEquals(List.of(Level.PREVIOUS_CANDLE), r.get(Field.LEVEL));
        assertEquals(9, r.get(Field.FAST_MA));
        assertEquals(21, r.get(Field.SLOW_MA));
    }

    @Test
    void defaultsAreFilledByTheServer_andListedAsAssumptions() {
        Defaults.Result d = Defaults.apply(eightAmSweep());
        Rules r = d.rules();
        assertEquals(LocalTime.of(11, 0), r.get(Field.WINDOW_TO));
        assertEquals(LocalTime.of(16, 0), r.get(Field.EXIT_TIME));
        assertEquals(Zone.NEW_YORK, r.get(Field.ZONE));
        assertEquals(1, r.get(Field.MAX_TRADES_PER_DAY));
        assertFalse(r.has(Field.STOP_EXTRA_TICKS));                   // no stop yet
        assertTrue(d.assumptions().contains(new Assumption(Assumption.Kind.WINDOW, LocalTime.of(8, 0), LocalTime.of(11, 0))));
        assertEquals("Señal aceptada de 8:00 a 11:00", ChatText.of(Language.ES).assumption(d.assumptions().get(d.assumptions().size() - 2)));
        assertEquals("Signal accepted from 8:00 to 11:00", ChatText.of(Language.EN).assumption(d.assumptions().get(d.assumptions().size() - 2)));
        assertEquals(List.of(Field.STOP, Field.MARKET), MissingFields.of(r));
    }

    @Test
    void noAfternoonExitOnDailyCharts_andChicagoTimesAreOneHourEarlier() {
        assertFalse(Defaults.apply(Rules.empty().with(Field.TIMEFRAME, Timeframe.D1)).rules().has(Field.EXIT_TIME));
        Rules chicago = Defaults.apply(Rules.empty().with(Field.ZONE, Zone.CHICAGO).with(Field.TIMEFRAME, Timeframe.H4)).rules();
        assertEquals(LocalTime.of(15, 0), chicago.get(Field.EXIT_TIME));
        assertEquals(LocalTime.of(17, 0), chicago.get(Field.CANDLE_START));
        assertEquals(LocalTime.of(18, 0), Defaults.apply(Rules.empty().with(Field.TIMEFRAME, Timeframe.H4)).rules().get(Field.CANDLE_START));
    }

    @Test
    void candlePatternsNeedNoLevelNorDirection() {
        Rules r = Defaults.apply(ChangeConverter.convert(List.of(new Change("market", "NQ"),
                new Change("timeframe", "M5"), new Change("signal", "CANDLE_PATTERN"), new Change("patterns", "ENGULFING"),
                new Change("stop", "WICK"), new Change("target", "FIXED_R"), new Change("targetR", "2"))).rules()).rules();
        assertEquals(List.of(Level.NONE), r.get(Field.LEVEL));
        assertEquals(List.of(), MissingFields.of(r));
    }

    @Test
    void severalLevelsAtOnce_inAFixedOrder() {
        Rules r = ChangeConverter.normalize(ChangeConverter.convert(List.of(new Change("level", "OVERNIGHT"),
                new Change("level", "PREVIOUS_WEEK"), new Change("level", "NONE"), new Change("level", "PREVIOUS_DAY"),
                new Change("level", "TIME_RANGE"))).rules());
        assertEquals(List.of(Level.PREVIOUS_DAY, Level.PREVIOUS_WEEK, Level.OVERNIGHT, Level.TIME_RANGE), r.get(Field.LEVEL));
        Rules effective = Defaults.apply(r.with(Field.SIGNAL, Signal.SWEEP_CLOSE_INSIDE)).rules();
        assertEquals(List.of(Field.LEVEL_FROM, Field.LEVEL_TO), MissingFields.of(effective).subList(0, 2));

        Rules sameLevelsOtherOrder = ChangeConverter.normalize(Rules.empty()
                .with(Field.LEVEL, List.of(Level.TIME_RANGE, Level.OVERNIGHT, Level.PREVIOUS_WEEK, Level.PREVIOUS_DAY)));
        assertEquals(RuleFreezer.freeze(r).hash(), RuleFreezer.freeze(sameLevelsOtherOrder).hash());

        Rules three = r.with(Field.LEVEL, List.of(Level.PREVIOUS_DAY, Level.PREVIOUS_WEEK, Level.OVERNIGHT));
        assertTrue(ChatText.of(Language.ES).summary(three).contains(
                "Niveles: máximo y mínimo del día anterior, de la semana anterior y de la sesión nocturna (overnight)."));
        assertTrue(ChatText.of(Language.EN).summary(three).contains(
                "Levels: high and low of the previous day, of the previous week and of the overnight session."));
    }

    @Test
    void aSweepMayTakeSeveralCandlesToCloseBackInside() {
        Rules sweep = Rules.empty().with(Field.SIGNAL, Signal.SWEEP_CLOSE_INSIDE);

        Defaults.Result plain = Defaults.apply(sweep);
        assertEquals(1, plain.rules().get(Field.SWEEP_MIN_BARS));
        assertEquals(1, plain.rules().get(Field.SWEEP_MAX_BARS));
        assertTrue(plain.assumptions().contains(Assumption.of(Assumption.Kind.SAME_CANDLE)));

        Defaults.Result upToThree = Defaults.apply(sweep.with(Field.SWEEP_MAX_BARS, 3));
        assertEquals(1, upToThree.rules().get(Field.SWEEP_MIN_BARS));
        assertTrue(upToThree.assumptions().contains(Assumption.of(Assumption.Kind.SAME_CANDLE_TOO)));

        // "the candle that breaks closes outside" without a limit: the chat asks for the limit
        Rules closesOutside = Defaults.apply(sweep.with(Field.SWEEP_MIN_BARS, 2)).rules();
        assertFalse(closesOutside.has(Field.SWEEP_MAX_BARS));
        assertTrue(MissingFields.of(closesOutside).contains(Field.SWEEP_MAX_BARS));
        assertEquals(Question.Type.NUMBER, QuestionCatalog.question(Field.SWEEP_MAX_BARS, ChatText.of(Language.ES)).type());

        Rules swapped = ChangeConverter.normalize(sweep.with(Field.SWEEP_MIN_BARS, 3).with(Field.SWEEP_MAX_BARS, 2));
        assertEquals(2, swapped.get(Field.SWEEP_MIN_BARS));
        assertEquals(3, swapped.get(Field.SWEEP_MAX_BARS));

        Rules failedBreakout = Defaults.apply(sweep.with(Field.SWEEP_MIN_BARS, 2).with(Field.SWEEP_MAX_BARS, 3)).rules();
        assertTrue(ChatText.of(Language.ES).summary(failedBreakout).contains("Señal: una vela rompe un lado del nivel y "
                + "cierra de vuelta adentro en 3 velas como máximo, contando la que rompe; la vela que rompe cierra afuera."));
        assertTrue(ChatText.of(Language.EN).summary(failedBreakout).contains("Signal: a candle breaks one side of the level "
                + "and closes back inside within 3 candles, counting the one that breaks; the breaking candle closes outside."));
    }

    @Test
    void buttonsWriteFieldsWithoutClaude() {
        assertEquals(Market.NQ, QuestionCatalog.apply(Field.MARKET, "NQ").orElseThrow().get(Field.MARKET));
        assertEquals(3.0, QuestionCatalog.apply(Field.TARGET, "R3").orElseThrow().get(Field.TARGET_R));
        assertTrue(QuestionCatalog.apply(Field.TARGET, "1 a 3").isEmpty());              // labels are not ids
        assertEquals(1.5, QuestionCatalog.apply(Field.TARGET_R, "1,5").orElseThrow().get(Field.TARGET_R));
        assertTrue(QuestionCatalog.apply(Field.MARKET, "BTC").isEmpty());
        assertTrue(QuestionCatalog.apply(Field.SIGNAL, "SWEEP_CLOSE_INSIDE").isEmpty());   // written, not clicked
        assertTrue(QuestionCatalog.apply(Field.STOP_VALUE, "-5").isEmpty());
    }

    @Test
    void atMostThreeQuestions_oneWriteItRequest_noneWhileADoubtIsOpen() {
        List<Question> q = QuestionCatalog.questions(List.of(), MissingFields.of(Rules.empty()), ChatText.of(Language.ES));
        assertEquals(3, q.size());
        assertEquals(Question.Type.TEXT, q.get(0).type());            // level and signal: one request
        assertEquals("stop", q.get(1).field());
        assertEquals(new Question.Option("WICK", "En la punta de la mecha"), q.get(1).options().get(0));
        assertEquals("target", q.get(2).field());

        List<Question> withDoubt = QuestionCatalog.questions(List.of(new Doubt("¿De qué es el máximo de las 8?",
                List.of("De la vela de las 8:00", "Del día anterior"))), MissingFields.of(Rules.empty()), ChatText.of(Language.ES));
        assertEquals(List.of(Question.Type.DOUBT, Question.Type.CHOICE, Question.Type.CHOICE),
                withDoubt.stream().map(Question::type).toList());   // the doubt, then stop and target
        assertEquals(List.of("stop", "target"), withDoubt.subList(1, 3).stream().map(Question::field).toList());
        Question english = QuestionCatalog.questions(List.of(), List.of(Field.STOP), ChatText.of(Language.EN)).get(0);
        assertEquals("Where does the stop go?", english.text());
        assertEquals(new Question.Option("WICK", "Beyond the wick"), english.options().get(0));
    }

    @Test
    void sameRulesSameHash_whateverTheOrderTheyArrived() {
        Rules a = Rules.empty().with(Field.MARKET, Market.NQ).with(Field.TARGET_R, 2.0);
        Rules b = Rules.empty().with(Field.TARGET_R, 2.0).with(Field.MARKET, Market.NQ);
        assertEquals(RuleFreezer.freeze(a), RuleFreezer.freeze(b));
        assertEquals("{\"version\":2,\"rules\":{\"market\":\"NQ\",\"targetR\":2}}", RuleFreezer.freeze(a).json());
        assertNotEquals(RuleFreezer.freeze(a).hash(), RuleFreezer.freeze(a.with(Field.TARGET_R, 3.0)).hash());
    }

    @Test
    void summaryInPlainSentences() {
        Rules r = Defaults.apply(eightAmSweep().with(Field.MARKET, Market.NQ).with(Field.STOP, StopType.WICK)).rules();
        List<String> summary = ChatText.of(Language.ES).summary(r);
        assertTrue(summary.contains("Nivel: máximo y mínimo de 5:00 a 8:00, hora de Nueva York."), summary.toString());
        assertTrue(summary.contains("Stop: 1 tick más allá de la punta de la vela de señal."), summary.toString());
        assertTrue(summary.contains("Objetivo: 2 veces el riesgo."), summary.toString());
        List<String> english = ChatText.of(Language.EN).summary(r);
        assertTrue(english.contains("Level: high and low from 5:00 to 8:00, New York time."), english.toString());
        assertTrue(english.contains("Stop: 1 tick beyond the tip of the signal candle."), english.toString());
        assertTrue(english.contains("Target: 2 times the risk."), english.toString());
        assertEquals(summary.size(), english.size());
        assertEquals(Map.of("market", "NQ"), Rules.empty().with(Field.MARKET, Market.NQ).toJson());
    }
}
