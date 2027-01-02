package com.monespace.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

private val hour = DateTimeFormatter.ofPattern("HH:mm")
private val longDay = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

private fun DayOfWeek.short() = getDisplayName(TextStyle.SHORT, Locale.FRENCH).trimEnd('.').replaceFirstChar(Char::uppercase)

/** « aujourd'hui », « demain », « lundi »... */
private fun dayName(day: LocalDate, today: LocalDate) = when (ChronoUnit.DAYS.between(today, day)) {
    0L -> "aujourd'hui"
    1L -> "demain"
    in 2L..6L -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH)
    else -> day.format(longDay)
}

/** État du blocage en une phrase, pour l'accueil. */
fun blockStatus(active: Session?, next: Session?, now: LocalDateTime): String = when {
    active != null -> {
        val day = if (active.end.toLocalDate() == now.toLocalDate()) "" else dayName(active.end.toLocalDate(), now.toLocalDate()) + " à "
        "Blocage en cours jusqu'à " + day.replace("demain à ", "demain ") + active.end.format(hour)
    }
    next != null -> "Prochain blocage : ${dayName(next.start.toLocalDate(), now.toLocalDate())} à ${next.start.format(hour)}"
    else -> "Aucun blocage programmé"
}

private fun Slot.whenText(today: LocalDate) = when {
    date != null -> "Une seule fois, ${dayName(date, today)}"
    days.size == 7 -> "Tous les jours"
    else -> days.sorted().joinToString { it.short() }
}

/** Séances de blocage. Tout est verrouillé pendant une séance : on ne peut pas la raccourcir. */
@Composable
fun ScheduleSection(
    schedule: Schedule,
    active: Session?,
    onChange: (Schedule) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<Slot?>(null) }
    // Séance que l'interrupteur ne peut pas allumer sans rien dire.
    var asking by remember { mutableStateOf<Slot?>(null) }
    val locked = active != null
    LaunchedEffect(locked) { if (locked) { editing = null; asking = null } }
    val context = LocalContext.current
    var notified by remember { mutableStateOf(Reminder.enabled(context)) }
    LifecycleResumeEffect(Unit) {
        notified = Reminder.enabled(context)
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(RequestPermission()) {
        notified = Reminder.enabled(context)
        Reminder.update(context)
    }
    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
    BackHandler { if (editing != null) editing = null else onBack() }

    Column(modifier.fillMaxWidth().appear(editing?.id), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        editing?.let { slot ->
            SlotEditor(
                slot, schedule,
                known = schedule.slots.any { it.id == slot.id },
                onSave = {
                    onChange(schedule.save(it))
                    editing = null
                    if (!notified && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                onDelete = {
                    onChange(schedule.delete(slot.id))
                    editing = null
                },
                onBack = { editing = null },
            )
            return@Column
        }
        Heading("Blocages programmés", "Accueil", onBack)
        Text(
            if (active != null) "Blocage en cours jusqu'à ${active.end.format(hour)}. Le programme est verrouillé jusque-là."
            else "La tablette se bloque et se débloque toute seule aux heures choisies. Le reste du temps, elle est libre.",
        )
        if (notified) {
            Text("Une notification te prévient ${Reminder.MINUTES} minutes avant.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (!locked) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Autorise les notifications pour être prévenu ${Reminder.MINUTES} minutes avant.", Modifier.weight(1f))
                FilledTonalButton(onClick = openSettings) { Text("Autoriser") }
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(schedule.slots, key = { it.id }) { slot ->
                Row(
                    Modifier.fillMaxWidth().panel(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${slot.start.format(hour)} à ${slot.end.format(hour)}",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(slot.whenText(LocalDate.now()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { editing = slot }, enabled = !locked) { Text("Modifier") }
                    Switch(
                        slot.enabled,
                        onCheckedChange = {
                            val new = slot.copy(enabled = it)
                            val now = LocalDateTime.now()
                            if (it && (schedule.save(new).endless(now.toLocalDate()) || Schedule(listOf(new)).active(now) != null)) asking = new
                            else onChange(schedule.save(new))
                        },
                        Modifier.semantics { contentDescription = "Séance de ${slot.start.format(hour)} active" },
                        enabled = !locked,
                    )
                }
            }
        }
        Button(
            onClick = {
                val start = LocalTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1)
                editing = Slot(UUID.randomUUID().toString(), start, start.plusHours(1))
            },
            Modifier.align(Alignment.End),
            enabled = !locked,
        ) { Text("Ajouter une séance") }
    }
    asking?.let { slot ->
        val now = LocalDateTime.now()
        val running = Schedule(listOf(slot)).active(now)
        if (schedule.save(slot).endless(now.toLocalDate())) {
            AlertDialog(
                onDismissRequest = { asking = null },
                title = { Text("Pas assez de temps libre") },
                text = { Text(NO_FREE_TIME) },
                confirmButton = { Button(onClick = { asking = null }) { Text("D'accord") } },
            )
        } else {
            ConfirmDialog(
                "Bloquer maintenant ?",
                "L'heure de cette séance est en cours. La tablette sera bloquée tout de suite" +
                    (running?.let { ", jusqu'à ${it.end.format(hour)}." } ?: "."),
                "Bloquer",
                onConfirm = { onChange(schedule.save(slot)) },
                onDismiss = { asking = null },
            )
        }
    }
}

private const val NO_FREE_TIME =
    "Avec tes autres séances, la tablette n'aurait plus 1 heure libre d'affilée par jour. Raccourcis cette séance ou éteins-en une autre."

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.SlotEditor(
    slot: Slot,
    schedule: Schedule,
    known: Boolean,
    onSave: (Slot) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var start by remember { mutableStateOf(slot.start) }
    var end by remember { mutableStateOf(slot.end) }
    var days by remember { mutableStateOf(slot.days) }
    // Quelle heure est en train d'être choisie : vrai pour le début.
    var picking by remember { mutableStateOf<Boolean?>(null) }
    val now = LocalDateTime.now()
    val today = now.toLocalDate()
    // Date touchée dans le calendrier. Sinon aujourd'hui, ou demain si l'heure est déjà passée.
    var picked by remember { mutableStateOf(slot.date) }
    val date = picked ?: today.plusDays(if (start >= now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)) 0 else 1)
    var month by remember { mutableStateOf(YearMonth.from(date)) }
    val result = slot.copy(start = start, end = end, days = days, date = if (days.isEmpty()) date else null)
    val over = result.valid && Schedule(listOf(result)).clean(now).slots.isEmpty()
    val crowded = remember(result, schedule, today) { result.valid && schedule.save(result).endless(today) }

    val choices = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HourButton("Début", start) { picking = true }
                HourButton("Fin", end) { picking = false }
            }
            Text("Répéter chaque semaine", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { day ->
                    FilterChip(
                        day in days,
                        onClick = {
                            days = if (day in days) days - day else days + day
                            picked = null
                        },
                        label = { Text(day.short()) },
                    )
                }
            }
            Text(result.whenText(today), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (!result.valid) {
                Text(
                    "Une séance dure entre 1 minute et ${Slot.MAX_MINUTES / 60} heures.",
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (over) {
                Text("Cette heure est déjà passée. Choisis un autre jour ou une autre heure.", color = MaterialTheme.colorScheme.error)
            } else if (crowded) {
                Text(NO_FREE_TIME, color = MaterialTheme.colorScheme.error)
            } else {
                val tomorrow = if (end <= start) ", et finit le lendemain" else ""
                Text("La séance dure ${duration(result.minutes * 60L)}$tomorrow.")
                if (Schedule(listOf(result)).active(now) != null) {
                    Text("Le blocage commencera dès l'enregistrement.", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
    val calendar = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Ou une seule fois, à la date de ton choix", style = MaterialTheme.typography.titleMedium)
            val first = YearMonth.from(today)
            MonthGrid(month, first..first.plusMonths(11), { month = it }) { day, inMonth ->
                val planned = day >= today && if (days.isEmpty()) day == date else day.dayOfWeek in days
                DayCell(day, inMonth, planned, planned && days.isEmpty(), day >= today, today, "séance prévue") {
                    days = emptySet()
                    picked = day
                    if (!inMonth) month = YearMonth.from(day)
                }
            }
        }
    }
    Heading(if (known) "Modifier la séance" else "Nouvelle séance", "Annuler", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (LocalConfiguration.current.screenWidthDp >= 840) {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                choices(Modifier.weight(1f))
                calendar(Modifier.width(380.dp))
            }
        } else {
            choices(Modifier)
            calendar(Modifier)
        }
    }
    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (known) TextButton(onClick = onDelete) { Text("Supprimer") }
        Button(onClick = { onSave(result) }, enabled = result.valid && !over && !crowded) { Text("Enregistrer") }
    }
    picking?.let { first ->
        HourDialog(if (first) "Début" else "Fin", if (first) start else end, onDismiss = { picking = null }) {
            if (first) start = it else end = it
            picking = null
        }
    }
}

@Composable
private fun HourButton(label: String, time: LocalTime, onClick: () -> Unit) {
    FilledTonalButton(onClick, shape = MaterialTheme.shapes.medium) {
        Column {
            Text(label)
            Text(time.format(hour), style = MaterialTheme.typography.displaySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HourDialog(title: String, time: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { Button(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("Choisir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        modifier = Modifier.widthIn(max = 680.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    )
}
