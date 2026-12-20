package com.newsapp.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.URL
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RssParser(
    private val okHttpClient: OkHttpClient
) {

    companion object {
        const val DEFAULT_MAX_ITEMS = 30
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024 // 4 MB safety limit

        private val IMG_SRC_REGEX =
            """<img[^>]+(?:data-src|src)\s*=\s*["']([^"']+)["']""".toRegex(RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = """<[^>]+>""".toRegex()
        private val WHITESPACE_REGEX = """\s+""".toRegex()
        private val XML_ENCODING_REGEX =
            """<\?xml[^>]*encoding\s*=\s*["']([^"']+)["']""".toRegex(RegexOption.IGNORE_CASE)
        private val NUMERIC_ENTITY_REGEX = """&#(x?[0-9a-fA-F]+);""".toRegex()
        private val BARE_AMPERSAND_REGEX =
            """&(?!(?:amp|lt|gt|quot|apos|#\d+|#x[0-9a-fA-F]+);)""".toRegex()
        private val CDATA_REGEX = """<!\[CDATA\[.*?\]\]>""".toRegex(RegexOption.DOT_MATCHES_ALL)
        private val ISO_FRACTION_REGEX = """\.(\d{3})\d+""".toRegex()
        private val ISO_COLON_TZ_REGEX = """([+-]\d{2}):(\d{2})$""".toRegex()
        private val IMAGE_EXT_REGEX =
            """\.(?:jpe?g|png|webp|gif|avif)(?:\?.*)?$""".toRegex(RegexOption.IGNORE_CASE)

        private val NAMED_HTML_ENTITIES = mapOf(
            "nbsp" to " ",
            "mdash" to "\u2014",
            "ndash" to "\u2013",
            "rsquo" to "\u2019",
            "lsquo" to "\u2018",
            "rdquo" to "\u201D",
            "ldquo" to "\u201C",
            "hellip" to "\u2026",
            "copy" to "\u00A9",
            "reg" to "\u00AE",
            "trade" to "\u2122",
            "euro" to "\u20AC",
            "pound" to "\u00A3",
            "yen" to "\u00A5",
            "cent" to "\u00A2",
            "times" to "\u00D7",
            "divide" to "\u00F7",
            "plusmn" to "\u00B1",
            "deg" to "\u00B0",
            "middot" to "\u00B7",
            "bull" to "\u2022",
            "laquo" to "\u00AB",
            "raquo" to "\u00BB",
            "prime" to "\u2032",
            "Prime" to "\u2033",
            "ensp" to " ",
            "emsp" to " ",
            "thinsp" to " ",
            "shy" to "",
            "apos" to "'",
            "quot" to "\"",
            "lt" to "<",
            "gt" to ">",
            "amp" to "&"
        )

        private val DATE_FORMATS = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, d MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm zzz",
            "EEE, dd MMM yyyy HH:mm Z",
            "dd MMM yyyy HH:mm:ss zzz",
            "d MMM yyyy HH:mm:ss zzz",
            "dd MMM yyyy HH:mm:ss Z",
            "d MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mmZ",
            "yyyy-MM-dd HH:mm:ss Z",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )

        private fun safeLogError(message: String, throwable: Throwable? = null) {
            try {
                if (throwable != null) {
                    Log.e("RssParser", message, throwable)
                } else {
                    Log.e("RssParser", message)
                }
            } catch (_: RuntimeException) {
                // Ignore when running in plain JVM unit tests
            }
        }
    }

    suspend fun fetchFeed(
        urlString: String,
        sourceName: String,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): List<NewsItem> = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder()
                .url(urlString)
                .get()
                .build()
        } catch (e: Exception) {
            safeLogError("Invalid feed URL: $urlString", e)
            return@withContext emptyList()
        }

        val response = try {
            executeCancellable(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Network error fetching feed: $urlString", e)
            return@withContext emptyList()
        }

        response.use { res ->
            if (!res.isSuccessful) {
                safeLogError("HTTP ${res.code} fetching feed: $urlString")
                return@withContext emptyList()
            }
            val body = res.body ?: return@withContext emptyList()
            val contentLength = body.contentLength()
            if (contentLength > MAX_RESPONSE_BYTES) {
                safeLogError("Feed too large ($contentLength bytes): $urlString")
                return@withContext emptyList()
            }
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val bytes = try {
                body.bytes()
            } catch (e: Exception) {
                safeLogError("Failed reading body for feed: $urlString", e)
                return@withContext emptyList()
            }
            if (bytes.isEmpty()) return@withContext emptyList()

            val finalUrl = try {
                URL(res.request.url.toString())
            } catch (_: Exception) {
                try { URL(urlString) } catch (_: Exception) { null }
            }
            val xml = decodeXmlBytes(bytes, charset)
            parseXmlString(xml, sourceName, finalUrl, maxItems)
        }
    }

    private suspend fun executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { continuation ->
            val call = okHttpClient.newCall(request)
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isCancelled) {
                        response.close()
                    } else {
                        continuation.resume(response)
                    }
                }
            })
        }

    suspend fun parseFeed(
        inputStream: InputStream,
        sourceName: String,
        url: URL?,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): List<NewsItem> = withContext(Dispatchers.IO) {
        try {
            val bytes = inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) return@withContext emptyList()
            val xml = decodeXmlBytes(bytes, Charsets.UTF_8)
            parseXmlString(xml, sourceName, url, maxItems)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Error reading feed stream for $sourceName", e)
            emptyList()
        }
    }

    internal fun parseXmlString(
        rawXml: String,
        sourceName: String,
        baseUrl: URL?,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): List<NewsItem> {
        val newsItems = mutableListOf<NewsItem>()
        try {
            val sanitizedXml = sanitizeXml(rawXml)
            val feedDomain = baseUrl?.host?.removePrefix("www.") ?: "google.com"
            val defaultLogoUrl = faviconUrlFor(feedDomain)
            val isGoogleNewsFeed = feedDomain.contains("news.google.com", ignoreCase = true)

            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(StringReader(sanitizedXml))

            var eventType = parser.eventType
            var insideItem = false
            var itemDepth = 0

            var currentTitle: String? = null
            var currentLink: String? = null
            var currentGuidLink: String? = null
            var currentPubDate: String? = null
            var currentImageUrl: String? = null
            var currentDescription: String? = null
            var currentContentEncoded: String? = null
            var currentSourceName: String? = null
            var currentSourceUrl: String? = null

            while (eventType != XmlPullParser.END_DOCUMENT) {
                val localName = parser.name?.lowercase(Locale.ENGLISH) ?: ""
                val prefix = parser.prefix?.lowercase(Locale.ENGLISH) ?: ""

                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (!insideItem && (localName == "item" || localName == "entry")) {
                            insideItem = true
                            itemDepth = 1
                            currentTitle = null
                            currentLink = null
                            currentGuidLink = null
                            currentPubDate = null
                            currentImageUrl = null
                            currentDescription = null
                            currentContentEncoded = null
                            currentSourceName = null
                            currentSourceUrl = null
                        } else if (insideItem) {
                            itemDepth++
                            val isDirectChild = itemDepth == 2
                            if (isDirectChild) {
                                when {
                                    localName == "title" && currentTitle == null -> {
                                        currentTitle = safeNextText(parser)
                                        itemDepth--
                                    }
                                    localName == "link" -> {
                                        // Read attributes BEFORE advancing past START_TAG (fixes Atom feeds!)
                                        val href = parser.getAttributeValue(null, "href")?.trim()
                                        val rel = parser.getAttributeValue(null, "rel")?.trim()?.lowercase(Locale.ENGLISH)
                                        val type = parser.getAttributeValue(null, "type")?.trim()?.lowercase(Locale.ENGLISH)

                                        if (!href.isNullOrBlank()) {
                                            when {
                                                rel == "enclosure" && type?.startsWith("image") == true -> {
                                                    if (currentImageUrl == null) currentImageUrl = normalizeImageUrl(href)
                                                }
                                                rel.isNullOrEmpty() || rel == "alternate" -> {
                                                    if (currentLink == null) currentLink = href
                                                }
                                            }
                                        } else {
                                            val linkText = safeNextText(parser).trim()
                                            itemDepth--
                                            if (linkText.isNotBlank() && currentLink == null) {
                                                currentLink = linkText
                                            }
                                        }
                                    }
                                    localName == "guid" -> {
                                        val isPermaLink = parser.getAttributeValue(null, "isPermaLink")
                                        val guidText = safeNextText(parser).trim()
                                        itemDepth--
                                        if (isPermaLink != "false" &&
                                            (guidText.startsWith("http://") || guidText.startsWith("https://"))
                                        ) {
                                            currentGuidLink = guidText
                                        }
                                    }
                                    localName == "pubdate" || localName == "published" ||
                                        localName == "updated" || localName == "date" -> {
                                        val dateText = safeNextText(parser).trim()
                                        itemDepth--
                                        if (dateText.isNotBlank() &&
                                            (currentPubDate == null || localName == "pubdate" || localName == "published")
                                        ) {
                                            currentPubDate = dateText
                                        }
                                    }
                                    localName == "description" || localName == "summary" -> {
                                        val desc = safeNextText(parser)
                                        itemDepth--
                                        if (currentDescription.isNullOrBlank()) {
                                            currentDescription = desc
                                        }
                                    }
                                    localName == "encoded" || (localName == "content" && prefix != "media" && parser.getAttributeValue(null, "url") == null) -> {
                                        val encoded = safeNextText(parser)
                                        itemDepth--
                                        if (currentContentEncoded.isNullOrBlank()) {
                                            currentContentEncoded = encoded
                                        }
                                    }
                                    localName == "source" -> {
                                        val urlAttr = parser.getAttributeValue(null, "url")?.trim()
                                        val text = safeNextText(parser).trim()
                                        itemDepth--
                                        if (text.isNotBlank()) currentSourceName = text
                                        if (!urlAttr.isNullOrBlank()) currentSourceUrl = urlAttr
                                    }
                                    localName == "enclosure" -> {
                                        val urlAttr = parser.getAttributeValue(null, "url")?.trim()
                                        val type = parser.getAttributeValue(null, "type")?.trim()?.lowercase(Locale.ENGLISH)
                                        if (!urlAttr.isNullOrBlank() &&
                                            (type?.startsWith("image") == true || (type.isNullOrBlank() && looksLikeImageUrl(urlAttr)))
                                        ) {
                                            currentImageUrl = normalizeImageUrl(urlAttr)
                                        }
                                    }
                                    localName == "image" -> {
                                        val href = parser.getAttributeValue(null, "href")?.trim()
                                        if (!href.isNullOrBlank() && currentImageUrl == null) {
                                            currentImageUrl = normalizeImageUrl(href)
                                        }
                                    }
                                    else -> {
                                        val mediaCandidate = extractMediaAttributeImage(parser, localName)
                                        if (mediaCandidate != null && currentImageUrl == null) {
                                            currentImageUrl = mediaCandidate
                                        }
                                    }
                                }
                            } else {
                                // Also check nested <media:group><media:content> or <media:thumbnail>
                                val mediaCandidate = extractMediaAttributeImage(parser, localName)
                                if (mediaCandidate != null && currentImageUrl == null) {
                                    currentImageUrl = mediaCandidate
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (insideItem) {
                            itemDepth--
                            if (itemDepth <= 0 && (localName == "item" || localName == "entry")) {
                                val resolvedLink = (currentLink ?: currentGuidLink)?.trim()
                                val rawTitle = currentTitle?.let { cleanHeadline(it) }

                                if (!rawTitle.isNullOrBlank() && !resolvedLink.isNullOrBlank() &&
                                    (resolvedLink.startsWith("http://") || resolvedLink.startsWith("https://"))
                                ) {
                                    val (publishedAt, formattedDate) = parseDate(currentPubDate)

                                    val finalImageUrl = currentImageUrl
                                        ?: currentContentEncoded?.let { extractImageUrlFromHtml(it) }
                                        ?: currentDescription?.let { extractImageUrlFromHtml(it) }

                                    val publisherName: String
                                    val publisherLogoUrl: String
                                    val displayTitle: String

                                    val googleSourceName = currentSourceName
                                    if (isGoogleNewsFeed && !googleSourceName.isNullOrBlank()) {
                                        val decodedPublisher = decodeHtmlEntities(googleSourceName).trim()
                                        publisherName = decodedPublisher.ifBlank { sourceName }
                                        val publisherDomain = currentSourceUrl?.let { extractHost(it) }
                                        publisherLogoUrl = if (!publisherDomain.isNullOrBlank()) {
                                            faviconUrlFor(publisherDomain)
                                        } else {
                                            defaultLogoUrl
                                        }
                                        displayTitle = stripTrailingSource(rawTitle, publisherName)
                                    } else {
                                        publisherName = sourceName
                                        publisherLogoUrl = defaultLogoUrl
                                        displayTitle = rawTitle
                                    }

                                    val articleSourceInfo = SourceInfo(
                                        name = publisherName,
                                        logoUrl = publisherLogoUrl,
                                        articleUrl = resolvedLink
                                    )

                                    newsItems.add(
                                        NewsItem(
                                            title = displayTitle,
                                            link = resolvedLink,
                                            sources = listOf(articleSourceInfo),
                                            imageUrl = finalImageUrl,
                                            pubDate = formattedDate,
                                            publishedAt = publishedAt
                                        )
                                    )
                                }
                                insideItem = false
                                itemDepth = 0
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            safeLogError("Error parsing feed for $sourceName", e)
        }

        return if (newsItems.size > maxItems) {
            newsItems.sortedByDescending { it.publishedAt }.take(maxItems)
        } else {
            newsItems
        }
    }

    private fun extractMediaAttributeImage(parser: XmlPullParser, localName: String): String? {
        if (localName != "content" && localName != "thumbnail") return null
        val urlAttr = parser.getAttributeValue(null, "url")?.trim() ?: return null
        if (urlAttr.isBlank()) return null

        val medium = parser.getAttributeValue(null, "medium")?.trim()?.lowercase(Locale.ENGLISH)
        val type = parser.getAttributeValue(null, "type")?.trim()?.lowercase(Locale.ENGLISH)

        if (medium == "video" || medium == "audio") return null
        if (type != null && (type.startsWith("video") || type.startsWith("audio"))) return null

        val isImage = localName == "thumbnail" ||
            medium == "image" ||
            type?.startsWith("image") == true ||
            looksLikeImageUrl(urlAttr)

        return if (isImage) normalizeImageUrl(urlAttr) else null
    }

    private fun safeNextText(parser: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(parser.text ?: "")
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString()
    }

    private fun decodeXmlBytes(bytes: ByteArray, fallbackCharset: Charset): String {
        // Peek first 200 bytes for XML encoding declaration
        val header = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val declared = XML_ENCODING_REGEX.find(header)?.groupValues?.getOrNull(1)
        val charset = if (!declared.isNullOrBlank()) {
            try {
                Charset.forName(declared)
            } catch (_: Exception) {
                fallbackCharset
            }
        } else {
            fallbackCharset
        }
        return String(bytes, charset)
    }

    internal fun sanitizeXml(raw: String): String {
        // Strip BOM and leading whitespace/garbage before XML start
        var text = raw.removePrefix("\uFEFF")
        val firstLt = text.indexOf('<')
        if (firstLt > 0) {
            text = text.substring(firstLt)
        }

        // Remove illegal XML 1.0 control characters
        val cleaned = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            ) {
                cleaned.append(ch)
            }
        }
        val controlClean = cleaned.toString()

        // Escape bare '&' and convert HTML named entities OUTSIDE of CDATA blocks
        val result = StringBuilder(controlClean.length)
        var lastIndex = 0
        for (match in CDATA_REGEX.findAll(controlClean)) {
            if (match.range.first > lastIndex) {
                result.append(sanitizeEntities(controlClean.substring(lastIndex, match.range.first)))
            }
            result.append(match.value)
            lastIndex = match.range.last + 1
        }
        if (lastIndex < controlClean.length) {
            result.append(sanitizeEntities(controlClean.substring(lastIndex)))
        }
        return result.toString()
    }

    private fun sanitizeEntities(segment: String): String {
        if (!segment.contains('&')) return segment
        // First replace known HTML-only named entities (like &nbsp;, &mdash;) with plain chars/XML-safe chars
        val withNamed = """&([a-zA-Z]+);""".toRegex().replace(segment) { m ->
            val name = m.groupValues[1]
            when (name) {
                "amp", "lt", "gt", "quot", "apos" -> m.value
                else -> NAMED_HTML_ENTITIES[name]?.let { replacement ->
                    when (replacement) {
                        "&" -> "&amp;"
                        "<" -> "&lt;"
                        ">" -> "&gt;"
                        "\"" -> "&quot;"
                        "'" -> "&apos;"
                        else -> replacement
                    }
                } ?: "&amp;$name;"
            }
        }
        return BARE_AMPERSAND_REGEX.replace(withNamed, "&amp;")
    }

    private fun cleanHeadline(raw: String): String {
        val withoutTags = raw.replace(HTML_TAG_REGEX, " ")
        val decoded = decodeHtmlEntities(withoutTags)
        return decoded.replace(WHITESPACE_REGEX, " ").trim()
    }

    internal fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var out = input
        // Handle double-encoded entities in up to 2 passes
        repeat(2) {
            val prev = out
            out = NUMERIC_ENTITY_REGEX.replace(out) { m ->
                val raw = m.groupValues[1]
                val codePoint = try {
                    if (raw.startsWith("x", ignoreCase = true)) {
                        raw.substring(1).toInt(16)
                    } else {
                        raw.toInt(10)
                    }
                } catch (_: Exception) {
                    return@replace m.value
                }
                if (codePoint in 0x1..0x10FFFF) {
                    String(Character.toChars(codePoint))
                } else {
                    m.value
                }
            }
            out = """&([a-zA-Z]+);""".toRegex().replace(out) { m ->
                NAMED_HTML_ENTITIES[m.groupValues[1]] ?: m.value
            }
            if (out == prev) return out
        }
        return out
    }

    private fun stripTrailingSource(title: String, publisherName: String): String {
        val suffix = " - $publisherName"
        return if (title.endsWith(suffix, ignoreCase = true) && title.length > suffix.length + 10) {
            title.dropLast(suffix.length).trim()
        } else {
            val lastDash = title.lastIndexOf(" - ")
            if (lastDash > 18) {
                val tail = title.substring(lastDash + 3).trim()
                if (tail.equals(publisherName, ignoreCase = true)) {
                    return title.substring(0, lastDash).trim()
                }
            }
            title
        }
    }

    private fun extractImageUrlFromHtml(html: String): String? {
        return try {
            val decoded = if (html.contains("&lt;")) decodeHtmlEntities(html) else html
            val match = IMG_SRC_REGEX.findAll(decoded).firstOrNull { m ->
                val url = m.groupValues[1].trim()
                url.isNotBlank() &&
                    !url.contains("feedburner.com", ignoreCase = true) &&
                    !url.contains("1x1", ignoreCase = true) &&
                    !url.contains("pixel", ignoreCase = true) &&
                    !url.contains("tracking", ignoreCase = true) &&
                    !url.endsWith(".svg", ignoreCase = true) &&
                    !url.startsWith("data:", ignoreCase = true)
            }
            match?.groupValues?.get(1)?.let { normalizeImageUrl(decodeHtmlEntities(it)) }
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeImageUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> null
        }
    }

    private fun looksLikeImageUrl(url: String): Boolean {
        return IMAGE_EXT_REGEX.containsMatchIn(url)
    }

    private fun extractHost(urlString: String): String? {
        return try {
            URL(urlString).host?.removePrefix("www.")
        } catch (_: Exception) {
            null
        }
    }

    private fun faviconUrlFor(domain: String): String {
        return "https://www.google.com/s2/favicons?domain=$domain&sz=128"
    }

    internal fun parseDate(dateString: String?): Pair<Long, String> {
        if (dateString.isNullOrBlank()) return 0L to "Recent"

        val normalized = dateString.trim()
            .replace(ISO_FRACTION_REGEX, ".$1")
            .replace(ISO_COLON_TZ_REGEX, "$1$2")
            .replace("UTC", "GMT")

        var parsedDate: Date? = null
        for (format in DATE_FORMATS) {
            try {
                val sdf = SimpleDateFormat(format, Locale.ENGLISH).apply {
                    isLenient = false
                    if (format.endsWith("'Z'") || format == "yyyy-MM-dd HH:mm:ss" || format == "yyyy-MM-dd") {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                }
                parsedDate = sdf.parse(normalized)
                if (parsedDate != null) break
            } catch (_: Exception) {
                // Try next format
            }
        }

        if (parsedDate == null) {
            return 0L to dateString.trim()
        }

        val now = System.currentTimeMillis()
        val epoch = minOf(parsedDate.time, now + 60 * 60 * 1000L) // Clamp bogus far-future timestamps
        val localSdf = SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }
        return epoch to localSdf.format(Date(epoch))
    }
}
