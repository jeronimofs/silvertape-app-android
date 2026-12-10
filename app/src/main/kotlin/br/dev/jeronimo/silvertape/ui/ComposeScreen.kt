// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.content.ThreadSplitter
import br.dev.jeronimo.silvertape.data.DigestDao
import br.dev.jeronimo.silvertape.data.ThreadDraftPartEntity
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.CreateStatusRequest
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

data class PendingAttachment(
    val uri: Uri,
    var altText: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposeScreen(
    context: AccountContext,
    backend: FediverseBackend,
    dao: DigestDao,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val androidContext = LocalContext.current
    val scope = rememberCoroutineScope()

    var rawText by remember { mutableStateOf("") }
    var spoilerText by remember { mutableStateOf("") }
    var showCw by remember { mutableStateOf(false) }
    var sensitive by remember { mutableStateOf(false) }
    var visibility by remember { mutableStateOf("public") }
    var visibilityExpanded by remember { mutableStateOf(false) }
    var includeNumbering by remember { mutableStateOf(true) }
    var unlistedFollowUps by remember { mutableStateOf(false) }
    var languageTag by remember { mutableStateOf(Locale.getDefault().language.ifBlank { "en" }) }

    val attachments = remember { mutableStateListOf<PendingAttachment>() }
    val previewParts = remember { mutableStateListOf<String>() }
    var showPreview by remember { mutableStateOf(false) }

    var isSending by remember { mutableStateOf(false) }
    var sendProgress by remember { mutableIntStateOf(0) }
    var sendTotal by remember { mutableIntStateOf(0) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var activeDraftId by remember { mutableStateOf<String?>(null) }

    val maxChars = context.instanceConfig.maxCharacters
    val urlReserved = context.instanceConfig.charactersReservedPerUrl
    val maxMedia = context.instanceConfig.maxMediaAttachments

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && attachments.size < maxMedia) {
            attachments.add(PendingAttachment(uri))
        }
    }

    LaunchedEffect(context.key) {
        val pending = dao.getPendingThreadParts(context.serverHost, context.accountId)
        if (pending.isNotEmpty() && pending.any { it.postedStatusId == null }) {
            activeDraftId = pending.first().draftId
            previewParts.clear()
            previewParts.addAll(pending.map { it.text })
            visibility = pending.first().visibility
            spoilerText = pending.first().spoilerText
            showPreview = true
        }
    }

    suspend fun sendOrResumeThread(partsToSend: List<String>) {
        isSending = true
        sendError = null
        sendTotal = partsToSend.size
        sendProgress = 0
        try {
            val draftId = activeDraftId ?: UUID.randomUUID().toString().also { activeDraftId = it }
            val existing = dao.getPendingThreadParts(context.serverHost, context.accountId)
                .filter { it.draftId == draftId }
                .associateBy { it.partIndex }

            // Upload media for part 1 if not yet uploaded
            val uploadedMediaIds = mutableListOf<String>()
            if (existing[0]?.postedStatusId == null && attachments.isNotEmpty()) {
                for ((idx, item) in attachments.withIndex()) {
                    val resolver = androidContext.contentResolver
                    val mime = resolver.getType(item.uri) ?: "image/jpeg"
                    val bytes = resolver.openInputStream(item.uri)?.use { it.readBytes() } ?: continue
                    val uploaded = backend.uploadMedia(
                        context = context,
                        bytes = bytes,
                        mimeType = mime,
                        fileName = "upload_$idx",
                        description = item.altText.takeIf { it.isNotBlank() },
                    )
                    uploadedMediaIds.add(uploaded.id)
                }
            }

            var previousId: String? = null
            for ((idx, partText) in partsToSend.withIndex()) {
                val saved = existing[idx]
                if (saved?.postedStatusId != null) {
                    previousId = saved.postedStatusId
                    sendProgress = idx + 1
                    continue
                }

                val idemKey = saved?.idempotencyKey ?: "$draftId-$idx"
                val partVis = if (idx > 0 && unlistedFollowUps && visibility == "public") "unlisted" else visibility
                val partMedia = if (idx == 0) uploadedMediaIds else emptyList()

                dao.upsertThreadPart(
                    ThreadDraftPartEntity(
                        draftId = draftId,
                        partIndex = idx,
                        serverHost = context.serverHost,
                        accountId = context.accountId,
                        text = partText,
                        idempotencyKey = idemKey,
                        visibility = partVis,
                        spoilerText = spoilerText,
                        language = languageTag,
                        mediaIdsJoined = partMedia.joinToString(","),
                        postedStatusId = null,
                    ),
                )

                val created = backend.createStatus(
                    context = context,
                    request = CreateStatusRequest(
                        status = partText,
                        idempotencyKey = idemKey,
                        inReplyToId = previousId,
                        mediaIds = partMedia,
                        sensitive = sensitive,
                        spoilerText = spoilerText.takeIf { showCw && it.isNotBlank() },
                        visibility = partVis,
                        language = languageTag,
                    ),
                )
                previousId = created.id
                dao.upsertThreadPart(
                    ThreadDraftPartEntity(
                        draftId = draftId,
                        partIndex = idx,
                        serverHost = context.serverHost,
                        accountId = context.accountId,
                        text = partText,
                        idempotencyKey = idemKey,
                        visibility = partVis,
                        spoilerText = spoilerText,
                        language = languageTag,
                        mediaIdsJoined = partMedia.joinToString(","),
                        postedStatusId = created.id,
                    ),
                )
                sendProgress = idx + 1
            }

            dao.deleteThreadDraft(draftId)
            activeDraftId = null
            onDone()
        } catch (t: Throwable) {
            sendError = t.message ?: "Send failed"
        } finally {
            isSending = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compose_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.nav_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            if (!showPreview) {
                                val split = ThreadSplitter.split(
                                    text = rawText,
                                    maxCharacters = maxChars,
                                    urlReservedChars = urlReserved,
                                    includeNumbering = includeNumbering,
                                )
                                if (split.size <= 1) {
                                    scope.launch { sendOrResumeThread(listOf(rawText.trim())) }
                                } else {
                                    previewParts.clear()
                                    previewParts.addAll(split.map { it.text })
                                    showPreview = true
                                }
                            } else {
                                scope.launch { sendOrResumeThread(previewParts.toList()) }
                            }
                        },
                        enabled = !isSending && (rawText.isNotBlank() || previewParts.isNotEmpty()),
                    ) {
                        Text(
                            if (showPreview) {
                                stringResource(R.string.compose_post_thread)
                            } else {
                                stringResource(R.string.compose_post)
                            },
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isSending && sendTotal > 0) {
                item {
                    LinearProgressIndicator(
                        progress = { sendProgress.toFloat() / sendTotal.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("$sendProgress / $sendTotal", style = MaterialTheme.typography.bodySmall)
                }
            }

            sendError?.let { err ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(err, color = MaterialTheme.colorScheme.error)
                            Button(onClick = { scope.launch { sendOrResumeThread(previewParts.toList()) } }) {
                                Text(stringResource(R.string.compose_retry))
                            }
                        }
                    }
                }
            }

            if (!showPreview) {
                item {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        label = { Text(stringResource(R.string.compose_placeholder)) },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val count = ThreadSplitter.countCharacters(rawText, urlReserved)
                    Text(
                        text = "$count / $maxChars",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (count > maxChars) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.compose_cw_toggle))
                        Switch(checked = showCw, onCheckedChange = { showCw = it })
                    }
                    if (showCw) {
                        OutlinedTextField(
                            value = spoilerText,
                            onValueChange = { spoilerText = it },
                            label = { Text(stringResource(R.string.compose_cw_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item {
                    ExposedDropdownMenuBox(
                        expanded = visibilityExpanded,
                        onExpandedChange = { visibilityExpanded = !visibilityExpanded },
                    ) {
                        OutlinedTextField(
                            value = visibility,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.compose_visibility)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = visibilityExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = visibilityExpanded,
                            onDismissRequest = { visibilityExpanded = false },
                        ) {
                            listOf("public", "unlisted", "private", "direct").forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        visibility = option
                                        visibilityExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.compose_numbering))
                        Switch(checked = includeNumbering, onCheckedChange = { includeNumbering = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.compose_unlisted_followups))
                        Switch(checked = unlistedFollowUps, onCheckedChange = { unlistedFollowUps = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.compose_sensitive))
                        Switch(checked = sensitive, onCheckedChange = { sensitive = it })
                    }
                }

                item {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                            )
                        },
                        enabled = attachments.size < maxMedia,
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text(stringResource(R.string.compose_add_media))
                    }
                }

                itemsIndexed(attachments) { idx, item ->
                    OutlinedTextField(
                        value = item.altText,
                        onValueChange = { updated -> attachments[idx] = item.copy(altText = updated) },
                        label = { Text(stringResource(R.string.compose_alt_text, idx + 1)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                item {
                    Text(stringResource(R.string.compose_preview_title), style = MaterialTheme.typography.titleMedium)
                }
                itemsIndexed(previewParts) { idx, part ->
                    OutlinedTextField(
                        value = part,
                        onValueChange = { previewParts[idx] = it },
                        label = {
                            val len = ThreadSplitter.countCharacters(part, urlReserved)
                            Text("Part ${idx + 1}/${previewParts.size} · $len/$maxChars")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
