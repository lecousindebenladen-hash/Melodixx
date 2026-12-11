package com.melodix.app

import androidx.media3.common.Player
import com.melodix.app.data.DiscoveredOnlineTrack
import com.melodix.app.data.ImportItemState
import com.melodix.app.data.ImportResult
import com.melodix.app.data.ImportSessionState
import com.melodix.app.data.IntegrityReport
import com.melodix.app.data.MAX_PLAYLIST_NAME
import com.melodix.app.data.M3uExporter
import com.melodix.app.data.MetadataReader
import com.melodix.app.data.OnlinePhotoImporter
import com.melodix.app.data.PhotoTrackRecognizer
import com.melodix.app.data.PlaylistTarget
import com.melodix.app.data.TrackEntity
import com.melodix.app.data.TrackImportStatus
import com.melodix.app.data.YtDlpAndroidBridge
import com.melodix.app.data.normalizePlaylistName
import com.melodix.app.ui.formatDuration
import com.melodix.app.ui.trackCountLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PureLogicTest {
    @Test fun formatDuration_minutes() = assertEquals("1:23", formatDuration(83_000))
    @Test fun formatDuration_hours() = assertEquals("1:02:05", formatDuration(3_725_000))
    @Test fun formatDuration_zeroAndNegative() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:00", formatDuration(-5))
    }

    @Test fun importSummary_mixed() =
        assertEquals("3 morceaux ajoutés · 1 déjà présent · 2 fichiers illisibles", ImportResult(3, 1, 2).summary())
    @Test fun importSummary_single() = assertEquals("1 morceau ajouté", ImportResult(1, 0, 0).summary())
    @Test fun importSummary_empty() = assertEquals("Aucun fichier à importer", ImportResult(0, 0, 0).summary())

    @Test fun integrityReport_summaries() {
        assertEquals("Tous les fichiers locaux sont accessibles (12)", IntegrityReport(12, 0, 0).summary())
        assertEquals("2 fichiers introuvables · 1 fichier retrouvé", IntegrityReport(12, 2, 1).summary())
    }

    @Test fun playlistName_trimmed() = assertEquals("Road trip", normalizePlaylistName("  Road trip  "))
    @Test fun playlistName_blankRejected() {
        assertNull(normalizePlaylistName(""))
        assertNull(normalizePlaylistName("   "))
    }
    @Test fun playlistName_truncated() =
        assertEquals(MAX_PLAYLIST_NAME, normalizePlaylistName("a".repeat(200))!!.length)

    @Test fun trackCountLabels() {
        assertEquals("Aucun morceau", trackCountLabel(0))
        assertEquals("1 morceau", trackCountLabel(1))
        assertEquals("12 morceaux", trackCountLabel(12))
    }

    @Test fun repeatCycle() {
        assertEquals(Player.REPEAT_MODE_ALL, nextRepeatMode(Player.REPEAT_MODE_OFF))
        assertEquals(Player.REPEAT_MODE_ONE, nextRepeatMode(Player.REPEAT_MODE_ALL))
        assertEquals(Player.REPEAT_MODE_OFF, nextRepeatMode(Player.REPEAT_MODE_ONE))
    }

    @Test fun m3uExport_formatsTracksAndFileName() {
        val t = TrackEntity(1L, "content://audio/1", "Nuit d'été", "Artiste", "Album", 195_000L, null, 0L)
        val m3u = M3uExporter.buildPlaylist("Soirée / Chill", listOf(t))
        assert(m3u.startsWith("#EXTM3U\n#PLAYLIST:Soirée / Chill\n"))
        assert(m3u.contains("#EXTINF:195,Artiste - Nuit d'été\ncontent://audio/1"))
        assertEquals("Soirée___Chill.m3u", M3uExporter.suggestedFileName("Soirée / Chill"))
    }

    @Test fun photoRecognizer_parsesTrackAndArtistLines() {
        val lines = listOf(
            "1. Midnight City - M83",
            "Starboy – The Weeknd",
            "Blinding Lights",
            "The Weeknd"
        )
        val parsed = PhotoTrackRecognizer.parseQueries(lines)
        assertEquals(3, parsed.size)
        assertEquals("Midnight City", parsed[0].title)
        assertEquals("M83", parsed[0].artist)
        assertEquals("Starboy", parsed[1].title)
        assertEquals("The Weeknd", parsed[1].artist)
        assertEquals("Blinding Lights", parsed[2].title)
        assertEquals("The Weeknd", parsed[2].artist)
    }

    @Test fun ytDlpCleaner_stripsYoutubeNoiseAndTopic() {
        assertEquals(
            "Rapta",
            YtDlpAndroidBridge.cleanYoutubeTitle("Heuss L'enfoiré - Rapta (Clip Officiel)", "Heuss L'enfoiré")
        )
        assertEquals(
            "Po Po Po",
            YtDlpAndroidBridge.cleanYoutubeTitle("Gambi - Po Po Po [Official Video]", "Gambi")
        )
        assertEquals(
            "Gambi",
            YtDlpAndroidBridge.cleanArtistName("Gambi - Topic")
        )
    }

    @Test fun validateTrackDuration_rejects30sPreviewWhenFullExpected() {
        assertNotNull(MetadataReader.validateTrackDuration(30_000L, 210_000L))
        assertNotNull(MetadataReader.validateTrackDuration(2_000L, 0L))
        assertNull(MetadataReader.validateTrackDuration(208_000L, 210_000L))
        assertNull(MetadataReader.validateTrackDuration(185_000L, 0L))
    }

    @Test fun ytDlpDiagnoseError_extractsRealReason() {
        val http403 = YtDlpAndroidBridge.diagnoseError(
            "\u001B[0;31mERROR:\u001B[0m unable to download video data: HTTP Error 403: Forbidden",
            "fallback"
        )
        assertTrue(http403.contains("HTTP 403"))

        val ffmpegErr = YtDlpAndroidBridge.diagnoseError(
            "ERROR: Postprocessing: ffmpeg exited with code 1",
            "fallback"
        )
        assertTrue(ffmpegErr.contains("FFmpeg"))

        val privateErr = YtDlpAndroidBridge.diagnoseError(
            "ERROR: [youtube] xyz: Private video. Sign in if you've been granted access",
            "fallback"
        )
        assertTrue(privateErr.contains("privée"))
    }

    @Test fun importSessionState_tracksCountsAndFailures() {
        val sampleTrack = DiscoveredOnlineTrack(
            id = "yt_1",
            title = "Titre",
            artist = "Artiste",
            album = "YouTube",
            durationMs = 180_000L,
            artworkUrl = null,
            webpageUrl = "https://www.youtube.com/watch?v=1",
            sourceLabel = "YouTube",
            alreadyInstalled = false
        )
        val session = ImportSessionState(
            targetLabel = PlaylistTarget.NewPlaylist("Mix").displayLabel(),
            items = listOf(
                ImportItemState(sampleTrack, TrackImportStatus.IMPORTED, "3:00 · M4A", isDuplicate = false),
                ImportItemState(sampleTrack.copy(id = "yt_2"), TrackImportStatus.IMPORTED, "Déjà présent", isDuplicate = true),
                ImportItemState(sampleTrack.copy(id = "yt_3"), TrackImportStatus.FAILED, "Vidéo privée sur YouTube")
            ),
            isRunning = false,
            finished = true
        )
        assertEquals(1, session.succeededCount)
        assertEquals(1, session.duplicateCount)
        assertEquals(1, session.failedCount)
        assertEquals(3, session.completedCount)
        assertTrue(session.summaryMessage().contains("Vidéo privée sur YouTube"))
    }

    @Test fun localFileGuard_rejectsMissingOrTinyFile() {
        val missing = TrackEntity(1L, "file:///nonexistent/path/song.m4a", "T", "A", "Alb", 10_000L, null, 0L)
        assertFalse(missing.hasValidFileIfLocalScheme())

        val tiny = File.createTempFile("melodix_tiny_", ".m4a").apply {
            writeBytes(ByteArray(128))
            deleteOnExit()
        }
        val tinyEntity = missing.copy(uri = tiny.toURI().toString())
        assertFalse(tinyEntity.hasValidFileIfLocalScheme())

        val valid = File.createTempFile("melodix_ok_", ".m4a").apply {
            writeBytes(ByteArray(4096))
            deleteOnExit()
        }
        val validEntity = missing.copy(uri = valid.toURI().toString())
        assertTrue(validEntity.hasValidFileIfLocalScheme())
    }

    @Test fun trackKey_normalizesAccentsAndCase() {
        assertEquals(
            OnlinePhotoImporter.trackKey("Nuit d'Été", "Heuss L'enfoiré"),
            OnlinePhotoImporter.trackKey("nuit d'ete", "HEUSS L'ENFOIRE")
        )
    }
}
