package org.lineageos.pclogin

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lineageos.pclogin.core.LoginController
import org.lineageos.pclogin.core.LoginScreen
import org.lineageos.pclogin.core.NewUserNames
import org.lineageos.pclogin.core.Panel
import org.lineageos.pclogin.core.PowerAction
import org.lineageos.pclogin.core.RemovalController
import org.lineageos.pclogin.core.RemovalScreen

/**
 * Runs [LoginController] and [RemovalController] on one background thread and follows user changes;
 * also the keyboard layout, the accessibility switches and the power menu of the login screen.
 */
class LoginViewModel(application: Application) : AndroidViewModel(application) {

    private val worker = Executors.newSingleThreadExecutor()
    private val state = MutableStateFlow(LoginScreen())
    val screen: StateFlow<LoginScreen> = state.asStateFlow()
    private val removalState = MutableStateFlow(RemovalScreen())
    val removal: StateFlow<RemovalScreen> = removalState.asStateFlow()
    private val keyboardState = MutableStateFlow(KeyboardState())
    val keyboard: StateFlow<KeyboardState> = keyboardState.asStateFlow()
    private val wallpaperState = MutableStateFlow<UserWallpaper?>(null)

    /** The wallpaper of the user whose panel is open; null shows the login's. */
    val wallpaper: StateFlow<UserWallpaper?> = wallpaperState.asStateFlow()

    val avatars = UserAvatars(application)
    val accessibility = AccessibilityToggles(application)

    private val keyboards = KeyboardLayouts(application)
    private val power = PowerControl(application)
    private val wallpapers = UserWallpapers(application)
    private val directory = AndroidUserDirectory(application, keyboards)

    private val controller = LoginController(
        directory = directory,
        names = NewUserNames(
            user = application.getString(R.string.new_user_name),
            guest = application.getString(R.string.guest_name),
        ),
        publish = { state.value = it },
    )

    private val removalController = RemovalController(
        directory = directory,
        removal = directory,
        publish = { removalState.value = it },
    )

    private val userChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = run(::refresh)
    }

    /** Settings > System > Login screen changed: shown now, as a user change is. */
    private val optionChanges = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = run(::refresh)
    }

    init {
        LoginSettings.ALL.forEach {
            application.contentResolver.registerContentObserver(Settings.Global.getUriFor(it), false, optionChanges)
        }
        val filter = IntentFilter().apply { USER_CHANGE_ACTIONS.forEach(::addAction) }
        application.registerReceiverForAllUsers(userChanges, filter, null, null, Context.RECEIVER_NOT_EXPORTED)
    }

    fun start() = run {
        wallpaperState.value = null
        controller.start()
        removalController.refresh()
        keyboardState.value = keyboards.read()
        loadWallpaperOfStraightPanel()
    }

    /** Opens the user's panel, then brings in that user's wallpaper behind it. */
    fun select(userId: Int) = run {
        controller.select(userId)
        val isOpen = (state.value.panel as? Panel.Account)?.user?.id == userId
        wallpaperState.value = wallpapers.load(userId).takeIf { isOpen }
    }

    fun selectGuest() = run(controller::selectGuest)

    /** Back to the cards and to the login's wallpaper; the user's picture is let go. */
    fun back() = run {
        controller.back()
        wallpaperState.value = wallpaperState.value.takeIf { state.value.panel != null }
    }

    fun choose(userId: Int) = run { controller.choose(userId) }

    /** Checks [secret] on the worker thread. */
    fun submit(secret: String) = run { controller.submit(secret) }

    fun addUser() = run(controller::addUser)

    fun startGuest() = run(controller::startGuest)

    fun chooseLayout(descriptor: String) = run {
        keyboards.choose(descriptor)
        controller.noteKeyboardLayoutChanged()
        keyboardState.value = keyboards.read()
    }

    fun chooseLanguage(hashCode: Int) = run {
        keyboards.chooseLanguage(hashCode)
        controller.noteKeyboardLayoutChanged()
        keyboardState.value = keyboards.read()
    }

    fun runPower(action: PowerAction) = run { power.run(action) }

    fun openRemoval(userId: Int) = run { removalController.open(userId) }

    fun chooseApprover(userId: Int) = run { removalController.chooseApprover(userId) }

    fun confirmRemoval(secret: String) = run { removalController.confirm(secret) }

    fun dismissRemoval() = run(removalController::dismiss)

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(userChanges)
        getApplication<Application>().contentResolver.unregisterContentObserver(optionChanges)
        accessibility.close()
        worker.shutdown()
    }

    private fun refresh() {
        controller.refresh()
        removalController.refresh()
        loadWallpaperOfStraightPanel()
    }

    /** A panel the screen opened by itself (default user) brings in its user's wallpaper too. */
    private fun loadWallpaperOfStraightPanel() {
        val panel = (state.value.panel as? Panel.Account)?.takeIf { it.isStraight } ?: return
        if (wallpaperState.value == null) wallpaperState.value = wallpapers.load(panel.user.id)
    }

    private fun run(action: () -> Unit) = worker.execute(action)

    private companion object {
        /** Users added, removed, renamed, switched to, and sessions starting or ending (card status). */
        val USER_CHANGE_ACTIONS = listOf(
            Intent.ACTION_USER_ADDED,
            Intent.ACTION_USER_REMOVED,
            Intent.ACTION_USER_INFO_CHANGED,
            Intent.ACTION_USER_SWITCHED,
            Intent.ACTION_USER_STARTED,
            Intent.ACTION_USER_STOPPED,
        )
    }
}
