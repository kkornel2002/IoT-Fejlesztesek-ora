package hu.termosztat

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hu.termosztat.ui.screens.DashboardScreen
import hu.termosztat.ui.screens.ScheduleScreen
import hu.termosztat.ui.screens.SettingsScreen
import hu.termosztat.ui.theme.TermosztatVezerlopultTheme
import kotlinx.coroutines.delay

enum class Screen {
    Dashboard,
    Schedule,
    Settings
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        scheduleBackgroundSync(this)

        setContent {
            TermosztatVezerlopultTheme {
                MainAppScreen(vm = vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setForeground(true)
    }

    override fun onStop() {
        vm.setForeground(false)
        super.onStop()
    }
}

@Composable
fun MainAppScreen(vm: AppViewModel) {
    var currentScreen by remember { mutableStateOf(Screen.Dashboard) }
    var saveError by remember { mutableStateOf<String?>(null) }

    // Automatikus mentés: minden módosítás 0,8 mp múlva elmentődik és megy az edge-nek (a gyors egymás utáni
    // kattintásokat egy mentésbe vonja össze). Csak érvénytelen program (pl. átfedő sávok) esetén jelez hibát.
    LaunchedEffect(vm.draft) {
        if (vm.draft != vm.saved) {
            delay(800)
            if (vm.draft != vm.saved) saveError = vm.save()
        }
    }

    val hasUnsavedChanges = false   // nincs "nem mentett" állapot: a mentés automatikus

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            AnimatedVisibility(
                visible = hasUnsavedChanges || saveError != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                UnsavedChangesBar(
                    hasUnsavedChanges = hasUnsavedChanges,
                    saveError = saveError,
                    onSave = {
                        val err = vm.save()
                        saveError = err
                    },
                    onDiscard = {
                        vm.discard()
                        saveError = null
                    },
                    onClearError = {
                        saveError = null
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentScreen) {
                Screen.Dashboard -> {
                    DashboardScreen(
                        vm = vm,
                        onNavigateToSchedule = { currentScreen = Screen.Schedule },
                        onNavigateToSettings = { currentScreen = Screen.Settings }
                    )
                }
                Screen.Schedule -> {
                    ScheduleScreen(
                        draftConfig = vm.draft,
                        onUpdateDraft = { newDraft ->
                            vm.draft = newDraft
                            saveError = null
                        },
                        onBack = { currentScreen = Screen.Dashboard }
                    )
                }
                Screen.Settings -> {
                    SettingsScreen(
                        draftConfig = vm.draft,
                        edgeAddr = vm.edgeAddr,
                        statusText = vm.status,
                        isSyncing = vm.syncing,
                        onUpdateDraft = { newDraft ->
                            vm.draft = newDraft
                            saveError = null
                        },
                        onUpdateEdge = { newAddr ->
                            vm.updateEdge(newAddr)
                        },
                        onSyncNow = { vm.syncNow() },
                        onFindEdge = { vm.findEdge() },
                        onBack = { currentScreen = Screen.Dashboard }
                    )
                }
            }
        }
    }
}

@Composable
fun UnsavedChangesBar(
    hasUnsavedChanges: Boolean,
    saveError: String?,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onClearError: () -> Unit
) {
    Surface(
        shadowElevation = 8.dp,
        tonalElevation = 4.dp,
        color = if (saveError != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
        ) {
            if (saveError != null) {
                // Hibaüzenet megjelenítése pirossal
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hiba a mentésnél: $saveError",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    TextButton(onClick = onDiscard) {
                        Text(
                            text = "Visszavonás",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(onClick = onClearError) {
                        Text(
                            text = "Rendben",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (hasUnsavedChanges) {
                // Nem mentett változások figyelmeztetés
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFFFF9800), shape = RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "NEM MENTETT VÁLTOZÁSOK",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Módosítottad a beállításokat.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            onClick = onDiscard,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text("Elvet", style = MaterialTheme.typography.titleMedium)
                        }

                        Button(
                            onClick = onSave,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = "Mentés és küldés",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
