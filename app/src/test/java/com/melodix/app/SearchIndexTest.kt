package com.melodix.app

import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.SearchIndex
import com.melodix.app.data.TrackEntity
import com.melodix.app.data.UNKNOWN_ALBUM
import com.melodix.app.data.UNKNOWN_ARTIST
import com.melodix.app.data.normalizeForSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private var nextId = 1L
    private fun track(title: String, artist: String = "Artiste X", album: String = "Album Y") =
        TrackEntity(nextId++, "content://t/$nextId", title, artist, album, 180_000, null, 0)

    private val library = listOf(
        track("Halo", "Beyoncé", "I Am... Sasha Fierce"),
        track("Crazy in Love", "Beyoncé", "Dangerously in Love"),
        track("Love Story", "Taylor Swift", "Fearless"),
        track("Sans nom", UNKNOWN_ARTIST, UNKNOWN_ALBUM),
        track("Élégie", "Sœur Marie", "Café")
    )
    private val playlists = listOf(PlaylistSummary(1, "Road trip été", 0, 3, null))
    private val index = SearchIndex(library, playlists)

    @Test fun normalize_removesAccentsAndCase() {
        assertEquals("beyonce", normalizeForSearch("Beyoncé"))
        assertEquals("soeur", normalizeForSearch("SŒUR"))
    }

    @Test fun accentInsensitive() = assertEquals(2, index.search("beyonce").tracks.size)

    @Test fun matchesAcrossTitleArtistAlbum() {
        val r = index.search("love beyonce")
        assertEquals(listOf("Crazy in Love"), r.tracks.map { it.title })
    }

    @Test fun titlePrefixRanksFirst() {
        val r = index.search("love")
        assertEquals("Love Story", r.tracks.first().title)
        assertEquals(2, r.tracks.size)
    }

    @Test fun blankQueryReturnsNothing() = assertTrue(index.search("   ").isEmpty)

    @Test fun noMatch() = assertTrue(index.search("zzzzz").isEmpty)

    @Test fun albumsAndArtistsGrouped() {
        val r = index.search("beyonce")
        assertEquals(1, r.artists.size)
        assertEquals(2, r.artists.first().tracks.size)
        assertEquals(2, r.albums.size)
    }

    @Test fun unknownArtistAndAlbumNotListedAsGroups() {
        val r = index.search("inconnu")
        assertTrue(r.artists.isEmpty() && r.albums.isEmpty())
    }

    @Test fun playlistsFoundWithoutAccents() = assertEquals(1, index.search("ete").playlists.size)
}
