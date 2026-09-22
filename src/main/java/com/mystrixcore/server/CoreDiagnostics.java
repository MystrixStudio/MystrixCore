package com.mystrixcore.server;

import com.mystrixcore.api.MystrixCoreApi;
import com.mystrixcore.api.diagnostic.DiagnosticService;
import com.mystrixcore.scheduler.CoreSchedulerService;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Registers on-demand self checks for MystrixCore. */
public final class CoreDiagnostics {
    private CoreDiagnostics() {}

    public static void register() {
        MystrixCoreApi.diagnostics().register("mystrixcore.runtime", repair -> {
            List<DiagnosticService.Finding> out = new ArrayList<>();

            if (!MystrixCoreApi.storage().isAttached()) {
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "storage.detached", DiagnosticService.Severity.WARNING,
                        "StorageService no está adjunto a un mundo activo.", false));
            }

            if (!Files.isRegularFile(MystrixCoreApi.config().file())) {
                if (repair) MystrixCoreApi.config().reload();
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "config.missing", DiagnosticService.Severity.WARNING,
                        "No existe config/mystrix/core.json; se usarán valores seguros por defecto.", true));
            }

            long failures = CoreSchedulerService.failedTasks();
            if (failures > 0) {
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "scheduler.failures", DiagnosticService.Severity.ERROR,
                        "El scheduler central ha registrado " + failures + " tareas fallidas desde el arranque.", false));
            }

            long capped = CoreSchedulerService.cappedTicks();
            if (capped > 0) {
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "scheduler.capped", DiagnosticService.Severity.WARNING,
                        "El límite maxTasksPerTick se alcanzó en " + capped + " ticks; revisa una ráfaga de tareas o aumenta el límite con cautela.", false));
            }

            var network = MystrixCoreApi.network().stats();
            if (network.handlerFailures() > 0) {
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "network.handler_failures", DiagnosticService.Severity.ERROR,
                        "El envelope de red registró " + network.handlerFailures() + " handlers C2S con excepción en esta sesión.", false));
            }
            if (network.incompatibleClients() > 0) {
                out.add(new DiagnosticService.Finding(
                        "mystrixcore", "network.incompatible_clients", DiagnosticService.Severity.WARNING,
                        "Hay " + network.incompatibleClients() + " cliente(s) con protocolo/API Core incompatible.", false));
            }

            return List.copyOf(out);
        });
    }
}
