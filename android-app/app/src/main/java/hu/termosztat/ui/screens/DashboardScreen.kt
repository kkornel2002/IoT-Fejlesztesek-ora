package hu.termosztat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hu.termosztat.AppViewModel
import hu.termosztat.ui.components.ChartWidget
import hu.termosztat.ui.components.CyclesWidget
import hu.termosztat.ui.components.GaugeWidget
import hu.termosztat.ui.components.ScheduleIcon
import hu.termosztat.ui.components.SettingsIcon
import hu.termosztat.ui.components.StatusWidget
import hu.termosztat.ui.components.TodayWidget
import kotlinx.coroutines.delay
import hu.termosztat.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onNavigateToSchedule: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 30 másodpercenként frissülő óra és dátum
    var currentTimeString by remember { mutableStateOf("") }
    var currentDateString by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFormat = SimpleDateFormat("yyyy. MMMM d., EEEE", Locale.forLanguageTag("hu-HU"))
        while (true) {
            val now = Date()
            currentTimeString = timeFormat.format(now)
            currentDateString = dateFormat.format(now)
            delay(30_000L)
        }
    }

    val lastReading = vm.readings.lastOrNull()
    // Ha az ESP élő állapota friss (2 mp-es frissítés az edge-en át), az jelenik meg: hőmérséklet, páratartalom, relé és
    // az ESP által ténylegesen használt célhőmérséklet. Egyébként a legutóbbi tárolt mérés, és a célhőmérséklet a
    // mentett programból számolódik (ugyanúgy, mint az ESP-n).
    val liveOk = vm.live?.takeIf { it.espOnline && it.tempC != null }
    val nowSec = System.currentTimeMillis() / 1000L
    val gTemp = liveOk?.tempC ?: lastReading?.temp
    val gHum = liveOk?.humPct ?: lastReading?.hum
    val gRelay = liveOk?.relay ?: lastReading?.relay ?: false
    val gAge = if (liveOk != null) liveOk.ageS.toLong() else lastReading?.let { (nowSec - it.ts).coerceAtLeast(0L) }
    val targetSetpoint = liveOk?.setpointC ?: currentTarget(vm.saved)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
    ) {
        // FELSŐ SOR (Fejléc - nem kártya)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Bal oldal: "Okos termosztát" + Óra:perc + Dátum
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Okos termosztát",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = currentTimeString,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = currentDateString,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Jobb oldal: "Heti program" és "Beállítások" gombok
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onNavigateToSchedule,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    ScheduleIcon(tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Heti program",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                TextButton(
                    onClick = onNavigateToSettings,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    SettingsIcon(tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Beállítások",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // IRÁNYÍTÓPULT WIDGET-RÁCS (Responsive BoxWithConstraints)
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val screenWidth = maxWidth

            if (screenWidth >= 840.dp) {
                // FEKVŐ TABLET (≥ 840 dp): 3 OSZLOP. A kártyák saját magasságot kapnak, az egész rács görgethető,
                // így alacsony kijelzőn sem vágódik le semmi.
                val chartHeight = maxOf(maxHeight, 640.dp)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Oszlop: Hőmérséklet + cél + Rendszerállapot
                    Column(
                        modifier = Modifier.weight(1.0f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        GaugeWidget(
                            temp = gTemp, hum = gHum, relay = gRelay, ageSec = gAge,
                            targetSetpoint = targetSetpoint, live = liveOk != null
                        )
                        StatusWidget(
                            online = vm.online,
                            lastReading = lastReading,
                            savedVersion = vm.saved.version,
                            isPending = vm.pending,
                            statusText = vm.status,
                            isSyncing = vm.syncing,
                            onSyncNow = { vm.syncNow() },
                            live = vm.live
                        )
                    }

                    // 2. Oszlop: Mai program + Fűtési ciklusok
                    Column(
                        modifier = Modifier.weight(1.0f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TodayWidget(
                            draftConfig = vm.draft,
                            onUpdateConfig = { vm.draft = it }
                        )
                        CyclesWidget(
                            cycles = vm.cycles,
                            modifier = Modifier.height(280.dp)
                        )
                    }

                    // 3. Oszlop: Grafikon (nagy kártya)
                    Column(modifier = Modifier.weight(1.2f)) {
                        ChartWidget(
                            readings = vm.readings,
                            modifier = Modifier.height(chartHeight)
                        )
                    }
                }
            } else if (screenWidth >= 600.dp) {
                // KÖZEPES KÉPERNYŐ (600 - 840 dp): 2 OSZLOP
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        GaugeWidget(
                            temp = gTemp, hum = gHum, relay = gRelay, ageSec = gAge,
                            targetSetpoint = targetSetpoint, live = liveOk != null
                        )
                        StatusWidget(
                            online = vm.online,
                            lastReading = lastReading,
                            savedVersion = vm.saved.version,
                            isPending = vm.pending,
                            statusText = vm.status,
                            isSyncing = vm.syncing,
                            onSyncNow = { vm.syncNow() },
                            live = vm.live
                        )
                        CyclesWidget(cycles = vm.cycles, modifier = Modifier.height(300.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TodayWidget(
                            draftConfig = vm.draft,
                            onUpdateConfig = { vm.draft = it }
                        )
                        ChartWidget(readings = vm.readings, modifier = Modifier.height(400.dp))
                    }
                }
            } else {
                // KESKENY KÉPERNYŐ (< 600 dp): 1 OSZLOP (görgethető)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    GaugeWidget(
                        temp = gTemp, hum = gHum, relay = gRelay, ageSec = gAge,
                        targetSetpoint = targetSetpoint, live = liveOk != null
                    )
                    TodayWidget(
                        draftConfig = vm.draft,
                        onUpdateConfig = { vm.draft = it }
                    )
                    StatusWidget(
                        online = vm.online,
                        lastReading = lastReading,
                        savedVersion = vm.saved.version,
                        isPending = vm.pending,
                        statusText = vm.status,
                        isSyncing = vm.syncing,
                        onSyncNow = { vm.syncNow() },
                            live = vm.live
                    )
                    ChartWidget(readings = vm.readings, modifier = Modifier.height(350.dp))
                    CyclesWidget(cycles = vm.cycles, modifier = Modifier.height(300.dp))
                }
            }
        }
    }
}

/** A most érvényes célhőmérséklet a mentett programból (hétfő = 0), ugyanaz a szabály, mint az ESP-n. */
private fun currentTarget(cfg: Config): Double {
    val cal = Calendar.getInstance()
    val wd = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    if (cfg.manual) return cfg.manualSetpoint   // manuális mód: fix célhőmérséklet
    return cfg.slots.firstOrNull { it.weekday == wd && m >= it.startMin && m < it.endMin }?.setpoint
        ?: cfg.defaultSetpoint
}
