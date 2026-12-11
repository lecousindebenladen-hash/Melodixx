package com.melodix.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.ImportItemState
import com.melodix.app.data.ImportSessionState
import com.melodix.app.data.TrackImportStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSessionSheet(
    session: ImportSessionState,
    onMinimize: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (session.isRunning) onMinimize() else onDismiss() },
        sheetState = sheetState,
        containerColor = Panel
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            Text(
                if (session.isRunning) "Importation en cours…" else "Bilan de l'importation",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(session.targetLabel, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { if (session.total == 0) 0f else session.completedCount / session.total.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = Accent,
                trackColor = Ink
            )
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "Réussis : ${session.succeededCount + session.duplicateCount}",
                    color = Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                if (session.duplicateCount > 0) {
                    Text(
                        "(dont ${session.duplicateCount} déjà présent(s))",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }
                Text(
                    "Échecs : ${session.failedCount}",
                    color = if (session.failedCount > 0) Color(0xFFFF8A8A) else Muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (!session.playlistError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = Color(0xFF3A1E1E),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        session.playlistError,
                        color = Color(0xFFFF9E9E),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 380.dp),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(session.items, key = { it.track.id }) { item ->
                ImportStatusRow(item)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Button(
                onClick = { if (session.isRunning) onMinimize() else onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (session.isRunning) "Réduire (continuer en arrière-plan)" else "Fermer",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ImportStatusRow(item: ImportItemState) {
    Surface(
        color = Ink,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (item.status) {
                TrackImportStatus.IMPORTED -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = item.status.label,
                    tint = Accent,
                    modifier = Modifier.size(20.dp)
                )
                TrackImportStatus.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = item.status.label,
                    tint = Color(0xFFFF8A8A),
                    modifier = Modifier.size(20.dp)
                )
                TrackImportStatus.DOWNLOADING,
                TrackImportStatus.DOWNLOAD_COMPLETED,
                TrackImportStatus.VERIFYING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Accent
                )
                TrackImportStatus.DETECTED,
                TrackImportStatus.QUEUED -> Icon(
                    Icons.Rounded.HourglassTop,
                    contentDescription = item.status.label,
                    tint = Muted,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${item.track.title} · ${item.track.artist}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusColor = when (item.status) {
                    TrackImportStatus.IMPORTED -> Accent
                    TrackImportStatus.FAILED -> Color(0xFFFF8A8A)
                    TrackImportStatus.DOWNLOADING,
                    TrackImportStatus.DOWNLOAD_COMPLETED,
                    TrackImportStatus.VERIFYING -> Color.White
                    else -> Muted
                }
                Text(
                    item.status.label,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!item.detail.isNullOrBlank()) {
                    Text(
                        item.detail,
                        color = if (item.status == TrackImportStatus.FAILED) Color(0xFFFFB0B0) else Muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}
