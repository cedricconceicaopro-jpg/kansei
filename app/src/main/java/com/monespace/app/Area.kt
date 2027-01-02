package com.monespace.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Espaces d'apprentissage. Mes cours, le blocage, les applis et le calendrier sont communs à tous. */
enum class Area(val label: String, val ready: Boolean = false) {
    MANGA("Manga", ready = true),
    ENGLISH("Anglais"),
    PIXEL_ART("Pixel art"),
    CODE("Programmation"),
}

@Composable
fun AreaTabs(area: Area, onChange: (Area) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Area.entries.forEach { FilterChip(it == area, { onChange(it) }, { Text(it.label) }) }
    }
}

/** Espace dont le contenu n'est pas encore décidé. */
@Composable
fun EmptyArea(area: Area, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(area.label, style = MaterialTheme.typography.titleLarge)
            Text("Cet espace est en préparation. Mes cours et tes applis restent disponibles.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
