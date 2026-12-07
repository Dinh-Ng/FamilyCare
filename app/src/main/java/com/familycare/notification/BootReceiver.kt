package com.familycare.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores cached medication reminders when the device finishes booting
 * or after the app package is replaced.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            MedicationAlarmScheduler.rescheduleFromCache(context)
        }
    }
}
