package net.iegy.cassette.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import net.iegy.cassette.core.Prefs

@UnstableApi
object ExoFactory {

    private fun renderers(ctx: Context, withDeckFx: Boolean) = object : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
            val b = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            if (withDeckFx) b.setAudioProcessors(arrayOf(DeckProcessor()))
            else b.setAudioProcessors(arrayOf(net.iegy.cassette.video.NightProcessor()))
            return b.build()
        }
    }.apply {
        // Platform decoders first (hardware), FFmpeg for everything the device can't decode.
        setExtensionRendererMode(
            if (Prefs.hwDecoding) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        )
        setEnableDecoderFallback(true)
    }

    private fun extractors() = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true)
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
        .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)

    fun audioPlayer(ctx: Context): ExoPlayer = ExoPlayer.Builder(ctx, renderers(ctx, true))
        .setMediaSourceFactory(DefaultMediaSourceFactory(ctx, extractors()))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSkipSilenceEnabled(Prefs.skipSilence)
        .build()

    fun videoPlayer(ctx: Context): ExoPlayer {
        val selector = DefaultTrackSelector(ctx).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredTextLanguages("ar", "en")
                    .setPreferredAudioLanguages("ar", "en")
                    .setSelectUndeterminedTextLanguage(true)
            )
        }
        return ExoPlayer.Builder(ctx, renderers(ctx, false))
            .setMediaSourceFactory(DefaultMediaSourceFactory(ctx, extractors()))
            .setTrackSelector(selector)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(Prefs.seekStep * 1000L)
            .setSeekForwardIncrementMs(Prefs.seekStep * 1000L)
            .build()
    }
}
