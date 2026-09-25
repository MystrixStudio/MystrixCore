package com.mystrixcore.server.assets;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mystrixcore.api.MystrixCoreApi;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Optional;

public final class AssetCommands {
    private AssetCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("asset")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> status(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("path").executes(ctx -> path(ctx.getSource())))
                .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource())))
                .then(Commands.literal("info")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> info(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("import")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("file", StringArgumentType.greedyString())
                                        .executes(ctx -> importAsset(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "file"),
                                                false
                                        )))))
                .then(Commands.literal("importall")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("file", StringArgumentType.greedyString())
                                        .executes(ctx -> importAsset(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "file"),
                                                true
                                        )))))
                .then(Commands.literal("send")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> send(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                false
                                        )))))
                .then(Commands.literal("force")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> send(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                true
                                        )))))
                .then(Commands.literal("broadcast")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> broadcast(ctx.getSource(), StringArgumentType.getString(ctx, "id"), false))))
                .then(Commands.literal("broadcastforce")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> broadcast(ctx.getSource(), StringArgumentType.getString(ctx, "id"), true))))
                .then(Commands.literal("autosync")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("value", BoolArgumentType.bool())
                                        .executes(ctx -> autoSync(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                BoolArgumentType.getBool(ctx, "value")
                                        )))))
                .then(Commands.literal("clientremove")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> clientRemove(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                false
                                        )))))
                .then(Commands.literal("clientpurge")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> clientRemove(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                true
                                        )))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> remove(ctx.getSource(), StringArgumentType.getString(ctx, "id"), false))))
                .then(Commands.literal("purge")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> remove(ctx.getSource(), StringArgumentType.getString(ctx, "id"), true))))
                .then(Commands.literal("help").executes(ctx -> help(ctx.getSource())));
    }

    private static int status(CommandSourceStack source) {
        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        if (!service.isAttached()) {
            source.sendFailure(Component.literal("§cRuntime Asset backend no está adjunto al servidor."));
            return 0;
        }
        AssetBackend.BackendStats backend = service.stats();
        AssetTransferManager.TransferStats transfer = AssetTransferManager.stats();
        source.sendSuccess(() -> Component.literal(
                "§dRuntimeAssets §7assets=" + backend.assets()
                        + " indexed=" + humanBytes(backend.indexedBytes())
                        + " cacheRAM=" + humanBytes(backend.memoryCacheBytes())
                        + " sessions=" + transfer.activeSessions()
                        + " sent=" + humanBytes(transfer.bytesSent())
                        + " chunks=" + transfer.chunksSent()
                        + " ready=" + transfer.readyAcks()
                        + " nack=" + transfer.nackAcks()
                        + " rejected=" + transfer.rejectedRequests()
        ), false);
        return 1;
    }

    private static int path(CommandSourceStack source) {
        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        if (!service.isAttached()) return 0;
        source.sendSuccess(() -> Component.literal("§dImports RuntimeAssets: §f" + service.importsDirectory().toAbsolutePath()), false);
        return 1;
    }

    private static int list(CommandSourceStack source) {
        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        var records = service.listRecords();
        source.sendSuccess(() -> Component.literal("§dRuntimeAssets §7(" + records.size() + ")"), false);
        for (RuntimeAssetRecord record : records.stream().limit(50).toList()) {
            source.sendSuccess(() -> Component.literal(
                    "§f" + record.id() + " §8| §7" + record.width() + "x" + record.height()
                            + " " + humanBytes(record.byteSize())
                            + " sha=" + record.sha256().substring(0, 12)
                            + " auto=" + (record.autoSync() ? "§aON" : "§cOFF")
            ), false);
        }
        if (records.size() > 50) {
            source.sendSuccess(() -> Component.literal("§8… " + (records.size() - 50) + " assets adicionales"), false);
        }
        return 1;
    }

    private static int info(CommandSourceStack source, String rawId) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        Optional<RuntimeAssetRecord> record = MystrixCoreApi.serverRuntimeAssets().record(id);
        if (record.isEmpty()) {
            source.sendFailure(Component.literal("§cAsset no encontrado: " + id));
            return 0;
        }
        RuntimeAssetRecord r = record.get();
        source.sendSuccess(() -> Component.literal(
                "§d" + r.id() + " §7| " + r.width() + "x" + r.height()
                        + " | " + humanBytes(r.byteSize())
                        + " | autoSync=" + r.autoSync()
                        + " | sha256=" + r.sha256()
        ), false);
        return 1;
    }

    private static int importAsset(CommandSourceStack source, String rawId, String file, boolean autoSync) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        source.sendSuccess(() -> Component.literal("§7Importando " + file + " como §f" + id + "§7…"), false);
        service.importPng(id, file, autoSync).whenComplete((record, error) ->
                source.getServer().execute(() -> {
                    if (error != null) {
                        Throwable cause = error.getCause() != null ? error.getCause() : error;
                        source.sendFailure(Component.literal("§cNo se pudo importar " + id + ": " + cause.getMessage()));
                        return;
                    }
                    source.sendSuccess(() -> Component.literal(
                            "§aAsset publicado: §f" + record.id()
                                    + " §7" + record.width() + "x" + record.height()
                                    + " " + humanBytes(record.byteSize())
                                    + " sha=" + record.sha256().substring(0, 12)
                                    + " autoSync=" + record.autoSync()
                    ), false);
                    if (autoSync) {
                        int sent = AssetTransferManager.broadcastManifest(source.getServer(), record.id(), false);
                        source.sendSuccess(() -> Component.literal("§aManifest enviado a " + sent + " cliente(s)."), false);
                    }
                })
        );
        return 1;
    }

    private static int send(CommandSourceStack source, String rawId, Collection<ServerPlayer> targets, boolean force) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        int sent = AssetTransferManager.sendManifest(targets, id, force);
        if (sent == 0 && MystrixCoreApi.serverRuntimeAssets().record(id).isEmpty()) {
            source.sendFailure(Component.literal("§cAsset no encontrado: " + id));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§aManifest " + id + " enviado a " + sent + " cliente(s)" + (force ? " §e(FORCE)" : "") + "."), false);
        return sent;
    }

    private static int broadcast(CommandSourceStack source, String rawId, boolean force) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        int sent = AssetTransferManager.broadcastManifest(source.getServer(), id, force);
        if (sent == 0 && MystrixCoreApi.serverRuntimeAssets().record(id).isEmpty()) {
            source.sendFailure(Component.literal("§cAsset no encontrado: " + id));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§aBroadcast " + id + " -> " + sent + " cliente(s)" + (force ? " §e(FORCE)" : "") + "."), false);
        return Math.max(1, sent);
    }

    private static int autoSync(CommandSourceStack source, String rawId, boolean value) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        if (!MystrixCoreApi.serverRuntimeAssets().setAutoSync(id, value)) {
            source.sendFailure(Component.literal("§cAsset no encontrado: " + id));
            return 0;
        }
        if (value) AssetTransferManager.broadcastManifest(source.getServer(), id, false);
        source.sendSuccess(() -> Component.literal("§a" + id + " autoSync=" + value), false);
        return 1;
    }

    private static int clientRemove(CommandSourceStack source, String rawId, Collection<ServerPlayer> targets, boolean purge) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        String sha = MystrixCoreApi.serverRuntimeAssets().record(id).map(RuntimeAssetRecord::sha256).orElse("");
        int sent = AssetTransferManager.removeFromClients(targets, id, sha, purge);
        source.sendSuccess(() -> Component.literal(
                "§a" + id + " retirado de " + sent + " cliente(s)" + (purge ? " y eliminado de caché." : ".")
        ), false);
        return sent;
    }

    private static int remove(CommandSourceStack source, String rawId, boolean purgeClientCache) {
        ResourceLocation id = parseId(source, rawId);
        if (id == null) return 0;
        Optional<RuntimeAssetRecord> record = MystrixCoreApi.serverRuntimeAssets().record(id);
        if (record.isEmpty()) {
            source.sendFailure(Component.literal("§cAsset no encontrado: " + id));
            return 0;
        }
        String sha = record.get().sha256();
        boolean removed = MystrixCoreApi.serverRuntimeAssets().remove(id);
        if (!removed) return 0;
        AssetTransferManager.removeFromClients(source.getServer().getPlayerList().getPlayers(), id, sha, purgeClientCache);
        source.sendSuccess(() -> Component.literal(
                "§aAsset eliminado del backend: §f" + id + (purgeClientCache ? " §7(+ purge caché clientes online)" : "")
        ), false);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        MystrixCoreApi.serverRuntimeAssets().reload();
        source.sendSuccess(() -> Component.literal("§aÍndice RuntimeAssets recargado desde disco."), false);
        return status(source);
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("§dMystrix RuntimeAssets §7(OP-only)"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset path|status|list|info <id>|reload"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset import <id> <archivo.png> §8- registra, no autosync"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset importall <id> <archivo.png> §8- autosync + broadcast"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset send|force <id> <targets>"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset broadcast|broadcastforce <id>"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset autosync <id> <true|false>"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset clientremove|clientpurge <id> <targets>"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix asset remove|purge <id>"), false);
        return 1;
    }

    private static ResourceLocation parseId(CommandSourceStack source, String raw) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            source.sendFailure(Component.literal("§cResourceLocation inválido: " + raw));
            return null;
        }
        return id;
    }

    private static String humanBytes(long value) {
        if (value < 1024L) return value + " B";
        double kb = value / 1024.0;
        if (kb < 1024.0) return String.format(java.util.Locale.ROOT, "%.1f KiB", kb);
        double mb = kb / 1024.0;
        return String.format(java.util.Locale.ROOT, "%.2f MiB", mb);
    }
}
