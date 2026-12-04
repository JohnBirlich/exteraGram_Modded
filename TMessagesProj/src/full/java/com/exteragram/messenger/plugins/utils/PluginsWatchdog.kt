/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.utils

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import com.exteragram.messenger.plugins.Plugin
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.pip.PipController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class PluginsWatchdog(private val controller: PluginsController) {
    private class ExecutionInfo(val pluginId: String) {
        @Volatile
        var frozen: Boolean = false
    }

    private val threadStacks = ConcurrentHashMap<Thread, ArrayDeque<ExecutionInfo>>()
    private val frozenExecutions = ConcurrentHashMap<ExecutionInfo, String>()
    private val scheduledChecks = ConcurrentHashMap<Thread, ScheduledFuture<*>>()
    private var scheduler: ScheduledExecutorService? = null

    fun start() {
        val currentScheduler = scheduler
        if (currentScheduler != null && !currentScheduler.isShutdown) {
            return
        }

        scheduler = ScheduledThreadPoolExecutor(1).apply {
            removeOnCancelPolicy = true
        }
    }

    fun stop() {
        for (check in scheduledChecks.values) {
            check.cancel(false)
        }
        scheduledChecks.clear()
        scheduler?.shutdownNow()
        scheduler = null
        val affectedIds = frozenExecutions.values.toSet()
        frozenExecutions.clear()
        for (pluginId in affectedIds) {
            controller.plugins[pluginId]?.setNotResponding(false)
        }
        threadStacks.clear()
    }

    fun onPluginExecutionStarted(pluginId: String?) {
        if (pluginId == null) {
            return
        }
        val thread = Thread.currentThread()
        val info = ExecutionInfo(pluginId)
        val stack = threadStacks.computeIfAbsent(thread) { ArrayDeque() }
        synchronized(stack) {
            stack.addLast(info)
        }
        scheduleCheck(thread, stack, info)
    }

    private fun scheduleCheck(
        thread: Thread,
        stack: ArrayDeque<ExecutionInfo>,
        info: ExecutionInfo
    ) {
        scheduledChecks.remove(thread)?.cancel(false)
        val currentScheduler = scheduler ?: return
        try {
            scheduledChecks[thread] = currentScheduler.schedule({
                try {
                    var stateChanged = false
                    synchronized(stack) {
                        if (stack.peekLast() === info) {
                            info.frozen = true
                            frozenExecutions[info] = info.pluginId
                            val plugin = controller.plugins[info.pluginId]
                            if (plugin != null && !plugin.isNotResponding()) {
                                plugin.setNotResponding(true)
                                stateChanged = true
                            }
                        }
                    }
                    if (stateChanged) {
                        NotificationCenter.getGlobalInstance()
                            .postNotificationNameOnUIThread(NotificationCenter.pluginIsNotResponding)
                    }
                } catch (e: Exception) {
                    FileLog.e(e)
                }
            }, 5, TimeUnit.SECONDS)
        } catch (_: RejectedExecutionException) {
            synchronized(stack) {
                stack.remove(info)
                if (stack.isEmpty()) {
                    threadStacks.remove(thread, stack)
                }
            }
        }
    }

    fun onPluginExecutionFinished(pluginId: String) {
        val thread = Thread.currentThread()
        val stack = threadStacks[thread] ?: return
        var finishedInfo: ExecutionInfo? = null
        var resumedInfo: ExecutionInfo? = null
        synchronized(stack) {
            val iterator = stack.descendingIterator()
            while (iterator.hasNext()) {
                val candidate = iterator.next()
                if (candidate.pluginId == pluginId) {
                    iterator.remove()
                    finishedInfo = candidate
                    break
                }
            }
            if (stack.isEmpty()) {
                threadStacks.remove(thread, stack)
            } else if (finishedInfo != null) {
                resumedInfo = stack.peekLast()
            }
        }

        val removed = finishedInfo ?: return
        scheduledChecks.remove(thread)?.cancel(false)

        if (frozenExecutions.remove(removed) != null && !frozenExecutions.containsValue(pluginId)) {
            controller.plugins[pluginId]?.setNotResponding(false)
            NotificationCenter.getGlobalInstance()
                .postNotificationNameOnUIThread(NotificationCenter.pluginIsNotResponding)
        }

        val next = resumedInfo
        if (next != null && !next.frozen) {
            scheduleCheck(thread, stack, next)
        }
    }

    fun forceDisablePlugin(pluginId: String, activity: Activity?) {
        disablePluginPref(pluginId)
        restartApp(activity)
    }

    fun forceDeletePlugin(pluginId: String, activity: Activity?) {
        disablePluginPref(pluginId)
        PluginsController.setPluginPinned(pluginId, false)
        controller.cleanupPlugin(pluginId)
        try {
            PipController.uninstallDependencies(pluginId)
        } catch (e: Exception) {
            FileLog.e("Failed to uninstall dependencies for frozen plugin $pluginId", e)
        }
        controller.clearPluginSettingsPreferences(pluginId, true)
        File(controller.pluginsDir, "$pluginId.py").delete()
        File(File(controller.pluginsDir, "ElyxPlugins"), pluginId).deleteRecursively()
        File(File(controller.pluginsDir, "elyx_local_libs"), pluginId).deleteRecursively()
        controller.plugins.remove(pluginId)
        controller.notifyPluginsChanged()
        restartApp(activity)
    }

    private fun disablePluginPref(pluginId: String) {
        controller.preferences.edit {
            putBoolean(PluginsController.PREF_PLUGIN_ENABLED_KEY_PREFIX + pluginId, false)
        }
    }

    private fun restartApp(activity: Activity?) {
        AndroidUtilities.runOnUIThread({
            if (activity != null) {
                val pm: PackageManager = activity.packageManager
                val intent: Intent? = pm.getLaunchIntentForPackage(activity.packageName)
                activity.finishAffinity()
                if (intent != null) {
                    activity.startActivity(intent)
                }
            }
            exitProcess(0)
        }, 200)
    }

    companion object {
        @JvmStatic
        fun showNotRespondingAlert(plugin: Plugin) {
            val fragment = LaunchActivity.getSafeLastFragment() ?: return
            val activity = fragment.parentActivity
            val builder = AlertDialog.Builder(activity, fragment.resourceProvider)
                .setTitle(
                    LocaleController.formatString(
                        R.string.PluginIsNotRespondingAlert,
                        plugin.getName()
                    )
                )
                .setItems(
                    arrayOf(
                        LocaleController.getString(R.string.WaitMore),
                        LocaleController.getString(R.string.Disable),
                        LocaleController.getString(R.string.Delete)
                    ),
                    intArrayOf(
                        R.drawable.msg_recent,
                        R.drawable.msg_block,
                        R.drawable.msg_delete
                    )
                ) { _, which ->
                    if (which == 1) {
                        PluginsController.getInstance().watchdog.forceDisablePlugin(
                            plugin.getId(),
                            activity
                        )
                    } else if (which == 2) {
                        PluginsController.getInstance().watchdog.forceDeletePlugin(
                            plugin.getId(),
                            activity
                        )
                    }
                }

            val dialog = builder.create()
            dialog.show()
            dialog.setItemColor(
                dialog.itemsCount - 1,
                Theme.getColor(Theme.key_text_RedBold),
                Theme.getColor(Theme.key_text_RedRegular)
            )
        }
    }
}