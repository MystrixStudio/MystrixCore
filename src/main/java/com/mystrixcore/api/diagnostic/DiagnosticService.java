package com.mystrixcore.api.diagnostic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** On-demand diagnostics registry. Checks execute only when requested. */
public final class DiagnosticService {
    public record Finding(String module, String key, Severity severity, String message, boolean autoRepairable) {}
    public enum Severity { INFO, WARNING, ERROR }
    public interface Check { List<Finding> run(boolean repair); }

    private final Map<String, Check> checks = new ConcurrentHashMap<>();

    public void register(String id, Check check) {
        if (id == null || id.isBlank() || check == null) throw new IllegalArgumentException("id/check");
        checks.put(id, check);
    }

    public List<Finding> runAll(boolean repair) {
        List<Finding> out = new ArrayList<>();
        checks.forEach((id, check) -> {
            try { out.addAll(check.run(repair)); }
            catch (Throwable error) { out.add(new Finding("mystrixcore", id, Severity.ERROR, error.toString(), false)); }
        });
        return List.copyOf(out);
    }

    public Map<String, Check> checks() { return Map.copyOf(checks); }
}
