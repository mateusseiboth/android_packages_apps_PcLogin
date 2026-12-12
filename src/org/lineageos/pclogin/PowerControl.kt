package org.lineageos.pclogin

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import org.lineageos.pclogin.core.PowerAction

/** Sleeps, restarts or shuts the PC down from the login screen. */
class PowerControl(context: Context) {

    private val powerManager = context.getSystemService(PowerManager::class.java)

    private val actions: Map<PowerAction, () -> Unit> = mapOf(
        PowerAction.SUSPEND to {
            powerManager.goToSleep(SystemClock.uptimeMillis(), PowerManager.GO_TO_SLEEP_REASON_POWER_BUTTON, 0)
        },
        PowerAction.RESTART to { powerManager.reboot(null) },
        PowerAction.SHUT_DOWN to { powerManager.shutdown(false, null, false) },
    )

    fun run(action: PowerAction) = actions.getValue(action)()
}
