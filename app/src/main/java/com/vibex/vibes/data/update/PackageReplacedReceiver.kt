package com.vibex.vibes.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!UpdateInstaller.consumePendingSelfUpdateRelaunch(appContext)) return@launch

                val pm = appContext.packageManager
                val launchIntent = pm.getLeanbackLaunchIntentForPackage(appContext.packageName)
                    ?: pm.getLaunchIntentForPackage(appContext.packageName)
                    ?: return@launch

                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                runCatching { appContext.startActivity(launchIntent) }
                    .onFailure { err ->
                        Log.w(TAG, "Auto-relaunch after update blocked: ${err::class.java.simpleName}: ${err.message}")
                    }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    companion object {
        private const val TAG = "VibesUpdater"
    }
}
