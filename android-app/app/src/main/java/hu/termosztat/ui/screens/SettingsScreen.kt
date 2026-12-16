package hu.termosztat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hu.termosztat.Config
import hu.termosztat.ui.components.BackArrowIcon
import hu.termosztat.ui.components.MinusIcon
import hu.termosztat.ui.components.PlusIcon
import hu.termosztat.ui.components.SyncIcon
import hu.termosztat.ui.theme.tempColor
import java.util.Locale

@Composable
fun SettingsScreen(
    draftConfig: Config,
    edgeAddr: String,
    statusText: String,
    isSyncing: Boolean,
    onUpdateDraft: (Config) -> Unit,
    onUpdateEdge: (String) -> Unit,
    onFindEdge: () -> Unit = {},
    onSyncNow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputEdgeAddr by remember(edgeAddr) { mutableStateOf(edgeAddr) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Fejléc
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.surface, shape = CircleShape)
            ) {
                BackArrowIcon(tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = "Beállítások",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Hálózati kapcsolat és vezérlési paraméterek",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Kártya 1: Edge kapcsolat
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "EDGE (RASPBERRY PI) KAPCSOLAT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputEdgeAddr,
                        onValueChange = { inputEdgeAddr = it },
                        label = { Text("Edge IP címe / gazdaneve") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )

                    Button(
                        onClick = { onUpdateEdge(inputEdgeAddr) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Mentés", style = MaterialTheme.typography.titleMedium)
                    }
                }

                Button(
                    onClick = onFindEdge,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Edge keresése a hálózaton (UDP)", style = MaterialTheme.typography.titleMedium)
                }

                Text(
                    text = "Ez a központi vezérlő egység címe a helyi hálózaton. Ha az edge nem válaszol, az app magától is megkeresi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Kártya 2: Termosztát paraméterek (Hiszterézis & Alapérték)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "VEZÉRLÉSI PARAMÉTEREK",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Hiszterézis állító
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Hiszterézis (±°C)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "A fűtés be/kikapcsolási kapcsolási tartománya",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val newHyst = (draftConfig.hysteresis - 0.1).coerceAtLeast(0.1)
                                onUpdateDraft(draftConfig.copy(hysteresis = (newHyst * 10).toInt() / 10.0))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            MinusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 16.dp)
                        }

                        Text(
                            text = String.format(Locale.getDefault(), "±%.1f °C", draftConfig.hysteresis),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        IconButton(
                            onClick = {
                                val newHyst = (draftConfig.hysteresis + 0.1).coerceAtMost(2.0)
                                onUpdateDraft(draftConfig.copy(hysteresis = (newHyst * 10).toInt() / 10.0))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            PlusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 16.dp)
                        }
                    }
                }

                // Alapértelmezett célhőmérséklet állító
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Alapértelmezett célhőmérséklet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Érvényes, ha nincs aktív program idősáv",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val newVal = (draftConfig.defaultSetpoint - 0.5).coerceAtLeast(5.0)
                                onUpdateDraft(draftConfig.copy(defaultSetpoint = newVal))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            MinusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 16.dp)
                        }

                        Text(
                            text = String.format(Locale.getDefault(), "%.1f °C", draftConfig.defaultSetpoint),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tempColor(draftConfig.defaultSetpoint),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        IconButton(
                            onClick = {
                                val newVal = (draftConfig.defaultSetpoint + 0.5).coerceAtMost(30.0)
                                onUpdateDraft(draftConfig.copy(defaultSetpoint = newVal))
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            PlusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 16.dp)
                        }
                    }
                }
            }
        }

        // Kártya 3: Rendszer-információk & Szinkron gomb
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "RENDSZER-INFORMÁCIÓK",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Program verzió",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "v${draftConfig.version}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Aktuális állapot",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    SyncIcon(tint = MaterialTheme.colorScheme.onPrimary, size = 18.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSyncing) "Szinkronizálás…" else "Szinkronizálás most",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
