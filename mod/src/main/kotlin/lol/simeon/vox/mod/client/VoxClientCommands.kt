package lol.simeon.vox.mod.client

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.FloatArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import dev.architectury.event.events.client.ClientCommandRegistrationEvent
import dev.architectury.event.events.client.ClientCommandRegistrationEvent.ClientCommandSourceStack
import dev.architectury.event.events.client.ClientCommandRegistrationEvent.argument
import dev.architectury.event.events.client.ClientCommandRegistrationEvent.literal
import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.TalkTarget
import lol.simeon.vox.core.protocol.ControlMessage
import net.minecraft.network.chat.Component

/**
 * Client-side `/voxc ...` commands: groups, channels, per-speaker volume, talk target. They only talk to the
 * server through control messages, so they work identically against mod servers and the Paper plugin.
 */
object VoxClientCommands {
    private val client get() = VoxClientHost.client

    fun register(dispatcher: CommandDispatcher<ClientCommandSourceStack>) {
        dispatcher.register(
            literal("voxc")
                .then(literal("status").executes { status(it) })
                .then(
                    literal("group")
                        .then(literal("list").executes { groups(it) })
                        .then(
                            literal("create").then(
                                argument("name", StringArgumentType.string())
                                    .executes { createGroup(it, null, false) }
                                    .then(
                                        argument("password", StringArgumentType.string())
                                            .executes { createGroup(it, StringArgumentType.getString(it, "password"), false) }
                                            .then(
                                                argument("isolated", BoolArgumentType.bool()).executes {
                                                    val pw = StringArgumentType.getString(it, "password")
                                                    createGroup(it, pw, BoolArgumentType.getBool(it, "isolated"))
                                                },
                                            ),
                                    ),
                            ),
                        )
                        .then(
                            literal("join").then(
                                argument("id", IntegerArgumentType.integer(1))
                                    .executes { joinGroup(it, null) }
                                    .then(
                                        argument("password", StringArgumentType.string())
                                            .executes { joinGroup(it, StringArgumentType.getString(it, "password")) },
                                    ),
                            ),
                        )
                        .then(literal("leave").executes { send(it, ControlMessage.GroupLeave) })
                        .then(literal("talk").executes { toggleTarget(it, TalkTarget.GROUP_ONLY) }),
                )
                .then(
                    literal("channel")
                        .then(literal("list").executes { channels(it) })
                        .then(literal("join").then(channelArg().executes { send(it, ControlMessage.ChannelJoin(channelId(it))) }))
                        .then(literal("leave").then(channelArg().executes { send(it, ControlMessage.ChannelLeave(channelId(it))) }))
                        .then(literal("select").then(argument("id", StringArgumentType.string()).executes { selectChannel(it) }))
                        .then(literal("talk").executes { toggleTarget(it, TalkTarget.CHANNEL) }),
                )
                .then(
                    literal("volume").then(
                        argument("player", StringArgumentType.string()).then(
                            argument("gain", FloatArgumentType.floatArg(0f, 2f)).executes { volume(it) },
                        ),
                    ),
                )
                .then(
                    literal("call").then(
                        argument("player", StringArgumentType.word())
                            .suggests { _, builder ->
                                callable().forEach { builder.suggest(it.name) }
                                builder.buildFuture()
                            }
                            .executes { call(it) },
                    ),
                )
                .then(literal("accept").executes { send(it, ControlMessage.CallAccept) })
                .then(literal("hangup").executes { send(it, ControlMessage.CallEnd) })
                .then(literal("mute").executes { toggleMute(it) }),
        )
    }

    fun registerEvent() {
        ClientCommandRegistrationEvent.EVENT.register { dispatcher, _ -> register(dispatcher) }
    }

    private fun channelArg() = argument("id", StringArgumentType.string())
    private fun channelId(ctx: CommandContext<ClientCommandSourceStack>) = ChannelId(StringArgumentType.getString(ctx, "id"))

    private fun reply(ctx: CommandContext<ClientCommandSourceStack>, text: String) =
        ctx.source.`arch$sendSuccess`({ Component.literal("[Vox] $text") }, false)

    private fun fail(ctx: CommandContext<ClientCommandSourceStack>, text: String): Int {
        ctx.source.`arch$sendFailure`(Component.literal("[Vox] $text"))
        return 0
    }

    private fun connected(ctx: CommandContext<ClientCommandSourceStack>): Boolean {
        if (client.state == ConnectionState.CONNECTED || client.state == ConnectionState.RECONNECTING) return true
        fail(ctx, "Not connected to a Vox voice server (${client.state})")
        return false
    }

    private fun send(ctx: CommandContext<ClientCommandSourceStack>, message: ControlMessage): Int {
        if (!connected(ctx)) return 0
        return if (ClientControlChannel.sendToServer(message)) 1 else fail(ctx, "Server has no Vox")
    }

    private fun status(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val c = client
        val speakers = c.speakers.values.count { it.active }
        val mic = if (c.microphoneMuted) "muted" else "on"
        val count = c.roster.participants.size
        reply(ctx, "state ${c.state}, rtt ${c.rttMs} ms, $count participants, $speakers speaking, target ${c.talkTarget}, mic $mic")
        return 1
    }

    private fun groups(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val groups = client.roster.groups
        if (groups.isEmpty()) return reply(ctx, "No groups. /voxc group create <name> [password] [isolated]").let { 1 }
        for (g in groups) {
            val members = g.members.joinToString { client.roster.name(it) }
            val tags = (if (g.hasPassword) " (password)" else "") + (if (g.isolated) " (isolated)" else "")
            reply(ctx, "#${g.group.value} ${g.name}$tags: $members")
        }
        return groups.size
    }

    private fun createGroup(ctx: CommandContext<ClientCommandSourceStack>, password: String?, isolated: Boolean): Int =
        send(ctx, ControlMessage.GroupCreate(StringArgumentType.getString(ctx, "name"), password, isolated))

    private fun joinGroup(ctx: CommandContext<ClientCommandSourceStack>, password: String?): Int =
        send(ctx, ControlMessage.GroupJoin(GroupId(IntegerArgumentType.getInteger(ctx, "id")), password))

    private fun channels(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val list = client.roster.channels
        if (list.isEmpty()) return reply(ctx, "This server has no channels").let { 1 }
        for (c in list) {
            val joined = client.roster.inChannel(c.channel)
            val tags = (if (joined) " (joined)" else "") + (if (!c.joinable) " (no permission)" else "")
            reply(ctx, "${c.channel.value} - ${c.displayName}$tags")
        }
        return list.size
    }

    private fun selectChannel(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val id = ChannelId(StringArgumentType.getString(ctx, "id"))
        if (!client.roster.inChannel(id)) return fail(ctx, "Join ${id.value} first")
        client.talkTarget = TalkTarget.CHANNEL
        return send(ctx, ControlMessage.ChannelSelect(id))
    }

    private fun toggleTarget(ctx: CommandContext<ClientCommandSourceStack>, target: TalkTarget): Int {
        client.talkTarget = if (client.talkTarget == target) TalkTarget.PROXIMITY else target
        reply(ctx, "Talking to ${client.talkTarget}")
        return 1
    }

    private fun volume(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val name = StringArgumentType.getString(ctx, "player")
        val gain = FloatArgumentType.getFloat(ctx, "gain")
        val participant = client.roster.participants.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: return fail(ctx, "Unknown participant $name")
        client.roster.localVolumes[participant.participant] = gain
        val cfg = VoxClientHost.config
        val key = participant.participant.value.toString()
        VoxClientHost.saveConfig(cfg.copy(localVolumes = cfg.localVolumes + (key to gain)))
        reply(ctx, "$name volume $gain")
        return 1
    }

    private fun callable() = client.roster.participants.filter { it.player != null }

    private fun call(ctx: CommandContext<ClientCommandSourceStack>): Int {
        val name = StringArgumentType.getString(ctx, "player")
        val target = callable().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return fail(ctx, "Unknown player $name")
        return send(ctx, ControlMessage.CallStart(target.participant))
    }

    private fun toggleMute(ctx: CommandContext<ClientCommandSourceStack>): Int {
        client.microphoneMuted = !client.microphoneMuted
        reply(ctx, if (client.microphoneMuted) "Microphone muted" else "Microphone on")
        return 1
    }
}
