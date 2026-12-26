package com.kenjigames.ividsmusic.data.remote

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for [LrclibAndWikipediaMetadataRepository] covering LRC parsing, caching, and music-filtered summaries.
 */
class LrclibAndWikipediaMetadataRepositoryTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Verifies `[mm:ss.xx]` LRC lines parse into millisecond-sorted lyric entries. */
    @Test
    fun parseLrcLinesParsesSortedTimestamps() {
        val parsed = LrclibAndWikipediaMetadataRepository.parseLrcLines(
            """
            [00:12.50] Second line
            [00:03.2] First line
            [invalid] Ignored
            [01:05.125] Third line
            """.trimIndent()
        )
        assertEquals(3, parsed.size)
        assertEquals(3_200L to "First line", parsed[0].timeMs to parsed[0].text)
        assertEquals(12_500L to "Second line", parsed[1].timeMs to parsed[1].text)
        assertEquals(65_125L to "Third line", parsed[2].timeMs to parsed[2].text)
    }

    /** Verifies LRCLIB lyrics fetching caches hits and avoids duplicate HTTP calls. */
    @Test
    fun getLyricsFetchesFromLrclibAndCachesResult() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            respond(
                content = """
                    {
                      "id": 1,
                      "trackName": "Another Love",
                      "artistName": "Tom Odell",
                      "instrumental": false,
                      "plainLyrics": "I wanna take you somewhere",
                      "syncedLyrics": "[00:05.00] I wanna take you somewhere"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            )
        }
        val repo = LrclibAndWikipediaMetadataRepository(HttpClient(engine), json)
        val track = Track(id = "t1", title = "Another Love", artist = "Tom Odell", durationSeconds = 244)

        val first = repo.getLyrics(track) as AppResult.Success
        val second = repo.getLyrics(track) as AppResult.Success

        assertNotNull(first.data)
        assertEquals("I wanna take you somewhere", first.data?.plainText)
        assertEquals(1, first.data?.syncedLines?.size)
        assertEquals(first.data, second.data)
        assertEquals(1, calls)
    }

    @Test
    fun failedLyricsSearchCanBeRetriedAndEmptyResultsAreDistinct() = runTest {
        var searchCount = 0
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/get") -> respond("", HttpStatusCode.NotFound)
                ++searchCount == 1 -> respond("", HttpStatusCode.ServiceUnavailable)
                else -> respond("[]", HttpStatusCode.OK)
            }
        }
        val repo = LrclibAndWikipediaMetadataRepository(HttpClient(engine), json)
        val track = Track(id = "retry", title = "Example", artist = "Artist", durationSeconds = 120)

        assertTrue(repo.getLyrics(track) is AppResult.Failure)
        assertNull((repo.getLyrics(track) as AppResult.Success).data)
        assertEquals(2, searchCount)
    }

    /** Confirms Wikipedia summaries reject non-music homonyms and accept verified artist bios. */
    @Test
    fun getDescriptionFiltersOutNonMusicArticles() = runTest {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.contains("Apple") -> respond(
                    content = """{"type":"standard","description":"Edible fruit","extract":"An apple is a round fruit produced by an apple tree."}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
                else -> respond(
                    content = """{"type":"standard","description":"English singer-songwriter","extract":"Tom Odell is an English singer-songwriter known for his debut album Long Way Down."}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
            }
        }
        val repo = LrclibAndWikipediaMetadataRepository(HttpClient(engine), json)

        val rejected = repo.getDescription("Apple", entityType = MetadataEntityType.ARTIST, languageCode = "en") as AppResult.Success
        val accepted = repo.getDescription("Tom Odell", entityType = MetadataEntityType.ARTIST, languageCode = "en") as AppResult.Success

        assertNull(rejected.data)
        assertTrue(accepted.data?.contains("singer-songwriter") == true)
    }
}
