package dev.huecoder.md3agent.system.control

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager

data class LaunchableApp(val label: String, val packageName: String, val activity: String, val launchMode: Int = 0) {
    val component: ComponentName get() = ComponentName(packageName, activity)
}

object InstalledApps {
    fun list(packages: PackageManager): List<LaunchableApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launcher, 0).map { info ->
            LaunchableApp(
                label = info.loadLabel(packages).toString(),
                packageName = info.activityInfo.packageName,
                activity = info.activityInfo.name,
                launchMode = info.activityInfo.launchMode,
            )
        }
    }

    fun find(packages: PackageManager, query: String): LaunchableApp? = best(list(packages), query)

    fun names(apps: List<LaunchableApp>, limit: Int = MAX_NAMES): String {
        val labels = apps.map { it.label }.distinct().sortedBy { it.lowercase() }
        val shown = labels.take(limit).joinToString(", ")
        return if (labels.size > limit) "$shown, +${labels.size - limit} more" else shown
    }

    fun alternatives(apps: List<LaunchableApp>, query: String, chosen: LaunchableApp, limit: Int = MAX_ALTERNATIVES): List<LaunchableApp> {
        val wanted = query.trim().lowercase()
        if (wanted.isEmpty()) return emptyList()
        return apps.filter { it != chosen && (it.label.lowercase().contains(wanted) || it.packageName.lowercase().contains(wanted)) }
            .sortedBy { it.label.length }
            .take(limit)
    }

    fun isExact(app: LaunchableApp, query: String): Boolean {
        val wanted = query.trim().lowercase()
        return app.label.lowercase() == wanted || app.packageName.lowercase() == wanted
    }

    private const val MAX_NAMES = 80
    private const val MAX_ALTERNATIVES = 3

    fun best(apps: List<LaunchableApp>, query: String): LaunchableApp? {
        val wanted = query.trim().lowercase()
        if (wanted.isEmpty()) return null
        return apps.firstOrNull { it.label.lowercase() == wanted || it.packageName.lowercase() == wanted }
            ?: apps.filter { it.label.lowercase().startsWith(wanted) }.minByOrNull { it.label.length }
            ?: apps.filter { it.label.lowercase().contains(wanted) }.minByOrNull { it.label.length }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(wanted) }
    }
}
