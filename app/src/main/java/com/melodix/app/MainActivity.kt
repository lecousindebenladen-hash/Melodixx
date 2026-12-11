package com.melodix.app

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.melodix.app.data.LibraryViewModel
import com.melodix.app.data.M3uExporter
import com.melodix.app.ui.MelodixApp
import java.io.File

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controllerState = mutableStateOf<MediaController?>(null)
    private val library: LibraryViewModel by viewModels()
    private var pendingExportContent: String? = null
    private var pendingCameraPhotoUri: Uri? = null

    private val photoPickerLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                library.analyzePhotoForTracks(uri)
            }
        }

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
            val photoUri = pendingCameraPhotoUri
            pendingCameraPhotoUri = null
            if (taken && photoUri != null) {
                library.analyzePhotoForTracks(photoUri)
            }
        }

    private val audioPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) return@registerForActivityResult
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris += clip.getItemAt(i).uri
        } ?: data.data?.let { uris += it }

        // Garde l'accès au fichier après le redémarrage de l'appli ou du téléphone.
        uris.forEach { uri ->
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        library.import(uris)
    }

    private val m3uExporterLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val content = pendingExportContent
        pendingExportContent = null
        if (result.resultCode != RESULT_OK || uri == null || content == null) return@registerForActivityResult
        val written = runCatching {
            contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } != null
        }.getOrDefault(false)
        Toast.makeText(
            this,
            if (written) "Playlist exportée au format M3U" else "Échec de l'export M3U",
            Toast.LENGTH_LONG
        ).show()
    }

    // Android 13+ : sans cette autorisation, la notification de lecture n'est pas affichée.
    // On la demande au premier import (moment où elle a du sens), puis on ouvre le sélecteur dans tous les cas.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { launchAudioPicker() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MelodixApp(
                player = controllerState.value,
                library = library,
                onPickAudio = { requestImport() },
                onTakePhoto = { launchCameraCapture() },
                onPickPhotoFromGallery = {
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onExportPlaylist = { name, tracks -> exportPlaylistM3u(name, tracks) }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                runCatching { controllerState.value = future.get() }.onFailure {
                    Toast.makeText(this, "Impossible de connecter le lecteur audio.", Toast.LENGTH_LONG).show()
                }
            }, mainExecutor)
        }
    }

    override fun onStop() {
        controllerState.value = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    private fun launchCameraCapture() {
        val photoFile = runCatching {
            val dir = File(cacheDir, "camera_photos").apply { mkdirs() }
            File.createTempFile("playlist_scan_", ".jpg", dir)
        }.getOrNull()

        if (photoFile == null) {
            Toast.makeText(this, "Impossible de préparer la capture photo.", Toast.LENGTH_LONG).show()
            return
        }

        val uri = runCatching {
            FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
        }.getOrNull()

        if (uri == null) {
            Toast.makeText(this, "Impossible d'accéder à l'appareil photo.", Toast.LENGTH_LONG).show()
            return
        }

        pendingCameraPhotoUri = uri
        runCatching {
            takePictureLauncher.launch(uri)
        }.onFailure {
            pendingCameraPhotoUri = null
            Toast.makeText(this, "Aucune application appareil photo disponible.", Toast.LENGTH_LONG).show()
        }
    }

    private fun exportPlaylistM3u(name: String, tracks: List<com.melodix.app.data.TrackEntity>) {
        pendingExportContent = M3uExporter.buildPlaylist(name, tracks)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/x-mpegurl"
            putExtra(Intent.EXTRA_TITLE, M3uExporter.suggestedFileName(name))
        }
        m3uExporterLauncher.launch(intent)
    }

    private fun requestImport() {
        val needsNotifPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifPermission) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else launchAudioPicker()
    }

    private fun launchAudioPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        audioPicker.launch(intent)
    }
}
