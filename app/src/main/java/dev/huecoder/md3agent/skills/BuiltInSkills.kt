package dev.huecoder.md3agent.skills

import android.content.res.AssetManager
import android.util.Log
import java.io.IOException

object BuiltInSkills {
    const val SWARM = "swarm"
    private const val TAG = "BuiltInSkills"
    private const val DIRECTORY = "skills"
    private val NAMES = listOf(SWARM)

    fun load(assets: AssetManager): Map<String, String> = NAMES.mapNotNull { name -> read(assets, name)?.let { name to it } }.toMap()

    private fun read(assets: AssetManager, name: String): String? = try {
        assets.open("$DIRECTORY/$name/${SkillArchive.SKILL_FILE}").use { it.readBytes().decodeToString() }
    } catch (e: IOException) {
        Log.w(TAG, "Built-in skill $name is missing", e)
        null
    }
}
