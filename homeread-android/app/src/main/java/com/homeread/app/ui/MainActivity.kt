package com.homeread.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.homeread.app.HomeReadApp
import com.homeread.app.data.local.CachedBookEntity
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.prefs.AuthSession
import com.homeread.app.ui.library.BookDetailScreen
import com.homeread.app.ui.library.LibraryScreen
import com.homeread.app.ui.login.LoginScreen
import com.homeread.app.ui.profile.ProfileScreen
import com.homeread.app.ui.reader.ReaderActivity
import com.homeread.app.ui.shelf.ShelfScreen
import com.homeread.app.ui.theme.HomeReadTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as HomeReadApp

        setContent {
            HomeReadTheme {
                val session by app.authRepository.sessionFlow.collectAsState(
                    initial = AuthSession(AppPreferences.DEFAULT_SERVER_URL, null, null, 0L, "", "", "MEMBER")
                )

                if (!session.isLoggedIn) {
                    LoginScreen(
                        initialServerUrl = session.serverUrl,
                        authRepository = app.authRepository,
                        onLoginSuccess = {}
                    )
                } else {
                    MainHomeShell(
                        app = app,
                        session = session,
                        onOpenReader = { cached -> openReaderActivity(cached) }
                    )
                }
            }
        }
    }

    private fun openReaderActivity(book: CachedBookEntity) {
        val intent = Intent(this, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, book.bookId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, book.title)
            putExtra(ReaderActivity.EXTRA_TARGET_FORMAT, book.targetFormat)
            putExtra(ReaderActivity.EXTRA_LOCAL_FILE_PATH, book.localFilePath)
        }
        startActivity(intent)
    }
}

@Composable
private fun MainHomeShell(
    app: HomeReadApp,
    session: AuthSession,
    onOpenReader: (CachedBookEntity) -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute in setOf("shelf", "library", "profile")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == "shelf",
                        onClick = {
                            navController.navigate("shelf") {
                                popUpTo("shelf") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.AutoStories, contentDescription = null) },
                        label = { Text("书架") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "library",
                        onClick = {
                            navController.navigate("library") {
                                popUpTo("shelf") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.LocalLibrary, contentDescription = null) },
                        label = { Text("书库") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "profile",
                        onClick = {
                            navController.navigate("profile") {
                                popUpTo("shelf") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Person, contentDescription = null) },
                        label = { Text("我的") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "shelf",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("shelf") {
                ShelfScreen(
                    serverUrl = session.serverUrl,
                    apiClient = app.apiClient,
                    libraryRepository = app.libraryRepository,
                    onOpenReader = onOpenReader,
                    onOpenDetail = { id -> navController.navigate("book/$id") },
                    onGoLibrary = { navController.navigate("library") }
                )
            }
            composable("library") {
                LibraryScreen(
                    serverUrl = session.serverUrl,
                    apiClient = app.apiClient,
                    libraryRepository = app.libraryRepository,
                    onBookClick = { id -> navController.navigate("book/$id") }
                )
            }
            composable("profile") {
                ProfileScreen(
                    session = session,
                    prefs = app.prefs,
                    authRepository = app.authRepository,
                    libraryRepository = app.libraryRepository
                )
            }
            composable(
                route = "book/{bookId}",
                arguments = listOf(navArgument("bookId") { type = NavType.LongType })
            ) { entry ->
                val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                BookDetailScreen(
                    bookId = bookId,
                    serverUrl = session.serverUrl,
                    apiClient = app.apiClient,
                    libraryRepository = app.libraryRepository,
                    onBack = { navController.popBackStack() },
                    onOpenReader = onOpenReader
                )
            }
        }
    }
}
