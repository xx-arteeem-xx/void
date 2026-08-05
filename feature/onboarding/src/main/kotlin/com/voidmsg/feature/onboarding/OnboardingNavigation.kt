package com.voidmsg.feature.onboarding

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation

/** Onboarding routes (architecture 08). Linear: welcome → keygen → pin_setup → setup_complete. */
object OnboardingRoutes {
    const val GRAPH = "onboarding"
    const val WELCOME = "welcome"
    const val KEYGEN = "keygen"
    const val PIN_SETUP = "pin_setup"
    const val SETUP_COMPLETE = "setup_complete"
}

/**
 * Onboarding nested graph. [onFinished] fires after SetupComplete (→ tor_startup);
 * the caller pops the whole onboarding graph off the back stack (08).
 */
fun NavGraphBuilder.onboardingGraph(navController: NavController, onFinished: () -> Unit) {
    navigation(startDestination = OnboardingRoutes.WELCOME, route = OnboardingRoutes.GRAPH) {
        composable(OnboardingRoutes.WELCOME) {
            WelcomeScreen(onInitialize = { navController.navigate(OnboardingRoutes.KEYGEN) })
        }
        composable(OnboardingRoutes.KEYGEN) {
            KeyGenScreen(onContinue = { navController.navigate(OnboardingRoutes.PIN_SETUP) })
        }
        composable(OnboardingRoutes.PIN_SETUP) {
            PinSetupScreen(onDone = { navController.navigate(OnboardingRoutes.SETUP_COMPLETE) })
        }
        composable(OnboardingRoutes.SETUP_COMPLETE) {
            SetupCompleteScreen(onOpen = onFinished)
        }
    }
}
