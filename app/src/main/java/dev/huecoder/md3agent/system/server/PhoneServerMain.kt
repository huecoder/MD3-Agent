package dev.huecoder.md3agent.system.server

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import kotlin.system.exitProcess

object PhoneServerMain {
    @JvmStatic
    fun main(arguments: Array<String>) {
        @Suppress("DEPRECATION")
        Looper.prepareMainLooper()
        try {
            val (token, authority, user) = arguments
            runCatching { PrivateDisplays.systemContext() }
            val server = PhoneServer()
            val extras = Bundle().apply {
                putString(PhoneServerProvider.TOKEN, token)
                putBinder(PhoneServerProvider.SERVER, server)
            }
            val owner = handOver(authority, user.toInt(), extras)?.getBinder(PhoneServerProvider.OWNER) ?: error("The app did not accept the server")
            server.own(owner)
        } catch (e: Throwable) {
            System.err.println(generateSequence(e) { it.cause }.last())
            exitProcess(1)
        }
        Looper.loop()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
    private fun handOver(authority: String, user: Int, extras: Bundle): Bundle? {
        val activities = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val holder = Class.forName("android.app.IActivityManager")
            .getMethod("getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType, IBinder::class.java, String::class.java)
            .invoke(activities, authority, user, Binder(), authority) ?: error("The app is not reachable")
        val provider = holder.javaClass.getField("provider").get(holder) ?: error("The app is not reachable")
        val type = Class.forName("android.content.IContentProvider")
        val text = String::class.java
        val bundle = Bundle::class.java
        val reply = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val caller = AttributionSource.Builder(Process.myUid()).setPackageName(SHELL_PACKAGE).build()
                type.getMethod("call", AttributionSource::class.java, text, text, text, bundle)
                    .invoke(provider, caller, authority, PhoneServerProvider.CONNECT, null, extras)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                type.getMethod("call", text, text, text, text, text, bundle)
                    .invoke(provider, SHELL_PACKAGE, null, authority, PhoneServerProvider.CONNECT, null, extras)
            else ->
                type.getMethod("call", text, text, text, text, bundle)
                    .invoke(provider, SHELL_PACKAGE, authority, PhoneServerProvider.CONNECT, null, extras)
        }
        return reply as Bundle?
    }

    private const val SHELL_PACKAGE = "com.android.shell"
}
