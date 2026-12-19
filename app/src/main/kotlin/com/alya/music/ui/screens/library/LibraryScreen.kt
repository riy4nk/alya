/**
 * Alya Project (C) 2026
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.screens.library

import androidx.compose.runtime.Composable
import com.alya.music.LocalNavController

@Composable
fun LibraryScreen() {
    val navController = LocalNavController.current
    BlazeLibraryHome(navController)
}
