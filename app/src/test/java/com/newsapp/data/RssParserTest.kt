package com.newsapp.data

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RssParserTest {

    private val parser = RssParser(OkHttpClient())

    @Test
    fun `sanitizeXml escapes bare ampersands and HTML entities while preserving CDATA`() {
        val raw = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss><channel>
              <title>Health & Medical News &mdash; Daily&nbsp;Update</title>
              <description><![CDATA[Keep A & B &nbsp; untouched]]></description>
            </channel></rss>
        """.trimIndent()

        val sanitized = parser.sanitizeXml(raw)
        assertTrue(sanitized.contains("Health &amp; Medical News \u2014 Daily Update"))
        assertTrue(sanitized.contains("<![CDATA[Keep A & B &nbsp; untouched]]>"))
    }

    @Test
    fun `decodeHtmlEntities decodes named numeric and double-encoded entities`() {
        val input = "Doctors&rsquo; Report: New &amp;#8220;Breakthrough&amp;#8221; &amp; Study"
        val decoded = parser.decodeHtmlEntities(input)
        assertEquals("Doctors\u2019 Report: New \u201CBreakthrough\u201D & Study", decoded)
    }

    @Test
    fun `parseDate handles ISO 8601 colon offset and RFC 822 in chronological order`() {
        val (olderTs, _) = parser.parseDate("Fri, 18 Dec 2026 09:00:00 GMT")
        val (middleTs, _) = parser.parseDate("2026-12-19T14:30:00.123456+05:30")
        val (newerTs, _) = parser.parseDate("2026-12-20T10:00:00Z")

        assertTrue("Expected olderTs > 0", olderTs > 0L)
        assertTrue("Expected middleTs > olderTs", middleTs > olderTs)
        assertTrue("Expected newerTs > middleTs", newerTs > middleTs)
    }

    @Test
    fun `parseDate returns zero epoch for unknown or blank date`() {
        val (blankTs, blankLabel) = parser.parseDate("   ")
        assertEquals(0L, blankTs)
        assertEquals("Recent", blankLabel)

        val (badTs, _) = parser.parseDate("not a real date")
        assertEquals(0L, badTs)
    }

    @Test
    fun `all catalog feed urls use https and are non-blank`() {
        for ((region, categories) in NewsFeedCatalog.feeds) {
            if (region == NewsFeedCatalog.LOCAL) continue
            assertTrue("Region $region should have categories", categories.isNotEmpty())
            assertTrue("Region $region should include Health & Medical", categories.containsKey("Health & Medical"))
            assertTrue("Region $region should include Sports", categories.containsKey("Sports"))

            for ((category, sources) in categories) {
                assertTrue("$region / $category should not be empty", sources.isNotEmpty())
                for (source in sources) {
                    assertTrue(
                        "$region / $category source '${source.name}' must use HTTPS: ${source.url}",
                        source.url.startsWith("https://")
                    )
                    assertFalse(
                        "$region / $category source url must not contain spaces: ${source.url}",
                        source.url.contains(" ")
                    )
                }
            }
        }
    }

    @Test
    fun `localNewsUrls properly encodes city names with spaces and special characters`() {
        val urls = NewsFeedCatalog.localNewsUrls("New York & NJ")
        assertTrue(urls.size >= 2)
        for (url in urls) {
            assertTrue(url.startsWith("https://news.google.com/rss/search?q="))
            assertFalse("URL must be encoded: $url", url.contains(" "))
        }
    }
}
