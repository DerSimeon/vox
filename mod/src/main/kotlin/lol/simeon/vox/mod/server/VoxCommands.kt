package lol.simeon.vox.mod.server

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.FloatArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import lol.simeon.vox.mod.VoxMod
import lol.simeon.vox.server.config.ServerSettingsJson
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import java.net.URI

/** `/vox ...` admin commands (server side). */
object VoxCommands {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("vox")
                .requires { src -> src.player?.let { p -> VoxServerHost.backend?.isAdmin(p) ?: false } ?: true }
                .then(Commands.literal("status").executes { status(it) })
                .then(Commands.literal("reload").executes { reload(it) })
                .then(Commands.literal("web").executes { web(it) })
                .then(
                    Commands.literal("mute").then(
                        Commands.argument("target", EntityArgument.player()).executes { setMuted(it, true) },
                    ),
                )
                .then(
                    Commands.literal("unmute").then(
                        Commands.argument("target", EntityArgument.player()).executes { setMuted(it, false) },
                    ),
                )
                .then(
                    Commands.literal("occlusion")
                        .then(Commands.literal("list").executes { occlusionList(it) })
                        .then(
                            Commands.literal("set").then(
                                Commands.argument("block", StringArgumentType.string()).then(
                                    Commands.argument("dampening", FloatArgumentType.floatArg(0f, 1f)).executes { occlusionSet(it) },
                                ),
                            ),
                        ),
                ),
        )
    }

    private fun status(ctx: CommandContext<CommandSourceStack>): Int {
        val voice = VoxServerHost.voice
        if (voice == null) {
            ctx.source.sendFailure(Component.literal("Vox voice server is not running"))
            return 0
        }
        val participants = voice.participants.snapshot.values
        val connected = participants.count { voice.isConnected(it.id) }
        val talking = participants.count { voice.isTalking(it.id) }
        val cfg = VoxServerHost.config
        ctx.source.sendSuccess({
            Component.literal(
                "Vox ${VoxMod.VERSION}: ${participants.size} participants, $connected connected, $talking talking. " +
                    "Port ${voice.config.port}, range ${cfg.maxDistance}, occlusion ${if (cfg.occlusion.enabled) "on" else "off"}, " +
                    "groups ${voice.groups.allGroups.size}, rejected packets ${voice.rejectedPackets.get()}",
            )
        }, false)
        return 1
    }

    private fun web(ctx: CommandContext<CommandSourceStack>): Int {
        val player = ctx.source.player
        val host = VoxServerHost.web
        if (host == null) {
            ctx.source.sendFailure(Component.literal("Web bridge is disabled (web.enabled in vox-server.json)"))
            return 0
        }
        // console gets a full admin grant; players inherit their own permissions
        val grant = player?.let { VoxServerHost.webGrant(it) } ?: VoxServerHost.consoleWebGrant()
        val link = host.issueLink(grant)
        if (link == null) {
            ctx.source.sendFailure(Component.literal("Web bridge is not running: ${host.lastError ?: "still starting"}"))
            return 0
        }
        val text = Component.literal("Open this link within ${VoxServerHost.config.web.tokenTtlSeconds}s (single use): ")
            .append(Component.literal(link).withStyle { it.withUnderlined(true).withClickEvent(ClickEvent.OpenUrl(URI.create(link))) })
        ctx.source.sendSuccess({ text }, false)
        return 1
    }

    private fun reload(ctx: CommandContext<CommandSourceStack>): Int {
        VoxServerHost.reloadConfig()
        ctx.source.sendSuccess({ Component.literal("Vox config reloaded (port/bind changes need a restart)") }, true)
        return 1
    }

    private fun setMuted(ctx: CommandContext<CommandSourceStack>, muted: Boolean): Int {
        val target = EntityArgument.getPlayer(ctx, "target")
        val voice = VoxServerHost.voice ?: return 0
        val id = VoxServerHost.participant(target.uuid) ?: return 0
        val by = ctx.source.player?.let { VoxServerHost.participant(it.uuid) }
        voice.setMuted(id, muted, by)
        ctx.source.sendSuccess({ Component.literal("${target.scoreboardName} ${if (muted) "muted" else "unmuted"}") }, true)
        return 1
    }

    private fun occlusionList(ctx: CommandContext<CommandSourceStack>): Int {
        val voice = VoxServerHost.voice ?: return 0
        val entries = voice.config.materials.entries.entries.sortedBy { it.key }
        ctx.source.sendSuccess({ Component.literal("Solid default: ${voice.config.materials.solidDefault}") }, false)
        for ((k, v) in entries) ctx.source.sendSuccess({ Component.literal("  $k = $v") }, false)
        return entries.size
    }

    private fun occlusionSet(ctx: CommandContext<CommandSourceStack>): Int {
        val voice = VoxServerHost.voice ?: return 0
        var block = StringArgumentType.getString(ctx, "block")
        if (!block.contains(':')) block = "minecraft:$block"
        val value = FloatArgumentType.getFloat(ctx, "dampening")
        voice.config.materials.set(block, value)
        val cfg = VoxServerHost.config
        val updated = cfg.copy(occlusion = cfg.occlusion.copy(materials = cfg.occlusion.materials + (block to value)))
        ServerSettingsJson().save(dev.architectury.platform.Platform.getConfigFolder(), updated)
        VoxServerHost.reloadConfig()
        ctx.source.sendSuccess({ Component.literal("$block dampening = $value (chunks re-sample within a few seconds)") }, true)
        return 1
    }
}
