package com.mystrixcore.api.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight server-side localization registry for dynamic/admin messages.
 * Client HUD text should still prefer normal Minecraft translatable components when possible.
 */
public final class LocalizationService {
    private final Map<String, ConcurrentHashMap<String, String>> bundles = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerLocales = new ConcurrentHashMap<>();
    private volatile String defaultLocale = "es_es";

    public void defaultLocale(String locale) { defaultLocale = normalizeLocale(locale); }
    public String defaultLocale() { return defaultLocale; }

    public void setPlayerLocale(UUID player, String locale) {
        if (player == null) return;
        if (locale == null || locale.isBlank()) playerLocales.remove(player);
        else playerLocales.put(player, normalizeLocale(locale));
    }

    public String playerLocale(UUID player) {
        return player == null ? defaultLocale : playerLocales.getOrDefault(player, defaultLocale);
    }

    public void clearPlayer(UUID player) {
        if (player != null) playerLocales.remove(player);
    }

    public void register(String locale, String key, String value) {
        String safeLocale = normalizeLocale(locale);
        String safeKey = normalizeKey(key);
        bundles.computeIfAbsent(safeLocale, ignored -> new ConcurrentHashMap<>())
                .put(safeKey, value == null ? "" : value);
    }

    public void registerBundle(String locale, Map<String, String> entries) {
        if (entries == null || entries.isEmpty()) return;
        entries.forEach((key, value) -> register(locale, key, value));
    }

    public String translate(String locale, String key, Object... args) {
        String safeLocale = normalizeLocale(locale == null || locale.isBlank() ? defaultLocale : locale);
        String safeKey = normalizeKey(key);
        String pattern = value(safeLocale, safeKey);
        if (pattern == null && !safeLocale.equals(defaultLocale)) pattern = value(defaultLocale, safeKey);
        if (pattern == null && !defaultLocale.equals("en_us")) pattern = value("en_us", safeKey);
        if (pattern == null) pattern = safeKey;
        if (args == null || args.length == 0) return pattern;
        return MessageFormat.format(pattern, args);
    }

    public String translate(UUID player, String key, Object... args) {
        return translate(playerLocale(player), key, args);
    }

    public Map<String, String> snapshot(String locale) {
        Map<String, String> map = bundles.get(normalizeLocale(locale));
        return map == null ? Map.of() : Map.copyOf(map);
    }

    private String value(String locale, String key) {
        Map<String, String> map = bundles.get(locale);
        return map == null ? null : map.get(key);
    }

    private static String normalizeLocale(String locale) {
        if (locale == null) return "es_es";
        String value = locale.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if (!value.matches("[a-z]{2}_[a-z]{2}")) return "es_es";
        return value;
    }

    private static String normalizeKey(String key) {
        if (key == null) throw new IllegalArgumentException("translation key");
        String value = key.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_.-]{1,160}")) throw new IllegalArgumentException("Invalid translation key: " + key);
        return value;
    }
}
