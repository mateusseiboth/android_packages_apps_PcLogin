package org.lineageos.pclogin

import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModelProvider
import java.util.function.Consumer
import org.lineageos.pclogin.ui.GlassLook
import org.lineageos.pclogin.ui.LocalGlassLook
import org.lineageos.pclogin.ui.LoginActions
import org.lineageos.pclogin.ui.LoginContent
import org.lineageos.pclogin.ui.LoginStates
import org.lineageos.pclogin.ui.LoginTheme
import org.lineageos.pclogin.ui.MenuActions
import org.lineageos.pclogin.ui.RemovalActions

/** Home screen of the headless system user: who is going to use the PC. */
class LoginActivity : ComponentActivity() {

    private lateinit var viewModel: LoginViewModel
    private val isBlurred = mutableStateOf(false)
    private val onBlurChanged = Consumer<Boolean> { isBlurred.value = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this)[LoginViewModel::class.java]
        // Home has nowhere to go back to; Back closes the sign in panel.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = viewModel.back()
        })
        val actions = buildActions()
        val states = LoginStates(viewModel.screen, viewModel.removal, viewModel.keyboard, viewModel.accessibility.toggles, viewModel.wallpaper)
        setContent {
            val toggles by viewModel.accessibility.toggles.collectAsState()
            val look = GlassLook(isBlurred = isBlurred.value, isHighContrast = toggles[Toggle.HIGH_CONTRAST] == true)
            LoginTheme {
                CompositionLocalProvider(LocalGlassLook provides look) {
                    LoginContent(states, viewModel.avatars, actions)
                }
            }
        }
        // After setContent: the window has no decor view before it, and its insets controller
        // throws without one.
        hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        viewModel.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowManager.addCrossWindowBlurEnabledListener(mainExecutor, onBlurChanged)
    }

    override fun onDetachedFromWindow() {
        windowManager.removeCrossWindowBlurEnabledListener(onBlurChanged)
        super.onDetachedFromWindow()
    }

    /**
     * The login screen is full screen: no status bar over it (no taskbar runs for the headless
     * system user). SystemUI keeps the bars away for good; this hides them for this window.
     */
    private fun hideSystemBars() {
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.apply {
            hide(WindowInsets.Type.systemBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_DEFAULT
        }
    }

    private fun buildActions() = LoginActions(
        onSelect = viewModel::select,
        onSelectGuest = viewModel::selectGuest,
        onBack = viewModel::back,
        onChoose = viewModel::choose,
        onSubmit = viewModel::submit,
        onAddUser = viewModel::addUser,
        onStartGuest = viewModel::startGuest,
        menus = MenuActions(
            onChooseLayout = viewModel::chooseLayout,
            onChooseLanguage = viewModel::chooseLanguage,
            onFlip = viewModel.accessibility::flip,
            onAccessibilitySettings = { AccessibilityLauncher.openSettings(this) },
            onPower = viewModel::runPower,
        ),
        removal = RemovalActions(
            onOpen = viewModel::openRemoval,
            onChooseApprover = viewModel::chooseApprover,
            onConfirm = viewModel::confirmRemoval,
            onDismiss = viewModel::dismissRemoval,
        ),
    )
}
