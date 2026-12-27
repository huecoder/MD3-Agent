package dev.huecoder.md3agent.system.control

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager

internal object AppCopies {
    private val ONE_WINDOW = setOf(ActivityInfo.LAUNCH_SINGLE_TASK, ActivityInfo.LAUNCH_SINGLE_INSTANCE)
    private const val HIDDEN = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS

    fun flags(launchMode: Int): Int = if (launchMode in ONE_WINDOW) HIDDEN else HIDDEN or Intent.FLAG_ACTIVITY_MULTIPLE_TASK

    fun canRunTwice(packages: PackageManager, packageName: String): Boolean = runCatching {
        packages.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty().none { it.launchMode in ONE_WINDOW }
    }.getOrDefault(false)

    fun isPaused(packages: PackageManager, packageName: String): Boolean = runCatching { packages.isPackageSuspended(packageName) }.getOrDefault(false)

    fun activityFor(packages: PackageManager, intent: Intent): ActivityInfo? =
        packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
}
