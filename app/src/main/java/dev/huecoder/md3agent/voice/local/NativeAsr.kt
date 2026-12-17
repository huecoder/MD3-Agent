package dev.huecoder.md3agent.voice.local

object NativeAsr {
    init {
        System.loadLibrary("md3asr_jni")
    }

    @JvmStatic external fun nativeVersion(): Int

    @JvmStatic external fun nativeLoad(asrPath: String, vadPath: String): Long

    @JvmStatic external fun nativeFree(models: Long)

    @JvmStatic external fun nativeUseBigCores(models: Long): Int

    @JvmStatic external fun nativeSessionNew(models: Long, langs: String?, beam: Int): Long

    @JvmStatic external fun nativeSessionPush(session: Long, pcm: FloatArray, length: Int): ByteArray?

    @JvmStatic external fun nativeSessionFinish(session: Long): ByteArray?

    @JvmStatic external fun nativeSessionFree(session: Long)
}
