package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.stream.Stream

class ReplayConnectionClassifierTest {
    @Test
    fun fullReplayEmbeddedChannelMatches() {
        assertTrue(classify(true, "com.replaymod.replay.FullReplaySender"))
    }

    @Test
    fun quickReplayEmbeddedChannelMatches() {
        assertTrue(classify(true, "com.replaymod.replay.QuickReplaySender"))
    }

    @Test
    fun realMultiplayerConnectionNeverMatchesEvenWithReplayModHandler() {
        assertFalse(classify(false, "com.replaymod.replay.FullReplaySender"))
    }

    @Test
    fun memoryConnectionAndRecorderDoNotMatch() {
        assertFalse(classify(false, "com.replaymod.recording.packet.PacketListener"))
    }

    @Test
    fun unrelatedEmbeddedChannelDoesNotMatch() {
        assertFalse(classify(true, "io.netty.channel.embedded.EmbeddedChannel", "another.mod.ReplaySender"))
    }

    @Test
    fun emptyPipelineAndSimilarNamesDoNotMatch() {
        assertFalse(classify(true))
        assertFalse(classify(true, "com.replaymod.replay.FullReplaySenderExtra"))
    }

    private fun classify(embedded: Boolean, vararg names: String): Boolean =
        ReplayConnectionClassifier.isReplayChannel(embedded, Stream.of(*names))
}
