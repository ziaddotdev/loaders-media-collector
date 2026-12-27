package com.loadz.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.domain.media.AudioConversionOptions
import com.loadz.domain.media.MediaInspectionResult
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.updates.UpdateFailureStore
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.TimeUnit

class FfmpegMediaMerger(
  context: Context,
  private val diagnosticsLog: DiagnosticsLog,
  private val updateFailureStore: UpdateFailureStore? = null,
) : MediaMerger {

  private val appContext = context.applicationContext
  private val json = Json { ignoreUnknownKeys = true }
  @Volatile private var cachedSupportedAudioFormats: Set<AudioOutputFormat>? = null

  override suspend fun merge(videoFile: File, audioFile: File, outputFile: File): Result<File> =
    withContext(Dispatchers.IO) {
      if (!videoFile.exists() || videoFile.length() == 0L || !audioFile.exists() || audioFile.length() == 0L) {
        val err = AppError(ErrorCode.MERGE_FAILED, "Input track missing or empty")
        diagnosticsLog.logException("MediaMerger", FailurePhase.MERGE, err)
        updateFailureStore?.write(UpdateFailureStore.fromThrowable(FailurePhase.MERGE, err))
        return@withContext Result.failure(err)
      }

      outputFile.parentFile?.mkdirs()
      val ext = outputFile.extension.lowercase(Locale.US)
      val targetsMp4 = ext == "mp4" || ext == "m4v"

      if (targetsMp4) {
        val vInfo = inspect(videoFile)
        val aInfo = inspect(audioFile)
        val videoIsCompatibleH264 = isH264VideoCodec(vInfo.videoCodec) &&
          isCompatible8BitPixelFormat(vInfo.pixelFormat)
        val aChannels = aInfo.audioChannels
        val audioIsCompatibleAac = isAacAudioCodec(aInfo.audioCodec) &&
          (aChannels == null || aChannels <= 2)

        val effectiveVideoFile = if (videoIsCompatibleH264) {
          videoFile
        } else {
          val h264Temp = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.h264_src.mp4")
          diagnosticsLog.log(
            "MediaMerger",
            "Transcoding incompatible video stream (${vInfo.videoCodec ?: "unknown"}) to H.264 for MP4 compatibility",
          )
          val transcoded = transcodeVideoTrackToH264(videoFile, h264Temp)
          if (transcoded.isSuccess) {
            transcoded.getOrThrow()
          } else {
            diagnosticsLog.log(
              "MediaMerger",
              "H.264 video transcode failed during merge: ${transcoded.exceptionOrNull()?.message}",
            )
            videoFile
          }
        }

        val preferAudioCopy = audioIsCompatibleAac
        if (preferAudioCopy) {
          val copyResult = mergeWithFfmpeg(effectiveVideoFile, audioFile, outputFile, transcodeAudioToAac = false)
          if (copyResult.isSuccess && verifyMergedStreams(copyResult.getOrThrow())) {
            if (effectiveVideoFile !== videoFile) runCatching { effectiveVideoFile.delete() }
            return@withContext copyResult
          }
        }

        val aacResult = mergeWithFfmpeg(effectiveVideoFile, audioFile, outputFile, transcodeAudioToAac = true)
        if (aacResult.isSuccess && verifyMergedStreams(aacResult.getOrThrow())) {
          if (effectiveVideoFile !== videoFile) runCatching { effectiveVideoFile.delete() }
          return@withContext aacResult
        }

        if (effectiveVideoFile !== videoFile || (videoIsCompatibleH264 && audioIsCompatibleAac)) {
          val muxerResult = mergeWithMediaMuxer(effectiveVideoFile, audioFile, outputFile)
          if (muxerResult.isSuccess && verifyMergedStreams(muxerResult.getOrThrow())) {
            if (effectiveVideoFile !== videoFile) runCatching { effectiveVideoFile.delete() }
            return@withContext muxerResult
          }
        }
        if (effectiveVideoFile !== videoFile) runCatching { effectiveVideoFile.delete() }

        return@withContext Result.failure(
          AppError(
            ErrorCode.MERGE_FAILED,
            aacResult.exceptionOrNull()?.message ?: "Could not produce compatible MP4 stream",
          ),
        )
      }

      // Non-MP4 container merges (e.g., user explicitly selected WebM)
      val copyResult = mergeWithFfmpeg(videoFile, audioFile, outputFile, transcodeAudioToAac = false)
      if (copyResult.isSuccess && verifyMergedStreams(copyResult.getOrThrow())) {
        return@withContext copyResult
      }

      if (ext == "webm" || ext == "m4a") {
        val muxerResult = mergeWithMediaMuxer(videoFile, audioFile, outputFile)
        if (muxerResult.isSuccess && verifyMergedStreams(muxerResult.getOrThrow())) {
          return@withContext muxerResult
        }
      }

      val mkvFallback = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.mkv")
      val mkvResult = mergeWithFfmpeg(videoFile, audioFile, mkvFallback, transcodeAudioToAac = false)
      if (mkvResult.isSuccess && verifyMergedStreams(mkvResult.getOrThrow())) {
        return@withContext mkvResult
      }

      Result.failure(
        AppError(
          ErrorCode.MERGE_FAILED,
          mkvResult.exceptionOrNull()?.message ?: copyResult.exceptionOrNull()?.message,
        ),
      )
    }

  override suspend fun isWhatsAppCompatibleVideo(file: File): Boolean = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() == 0L) return@withContext false
    val info = inspect(file)
    isWhatsAppCompatibleInspection(
      inspection = info,
      fileExtension = file.extension,
      hasMp4Signature = hasMp4Signature(file),
    )
  }

  override suspend fun ensureWhatsAppCompatibleMp4(
    sourceFile: File,
    outputFile: File,
    expectsAudio: Boolean,
  ): Result<File> = withContext(Dispatchers.IO) {
    if (!sourceFile.exists() || sourceFile.length() == 0L) {
      return@withContext Result.failure(AppError(ErrorCode.VERIFY_FAILED, "Source file missing or empty"))
    }
    outputFile.parentFile?.mkdirs()

    val info = inspect(sourceFile)
    if (!info.isValid || !info.hasVideoTrack) {
      return@withContext Result.failure(AppError(ErrorCode.VERIFY_FAILED, info.detail ?: "Missing video track"))
    }
    if (expectsAudio && !info.hasAudioTrack) {
      return@withContext Result.failure(AppError(ErrorCode.SOURCE_NO_AUDIO, "Source video has no audio track"))
    }

    val mp4Sig = hasMp4Signature(sourceFile)
    val alreadyCodecCompatible = isWhatsAppCompatibleInspection(
      inspection = info,
      fileExtension = "mp4",
      hasMp4Signature = true,
    )

    if (alreadyCodecCompatible &&
      mp4Sig &&
      sourceFile.extension.equals("mp4", ignoreCase = true) &&
      hasMoovBeforeMdat(sourceFile)
    ) {
      if (sourceFile.absolutePath == outputFile.absolutePath) {
        return@withContext Result.success(sourceFile)
      }
      sourceFile.copyTo(outputFile, overwrite = true)
      return@withContext Result.success(outputFile)
    }

    val videoIsH264 = isH264VideoCodec(info.videoCodec) && isCompatible8BitPixelFormat(info.pixelFormat)
    val infoChannels = info.audioChannels
    val audioIsStereoAac = !info.hasAudioTrack ||
      (isAacAudioCodec(info.audioCodec) && (infoChannels == null || infoChannels <= 2))

    if (videoIsH264) {
      val remuxRes = remuxToFaststartMp4(
        sourceFile = sourceFile,
        outputFile = outputFile,
        hasAudio = info.hasAudioTrack,
        copyAudio = audioIsStereoAac,
      )
      if (remuxRes.isSuccess) {
        val produced = remuxRes.getOrThrow()
        val postInfo = inspect(produced)
        if (postInfo.isValid && postInfo.hasVideoTrack && (!expectsAudio || postInfo.hasAudioTrack)) {
          return@withContext Result.success(produced)
        }
      }
    }

    // Video needs transcoding (VP9 / VP8 / AV1 / HEVC / 10-bit / MPEG-4 / etc.)
    diagnosticsLog.log(
      "MediaMerger",
      "Normalizing incompatible video (${info.videoCodec ?: "unknown"}/${info.pixelFormat ?: "?"}, audio=${info.audioCodec ?: "none"}) to H.264/AAC MP4",
    )

    val ffmpegRes = transcodeFullMediaWithFfmpegH264(
      sourceFile = sourceFile,
      outputFile = outputFile,
      hasAudio = info.hasAudioTrack,
      copyAudio = audioIsStereoAac && mp4Sig,
    )
    if (ffmpegRes.isSuccess) {
      val produced = ffmpegRes.getOrThrow()
      val postInfo = inspect(produced)
      if (postInfo.isValid && postInfo.hasVideoTrack && (!expectsAudio || postInfo.hasAudioTrack)) {
        return@withContext Result.success(produced)
      }
      runCatching { produced.delete() }
    }

    // Fallback: Android MediaCodec hardware/platform H.264 video transcode + FFmpeg/MediaMuxer audio mux
    val tempVideoH264 = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.mc_video.mp4")
    val mcRes = transcodeVideoTrackWithMediaCodec(sourceFile, tempVideoH264)
    if (mcRes.isSuccess) {
      val h264File = mcRes.getOrThrow()
      val finalRes = if (!info.hasAudioTrack) {
        val faststart = remuxToFaststartMp4(h264File, outputFile, hasAudio = false, copyAudio = false)
        if (faststart.isSuccess) faststart else {
          if (outputFile.exists()) outputFile.delete()
          if (h264File.renameTo(outputFile)) Result.success(outputFile) else {
            h264File.copyTo(outputFile, overwrite = true)
            h264File.delete()
            Result.success(outputFile)
          }
        }
      } else {
        val mergedWithAudio = mergeWithFfmpeg(
          videoFile = h264File,
          audioFile = sourceFile,
          outputFile = outputFile,
          transcodeAudioToAac = !audioIsStereoAac,
        )
        if (mergedWithAudio.isSuccess) {
          mergedWithAudio
        } else if (audioIsStereoAac) {
          mergeWithMediaMuxer(h264File, sourceFile, outputFile)
        } else {
          mergedWithAudio
        }
      }
      runCatching { h264File.delete() }
      if (finalRes.isSuccess) {
        val produced = finalRes.getOrThrow()
        val postInfo = inspect(produced)
        if (postInfo.isValid && postInfo.hasVideoTrack && (!expectsAudio || postInfo.hasAudioTrack)) {
          return@withContext Result.success(produced)
        }
        runCatching { produced.delete() }
      }
    } else {
      runCatching { tempVideoH264.delete() }
    }

    Result.failure(
      AppError(
        ErrorCode.MERGE_FAILED,
        ffmpegRes.exceptionOrNull()?.message ?: mcRes.exceptionOrNull()?.message ?: "Could not convert video to MP4",
      ),
    )
  }

  override suspend fun supportedAudioOutputFormats(): Set<AudioOutputFormat> = withContext(Dispatchers.IO) {
    cachedSupportedAudioFormats?.let { return@withContext it }
    val supported = linkedSetOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val encodersText = probeFfmpegEncodersOutput()
      if (encodersText != null && "libopus" in encodersText) {
        supported.add(AudioOutputFormat.OPUS)
      }
    }
    supported.toSet().also { cachedSupportedAudioFormats = it }
  }

  private fun probeFfmpegEncodersOutput(): String? {
    runCatching { FFmpeg.getInstance().init(appContext) }
    val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    if (!ffmpegBin.exists()) return null
    return runCatching {
      val pb = ProcessBuilder(ffmpegBin.absolutePath, "-hide_banner", "-encoders")
        .redirectErrorStream(true)
      pb.environment()["LD_LIBRARY_PATH"] = buildLdLibraryPath()
      val process = pb.start()
      val text = process.inputStream.bufferedReader().use { it.readText() }
      if (process.waitForCompat(10, TimeUnit.SECONDS) && process.exitValue() == 0) {
        text
      } else {
        null
      }
    }.getOrNull()
  }

  override suspend fun extractAudio(sourceFile: File, outputFile: File): Result<File> {
    val inferredFormat = when (outputFile.extension.lowercase()) {
      "mp3" -> AudioOutputFormat.MP3
      "opus", "ogg" -> AudioOutputFormat.OPUS
      else -> AudioOutputFormat.M4A
    }
    return extractAudio(sourceFile, outputFile, AudioConversionOptions(targetFormat = inferredFormat))
  }

  override suspend fun extractAudio(
    sourceFile: File,
    outputFile: File,
    options: AudioConversionOptions,
  ): Result<File> = withContext(Dispatchers.IO) {
    if (!sourceFile.exists() || sourceFile.length() == 0L) {
      return@withContext Result.failure(AppError(ErrorCode.MERGE_FAILED, "Audio source file missing or empty"))
    }
    val sourceInfo = inspect(sourceFile)
    if (!sourceInfo.isValid || !sourceInfo.hasAudioTrack) {
      return@withContext Result.failure(AppError(ErrorCode.SOURCE_NO_AUDIO, "Source media has no audio track"))
    }

    outputFile.parentFile?.mkdirs()
    val targetExt = outputFile.extension.lowercase().ifBlank { options.targetFormat.ext }
    val sourceExt = sourceFile.extension.lowercase()

    // Stream copy is ONLY allowed when container matches AND no bitrate/sample-rate/channel transcode was requested
    val copyCandidate = !options.requiresReencode && (
      (targetExt == "m4a" && sourceExt in setOf("mp4", "m4a", "aac", "mov", "3gp")) ||
        (targetExt in setOf("opus", "ogg") && sourceExt in setOf("opus", "ogg", "oga", "webm")) ||
        (targetExt == "mp3" && sourceExt == "mp3" && !sourceInfo.hasVideoTrack && isRealMp3File(sourceFile, sourceInfo)) ||
        (targetExt != "mp3" && targetExt == sourceExt && !sourceInfo.hasVideoTrack)
      )

    if (copyCandidate) {
      val copyRes = runFfmpegAudioExtract(
        sourceFile = sourceFile,
        outputFile = outputFile,
        codecArgs = buildAudioCodecArgs(targetExt, options, allowStreamCopy = true),
      )
      if (copyRes.isSuccess) {
        val out = copyRes.getOrThrow()
        val valid = if (targetExt == "mp3") verifyMp3Output(out) else verifyAudioStream(out)
        if (valid) return@withContext copyRes
      }
    }

    val codecArgs = buildAudioCodecArgs(targetExt, options, allowStreamCopy = false)
    val transcodeRes = runFfmpegAudioExtract(sourceFile, outputFile, codecArgs = codecArgs)
    if (transcodeRes.isSuccess) {
      val out = transcodeRes.getOrThrow()
      val valid = if (targetExt == "mp3") verifyMp3Output(out) else verifyAudioStream(out)
      if (valid) return@withContext transcodeRes
    }

    if (targetExt == "mp3") {
      runCatching { outputFile.delete() }
      return@withContext Result.failure(
        AppError(
          ErrorCode.MP3_ENCODING_FAILED,
          transcodeRes.exceptionOrNull()?.message ?: "libmp3lame unavailable or MP3 verification failed",
        ),
      )
    }

    if (targetExt == "opus" || targetExt == "ogg") {
      runCatching { outputFile.delete() }
      return@withContext Result.failure(
        AppError(
          ErrorCode.MERGE_FAILED,
          transcodeRes.exceptionOrNull()?.message ?: "Opus encoder unavailable or verification failed",
        ),
      )
    }

    Result.failure(
      AppError(
        ErrorCode.MERGE_FAILED,
        transcodeRes.exceptionOrNull()?.message ?: "Audio extraction failed",
      ),
    )
  }

  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun buildAudioCodecArgs(
    targetExt: String,
    options: AudioConversionOptions,
    allowStreamCopy: Boolean,
  ): List<String> {
    if (allowStreamCopy && !options.requiresReencode) {
      return listOf("-c:a", "copy")
    }
    val ext = targetExt.lowercase()
    val args = mutableListOf<String>()
    when (ext) {
      "mp3" -> {
        args += listOf("-c:a", "libmp3lame")
        val kbps = options.bitratePreset.kbps
        if (kbps != null) {
          args += listOf("-b:a", "${kbps}k")
        } else {
          args += listOf("-q:a", "2")
        }
        options.sampleRate.hz?.let { hz -> args += listOf("-ar", hz.toString()) }
        options.channelMode.channels?.let { ch -> args += listOf("-ac", ch.toString()) }
      }
      "opus", "ogg" -> {
        args += listOf("-c:a", "libopus", "-b:a", "${options.bitratePreset.kbps ?: 160}k")
        if (options.sampleRate == AudioSampleRate.HZ_48000) {
          args += listOf("-ar", "48000")
        }
        options.channelMode.channels?.let { ch -> args += listOf("-ac", ch.toString()) }
      }
      else -> {
        args += listOf("-c:a", "aac", "-b:a", "${options.bitratePreset.kbps ?: 192}k")
        options.sampleRate.hz?.let { hz -> args += listOf("-ar", hz.toString()) }
        options.channelMode.channels?.let { ch -> args += listOf("-ac", ch.toString()) }
      }
    }
    return args
  }

  private suspend fun verifyMergedStreams(file: File): Boolean {
    val info = inspect(file)
    val ok = info.isValid && info.hasVideoTrack && info.hasAudioTrack
    if (!ok) {
      runCatching { file.delete() }
    }
    return ok
  }

  private suspend fun verifyAudioStream(file: File): Boolean {
    val info = inspect(file)
    val ok = info.isValid && info.hasAudioTrack && !info.hasVideoTrack
    if (!ok) {
      runCatching { file.delete() }
    }
    return ok
  }

  private suspend fun verifyMp3Output(file: File): Boolean {
    val info = inspect(file)
    val ok = info.isValid && info.hasAudioTrack && !info.hasVideoTrack && isRealMp3File(file, info)
    if (!ok) {
      runCatching { file.delete() }
    }
    return ok
  }

  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun isRealMp3File(file: File, inspection: MediaInspectionResult? = null): Boolean {
    if (!file.exists() || file.length() < 4L) return false
    val mime = inspection?.mimeType?.lowercase()
    if (mime != null && mime != "audio/mpeg" && mime != "audio/mp3") {
      return false
    }
    return runCatching {
      file.inputStream().use { input ->
        val header = ByteArray(16)
        val read = input.read(header)
        if (read < 3) return@use false
        val hasId3 = header[0] == 'I'.code.toByte() &&
          header[1] == 'D'.code.toByte() &&
          header[2] == '3'.code.toByte()
        val hasMpegSync = (header[0].toInt() and 0xFF) == 0xFF &&
          (header[1].toInt() and 0xE0) == 0xE0
        hasId3 || hasMpegSync || mime == "audio/mpeg"
      }
    }.getOrDefault(false)
  }

  private fun mergeWithMediaMuxer(videoFile: File, audioFile: File, outputFile: File): Result<File> {
    val videoExtractor = MediaExtractor()
    val audioExtractor = MediaExtractor()
    var muxer: MediaMuxer? = null

    return try {
      videoExtractor.setDataSource(videoFile.absolutePath)
      audioExtractor.setDataSource(audioFile.absolutePath)

      val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
      val audioTrackIdx = findTrackIndex(audioExtractor, "audio/")
      if (videoTrackIdx < 0 || audioTrackIdx < 0) {
        return Result.failure(AppError(ErrorCode.MERGE_FAILED, "Missing video or audio stream"))
      }

      videoExtractor.selectTrack(videoTrackIdx)
      audioExtractor.selectTrack(audioTrackIdx)

      val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
      val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

      val muxerFormat = if (outputFile.extension.equals("webm", ignoreCase = true)) {
        MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
      } else {
        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
      }
      muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
      val outVideoTrack = muxer.addTrack(videoFormat)
      val outAudioTrack = muxer.addTrack(audioFormat)
      muxer.start()

      copyTracksInterleaved(videoExtractor, audioExtractor, muxer, outVideoTrack, outAudioTrack)

      muxer.stop()
      if (!outputFile.exists() || outputFile.length() == 0L) {
        error("Muxed output file is empty")
      }
      Result.success(outputFile)
    } catch (t: Throwable) {
      runCatching { outputFile.delete() }
      Result.failure(AppError(ErrorCode.MERGE_FAILED, t.message))
    } finally {
      runCatching { muxer?.release() }
      runCatching { videoExtractor.release() }
      runCatching { audioExtractor.release() }
    }
  }

  private fun mergeWithFfmpeg(
    videoFile: File,
    audioFile: File,
    outputFile: File,
    transcodeAudioToAac: Boolean,
  ): Result<File> {
    runCatching { FFmpeg.getInstance().init(appContext) }
    val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    if (!ffmpegBin.exists()) {
      return Result.failure(AppError(ErrorCode.MERGE_FAILED, "FFmpeg binary unavailable"))
    }

    val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.tmp.${outputFile.extension}")
    if (tempOut.exists()) tempOut.delete()

    val outExt = outputFile.extension.lowercase()
    val args = mutableListOf(
      ffmpegBin.absolutePath,
      "-y",
      "-fflags",
      "+genpts",
      "-i",
      videoFile.absolutePath,
      "-i",
      audioFile.absolutePath,
      "-map",
      "0:v:0",
      "-map",
      "1:a:0",
      "-c:v",
      "copy",
    )
    if (transcodeAudioToAac) {
      args += listOf("-c:a", "aac", "-b:a", "192k", "-ac", "2")
    } else {
      args += listOf("-c:a", "copy")
      if ((outExt == "mp4" || outExt == "m4a") && audioFile.extension.lowercase() in setOf("aac", "ts", "adts")) {
        args += listOf("-bsf:a", "aac_adtstoasc")
      }
    }
    args += listOf("-avoid_negative_ts", "make_zero")
    if (outExt == "mp4" || outExt == "m4a") {
      args += listOf("-movflags", "+faststart")
    }
    args += tempOut.absolutePath

    return runFfmpegProcess(args, tempOut, outputFile, timeoutSeconds = 180L)
  }

  private fun remuxToFaststartMp4(
    sourceFile: File,
    outputFile: File,
    hasAudio: Boolean,
    copyAudio: Boolean,
  ): Result<File> {
    runCatching { FFmpeg.getInstance().init(appContext) }
    val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    if (!ffmpegBin.exists()) {
      return Result.failure(AppError(ErrorCode.MERGE_FAILED, "FFmpeg binary unavailable"))
    }
    val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.remux.tmp.mp4")
    if (tempOut.exists()) tempOut.delete()
    val args = mutableListOf(
      ffmpegBin.absolutePath,
      "-y",
      "-fflags",
      "+genpts",
      "-i",
      sourceFile.absolutePath,
      "-map",
      "0:v:0",
      "-c:v",
      "copy",
    )
    if (hasAudio) {
      args += listOf("-map", "0:a:0?")
      if (copyAudio) {
        args += listOf("-c:a", "copy")
        if (sourceFile.extension.lowercase() == "ts") {
          args += listOf("-bsf:a", "aac_adtstoasc")
        }
      } else {
        args += listOf("-c:a", "aac", "-b:a", "192k", "-ac", "2")
      }
    } else {
      args += "-an"
    }
    args += listOf("-avoid_negative_ts", "make_zero", "-movflags", "+faststart", tempOut.absolutePath)
    return runFfmpegProcess(args, tempOut, outputFile, timeoutSeconds = 180L)
  }

  private fun detectFfmpegH264EncoderArgs(): List<String>? {
    val encodersText = probeFfmpegEncodersOutput() ?: return null
    return when {
      "libx264" in encodersText -> listOf(
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "23",
        "-profile:v", "high", "-level", "4.1", "-pix_fmt", "yuv420p",
      )
      "h264_mediacodec" in encodersText -> listOf(
        "-c:v", "h264_mediacodec", "-b:v", "4000k", "-pix_fmt", "yuv420p",
      )
      "libopenh264" in encodersText -> listOf(
        "-c:v", "libopenh264", "-b:v", "3500k", "-pix_fmt", "yuv420p",
      )
      else -> null
    }
  }

  private fun transcodeVideoTrackToH264(videoFile: File, outputFile: File): Result<File> {
    val ffmpegH264Args = detectFfmpegH264EncoderArgs()
    if (ffmpegH264Args != null) {
      val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
      if (ffmpegBin.exists()) {
        val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.vh264.tmp.mp4")
        if (tempOut.exists()) tempOut.delete()
        val args = mutableListOf(
          ffmpegBin.absolutePath,
          "-y",
          "-fflags",
          "+genpts",
          "-i",
          videoFile.absolutePath,
          "-map",
          "0:v:0",
          "-an",
          "-vf",
          "scale=trunc(min(1920\\,iw)/2)*2:-2",
        )
        args += ffmpegH264Args
        args += listOf("-movflags", "+faststart", tempOut.absolutePath)
        val res = runFfmpegProcess(args, tempOut, outputFile, timeoutSeconds = 300L)
        if (res.isSuccess) return res
      }
    }
    return transcodeVideoTrackWithMediaCodec(videoFile, outputFile)
  }

  private fun transcodeFullMediaWithFfmpegH264(
    sourceFile: File,
    outputFile: File,
    hasAudio: Boolean,
    copyAudio: Boolean,
  ): Result<File> {
    val ffmpegH264Args = detectFfmpegH264EncoderArgs()
      ?: return Result.failure(AppError(ErrorCode.MERGE_FAILED, "No H.264 encoder in FFmpeg"))
    val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    if (!ffmpegBin.exists()) {
      return Result.failure(AppError(ErrorCode.MERGE_FAILED, "FFmpeg binary unavailable"))
    }
    val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.h264full.tmp.mp4")
    if (tempOut.exists()) tempOut.delete()
    val args = mutableListOf(
      ffmpegBin.absolutePath,
      "-y",
      "-fflags",
      "+genpts",
      "-i",
      sourceFile.absolutePath,
      "-map",
      "0:v:0",
      "-vf",
      "scale=trunc(min(1920\\,iw)/2)*2:-2",
    )
    args += ffmpegH264Args
    if (hasAudio) {
      args += listOf("-map", "0:a:0?")
      args += if (copyAudio) {
        listOf("-c:a", "copy")
      } else {
        listOf("-c:a", "aac", "-b:a", "192k", "-ac", "2")
      }
    } else {
      args += "-an"
    }
    args += listOf("-avoid_negative_ts", "make_zero", "-movflags", "+faststart", tempOut.absolutePath)
    return runFfmpegProcess(args, tempOut, outputFile, timeoutSeconds = 300L)
  }

  /**
   * Hardware/platform H.264 Surface-to-Surface transcoder using Android MediaCodec + MediaMuxer.
   * Ensures VP9/AV1/HEVC/10-bit videos can still be normalized to WhatsApp-compatible H.264 MP4
   * even when bundled LGPL FFmpeg lacks libx264.
   */
  private fun transcodeVideoTrackWithMediaCodec(sourceFile: File, outputFile: File): Result<File> {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var encoder: MediaCodec? = null
    var encoderSurface: Surface? = null
    var muxer: MediaMuxer? = null
    val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.mc.tmp.mp4")
    if (tempOut.exists()) tempOut.delete()

    return try {
      extractor.setDataSource(sourceFile.absolutePath)
      val videoTrackIdx = findTrackIndex(extractor, "video/")
      if (videoTrackIdx < 0) {
        return Result.failure(AppError(ErrorCode.VERIFY_FAILED, "No video track found for transcode"))
      }
      extractor.selectTrack(videoTrackIdx)
      val inFormat = extractor.getTrackFormat(videoTrackIdx)
      val inMime = inFormat.getString(MediaFormat.KEY_MIME)
        ?: return Result.failure(AppError(ErrorCode.MERGE_FAILED, "Missing video MIME"))

      val rawWidth = if (inFormat.containsKey(MediaFormat.KEY_WIDTH)) inFormat.getInteger(MediaFormat.KEY_WIDTH) else 1280
      val rawHeight = if (inFormat.containsKey(MediaFormat.KEY_HEIGHT)) inFormat.getInteger(MediaFormat.KEY_HEIGHT) else 720
      val rotation = if (inFormat.containsKey(MediaFormat.KEY_ROTATION)) inFormat.getInteger(MediaFormat.KEY_ROTATION) else 0
      val fps = if (inFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
        inFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60)
      } else {
        30
      }

      val (outWidth, outHeight) = computeEvenBoundedDimensions(rawWidth, rawHeight, maxDimension = 1920)
      val targetBitrate = when {
        maxOf(outWidth, outHeight) >= 1920 -> 4_000_000
        maxOf(outWidth, outHeight) >= 1280 -> 2_500_000
        else -> 1_400_000
      }

      val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outWidth, outHeight).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
      }

      encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
      encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoderSurface = encoder.createInputSurface()
      encoder.start()

      decoder = MediaCodec.createDecoderByType(inMime)
      decoder.configure(inFormat, encoderSurface, null, 0)
      decoder.start()

      muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      if (rotation != 0) {
        muxer.setOrientationHint(rotation)
      }

      val decInfo = MediaCodec.BufferInfo()
      val encInfo = MediaCodec.BufferInfo()
      var extractorDone = false
      var decoderDone = false
      var encoderDone = false
      var muxerStarted = false
      var outVideoTrack = -1
      var lastWrittenPtsUs = -1L
      val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(300)

      while (!encoderDone) {
        if (System.nanoTime() > deadlineNs) {
          error("MediaCodec transcode timed out")
        }

        // 1. Feed compressed samples into decoder
        if (!extractorDone) {
          val inIdx = decoder.dequeueInputBuffer(10_000)
          if (inIdx >= 0) {
            val buf = decoder.getInputBuffer(inIdx)
            if (buf != null) {
              val size = extractor.readSampleData(buf, 0)
              if (size < 0) {
                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                extractorDone = true
              } else {
                val pts = extractor.sampleTime.coerceAtLeast(0L)
                decoder.queueInputBuffer(inIdx, 0, size, pts, 0)
                extractor.advance()
              }
            }
          }
        }

        // 2. Drain decoded frames onto encoder surface
        if (!decoderDone) {
          val decIdx = decoder.dequeueOutputBuffer(decInfo, 10_000)
          if (decIdx >= 0) {
            val isConfig = (decInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            val render = !isConfig && decInfo.size > 0
            decoder.releaseOutputBuffer(decIdx, render)
            if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              decoderDone = true
              encoder.signalEndOfInputStream()
            }
          }
        }

        // 3. Drain encoded H.264 frames into MediaMuxer
        while (true) {
          val encIdx = encoder.dequeueOutputBuffer(encInfo, if (decoderDone) 10_000L else 0L)
          when {
            encIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
            encIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              if (!muxerStarted) {
                outVideoTrack = muxer.addTrack(encoder.outputFormat)
                muxer.start()
                muxerStarted = true
              }
            }
            encIdx >= 0 -> {
              val outBuf = encoder.getOutputBuffer(encIdx)
              val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
              if (outBuf != null && !isConfig && encInfo.size > 0 && muxerStarted) {
                outBuf.position(encInfo.offset)
                outBuf.limit(encInfo.offset + encInfo.size)
                if (encInfo.presentationTimeUs <= lastWrittenPtsUs) {
                  encInfo.presentationTimeUs = lastWrittenPtsUs + 1L
                }
                lastWrittenPtsUs = encInfo.presentationTimeUs
                muxer.writeSampleData(outVideoTrack, outBuf, encInfo)
              }
              encoder.releaseOutputBuffer(encIdx, false)
              if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                encoderDone = true
                break
              }
            }
          }
        }
      }

      if (!muxerStarted) {
        error("Encoder produced no H.264 frames")
      }
      muxer.stop()
      muxer.release()
      muxer = null

      if (!tempOut.exists() || tempOut.length() == 0L) {
        error("MediaCodec produced empty output")
      }
      if (outputFile.exists() && outputFile.absolutePath != tempOut.absolutePath) {
        outputFile.delete()
      }
      if (!tempOut.renameTo(outputFile)) {
        tempOut.copyTo(outputFile, overwrite = true)
        tempOut.delete()
      }
      Result.success(outputFile)
    } catch (t: Throwable) {
      runCatching { tempOut.delete() }
      diagnosticsLog.logException("MediaMerger", FailurePhase.MERGE, t)
      updateFailureStore?.write(UpdateFailureStore.fromThrowable(FailurePhase.MERGE, t))
      Result.failure(AppError(ErrorCode.MERGE_FAILED, t.message))
    } finally {
      runCatching { decoder?.stop() }
      runCatching { decoder?.release() }
      runCatching { encoder?.stop() }
      runCatching { encoder?.release() }
      runCatching { encoderSurface?.release() }
      runCatching { muxer?.release() }
      runCatching { extractor.release() }
    }
  }

  private fun runFfmpegAudioExtract(
    sourceFile: File,
    outputFile: File,
    codecArgs: List<String>,
  ): Result<File> {
    runCatching { FFmpeg.getInstance().init(appContext) }
    val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    if (!ffmpegBin.exists()) {
      return Result.failure(AppError(ErrorCode.MERGE_FAILED, "FFmpeg binary unavailable"))
    }

    val outExt = outputFile.extension.lowercase().ifBlank { "m4a" }
    val tempOut = File(outputFile.parentFile, "${outputFile.nameWithoutExtension}.extract.tmp.$outExt")
    if (tempOut.exists()) tempOut.delete()

    val args = mutableListOf(
      ffmpegBin.absolutePath,
      "-y",
      "-fflags",
      "+genpts",
      "-i",
      sourceFile.absolutePath,
      "-vn",
      "-map",
      "0:a:0",
    )
    args += codecArgs
    args += listOf("-avoid_negative_ts", "make_zero")
    if (outExt == "m4a") {
      args += listOf("-movflags", "+faststart")
    }
    args += tempOut.absolutePath

    return runFfmpegProcess(args, tempOut, outputFile, timeoutSeconds = 120L)
  }

  private fun runFfmpegProcess(
    args: List<String>,
    tempOut: File,
    outputFile: File,
    timeoutSeconds: Long,
  ): Result<File> {
    return try {
      val pb = ProcessBuilder(args).redirectErrorStream(true)
      pb.environment()["LD_LIBRARY_PATH"] = buildLdLibraryPath()
      val process = pb.start()
      val outputText = process.inputStream.bufferedReader().use { it.readText() }
      val finished = process.waitForCompat(timeoutSeconds, TimeUnit.SECONDS)
      if (!finished) {
        process.destroyForciblyCompat()
        tempOut.delete()
        error("FFmpeg timed out")
      }
      if (process.exitValue() != 0 || !tempOut.exists() || tempOut.length() == 0L) {
        tempOut.delete()
        error(outputText.lineSequence().lastOrNull { it.isNotBlank() } ?: "FFmpeg exit ${process.exitValue()}")
      }
      if (outputFile.exists() && outputFile.absolutePath != tempOut.absolutePath) {
        outputFile.delete()
      }
      if (!tempOut.renameTo(outputFile)) {
        tempOut.copyTo(outputFile, overwrite = true)
        tempOut.delete()
      }
      Result.success(outputFile)
    } catch (t: Throwable) {
      runCatching { tempOut.delete() }
      Result.failure(AppError(ErrorCode.MERGE_FAILED, t.message))
    }
  }

  override suspend fun inspect(file: File): MediaInspectionResult = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() == 0L) {
      return@withContext MediaInspectionResult(
        isValid = false,
        hasVideoTrack = false,
        hasAudioTrack = false,
        durationMillis = null,
        mimeType = null,
        width = null,
        height = null,
        detail = "File missing or empty",
      )
    }

    var combined = inspectWithMediaExtractor(file)
    // Consult ffprobe for exact codecs, pixel format (e.g. 10-bit), audio channels, and true container format
    val ffprobeResult = inspectWithFfprobe(file)
    if (ffprobeResult != null && ffprobeResult.isValid) {
      combined = mergeInspectionResults(combined, ffprobeResult)
    }

    if (!combined.isValid || !combined.hasVideoTrack || !combined.hasAudioTrack) {
      val retrieverResult = inspectWithRetriever(file)
      if (retrieverResult != null && retrieverResult.isValid) {
        combined = mergeInspectionResults(combined, retrieverResult)
      }
    }

    combined
  }

  private fun mergeInspectionResults(
    primary: MediaInspectionResult,
    secondary: MediaInspectionResult,
  ): MediaInspectionResult {
    val hasVideo = primary.hasVideoTrack || secondary.hasVideoTrack
    val hasAudio = primary.hasAudioTrack || secondary.hasAudioTrack
    return MediaInspectionResult(
      isValid = hasVideo || hasAudio,
      hasVideoTrack = hasVideo,
      hasAudioTrack = hasAudio,
      durationMillis = primary.durationMillis ?: secondary.durationMillis,
      mimeType = primary.mimeType ?: secondary.mimeType,
      width = primary.width ?: secondary.width,
      height = primary.height ?: secondary.height,
      detail = secondary.detail ?: primary.detail,
      audioCodec = primary.audioCodec ?: secondary.audioCodec,
      audioBitrateKbps = primary.audioBitrateKbps ?: secondary.audioBitrateKbps,
      sampleRateHz = primary.sampleRateHz ?: secondary.sampleRateHz,
      audioChannels = primary.audioChannels ?: secondary.audioChannels,
      videoCodec = secondary.videoCodec ?: primary.videoCodec,
      pixelFormat = primary.pixelFormat ?: secondary.pixelFormat,
      containerFormat = secondary.containerFormat ?: primary.containerFormat,
    )
  }

  private fun inspectWithMediaExtractor(file: File): MediaInspectionResult {
    val extractor = MediaExtractor()
    return try {
      extractor.setDataSource(file.absolutePath)
      var hasVideo = false
      var hasAudio = false
      var durationUs = 0L
      var primaryMime: String? = null
      var width: Int? = null
      var height: Int? = null
      var videoCodec: String? = null
      var audioCodec: String? = null
      var audioBitrateKbps: Int? = null
      var sampleRateHz: Int? = null
      var audioChannels: Int? = null

      for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("video/")) {
          hasVideo = true
          if (primaryMime == null) primaryMime = mime
          videoCodec = videoCodec ?: normalizeVideoCodecFromMime(mime)
          if (format.containsKey(MediaFormat.KEY_WIDTH)) width = format.getInteger(MediaFormat.KEY_WIDTH)
          if (format.containsKey(MediaFormat.KEY_HEIGHT)) height = format.getInteger(MediaFormat.KEY_HEIGHT)
        } else if (mime.startsWith("audio/")) {
          hasAudio = true
          if (primaryMime == null) primaryMime = mime
          audioCodec = audioCodec ?: mime.removePrefix("audio/")
          if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            sampleRateHz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
          }
          if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            audioChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).takeIf { it > 0 }
          }
          if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
            audioBitrateKbps = (format.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 }
          }
        }
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
          durationUs = maxOf(durationUs, format.getLong(MediaFormat.KEY_DURATION))
        }
      }

      MediaInspectionResult(
        isValid = hasVideo || hasAudio,
        hasVideoTrack = hasVideo,
        hasAudioTrack = hasAudio,
        durationMillis = (durationUs / 1000L).takeIf { it > 0L },
        mimeType = primaryMime,
        width = width,
        height = height,
        audioCodec = audioCodec,
        audioBitrateKbps = audioBitrateKbps,
        sampleRateHz = sampleRateHz,
        audioChannels = audioChannels,
        videoCodec = videoCodec,
        containerFormat = if (hasMp4Signature(file)) "mp4" else null,
      )
    } catch (t: Throwable) {
      diagnosticsLog.log("MediaMerger", "MediaExtractor inspection fallback: ${t.message}")
      MediaInspectionResult(
        isValid = false,
        hasVideoTrack = false,
        hasAudioTrack = false,
        durationMillis = null,
        mimeType = null,
        width = null,
        height = null,
        detail = t.message,
      )
    } finally {
      runCatching { extractor.release() }
    }
  }

  private fun inspectWithFfprobe(file: File): MediaInspectionResult? {
    runCatching { FFmpeg.getInstance().init(appContext) }
    val ffprobeBin = File(appContext.applicationInfo.nativeLibraryDir, "libffprobe.so")
    if (!ffprobeBin.exists()) return null

    return runCatching {
      val pb = ProcessBuilder(
        ffprobeBin.absolutePath,
        "-v",
        "quiet",
        "-print_format",
        "json",
        "-show_streams",
        "-show_format",
        file.absolutePath,
      )
      pb.environment()["LD_LIBRARY_PATH"] = buildLdLibraryPath()
      val process = pb.start()
      val stdout = process.inputStream.bufferedReader().use { it.readText() }
      val finished = process.waitForCompat(20, TimeUnit.SECONDS)
      if (!finished) {
        process.destroyForciblyCompat()
        return@runCatching null
      }
      if (process.exitValue() != 0 || stdout.isBlank()) return@runCatching null
      parseFfprobeJson(stdout, file.extension)
    }.onFailure { err ->
      diagnosticsLog.logException("MediaMerger", FailurePhase.MERGE, err)
    }.getOrNull()
  }

  private fun Process.waitForCompat(timeout: Long, unit: TimeUnit): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      return waitFor(timeout, unit)
    }
    val deadlineNanos = System.nanoTime() + unit.toNanos(timeout)
    while (true) {
      try {
        exitValue()
        return true
      } catch (_: IllegalThreadStateException) {
        val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
        if (remainingMs <= 0L) return false
        Thread.sleep(minOf(remainingMs, 50L))
      }
    }
  }

  private fun Process.destroyForciblyCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      destroyForcibly()
    } else {
      destroy()
    }
  }

  private fun inspectWithRetriever(file: File): MediaInspectionResult? {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
        ?.equals("yes", ignoreCase = true) == true
      val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
        ?.equals("yes", ignoreCase = true) == true
      val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
      val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
      val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
      val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
      MediaInspectionResult(
        isValid = hasVideo || hasAudio,
        hasVideoTrack = hasVideo,
        hasAudioTrack = hasAudio,
        durationMillis = durationMs,
        mimeType = mime,
        width = width,
        height = height,
      )
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun buildLdLibraryPath(): String {
    val packagesDir = File(appContext.noBackupFilesDir, "youtubedl-android/packages")
    return listOf(
      File(packagesDir, "ffmpeg/usr/lib").absolutePath,
      File(packagesDir, "python/usr/lib").absolutePath,
      File(packagesDir, "aria2c/usr/lib").absolutePath,
      appContext.applicationInfo.nativeLibraryDir,
    ).joinToString(":")
  }

  override suspend fun cleanupTemporaryFiles(taskTempDir: File) {
    withContext(Dispatchers.IO) {
      runCatching {
        if (taskTempDir.exists()) {
          taskTempDir.deleteRecursively()
        }
      }
    }
  }

  private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
      if (mime.startsWith(mimePrefix)) return i
    }
    return -1
  }

  private fun copyTracksInterleaved(
    videoExtractor: MediaExtractor,
    audioExtractor: MediaExtractor,
    muxer: MediaMuxer,
    outVideoTrack: Int,
    outAudioTrack: Int,
  ) {
    val buffer = ByteBuffer.allocate(1024 * 1024)
    val bufferInfo = android.media.MediaCodec.BufferInfo()
    var videoTimeOffsetUs: Long? = null
    var audioTimeOffsetUs: Long? = null
    var videoDone = videoExtractor.sampleTime < 0L
    var audioDone = audioExtractor.sampleTime < 0L

    while (!videoDone || !audioDone) {
      val vTime = if (videoDone) -1L else videoExtractor.sampleTime
      val aTime = if (audioDone) -1L else audioExtractor.sampleTime
      if (vTime < 0L) videoDone = true
      if (aTime < 0L) audioDone = true
      if (videoDone && audioDone) break

      val pickVideo = !videoDone && (audioDone || vTime <= aTime)
      val extractor = if (pickVideo) videoExtractor else audioExtractor
      val outTrack = if (pickVideo) outVideoTrack else outAudioTrack
      val sampleSize = extractor.readSampleData(buffer, 0)
      if (sampleSize < 0) {
        if (pickVideo) videoDone = true else audioDone = true
        continue
      }

      val rawTime = extractor.sampleTime
      val normalizedTime = if (pickVideo) {
        val offset = videoTimeOffsetUs ?: (if (rawTime < 0L) -rawTime else 0L).also { videoTimeOffsetUs = it }
        (rawTime + offset).coerceAtLeast(0L)
      } else {
        val offset = audioTimeOffsetUs ?: (if (rawTime < 0L) -rawTime else 0L).also { audioTimeOffsetUs = it }
        (rawTime + offset).coerceAtLeast(0L)
      }

      bufferInfo.offset = 0
      bufferInfo.size = sampleSize
      bufferInfo.presentationTimeUs = normalizedTime
      @Suppress("DEPRECATION")
      bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
        android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME
      } else {
        0
      }
      muxer.writeSampleData(outTrack, buffer, bufferInfo)
      if (!extractor.advance()) {
        if (pickVideo) videoDone = true else audioDone = true
      }
    }
  }

  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun parseFfprobeJson(rawJson: String, fileExtension: String): MediaInspectionResult {
    val parsed = json.decodeFromString<FfprobeResponseDto>(rawJson)
    val videoStream = parsed.streams.firstOrNull { it.codecType.equals("video", ignoreCase = true) }
    val audioStream = parsed.streams.firstOrNull { it.codecType.equals("audio", ignoreCase = true) }
    val durationMs = parsed.format?.duration?.toDoubleOrNull()?.let { (it * 1000.0).toLong() }
      ?.takeIf { it > 0L }
    val inferredExt = when {
      videoStream == null && audioStream?.codecName.equals("mp3", ignoreCase = true) -> "mp3"
      videoStream == null && audioStream?.codecName.equals("opus", ignoreCase = true) -> "opus"
      videoStream == null && audioStream?.codecName.equals("aac", ignoreCase = true) && fileExtension.isBlank() -> "m4a"
      else -> fileExtension
    }
    val primaryMime = MediaStoreSaver.mimeTypeForExtension(
      ext = inferredExt,
      isAudioOnly = videoStream == null && audioStream != null,
    )
    val audioBitrateKbps = (audioStream?.bitRate?.toLongOrNull() ?: parsed.format?.bitRate?.toLongOrNull())
      ?.div(1000L)
      ?.toInt()
      ?.takeIf { it > 0 }
    val sampleRateHz = audioStream?.sampleRate?.toIntOrNull()?.takeIf { it > 0 }
    return MediaInspectionResult(
      isValid = videoStream != null || audioStream != null,
      hasVideoTrack = videoStream != null,
      hasAudioTrack = audioStream != null,
      durationMillis = durationMs,
      mimeType = primaryMime,
      width = videoStream?.width,
      height = videoStream?.height,
      audioCodec = audioStream?.codecName?.takeIf { it.isNotBlank() },
      audioBitrateKbps = audioBitrateKbps,
      sampleRateHz = sampleRateHz,
      audioChannels = audioStream?.channels?.takeIf { it > 0 },
      videoCodec = videoStream?.codecName?.takeIf { it.isNotBlank() },
      pixelFormat = videoStream?.pixFmt?.takeIf { it.isNotBlank() },
      containerFormat = parsed.format?.formatName?.takeIf { it.isNotBlank() },
    )
  }

  @Serializable
  private data class FfprobeResponseDto(
    val streams: List<FfprobeStreamDto> = emptyList(),
    val format: FfprobeFormatDto? = null,
  )

  @Serializable
  private data class FfprobeStreamDto(
    @kotlinx.serialization.SerialName("codec_type") val codecType: String? = null,
    @kotlinx.serialization.SerialName("codec_name") val codecName: String? = null,
    @kotlinx.serialization.SerialName("pix_fmt") val pixFmt: String? = null,
    @kotlinx.serialization.SerialName("sample_rate") val sampleRate: String? = null,
    @kotlinx.serialization.SerialName("bit_rate") val bitRate: String? = null,
    val channels: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
  )

  @Serializable
  private data class FfprobeFormatDto(
    val duration: String? = null,
    @kotlinx.serialization.SerialName("format_name") val formatName: String? = null,
    @kotlinx.serialization.SerialName("bit_rate") val bitRate: String? = null,
  )

  companion object {
    fun normalizeVideoCodecFromMime(mime: String): String {
      return when (mime.lowercase(Locale.US)) {
        "video/avc" -> "h264"
        "video/hevc" -> "hevc"
        "video/x-vnd.on2.vp9" -> "vp9"
        "video/x-vnd.on2.vp8" -> "vp8"
        "video/av01" -> "av1"
        "video/mp4v-es" -> "mpeg4"
        else -> mime.removePrefix("video/").lowercase(Locale.US)
      }
    }

    fun isH264VideoCodec(codec: String?): Boolean {
      val c = codec?.trim()?.lowercase(Locale.US) ?: return false
      return c == "h264" || c == "avc" || c.startsWith("avc1") || c.startsWith("avc3") || c == "video/avc"
    }

    fun isCompatible8BitPixelFormat(pixFmt: String?): Boolean {
      val p = pixFmt?.trim()?.lowercase(Locale.US) ?: return true
      return p in setOf("yuv420p", "yuvj420p", "nv12", "nv21")
    }

    fun isAacAudioCodec(codec: String?): Boolean {
      val c = codec?.trim()?.lowercase(Locale.US) ?: return false
      return c == "aac" || c == "mp4a" || c == "mp4a-latm" || c == "audio/mp4a-latm" || c.startsWith("mp4a.")
    }

    fun isWhatsAppCompatibleInspection(
      inspection: MediaInspectionResult,
      fileExtension: String,
      hasMp4Signature: Boolean = true,
    ): Boolean {
      if (!inspection.isValid || !inspection.hasVideoTrack) return false
      if (fileExtension.lowercase(Locale.US) !in setOf("mp4", "m4v")) return false
      if (!hasMp4Signature) return false
      val container = inspection.containerFormat?.lowercase(Locale.US)
      if (container != null) {
        val looksMp4 = "mp4" in container || "mov" in container || "m4v" in container
        val looksIncompatible = "webm" in container || "matroska" in container || "mkv" in container ||
          "mpegts" in container || "flv" in container || "avi" in container
        if (!looksMp4 || looksIncompatible) return false
      }
      if (!isH264VideoCodec(inspection.videoCodec)) return false
      if (!isCompatible8BitPixelFormat(inspection.pixelFormat)) return false
      if (inspection.hasAudioTrack) {
        if (!isAacAudioCodec(inspection.audioCodec)) return false
        val ch = inspection.audioChannels
        if (ch != null && ch > 2) return false
      }
      return true
    }

    fun computeEvenBoundedDimensions(rawWidth: Int, rawHeight: Int, maxDimension: Int = 1920): Pair<Int, Int> {
      val w = rawWidth.coerceAtLeast(16)
      val h = rawHeight.coerceAtLeast(16)
      val largest = maxOf(w, h)
      val scale = if (largest > maxDimension) maxDimension.toDouble() / largest.toDouble() else 1.0
      val scaledW = ((w * scale).toInt() and 1.inv()).coerceAtLeast(16)
      val scaledH = ((h * scale).toInt() and 1.inv()).coerceAtLeast(16)
      return scaledW to scaledH
    }

    fun hasMp4Signature(file: File): Boolean {
      if (!file.exists() || file.length() < 12L) return false
      return runCatching {
        file.inputStream().use { input ->
          val header = ByteArray(12)
          if (input.read(header) < 12) return@use false
          header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        }
      }.getOrDefault(false)
    }

    fun hasMoovBeforeMdat(file: File): Boolean {
      if (!hasMp4Signature(file)) return false
      return runCatching {
        RandomAccessFile(file, "r").use { raf ->
          val len = raf.length()
          var offset = 0L
          val buf = ByteArray(8)
          var guard = 0
          while (offset + 8L <= len && guard < 64) {
            guard++
            raf.seek(offset)
            if (raf.read(buf) < 8) break
            val size32 = ((buf[0].toLong() and 0xFF) shl 24) or
              ((buf[1].toLong() and 0xFF) shl 16) or
              ((buf[2].toLong() and 0xFF) shl 8) or
              (buf[3].toLong() and 0xFF)
            val type = String(buf, 4, 4, Charsets.US_ASCII)
            if (type == "moov") return@use true
            if (type == "mdat") return@use false
            val atomSize = when {
              size32 == 0L -> break
              size32 == 1L && offset + 16L <= len -> {
                val extBuf = ByteArray(8)
                raf.read(extBuf)
                ((extBuf[0].toLong() and 0xFF) shl 56) or
                  ((extBuf[1].toLong() and 0xFF) shl 48) or
                  ((extBuf[2].toLong() and 0xFF) shl 40) or
                  ((extBuf[3].toLong() and 0xFF) shl 32) or
                  ((extBuf[4].toLong() and 0xFF) shl 24) or
                  ((extBuf[5].toLong() and 0xFF) shl 16) or
                  ((extBuf[6].toLong() and 0xFF) shl 8) or
                  (extBuf[7].toLong() and 0xFF)
              }
              size32 < 8L -> break
              else -> size32
            }
            if (atomSize < 8L) break
            offset += atomSize
          }
          false
        }
      }.getOrDefault(false)
    }
  }
}
