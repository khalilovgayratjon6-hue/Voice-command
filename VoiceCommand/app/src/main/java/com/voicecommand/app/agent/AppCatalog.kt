package com.voicecommand.app.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppCatalog(private val context: Context) : AppFinder {

    override suspend fun find(spoken: String): InstalledApp? = withContext(Dispatchers.IO) {
        if (AppMatcher.meansSettings(spoken)) {
            val settings = Intent(Settings.ACTION_SETTINGS).resolveActivity(context.packageManager)
            settings?.let { InstalledApp(labelOf(it.packageName), it.packageName) }
        } else {
            AppMatcher.best(spoken, launchable())
        }
    }

    /** Every app with a launcher icon, except this one. */
    suspend fun all(): List<InstalledApp> = withContext(Dispatchers.IO) {
        launchable()
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun labelOf(packageName: String): String = try {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }

    @Suppress("DEPRECATION")
    private fun launchable(): List<InstalledApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(query, 0).map {
            InstalledApp(it.loadLabel(context.packageManager).toString(), it.activityInfo.packageName)
        }
    }
}
