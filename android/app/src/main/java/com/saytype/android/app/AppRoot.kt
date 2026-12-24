package com.saytype.android.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.saytype.android.app.bubble.BubbleSetupPage
import com.saytype.android.app.history.HistoryRetrier
import com.saytype.android.app.server.ServerMonitor
import com.saytype.android.app.settings.AboutPage
import com.saytype.android.app.settings.InterfaceLanguagePage
import com.saytype.android.app.settings.LanguageVariantsPage
import com.saytype.android.app.settings.LicensePage
import com.saytype.android.app.settings.MicrophonePage
import com.saytype.android.app.settings.RecognitionLanguagePage
import com.saytype.android.app.settings.SettingsPage
import com.saytype.android.app.settings.TranslationTargetsPage
import com.saytype.android.app.setup.SetupPage
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.system.rememberSystemStatus
import com.saytype.android.app.ui.LocalToasts
import com.saytype.android.core
import com.saytype.android.core.CoreGraph
import com.saytype.android.core.settings.Settings
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtToastHost
import com.saytype.android.design.OtToastState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class AppServices(val core: CoreGraph, val monitor: ServerMonitor, val retrier: HistoryRetrier, private val scope: CoroutineScope) {
    fun update(transform: (Settings) -> Settings) {
        scope.launch { core.settingsRepository.update(transform) }
    }
}

val LocalSettings = staticCompositionLocalOf<Settings> { error("No settings") }
val LocalServices = staticCompositionLocalOf<AppServices> { error("No services") }

@Composable
fun AppRoot(settings: Settings, link: DeepLink?, onLinkFollowed: () -> Unit) {
    val core = LocalContext.current.core
    val scope = rememberCoroutineScope()
    val services = remember { AppServices(core, ServerMonitor(scope, core.settingsRepository), HistoryRetrier(core), core.scope) }
    val toasts = remember { OtToastState() }
    val nav = rememberNavController()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val start = remember { if (settings.onboarding.finished) Page.Main else Page.Setup }

    CompositionLocalProvider(
        LocalSettings provides settings,
        LocalServices provides services,
        LocalToasts provides toasts,
        LocalSystemStatus provides rememberSystemStatus(),
    ) {
        Box(Modifier.fillMaxSize()) {
            AppPages(nav, start, tab, onTab = { tab = it })
            OtToastHost(
                toasts,
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = OtSpacing.page, vertical = OtSpacing.sm)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }

    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        if (settings.onboarding.privacyAccepted) {
            when (link) {
                is DeepLink.ToTab -> {
                    tab = link.tab
                    if (!nav.popBackStack(Page.Main, inclusive = false)) nav.open(Page.Main)
                }
                is DeepLink.ToPage -> nav.open(link.page)
            }
        }
        onLinkFollowed()
    }
}

private fun NavHostController.open(page: Page) = navigate(page) { launchSingleTop = true }

@Composable
private fun AppPages(nav: NavHostController, start: Page, tab: Tab, onTab: (Tab) -> Unit) {
    val open: (Page) -> Unit = { nav.open(it) }
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(
        nav,
        startDestination = start,
        enterTransition = { slideInHorizontally(tween(OtMotion.SHEET_MS)) { it / 6 } + fadeIn(tween(OtMotion.STANDARD_MS)) },
        exitTransition = { fadeOut(tween(OtMotion.STANDARD_MS)) },
        popEnterTransition = { if (initialState.destination.id == targetState.destination.id) EnterTransition.None else fadeIn(tween(OtMotion.STANDARD_MS)) },
        popExitTransition = { slideOutHorizontally(tween(OtMotion.SHEET_MS)) { it / 6 } + fadeOut(tween(OtMotion.STANDARD_MS)) },
        predictivePopEnterTransition = { slideInHorizontally(tween(OtMotion.SHEET_MS)) { -it / 4 } },
        predictivePopExitTransition = { slideOutHorizontally(tween(OtMotion.SHEET_MS)) { it } },
    ) {
        composable<Page.Setup> {
            SetupPage(onFinished = {
                onTab(Tab.Home)
                nav.navigate(Page.Main) { popUpTo<Page.Setup> { inclusive = true } }
            })
        }
        composable<Page.Main> { MainPage(tab, onTab, open) }
        composable<Page.Settings> { SettingsPage(open, back) }
        composable<Page.RecognitionLanguage> { RecognitionLanguagePage(back) }
        composable<Page.TranslationTargets> { TranslationTargetsPage(back) }
        composable<Page.LanguageVariants> { LanguageVariantsPage(back) }
        composable<Page.InterfaceLanguage> { InterfaceLanguagePage(back) }
        composable<Page.Microphone> { MicrophonePage(back) }
        composable<Page.BubbleSetup> { BubbleSetupPage(back) }
        composable<Page.About> { AboutPage(open, back) }
        composable<Page.License> { LicensePage(it.toRoute<Page.License>().file, back) }
    }
}
