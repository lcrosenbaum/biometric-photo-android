package com.tertiaryinfotech.passportphoto.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.tertiaryinfotech.passportphoto.AppModel
import com.tertiaryinfotech.passportphoto.PhotoSession

private enum class Tab(val label: String, val icon: ImageVector) {
    CREATE("Create", Icons.Filled.PhotoCamera),
    PHOTO("Photo", Icons.Filled.PhotoLibrary),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/** Root bottom navigation: Create, Photo and Settings. The editor covers everything. */
@Composable
fun RootScreen(model: AppModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.CREATE) }
    var editing by remember { mutableStateOf<PhotoSession?>(null) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (editing != null) Modifier.clearAndSetSemantics {} else Modifier,
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach {
                        NavigationBarItem(
                            selected = tab == it,
                            onClick = { tab = it },
                            icon = { Icon(it.icon, contentDescription = null) },
                            label = { Text(it.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                when (tab) {
                    Tab.CREATE -> CreateScreen(model.createSession, onEdit = { editing = it })
                    Tab.PHOTO -> PhotosScreen(model, onEdit = { editing = it }, onCreate = { tab = Tab.CREATE })
                    Tab.SETTINGS -> SettingsScreen(model)
                }
            }
        }
        editing?.let { PhotoEditorScreen(it, onClose = { editing = null }) }
    }
}
