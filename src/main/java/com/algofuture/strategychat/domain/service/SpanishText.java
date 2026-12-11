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

/** The chat in Spanish. */
public final class SpanishText extends ChatText {

    static final SpanishText INSTANCE = new SpanishText();

    private SpanishText() {
    }

    @Override public String greeting() { return "Cuéntame tu estrategia como se la explicarías a otro trader: qué velas usas, qué buscas, cómo entras y cómo sales."; }
    @Override public String nonsense() { return "No encontré una estrategia en tu mensaje. Ejemplo: «La vela de 3H de 5 a 8 marca el rango; si barre un lado y la de 1H cierra adentro, entro en contra; RR 1:2»."; }
    @Override public String opinion() { return "Eso no lo opino: la prueba con datos te lo dice. Describe tus reglas y la corremos."; }
    @Override public String tooLong() { return "Tu mensaje es muy largo. Resúmelo en las reglas principales."; }
    @Override public String callLimit() { return "Termina las reglas en el panel de la derecha."; }
    @Override public String claudeFailed() { return "No pude leer eso. Inténtalo otra vez o completa las reglas en el panel."; }
    @Override public String chatOff() { return "El chat no está disponible ahora. Puedes llenar las reglas en el panel."; }
    @Override public String ready() { return "Listo. Revisa tus reglas; al congelarlas ya no se pueden cambiar mirando el resultado."; }
    @Override public String frozen() { return "Reglas congeladas. Su código queda guardado: el mismo código siempre da el mismo resultado."; }
    @Override public String alreadyFrozen() { return "Estas reglas ya están congeladas. Para cambiar algo, empieza una estrategia nueva."; }
    @Override public String invalidAnswer() { return "Esa respuesta no es válida para esta pregunta."; }
    @Override public String writeIt() { return "No encontré qué nivel o qué señal usas. Escríbelo, por ejemplo: «el rango de 5 a 8 y entro cuando barre y cierra adentro»."; }

    @Override
    public String unsupported(String part) {
        return "Todavía no puedo probar: " + part + ". Puedes describir la estrategia sin esa parte.";
    }

    @Override
    public String question(Field field) {
        return switch (field) {
            case MARKET -> "¿En qué mercado?";
            case STOP -> "¿Dónde va el stop?";
            case TARGET -> "¿Dónde cobras?";
            case DIRECTION -> "¿Hacia dónde entras?";
            case TIMEFRAME -> "¿En qué vela ves la señal y entras?";
            case MA_TYPE -> "¿Qué tipo de media?";
            case TARGET_R -> "¿Cuántas veces el riesgo?";
            case STOP_VALUE -> "¿De cuánto es el stop?";
            case TARGET_VALUE -> "¿De cuánto es el objetivo?";
            case LEVEL_DAYS -> "¿De cuántos días es el máximo y mínimo?";
            case FAST_MA -> "¿De cuántas velas es la media rápida?";
            case SLOW_MA -> "¿De cuántas velas es la media lenta?";
            case RSI_PERIOD -> "¿De cuántas velas es el RSI?";
            case LEVEL_FROM -> "¿A qué hora empieza el rango?";
            case LEVEL_TO -> "¿A qué hora termina el rango?";
            case SWEEP_MAX_BARS -> "¿En cuántas velas como máximo tiene que cerrar de vuelta adentro, contando la que rompe?";
            default -> writeIt();
        };
    }

    @Override
    public String label(Field field, String id) {
        return switch (field + ":" + id) {
            case "STOP:WICK" -> "En la punta de la mecha";
            case "STOP:RANGE", "TARGET:OPPOSITE_EXTREME" -> "Al otro lado del rango";
            case "STOP:TICKS", "TARGET:TICKS" -> "Ticks fijos";
            case "STOP:POINTS", "TARGET:POINTS" -> "Puntos fijos";
            case "TARGET:R1" -> "1 a 1";
            case "TARGET:R2" -> "1 a 2";
            case "TARGET:R3" -> "1 a 3";
            case "DIRECTION:AGAINST_MOVE" -> "En contra del barrido";
            case "DIRECTION:WITH_MOVE" -> "A favor de la ruptura";
            case "DIRECTION:LONG_ONLY" -> "Solo compras";
            case "DIRECTION:SHORT_ONLY" -> "Solo ventas";
            case "TIMEFRAME:M1" -> "1 min";
            case "TIMEFRAME:M5" -> "5 min";
            case "TIMEFRAME:M15" -> "15 min";
            case "TIMEFRAME:H1" -> "1 hora";
            case "TIMEFRAME:H4" -> "4 horas";
            case "TIMEFRAME:D1" -> "Diario";
            case "MA_TYPE:EMA" -> "EMA (exponencial)";
            case "MA_TYPE:SMA" -> "SMA (simple)";
            default -> id;   // markets and numbers read the same in every language
        };
    }

    @Override
    public String assumption(Assumption a) {
        return switch (a.kind()) {
            case NEW_YORK -> "Horas de Nueva York";
            case WEEKDAYS -> "Lunes a viernes";
            case ONE_POSITION -> "Una posición a la vez";
            case ONE_TRADE -> "Un trade por día";
            case EITHER_SIDE -> "Cuenta el barrido de cualquier lado del nivel";
            case SIGNAL_CLOSE -> "Entrada al cierre de la vela de señal";
            case ONE_TICK -> "Stop 1 tick más allá";
            case CANDLE_START -> "Velas contadas desde las " + time(a.from()) + ", como las arma TradingView en CME";
            case WINDOW -> "Señal aceptada de " + time(a.from()) + " a " + time(a.to());
            case EXIT -> "Salida a las " + time(a.from()) + " si no toca stop ni objetivo";
            case SAME_CANDLE -> "La misma vela que barre cierra de vuelta adentro";
            case SAME_CANDLE_TOO -> "También cuenta si la vela que barre cierra adentro ella misma";
        };
    }

    @Override
    protected String blockName(Field field) {
        return switch (field) {
            case MARKET -> "el mercado";
            case LEVEL -> "el nivel";
            case SIGNAL -> "la señal";
            case STOP -> "el stop";
            default -> "el objetivo";
        };
    }

    @Override
    protected String progressLine(List<String> understood, int missing) {
        String got = understood.isEmpty() ? "" : "Entendí " + join(understood, "y") + ". ";
        return got + (missing == 1 ? "Me falta 1 dato." : "Me faltan " + missing + " datos.");
    }

    @Override
    public List<String> summary(Rules r) {
        List<String> out = new ArrayList<>();
        String zone = switch (r.get(Field.ZONE, Zone.class)) {
            case CHICAGO -> "Chicago";
            case MEXICO_CITY -> "Ciudad de México";
            case null, default -> "Nueva York";
        };
        if (r.has(Field.MARKET)) out.add("Mercado: " + r.get(Field.MARKET, Market.class).name() + ".");
        if (r.has(Field.TIMEFRAME)) {
            String start = r.has(Field.CANDLE_START) ? ", contadas desde las " + time(r, Field.CANDLE_START) : "";
            out.add("Vela: " + timeframe(r.get(Field.TIMEFRAME, Timeframe.class)) + start + ".");
        }
        List<String> levels = levels(r).stream().map(l -> switch (l) {
            case PREVIOUS_CANDLE -> "de la vela anterior";
            case PREVIOUS_DAY -> "del día anterior";
            case PREVIOUS_WEEK -> "de la semana anterior";
            case OVERNIGHT -> "de la sesión nocturna (overnight)";
            case TIME_RANGE -> "de " + time(r, Field.LEVEL_FROM) + " a " + time(r, Field.LEVEL_TO) + ", hora de " + zone;
            case N_DAY_HIGH_LOW -> "de los últimos " + r.get(Field.LEVEL_DAYS) + " días";
            case NONE -> "";
        }).filter(s -> !s.isEmpty()).toList();
        if (!levels.isEmpty()) {
            out.add((levels.size() == 1 ? "Nivel" : "Niveles") + ": máximo y mínimo " + join(levels, "y") + ".");
        }
        String signal = switch (r.get(Field.SIGNAL, Signal.class)) {
            case SWEEP_CLOSE_INSIDE -> "una vela rompe " + (r.is(Field.SIDES, Sides.ONE) ? "un solo lado" : "un lado")
                    + " del nivel y cierra de vuelta adentro" + sweepCandles(r);
            case BREAKOUT_CLOSE_OUTSIDE -> "una vela cierra fuera del nivel";
            case FVG -> "aparece un FVG (hueco entre velas)";
            case CANDLE_PATTERN -> "vela " + patterns(r);
            case MA_CROSS -> "cruce de la " + r.get(Field.MA_TYPE) + " " + r.get(Field.FAST_MA) + " y la " + r.get(Field.SLOW_MA);
            case RSI -> "RSI(" + r.get(Field.RSI_PERIOD) + ")"
                    + (r.has(Field.RSI_BUY_BELOW) ? ", compra abajo de " + number(r.get(Field.RSI_BUY_BELOW)) : "")
                    + (r.has(Field.RSI_SELL_ABOVE) ? ", vende arriba de " + number(r.get(Field.RSI_SELL_ABOVE)) : "");
            case null -> null;
        };
        if (signal != null) {
            String window = r.has(Field.WINDOW_FROM) ? ", de " + time(r, Field.WINDOW_FROM) + " a " + time(r, Field.WINDOW_TO) : "";
            out.add("Señal: " + signal + window + ".");
        }
        String entry = switch (r.get(Field.ENTRY, Entry.class)) {
            case SIGNAL_CLOSE -> "al cierre de la vela de señal";
            case NEXT_OPEN -> "en la apertura de la vela siguiente";
            case LIMIT_AT_LEVEL -> "con orden límite en el nivel";
            case null -> null;
        };
        String direction = switch (r.get(Field.DIRECTION, Direction.class)) {
            case AGAINST_MOVE -> ", en contra del movimiento";
            case WITH_MOVE -> ", a favor del movimiento";
            case LONG_ONLY -> ", solo compras";
            case SHORT_ONLY -> ", solo ventas";
            case null -> "";
        };
        if (entry != null) out.add("Entrada: " + entry + direction + ".");
        int extra = r.has(Field.STOP_EXTRA_TICKS) ? r.get(Field.STOP_EXTRA_TICKS, Integer.class) : 0;
        String ticks = extra == 0 ? "" : extra == 1 ? "1 tick " : extra + " ticks ";
        String stop = switch (r.get(Field.STOP, StopType.class)) {
            case WICK -> ticks + "más allá de la punta de la vela de señal";
            case RANGE -> ticks + "más allá del otro lado del nivel";
            case TICKS -> number(r.get(Field.STOP_VALUE)) + " ticks";
            case POINTS -> number(r.get(Field.STOP_VALUE)) + " puntos";
            case ATR -> number(r.get(Field.STOP_VALUE)) + " ATR";
            case NONE -> "sin stop";
            case null -> null;
        };
        if (stop != null) out.add("Stop: " + stop + ".");
        String target = switch (r.get(Field.TARGET, TargetType.class)) {
            case FIXED_R -> number(r.get(Field.TARGET_R)) + " veces el riesgo";
            case OPPOSITE_EXTREME -> "el extremo opuesto del nivel";
            case OPPOSITE_SIGNAL -> "hasta la señal contraria";
            case TICKS -> number(r.get(Field.TARGET_VALUE)) + " ticks";
            case POINTS -> number(r.get(Field.TARGET_VALUE)) + " puntos";
            case null -> null;
        };
        if (target != null) out.add("Objetivo: " + target + ".");
        if (r.has(Field.EXIT_TIME)) {
            out.add("Salida: a las " + time(r, Field.EXIT_TIME) + " si no tocó stop ni objetivo.");
        } else if (r.has(Field.EXIT_BARS)) {
            out.add("Salida: después de " + r.get(Field.EXIT_BARS) + " velas si no tocó stop ni objetivo.");
        }
        if (r.has(Field.MAX_TRADES_PER_DAY)) {
            int n = r.get(Field.MAX_TRADES_PER_DAY, Integer.class);
            out.add(n == 1 ? "Máximo 1 trade por día." : "Máximo " + n + " trades por día.");
        }
        out.add("Horas de " + zone + ".");
        return out;
    }

    /** Empty for the plain case: the sweeping candle itself closes back inside. */
    private static String sweepCandles(Rules r) {
        Integer min = r.get(Field.SWEEP_MIN_BARS, Integer.class), max = r.get(Field.SWEEP_MAX_BARS, Integer.class);
        if (max == null || max == 1) {
            return "";
        }
        String within = " en " + max + " velas como máximo, contando la que rompe";
        if (min == null || min == 1) return within;
        return within + (min == 2 ? "; la vela que rompe cierra afuera" : "; no antes de la vela " + min);
    }

    private static String timeframe(Timeframe t) {
        return switch (t) {
            case M1 -> "1 minuto";
            case M5 -> "5 minutos";
            case M15 -> "15 minutos";
            case M30 -> "30 minutos";
            case H1 -> "1 hora";
            case H2 -> "2 horas";
            case H3 -> "3 horas";
            case H4 -> "4 horas";
            case D1 -> "diaria";
        };
    }

    private static String patterns(Rules r) {
        if (!(r.get(Field.PATTERNS) instanceof List<?> list)) {
            return "?";
        }
        return join(list.stream().map(p -> switch ((Pattern) p) {
            case MARUBOZU -> "marubozu";
            case ENGULFING -> "envolvente";
            case HAMMER -> "martillo";
            case SHOOTING_STAR -> "estrella fugaz";
            case DOJI -> "doji";
            case PIN_BAR -> "pin bar";
        }).toList(), "o");
    }
}
