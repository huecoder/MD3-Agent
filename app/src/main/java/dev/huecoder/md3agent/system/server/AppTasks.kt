package dev.huecoder.md3agent.system.server

import android.annotation.SuppressLint
import android.content.ComponentName

data class AppTask(val id: Int, val packageName: String, val isHome: Boolean, val isVisible: Boolean) {
    fun encode(): String = listOf(id, packageName, isHome, isVisible).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = "|"

        fun decode(line: String): AppTask {
            val (id, packageName, isHome, isVisible) = line.split(SEPARATOR)
            return AppTask(id.toInt(), packageName, isHome.toBoolean(), isVisible.toBoolean())
        }
    }
}

@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
internal class AppTasks {
    private val type = Class.forName("android.app.IActivityTaskManager")
    private val service = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)!!
    private val int = Int::class.javaPrimitiveType

    fun on(displayId: Int): List<AppTask> {
        val found = type.getMethod("getAllRootTaskInfosOnDisplay", int).invoke(service, displayId) as List<*>
        return found.filterNotNull().mapNotNull { info ->
            val fields = info.javaClass
            val activity = (fields.getField("topActivity").get(info) ?: fields.getField("baseActivity").get(info)) as ComponentName? ?: return@mapNotNull null
            AppTask(
                id = fields.getField("taskId").getInt(info),
                packageName = activity.packageName,
                isHome = fields.getField("topActivityType").getInt(info) == TYPE_HOME,
                isVisible = fields.getField("visible").getBoolean(info),
            )
        }
    }

    fun move(taskId: Int, displayId: Int) {
        type.getMethod("moveRootTaskToDisplay", int, int).invoke(service, taskId, displayId)
    }

    fun focus(taskId: Int) {
        type.getMethod("setFocusedTask", int).invoke(service, taskId)
    }

    private companion object {
        const val TYPE_HOME = 2
    }
}
