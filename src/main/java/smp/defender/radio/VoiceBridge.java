package smp.defender.radio;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import de.maxhenkel.voicechat.api.opus.*;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Runs on voice chat threads, so it only reads the snapshot the main thread publishes. */
final class VoiceBridge implements VoicechatPlugin {
    private static final class Line {
        OpusDecoder decoder; OpusEncoder encoder; RadioEffect effect; boolean closed;
        synchronized void close() {
            closed = true;
            if (decoder != null) decoder.close();
            if (encoder != null) encoder.close();
        }
    }

    private final DefenderRadio radio;
    private final Map<UUID, Line> lines = new ConcurrentHashMap<>();
    private volatile VoicechatServerApi api;
    private volatile boolean warned;

    VoiceBridge(DefenderRadio radio) { this.radio = radio; }

    @Override public String getPluginId() { return "defenderradio"; }

    @Override public void registerEvents(EventRegistration reg) {
        reg.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        reg.registerEvent(MicrophonePacketEvent.class, this::onMic);
    }

    boolean hasVoice(UUID id) {
        VoicechatServerApi a = api;
        if (a == null) return false;
        VoicechatConnection c = a.getConnectionOf(id);
        return c != null && c.isConnected() && !c.isDisabled();
    }

    /** Ends a player's transmission so the next one starts fresh. */
    void hangUp(UUID id) {
        Line line = lines.remove(id);
        if (line != null) line.close();
    }

    void close() { for (UUID id : List.copyOf(lines.keySet())) hangUp(id); }

    private void onMic(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        UUID id = sender.getPlayer().getUuid();
        Set<UUID> receivers = radio.receiversOf(id);
        if (receivers.isEmpty()) return;
        VoicechatServerApi a = event.getVoicechat();
        UUID channel = UUID.nameUUIDFromBytes(("stalinradio:" + id).getBytes(StandardCharsets.UTF_8));
        StaticSoundPacket packet = event.getPacket().staticSoundPacketBuilder().channelId(channel)
            .opusEncodedData(effect(a, id, event.getPacket().getOpusEncodedData())).build();
        for (UUID r : receivers) {
            VoicechatConnection c = a.getConnectionOf(r);
            if (c != null && c.isConnected() && !c.isDisabled()) a.sendStaticSoundPacketTo(c, packet);
        }
    }

    private byte[] effect(VoicechatServerApi a, UUID id, byte[] opus) {
        // An empty packet marks the end of speech and must stay empty.
        if (opus == null || opus.length == 0) return new byte[0];
        Line line = lines.computeIfAbsent(id, k -> new Line());
        synchronized (line) {
            if (line.closed) return opus;
            try {
                if (line.decoder == null) line.decoder = a.createDecoder();
                if (line.encoder == null) line.encoder = a.createEncoder(OpusEncoderMode.VOIP);
                if (line.effect == null) line.effect = radio.newEffect();
                return line.encoder.encode(line.effect.process(line.decoder.decode(opus)));
            } catch (RuntimeException | LinkageError ex) {
                if (!warned) { warned = true; radio.getLogger().warning("Radio effect failed, sending clean voice: " + ex); }
                return opus;
            }
        }
    }
}
