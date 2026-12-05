package com.safelayer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.safelayer.model.Role

private val palette = lightColorScheme(primary = Color(0xFF122D48), secondary = Color(0xFF126851),
    surface = Color(0xFFF7F9FC), onSurface = Color(0xFF142A40), error = Color(0xFFAB1827))

@Composable
fun SafeLayer(model: SafetyViewModel, screening: Boolean, shared: String, requestRole: () -> Unit,
              requestPermissions: (Boolean) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val base = Typography()
    val typography = if (state.role == Role.USER) base.copy(bodyLarge = base.bodyLarge.copy(fontSize = 19.sp, lineHeight = 27.sp),
        labelLarge = base.labelLarge.copy(fontSize = 16.sp)) else base
    MaterialTheme(colorScheme = palette, typography = typography) {
        if (!state.demo && (!state.signedIn || state.profileNeeded) && model.cloudAvailable) {
            AccountScreen(model, state)
        } else key(state.demo, state.role) {
            DashboardNavigation(model, state, screening, shared, requestRole, requestPermissions)
        }
    }
}

@Composable
private fun DashboardNavigation(model: SafetyViewModel, state: ScreenState, screening: Boolean, shared: String,
                                requestRole: () -> Unit, requestPermissions: (Boolean) -> Unit) {
    val guardian = state.role == Role.GUARDIAN
    val routes = if (guardian) listOf("Home", "Alerts", "Reviews", "Circle", "Profile")
        else listOf("Home", "Shield", "Documents", "Circle", "Profile")
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    LaunchedEffect(shared, guardian) { if (shared.isNotBlank() && !guardian) nav.select("Shield") }
    Scaffold(topBar = {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
            Text(if (state.demo) "SAFE Layer / Demonstration" else "SAFE Layer / Live mode", style = MaterialTheme.typography.labelLarge)
            Notice(state.notice)
            if (state.busy) Text("Working…", style = MaterialTheme.typography.labelLarge)
        }
    }, bottomBar = {
        NavigationBar {
            routes.forEach { route ->
                NavigationBarItem(entry?.destination?.route == route, { nav.select(route) },
                    icon = { Text(route.first().toString(), style = MaterialTheme.typography.labelMedium) },
                    label = { Text(route, fontSize = 11.sp, maxLines = 1) }, alwaysShowLabel = true)
            }
        }
    }) { padding ->
        NavHost(nav, "Home") {
            composable("Home") { Page(if (guardian) "Guardian home" else "Your safety", padding) {
                if (guardian) GuardianHome(state, { nav.select("Alerts") })
                else UserHome(model, state, screening, { nav.select("Shield") }, { nav.select("Documents") })
            } }
            routes.drop(1).forEach { route ->
                composable(route) { Page(if (route == "Documents") "During Call Documents" else route, padding) {
                    when (route) {
                        "Shield" -> ShieldTools(model, state, shared, requestRole, requestPermissions)
                        "Documents", "Alerts", "Reviews" -> IncidentList(model, state, route == "Reviews")
                        "Circle" -> CircleContent(model, state, requestPermissions)
                        "Profile" -> ProfileContent(model, state)
                    }
                } }
            }
        }
    }
}

private fun NavHostController.select(route: String) {
    navigate(route) { popUpTo("Home") { saveState = true }; launchSingleTop = true; restoreState = true }
}

@Composable
private fun ProfileContent(model: SafetyViewModel, state: ScreenState) {
    Fact(if (state.demo) "Demonstration mode" else "Live mode",
        if (state.demo) "Fictional incidents and guardian alerts stay on this phone."
        else "Local tools remain available. Cloud tools require configured services and a verified account.")
    if (state.demo) {
        Button({ model.switchMode(true, if (state.role == Role.USER) Role.GUARDIAN else Role.USER) }) {
            Text(if (state.role == Role.USER) "View demo as guardian" else "View demo as protected user")
        }
        Action("Open live mode", enabled = !state.busy, primary = false) { model.switchMode(false) }
    } else {
        if (state.signedIn) Action("Sign out", enabled = !state.busy) { model.signOut() }
        Action("Open demonstration", primary = false) { model.switchMode(true) }
    }
}
