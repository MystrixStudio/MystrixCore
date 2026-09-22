package com.mystrixcore.timer.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DurationParser {
    private static final Pattern UNIT_PART = Pattern.compile("(\\d+)([hms])");

    private DurationParser() {
    }

    public static int parseSeconds(String input, int maxSeconds) {
        if (input == null) throw new IllegalArgumentException("Debes indicar una duración.");
        String value = input.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) throw new IllegalArgumentException("Debes indicar una duración.");

        long seconds;
        if (value.indexOf(':') >= 0) seconds = parseClock(value);
        else if (value.matches("\\d+")) seconds = parsePositiveLong(value, "Duración inválida.");
        else seconds = parseUnits(value);

        if (seconds <= 0) throw new IllegalArgumentException("La duración debe ser mayor que cero.");
        if (seconds > maxSeconds) {
            throw new IllegalArgumentException("La duración máxima permitida es " + maxSeconds + " segundos.");
        }
        return (int) seconds;
    }

    private static long parseClock(String value) {
        String[] parts = value.split(":", -1);
        if (parts.length != 2 && parts.length != 3) throw new IllegalArgumentException("Usa MM:SS o HH:MM:SS.");
        for (String part : parts) if (!part.matches("\\d+")) throw new IllegalArgumentException("Usa MM:SS o HH:MM:SS.");

        long hours = parts.length == 3 ? parsePositiveLong(parts[0], "Hora inválida.") : 0;
        long minutes = parsePositiveLong(parts[parts.length - 2], "Minuto inválido.");
        long seconds = parsePositiveLong(parts[parts.length - 1], "Segundo inválido.");
        if (minutes >= 60 || seconds >= 60) throw new IllegalArgumentException("Los minutos y segundos deben estar entre 00 y 59.");
        return safeAdd(safeMultiply(hours, 3600), safeAdd(safeMultiply(minutes, 60), seconds));
    }

    private static long parseUnits(String value) {
        Matcher matcher = UNIT_PART.matcher(value);
        int cursor = 0;
        boolean found = false;
        boolean usedHours = false;
        boolean usedMinutes = false;
        boolean usedSeconds = false;
        long total = 0;

        while (matcher.find()) {
            if (matcher.start() != cursor) throw new IllegalArgumentException("Formato inválido. Ejemplos: 90s, 5m, 1h30m.");
            cursor = matcher.end();
            found = true;
            long amount = parsePositiveLong(matcher.group(1), "Duración inválida.");
            switch (matcher.group(2).charAt(0)) {
                case 'h' -> {
                    if (usedHours) throw new IllegalArgumentException("La unidad 'h' está repetida.");
                    usedHours = true;
                    total = safeAdd(total, safeMultiply(amount, 3600));
                }
                case 'm' -> {
                    if (usedMinutes) throw new IllegalArgumentException("La unidad 'm' está repetida.");
                    usedMinutes = true;
                    total = safeAdd(total, safeMultiply(amount, 60));
                }
                case 's' -> {
                    if (usedSeconds) throw new IllegalArgumentException("La unidad 's' está repetida.");
                    usedSeconds = true;
                    total = safeAdd(total, amount);
                }
                default -> throw new IllegalArgumentException("Unidad de tiempo desconocida.");
            }
        }
        if (!found || cursor != value.length()) throw new IllegalArgumentException("Formato inválido. Ejemplos: 90s, 5m, 1h30m.");
        return total;
    }

    private static long parsePositiveLong(String value, String error) {
        try { return Long.parseLong(value); }
        catch (NumberFormatException exception) { throw new IllegalArgumentException(error); }
    }

    private static long safeMultiply(long left, long right) {
        try { return Math.multiplyExact(left, right); }
        catch (ArithmeticException exception) { throw new IllegalArgumentException("La duración es demasiado grande."); }
    }

    private static long safeAdd(long left, long right) {
        try { return Math.addExact(left, right); }
        catch (ArithmeticException exception) { throw new IllegalArgumentException("La duración es demasiado grande."); }
    }
}
