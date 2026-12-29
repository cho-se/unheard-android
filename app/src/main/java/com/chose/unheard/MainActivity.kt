package com.chose.unheard

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.chose.unheard.data.PkceHelper
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.screens.AiSetupScreen
import com.chose.unheard.ui.screens.LoginScreen
import com.chose.unheard.ui.screens.MainShellScreen
import com.chose.unheard.ui.screens.PermissionsScreen
import com.chose.unheard.ui.screens.ThemeSelectionScreen
import com.chose.unheard.ui.screens.WelcomeScreen
import com.chose.unheard.ui.theme.UnheardTheme

private object Routes {
    const val WELCOME = "welcome"
    const val THEME = "theme"
    const val PERMISSIONS = "permissions"
    const val LOGIN = "login"
    const val AI = "ai"
    const val SHELL = "shell"
}

class MainActivity : ComponentActivity() {

    private val viewModel: UnheardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK)
        )
        super.onCreate(savedInstanceState)
        inspectDeepLink(intent)

        setContent {
            UnheardAppRoot(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        inspectDeepLink(intent)
    }

    private fun inspectDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.toString().startsWith(PkceHelper.CALLBACK_URI)) {
            val code = uri.getQueryParameter("code").orEmpty()
            if (code.isNotBlank()) {
                viewModel.handleOpenRouterPkceCode(code)
            }
        }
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

    val navController = rememberNavController()
    val startRoute = if (prefs.onboardingCompleted) Routes.SHELL else Routes.WELCOME

    UnheardTheme(
        style = prefs.themeStyle,
        language = prefs.language,
    ) {
        NavHost(
            navController = navController,
            startDestination = startRoute,
            enterTransition = { fadeIn(tween(240)) },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(180)) },
        ) {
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

            composable(Routes.PERMISSIONS) {
                PermissionsScreen(
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.LOGIN) }
                )
            }

            composable(Routes.LOGIN) {
                LoginScreen(
                    viewModel = viewModel,
                    unheardUsername = prefs.unheardUsername,
                    ytmConnected = prefs.ytmConnected,
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.AI) }
                )
            }

            composable(Routes.AI) {
                AiSetupScreen(
                    viewModel = viewModel,
                    geminiConfigured = prefs.geminiConfigured,
                    openRouterConfigured = prefs.openRouterConfigured,
                    onBack = { navController.popBackStack() },
                    onFinish = {
                        viewModel.completeOnboarding {
                            navController.navigate(Routes.SHELL) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }
                )
            }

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
