package com.chose.unheard

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.chose.unheard.playback.WebViewStreamFallback
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.screens.AiOnboardingScreen
import com.chose.unheard.ui.screens.LoginScreen
import com.chose.unheard.ui.screens.MainShellScreen
import com.chose.unheard.ui.screens.PermissionsScreen
import com.chose.unheard.ui.screens.ThemeSelectionScreen
import com.chose.unheard.ui.screens.WelcomeScreen
import com.chose.unheard.ui.setHighRefresh
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.UnheardTheme

private object Routes {
    const val WELCOME = "welcome"
    const val THEME = "theme"
    const val PERMISSIONS = "permissions"
    const val LOGIN = "login"
    const val AI = "ai"
    const val SHELL = "shell"
    val ONBOARDING = setOf<String?>(WELCOME, THEME, PERMISSIONS, LOGIN, AI)
}

class MainActivity : ComponentActivity() {

    private val viewModel: UnheardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        setContent {
            UnheardAppRoot(viewModel = viewModel)
        }
        WebViewStreamFallback.attachHostActivity(this)
        handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** The browser comes back here after the user authorises Unheard in OpenRouter. */
    private fun handleLink(intent: Intent?) {
        val link = intent?.data ?: return
        if (link.scheme == "unheard" && link.host == "openrouter") viewModel.ai.finishOpenRouterLogin(link)
    }

    override fun onDestroy() {
        WebViewStreamFallback.detachHostActivity(this)
        super.onDestroy()
    }
}

@Composable
private fun UnheardAppRoot(viewModel: UnheardViewModel) {
    val prefs by viewModel.uiPrefs.collectAsState()

    if (!prefs.isLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }

    val activity = LocalContext.current as? Activity
    LaunchedEffect(activity, prefs.ui.highRefresh) { activity?.setHighRefresh(prefs.ui.highRefresh) }

    val navController = rememberNavController()
    val startRoute = if (prefs.onboardingCompleted) Routes.SHELL else Routes.WELCOME

    UnheardTheme(
        style = prefs.themeStyle,
        language = prefs.language,
        ui = prefs.ui,
        custom = prefs.customTheme,
    ) {
        NavHost(
            navController = navController,
            startDestination = startRoute,
            enterTransition = {
                if (targetState.destination.route in Routes.ONBOARDING && initialState.destination.route != Routes.SHELL) {
                    UnheardMotion.enter(prefs.themeStyle, forward = true)
                } else {
                    UnheardMotion.shellEnter(prefs.themeStyle)
                }
            },
            exitTransition = {
                if (targetState.destination.route in Routes.ONBOARDING && initialState.destination.route != Routes.SHELL) {
                    UnheardMotion.exit(prefs.themeStyle, forward = true)
                } else {
                    UnheardMotion.shellExit()
                }
            },
            popEnterTransition = { UnheardMotion.enter(prefs.themeStyle, forward = false) },
            popExitTransition = { UnheardMotion.exit(prefs.themeStyle, forward = false) },
        ) {
            // 1. Inicio
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    activeLanguage = prefs.language,
                    onSelectLanguage = { viewModel.setLanguage(it) },
                    onStartClick = { navController.navigate(Routes.THEME) },
                    onSkipClick = {
                        viewModel.skipOnboardingWithSimple {
                            navController.navigate(Routes.SHELL) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }
                )
            }

            // 2. Tema
            composable(Routes.THEME) {
                ThemeSelectionScreen(
                    selectedStyle = prefs.themeStyle,
                    shaderEnabled = prefs.shaderEnabled,
                    onSelectStyle = { viewModel.setThemeStyle(it) },
                    onToggleShader = { viewModel.setShaderEnabled(it) },
                    onBack = { navController.popBackStack() },
                    onConfirmTheme = { navController.navigate(Routes.PERMISSIONS) }
                )
            }

            // 3. Permisos
            composable(Routes.PERMISSIONS) {
                PermissionsScreen(
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.LOGIN) }
                )
            }

            // 4. Iniciar sesión
            composable(Routes.LOGIN) {
                LoginScreen(
                    viewModel = viewModel,
                    unheardUsername = prefs.unheardUsername,
                    ytmConnected = prefs.ytmConnected,
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.AI) }
                )
            }

            // 5. Inteligencia artificial (opcional) -> Completes onboarding directly into Main App
            composable(Routes.AI) {
                AiOnboardingScreen(
                    viewModel = viewModel,
                    prefs = prefs,
                    onBack = { navController.popBackStack() },
                    onContinue = {
                        viewModel.completeOnboarding {
                            navController.navigate(Routes.SHELL) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }
                )
            }

            // Main Streaming Player Shell
            composable(Routes.SHELL) {
                MainShellScreen(
                    viewModel = viewModel,
                    prefs = prefs,
                    onRestartOnboarding = {
                        viewModel.restartOnboarding {
                            navController.navigate(Routes.WELCOME) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }
                )
            }
        }
    }
}
