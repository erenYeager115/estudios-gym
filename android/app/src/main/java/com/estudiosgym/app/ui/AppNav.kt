package com.estudiosgym.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.estudiosgym.app.App
import com.estudiosgym.app.ui.explore.ExploreScreen
import com.estudiosgym.app.ui.explore.ExploreViewModel
import com.estudiosgym.app.ui.news.NewsScreen
import com.estudiosgym.app.ui.saved.SavedScreen
import com.estudiosgym.app.ui.news.NewsViewModel

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("news", "Novedades", Icons.Filled.NewReleases),
    Tab("explore", "Explorar", Icons.Filled.Explore),
    Tab("saved", "Guardados", Icons.Filled.Star),
    Tab("settings", "Ajustes", Icons.Filled.Settings),
)

fun NavHostController.openStudy(id: String) = navigate("study/" + android.net.Uri.encode(id))

@Composable
fun AppNav() {
    val app = LocalContext.current.applicationContext as App
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    Scaffold(
        bottomBar = {
            if (TABS.any { it.route == route }) {
                NavigationBar {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "news", modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            composable("news") {
                NewsScreen(viewModel { NewsViewModel(app.repository) }, onOpenStudy = nav::openStudy)
            }
            composable("explore") {
                ExploreScreen(viewModel { ExploreViewModel(app.repository) }, app.repository.today(), nav::openStudy)
            }
            composable("saved") { SavedScreen(app.repository, nav::openStudy) }
            composable("settings") { Pending("Ajustes") }
            composable("study/{id}") { Pending("Estudio") }
        }
    }
}

@Composable
private fun Pending(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(name) }
}
