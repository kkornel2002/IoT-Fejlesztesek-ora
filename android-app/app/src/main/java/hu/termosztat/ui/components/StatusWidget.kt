package hu.termosztat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hu.termosztat.LiveState
import hu.termosztat.Reading

@Composable
fun StatusWidget(
    online: Boolean?,
    lastReading: Reading?,
    savedVersion: Int,
    isPending: Boolean,
    statusText: String,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
    live: LiveState? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "RENDSZERÁLLAPOT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Edge (Pi) status row
            val (edgeDotColor, edgeLabel) = when (online) {
                true -> Pair(Color(0xFF4CAF50), "elérhető")
                false -> Pair(Color(0xFFF44336), "nem elérhető")
                null -> Pair(Color.Gray, "ellenőrzés…")
            }
            StatusRow(title = "Edge (Pi)", dotColor = edgeDotColor, statusText = edgeLabel)

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Termosztát (ESP) status row
            val nowSec = System.currentTimeMillis() / 1000L
            val (espDotColor, espLabel) = when {
                live != null && live.espOnline -> Pair(Color(0xFF4CAF50), "elérhető (élő)")
                lastReading == null -> Pair(Color.Gray, "még nincs mérés")
                (nowSec - lastReading.ts) < 180L -> Pair(Color(0xFF4CAF50), "elérhető")
                else -> Pair(Color(0xFFF44336), "nincs friss adat")
            }
            StatusRow(title = "Termosztát (ESP #1)", dotColor = espDotColor, statusText = espLabel)

            // 2/b. Relé node (ESP #2): az edge-nek WiFi-n jelent; megmutatja, melyik úton kapja a parancsot
            if (live != null && live.espOnline) {
                Spacer(modifier = Modifier.height(10.dp))
                val (rDot, rLabel) = when {
                    !live.relayNodeOnline -> Pair(Color(0xFFFF9800), "nincs WiFi-jelentés")
                    else -> {
                        val path = when {
                            live.relayNodeNowOk && live.relayNodeMqttOk -> "ESP-NOW + WiFi"
                            live.relayNodeNowOk -> "ESP-NOW"
                            live.relayNodeMqttOk -> "WiFi (ESP-NOW nélkül)"
                            else -> "nincs parancs"
                        }
                        val state = if (live.relayNodeOn) "BE" else "KI"
                        Pair(if (live.relayNodeNowOk || live.relayNodeMqttOk) Color(0xFF4CAF50) else Color(0xFFF44336), "$state · $path")
                    }
                }
                StatusRow(title = "Relé node (ESP #2)", dotColor = rDot, statusText = rLabel)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Program status row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Program",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "v$savedVersion",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isPending) {
                        Text(
                            text = "függőben: az app újrapróbálja, amíg az edge el nem éri",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFF9800),
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (live != null && live.espOnline) {
                        // visszajelzés: az ESP ténylegesen átvette-e a programot
                        if (live.prog == savedVersion) {
                            Text(
                                text = "✓ az ESP átvette",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF4CAF50),
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Text(
                                text = "az ESP még v${live.prog}-n van, átvétel folyamatban",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFF9800),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Status message
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Szinkron gomb
            Button(
                onClick = onSyncNow,
                enabled = !isSyncing,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                SyncIcon(
                    tint = if (isSyncing) Color.Gray else MaterialTheme.colorScheme.onSurface,
                    size = 18.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSyncing) "Szinkronizálás…" else "Szinkron most",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    dotColor: Color,
    statusText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(dotColor, shape = CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
