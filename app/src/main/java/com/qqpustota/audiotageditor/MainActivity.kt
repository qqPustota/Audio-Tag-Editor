package com.qqpustota.audiotageditor

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import aman.taglib.TagLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { EditorScreen() }
    }
}

private val Ink = Color(0xFF090D1B)
private val Panel = Color(0xFF141B2D)
private val Panel2 = Color(0xFF1B2540)
private val Cyan = Color(0xFF35D9E8)
private val Violet = Color(0xFF9B6BFF)
private val Muted = Color(0xFF91A0BB)
private val technicalKeys = setOf("FORMAT", "BITRATE", "SAMPLERATE", "CHANNELS", "DURATION_SEC", "BITS_PER_SAMPLE", "FILESIZE", "CODEC", "LENGTH")
private val standardEditableTags = listOf(
    "TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "GENRE", "DATE", "YEAR",
    "TRACKNUMBER", "TRACKTOTAL", "DISCNUMBER", "DISCTOTAL", "COMPOSER",
    "LYRICIST", "LYRICS", "UNSYNCEDLYRICS", "CONDUCTOR", "PERFORMER", "BAND",
    "PUBLISHER", "LABEL", "COPYRIGHT", "COMMENT", "DESCRIPTION", "MOOD",
    "BPM", "ISRC", "LANGUAGE", "GROUPING", "SUBTITLE", "ORIGINALARTIST",
    "REMIXER", "ARRANGER", "PRODUCER", "ENGINEER", "MIXER", "DJMIXER",
    "MEDIA", "CATALOGNUMBER", "BARCODE", "ENCODEDBY", "WEBSITE", "URL",
    "LICENSE", "COMPILATION", "WORK", "MOVEMENT", "MOVEMENTNUMBER",
    "SHOW", "EPISODE_ID", "NETWORK", "PODCAST", "PODCASTURL"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceName by remember { mutableStateOf<String?>(null) }
    var workingFile by remember { mutableStateOf<File?>(null) }
    val tags = remember { mutableStateMapOf<String, String>() }
    var artwork by remember { mutableStateOf<ByteArray?>(null) }
    var artworkMime by remember { mutableStateOf("image/jpeg") }
    var status by remember { mutableStateOf("Выберите аудиофайл для начала") }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showTechnical by remember { mutableStateOf(false) }
    var showAddTag by remember { mutableStateOf(false) }
    var newTagName by remember { mutableStateOf("") }
    var newTagValue by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val metadataKeys = remember(tags.keys.toSet()) {
        (standardEditableTags + tags.keys.filter { it !in standardEditableTags && it !in technicalKeys }.sorted()).distinct()
    }

    val openAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            errorMessage = null
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val name = queryName(context, uri) ?: "audio_file"
                    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    require(extension in setOf("mp3", "flac", "ogg", "opus", "m4a", "wav")) { "Поддерживаются MP3, FLAC, OGG, OPUS, M4A и WAV." }
                    val file = File(context.cacheDir, "audio_tag_editor_working.$extension")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Не удалось открыть выбранный файл")
                    val metadata = TagLib.getMetadata(file.absolutePath).toMap()
                    val cover = TagLib.getArtwork(file.absolutePath)?.firstOrNull()
                    Triple(name, file, Triple(metadata, cover?.data, cover?.mimeType))
                }
                sourceName = loaded.first
                workingFile = loaded.second
                tags.clear()
                tags.putAll(loaded.third.first)
                artwork = loaded.third.second
                artworkMime = loaded.third.third ?: "image/jpeg"
                status = "Загружено · ${loaded.third.first.size} полей"
            } catch (e: Exception) {
                errorMessage = e.message ?: "Не удалось прочитать файл"
            } finally { busy = false }
        }
    }

    val openCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            artwork = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            artworkMime = context.contentResolver.getType(uri) ?: "image/jpeg"
        }
    }

    fun saveFile() {
        val file = workingFile ?: return
        val name = sourceName ?: return
        val tagsToSave = tags.toMap()
        val artworkToSave = artwork
        val artworkMimeToSave = artworkMime
        scope.launch {
            busy = true
            saving = true
            errorMessage = null
            try {
                withContext(Dispatchers.IO) {
                    val editableTags = HashMap<String, String>()
                    tagsToSave.filterKeys { it !in technicalKeys }.forEach { (key, value) -> editableTags[key] = value }
                    check(TagLib.setMetadata(file.absolutePath, editableTags)) { "Не удалось записать метаданные." }
                    artworkToSave?.let { bytes ->
                        val mime = artworkMimeToSave.ifBlank { "image/jpeg" }
                        check(TagLib.setArtwork(file.absolutePath, bytes, mime, "")) { "Не удалось сохранить обложку." }
                    }
                    val mime = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                        "mp3" -> "audio/mpeg"
                        "flac" -> "audio/flac"
                        "opus" -> "audio/opus"
                        "m4a" -> "audio/mp4"
                        "ogg" -> "audio/ogg"
                        "wav" -> "audio/wav"
                        else -> "application/octet-stream"
                    }
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val destination = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("Не удалось создать файл в Download")
                    try {
                        resolver.openOutputStream(destination, "w")?.use { output ->
                            file.inputStream().use { input -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Не удалось записать результат")
                        val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        resolver.update(destination, publish, null, null)
                        // Replace an older export with the same name only after the new copy is safely published.
                        val newId = destination.lastPathSegment?.substringAfterLast('/')?.toLongOrNull()
                        val oldIds = mutableListOf<Long>()
                        resolver.query(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            arrayOf(MediaStore.MediaColumns._ID),
                            MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                            arrayOf(name, Environment.DIRECTORY_DOWNLOADS + "/"),
                            null
                        )?.use { cursor ->
                            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                            while (cursor.moveToNext()) {
                                val existingId = cursor.getLong(idColumn)
                                if (existingId != newId) oldIds += existingId
                            }
                        }
                        oldIds.forEach { existingId ->
                            resolver.delete(
                                Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, existingId.toString()),
                                null, null
                            )
                        }
                    } catch (e: Exception) {
                        resolver.delete(destination, null, null)
                        throw e
                    }
                }
                // Return to the clean start screen so another file can be selected immediately.
                sourceName = null
                workingFile = null
                tags.clear()
                artwork = null
                artworkMime = "image/jpeg"
                showTechnical = false
                showAddTag = false
                newTagName = ""
                newTagValue = ""
                status = "Выберите аудиофайл для начала"
            } catch (e: Exception) {
                errorMessage = e.message ?: "Ошибка сохранения"
            } finally {
                busy = false
                saving = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, surfaceVariant = Panel2,
        primary = Cyan, secondary = Violet, onBackground = Color.White,
        onSurface = Color.White, onSurfaceVariant = Muted
    )) {
        Scaffold(
            containerColor = Ink,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("AUDIO TAG", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 18.sp)
                            Text("EDITOR", color = Cyan, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink)
                )
            },
            bottomBar = {
                if (workingFile != null) Surface(color = Panel, tonalElevation = 8.dp) {
                    Button(
                        onClick = { saveFile() }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).height(54.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink)
                    ) {
                        if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Ink)
                        else Icon(Icons.Default.Save, null)
                        Spacer(Modifier.width(10.dp))
                        Text("СОХРАНИТЬ В DOWNLOAD", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF172B50), Color(0xFF30204E), Color(0xFF102E3B))))
                            .padding(18.dp)
                    ) {
                        Column {
                            Text("МЕТАДАННЫЕ ТРЕКА", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(sourceName ?: "Твоя музыка — под контролем", fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(5.dp))
                            Text(status, color = Muted, fontSize = 12.sp)
                            Spacer(Modifier.height(15.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("MP3", "FLAC", "OGG", "OPUS", "M4A", "WAV").forEach { label ->
                                    Surface(color = Color.White.copy(alpha = .10f), shape = RoundedCornerShape(8.dp)) {
                                        Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                if (workingFile != null) item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(76.dp).clip(RoundedCornerShape(17.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                            val bitmap = remember(artwork) { artwork?.let(::decodeArtworkPreview) }
                            if (bitmap != null) Image(bitmap.asImageBitmap(), null, modifier = Modifier.fillMaxSize())
                            else Icon(Icons.Default.Album, null, tint = Violet, modifier = Modifier.size(38.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Обложка альбома", fontWeight = FontWeight.Bold)
                            Text("Добавь или замени изображение", color = Muted, fontSize = 12.sp)
                            Text("ИЗМЕНИТЬ ОБЛОЖКУ", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { openCover.launch("image/*") }.padding(top = 8.dp))
                        }
                    }
                }
                if (workingFile == null) {
                    item {
                        Button(
                            onClick = { openAudio.launch(arrayOf("audio/*", "application/octet-stream")) },
                            modifier = Modifier.fillMaxWidth().height(58.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Color(0xFF07111F), disabledContainerColor = Panel2, disabledContentColor = Color.White)
                        ) {
                            Icon(Icons.Default.AudioFile, null, tint = Color(0xFF07111F))
                            Spacer(Modifier.width(10.dp))
                            Text("ВЫБРАТЬ АУДИОФАЙЛ", color = Color(0xFF07111F), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                } else {
                    item { SectionTitle("МЕТАДАННЫЕ", "${tags.keys.count { it !in technicalKeys }} полей") }
                    // Show a broad set of standard editable fields even when the source file has no value yet.
                    // Keep any additional keys discovered in the file so format-specific tags remain editable.
                    items(metadataKeys, key = { it }, contentType = { "metadata-field" }) { key ->
                        TagField(key, tags[key].orEmpty()) { newValue ->
                            tags[key] = newValue
                        }
                    }
                    item {
                        OutlinedButton(onClick = { showAddTag = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                            Icon(Icons.Default.Add, null, tint = Cyan)
                            Spacer(Modifier.width(7.dp))
                            Text("ДОБАВИТЬ СВОЙ ТЕГ")
                        }
                    }
                    item {
                        TextButton(onClick = { showTechnical = !showTechnical }, modifier = Modifier.fillMaxWidth()) {
                            Icon(if (showTechnical) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Cyan)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showTechnical) "Скрыть тех. информацию" else "Техническая информация")
                        }
                    }
                    if (showTechnical) {
                        items(tags.filterKeys { it in technicalKeys }.toList(), key = { it.first }) { entry ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(entry.first, color = Muted, fontSize = 12.sp)
                                Text(entry.second, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (errorMessage != null) item {
                    Text(errorMessage!!, color = Color(0xFFFF7B86), fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF3B1D2B), RoundedCornerShape(12.dp)).padding(12.dp))
                }
            }
        }
    }

    if (saving) Dialog(onDismissRequest = {}) {
        Surface(shape = RoundedCornerShape(22.dp), color = Panel, tonalElevation = 8.dp) {
            Row(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                CircularProgressIndicator(color = Cyan, strokeWidth = 3.dp)
                Column {
                    Text("Сохраняем файл", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Пожалуйста, подождите…", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }

    if (showAddTag) AlertDialog(
        onDismissRequest = { showAddTag = false },
        title = { Text("Новый метатег") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(newTagName, { newTagName = it.uppercase(Locale.ROOT).replace(" ", "_") }, label = { Text("Имя поля (например MOOD)") }, singleLine = true)
                OutlinedTextField(newTagValue, { newTagValue = it }, label = { Text("Значение") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val key = newTagName.trim()
                if (key.isNotEmpty() && key !in technicalKeys) tags[key] = newTagValue
                newTagName = ""; newTagValue = ""; showAddTag = false
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = { showAddTag = false }) { Text("Отмена") } }
    )
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        Text(subtitle, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun TagField(key: String, value: String, onChange: (String) -> Unit) {
    val multiline = key in setOf("LYRICS", "UNSYNCEDLYRICS", "COMMENT", "DESCRIPTION")
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Panel)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            key.replace('_', ' '),
            color = Muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = .7.sp
        )
        Spacer(Modifier.height(7.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = !multiline,
            minLines = if (multiline) 4 else 1,
            maxLines = if (multiline) 12 else 1,
            textStyle = TextStyle(
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            cursorBrush = SolidColor(Cyan),
            decorationBox = { innerTextField ->
                Box(
                    Modifier.fillMaxWidth()
                        .background(Panel2, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    if (value.isEmpty()) {
                        Text("Не указано", color = Muted.copy(alpha = .6f), fontSize = 14.sp)
                    }
                    innerTextField()
                }
            }
        )
    }
}

private fun queryName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) return cursor.getString(0)
    }
    return uri.lastPathSegment?.substringAfterLast('/')
}


/** Decode cover art once per byte-array update and downsample oversized images for the small preview. */
private fun decodeArtworkPreview(bytes: ByteArray): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val maxPreviewSide = 512
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxPreviewSide ||
        bounds.outHeight / sampleSize > maxPreviewSide) {
        sampleSize *= 2
    }
    return BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize }
    )
}
