package org.lineageos.pclogin.core

/** What the login screen's power menu does to the PC. */
enum class PowerAction { SUSPEND, RESTART, SHUT_DOWN }

/** When the power menu asks before acting. */
object PowerRules {

    /** Restarting or shutting down ends every open session; sleeping keeps them. */
    private val ENDS_SESSIONS = setOf(PowerAction.RESTART, PowerAction.SHUT_DOWN)

    /** The users whose open session [action] would end; empty when it goes ahead without asking. */
    fun sessionsAtRisk(action: PowerAction, screen: LoginScreen): List<LoginUser> =
        screen.users.filter { it.id in screen.runningIds }.takeIf { action in ENDS_SESSIONS }.orEmpty()
}
