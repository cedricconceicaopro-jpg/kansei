package com.monespace.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Bibliothèque d'images de référence, rangées par sujet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReferenceSection(
    references: References,
    onChange: (References) -> Unit,
    start: RefKind,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Choisit l'image pour l'exercice en cours. */
    onUse: ((Reference) -> Unit)? = null,
) {
    val context = LocalContext.current
    val files = remember { DrawingFiles(context, DrawingFiles.REFERENCES) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(references)
    var kind by rememberSaveable { mutableStateOf(start) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val open = references.items.firstOrNull { it.id == openId }

    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(20)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val target = kind
        adding = true
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val id = UUID.randomUUID().toString()
                    if (runCatching { files.import(uri, id) }.isSuccess) Reference(id, target) else null
                }
            }
            adding = false
            error = if (added.size < uris.size) "Images illisibles : ${uris.size - added.size}" else null
            onChange(latest.add(added))
        }
    }

    BackHandler { if (open != null) openId = null else onBack() }

    Column(modifier.fillMaxWidth().appear(open?.id), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (open != null) {
            Heading(open.kind.label, "Mes images") { openId = null }
            LocalImage(open.id, files, 1600, "Image de référence", Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = {
                    openId = null
                    files.delete(open.id)
                    onChange(references.delete(open.id))
                }) { Text("Retirer de Kansei") }
                onUse?.let { Button(onClick = { it(open) }) { Text("Utiliser cette image") } }
            }
            return@Column
        }
        Heading("Mes images", backLabel, onBack)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RefKind.entries.forEach {
                FilterChip(kind == it, onClick = { kind = it }, label = { Text("${it.label} (${references.of(it).size})") })
            }
        }
        if (onUse != null && references.items.isNotEmpty()) {
            Text("Touche une image, de n'importe quelle section, pour l'utiliser dans ton exercice.")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val shown = references.of(kind)
        if (shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Enregistre des images dans ta galerie avant la séance, puis ajoute-les ici.")
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(160.dp), Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown.asReversed(), key = { it.id }) { ref ->
                    LocalImage(
                        ref.id, files, 360, "Image de référence",
                        Modifier.fillMaxWidth().aspectRatio(1f).clickable { openId = ref.id },
                        ContentScale.Crop,
                    )
                }
            }
        }
        Button(
            onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            Modifier.align(Alignment.End),
            enabled = !adding,
        ) { Text(if (adding) "Ajout en cours" else "Ajouter des images") }
    }
}

/** Image à observer pendant un exercice. */
@Composable
fun ReferencePanel(
    kind: RefKind,
    reference: Reference?,
    several: Boolean,
    /** Il y a des images dans une section ou une autre. */
    anyImage: Boolean,
    onOther: () -> Unit,
    onLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val files = remember { DrawingFiles(context, DrawingFiles.REFERENCES) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (reference == null) {
            Column(
                Modifier.fillMaxWidth().weight(1f).panel(),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Aucune image dans « ${kind.label} »")
                FilledTonalButton(onClick = onLibrary) { Text(if (anyImage) "Choisir une image" else "Ajouter des images") }
            }
        } else {
            LocalImage(reference.id, files, 1200, "Image de référence", Modifier.fillMaxWidth().weight(1f))
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onLibrary) { Text("Mes images") }
                TextButton(onClick = onOther, enabled = several) { Text("Une autre") }
            }
        }
    }
}
