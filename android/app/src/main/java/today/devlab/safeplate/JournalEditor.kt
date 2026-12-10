package today.devlab.safeplate

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun JournalEditor(
    model: PlateModel, store: JournalStore, dish: String, entryId: String,
    onCancel: () -> Unit, onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by rememberSaveable { mutableStateOf("") }
    var photoId by rememberSaveable { mutableStateOf<String?>(null) }
    var incomingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var incomingId by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val busy = saving || incomingUri != null
    fun importPhoto(uri: Uri) {
        error = ""
        incomingId = UUID.randomUUID().toString()
        incomingUri = uri.toString()
    }
    LaunchedEffect(incomingUri, incomingId) {
        val uri = incomingUri ?: return@LaunchedEffect
        try {
            withContext(Dispatchers.IO) { store.preparePhoto(incomingId, Uri.parse(uri)) }
            photoId?.takeIf { it != incomingId }?.let { store.draft(it).delete() }
            photoId = incomingId
            store.capture(entryId).delete()
            incomingUri = null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "error"
            incomingUri = null
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { importPhoto(it) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) importPhoto(store.captureUri(entryId)) else store.capture(entryId).delete()
    }
    fun takePhoto() {
        try {
            camera.launch(store.captureUri(entryId))
        } catch (_: Exception) {
            error = "error"
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) takePhoto() else error = "permission"
    }
    fun cleanUp() {
        photoId?.let { store.draft(it).delete() }
        store.capture(entryId).delete()
    }
    fun cancel() {
        if (busy) return
        cleanUp()
        onCancel()
    }
    Dialog(onDismissRequest = ::cancel, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), color = White) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Copy(model.journalText("add"), 20, Dark, true, true)
                val file = photoId?.let { store.draft(it) }
                if (file != null) key(file) { JournalPhoto(file, model.journalText("error")) }
                OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    error = ""
                    if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                        takePhoto()
                    else permission.launch(Manifest.permission.CAMERA)
                }) { Copy(model.journalText("camera"), 14, Brand, true) }
                OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    error = ""
                    try {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } catch (_: Exception) {
                        error = "error"
                    }
                }) { Copy(model.journalText("gallery"), 14, Brand, true) }
                OutlinedTextField(note, { note = it.take(500) }, label = { Text(model.journalText("note")) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, enabled = !saving)
                if (error.isNotEmpty()) Note(model.journalText(error))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Action(model.journalText("save"), file != null && !busy) {
                    if (file == null || saving) return@Action
                    saving = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.save(dish, entryId, file, note) }
                            cleanUp()
                            onSaved()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = "saveError"
                        } finally {
                            saving = false
                        }
                    }
                }
                TextButton(enabled = !busy, onClick = ::cancel) { Copy(model.journalText("cancel"), 13, Muted) }
            }
        }
    }
}
