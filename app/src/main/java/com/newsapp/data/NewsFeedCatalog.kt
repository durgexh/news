package com.newsapp.data

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class FeedSource(
    val url: String,
    val name: String,
    val isFallback: Boolean = false
)

data class RegionLocale(
    val hl: String,
    val gl: String,
    val ceid: String
)

object NewsFeedCatalog {

    const val GLOBAL = "Global \uD83C\uDF10"
    const val US = "United States \uD83C\uDDFA\uD83C\uDDF8"
    const val UK = "United Kingdom \uD83C\uDDEC\uD83C\uDDE7"
    const val INDIA = "India \uD83C\uDDEE\uD83C\uDDF3"
    const val CANADA = "Canada \uD83C\uDDE8\uD83C\uDDE6"
    const val AUSTRALIA = "Australia \uD83C\uDDE6\uD83C\uDDFA"
    const val LOCAL = "Local \uD83D\uDCCD"

    private val regionLocales = mapOf(
        GLOBAL to RegionLocale("en-US", "US", "US:en"),
        US to RegionLocale("en-US", "US", "US:en"),
        UK to RegionLocale("en-GB", "GB", "GB:en"),
        INDIA to RegionLocale("en-IN", "IN", "IN:en"),
        CANADA to RegionLocale("en-CA", "CA", "CA:en"),
        AUSTRALIA to RegionLocale("en-AU", "AU", "AU:en")
    )

    private fun googleTopic(topic: String, locale: RegionLocale, label: String = "Google News"): FeedSource {
        return FeedSource(
            url = "https://news.google.com/rss/headlines/section/topic/$topic?hl=${locale.hl}&gl=${locale.gl}&ceid=${locale.ceid}",
            name = label,
            isFallback = true
        )
    }

    private fun googleTop(locale: RegionLocale, label: String = "Google News"): FeedSource {
        return FeedSource(
            url = "https://news.google.com/rss?hl=${locale.hl}&gl=${locale.gl}&ceid=${locale.ceid}",
            name = label,
            isFallback = true
        )
    }

    fun googleSearch(query: String, country: String = GLOBAL, label: String = "Google News"): FeedSource {
        val locale = regionLocales[country] ?: regionLocales.getValue(GLOBAL)
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return FeedSource(
            url = "https://news.google.com/rss/search?q=$encoded&hl=${locale.hl}&gl=${locale.gl}&ceid=${locale.ceid}",
            name = label,
            isFallback = true
        )
    }

    fun localNewsUrls(city: String): List<String> {
        val cleanCity = city.trim()
        val encodedWithNews = URLEncoder.encode("$cleanCity news", StandardCharsets.UTF_8.name())
        val encodedPlain = URLEncoder.encode(cleanCity, StandardCharsets.UTF_8.name())
        return listOf(
            "https://news.google.com/rss/search?q=$encodedWithNews&hl=en&gl=US&ceid=US:en",
            "https://news.google.com/rss/search?q=$encodedPlain&hl=en&gl=US&ceid=US:en"
        )
    }

    private fun direct(url: String, name: String) = FeedSource(url, name, isFallback = false)

    // --- Shared reliable direct feeds by topic ---

    private val globalAllNewsDirect = listOf(
        direct("https://feeds.bbci.co.uk/news/world/rss.xml", "BBC"),
        direct("https://www.theguardian.com/world/rss", "The Guardian"),
        direct("https://www.aljazeera.com/xml/rss/all.xml", "Al Jazeera"),
        direct("https://rss.nytimes.com/services/xml/rss/nyt/World.xml", "New York Times"),
        direct("https://feeds.npr.org/1004/rss.xml", "NPR"),
        direct("https://feeds.skynews.com/feeds/rss/world.xml", "Sky News"),
        direct("https://www.france24.com/en/rss", "France 24"),
        direct("https://rss.dw.com/rdf/rss-en-all", "DW"),
        direct("https://www.cbsnews.com/latest/rss/world", "CBS News"),
        direct("https://abcnews.go.com/abcnews/internationalheadlines", "ABC News"),
        direct("https://moxie.foxnews.com/google-publisher/world.xml", "Fox News"),
        direct("https://www.independent.co.uk/news/world/rss", "The Independent"),
        direct("https://www.cbc.ca/webfeed/rss/rss-world", "CBC"),
        direct("https://globalnews.ca/world/feed/", "Global News CA"),
        direct("https://www.scmp.com/rss/91/feed", "SCMP"),
        direct("https://timesofindia.indiatimes.com/rssfeedstopstories.cms", "Times of India"),
        direct("https://www.thehindu.com/news/international/feeder/default.rss", "The Hindu"),
        direct("https://www.latimes.com/world/rss2.0.xml", "LA Times"),
        direct("https://nypost.com/world/feed/", "New York Post"),
        direct("https://time.com/feed/", "Time")
    )

    private val geopoliticsDirect = listOf(
        direct("https://www.aljazeera.com/xml/rss/all.xml", "Al Jazeera"),
        direct("https://www.theguardian.com/world/rss", "The Guardian"),
        direct("https://www.foreignaffairs.com/rss.xml", "Foreign Affairs"),
        direct("https://foreignpolicy.com/feed/", "Foreign Policy"),
        direct("https://www.politico.com/rss/politicopicks.xml", "Politico"),
        direct("https://warontherocks.com/feed/", "War on the Rocks"),
        direct("https://www.atlanticcouncil.org/feed/", "Atlantic Council"),
        direct("https://www.brookings.edu/feed/", "Brookings"),
        direct("https://www.rand.org/news/press.xml", "RAND"),
        direct("https://theintercept.com/feed/?lang=en", "The Intercept"),
        direct("https://www.france24.com/en/rss", "France 24"),
        direct("https://feeds.bbci.co.uk/news/world/rss.xml", "BBC World")
    )

    private val healthMedicalDirect = listOf(
        direct("https://feeds.bbci.co.uk/news/health/rss.xml", "BBC Health"),
        direct("https://www.theguardian.com/society/health/rss", "The Guardian Health"),
        direct("https://rss.nytimes.com/services/xml/rss/nyt/Health.xml", "NYT Health"),
        direct("https://feeds.npr.org/1128/rss.xml", "NPR Health"),
        direct("https://www.sciencedaily.com/rss/health_medicine.xml", "ScienceDaily Medical"),
        direct("https://medicalxpress.com/rss-feed/", "Medical Xpress"),
        direct("https://www.nih.gov/news-events/news-releases/rss.xml", "NIH"),
        direct("https://www.who.int/rss-feeds/news-english.xml", "WHO"),
        direct("https://kffhealthnews.org/feed/", "KFF Health News"),
        direct("https://www.health.harvard.edu/blog/feed", "Harvard Health"),
        direct("https://www.cbsnews.com/latest/rss/health", "CBS Health"),
        direct("https://abcnews.go.com/abcnews/healthheadlines", "ABC Health"),
        direct("https://moxie.foxnews.com/google-publisher/health.xml", "Fox Health"),
        direct("https://publichealth.jmir.org/feed/atom", "JMIR Public Health"),
        direct("https://www.news-medical.net/tag/feed/Medical-Research.aspx", "News Medical")
    )

    private val sportsDirect = listOf(
        direct("https://feeds.bbci.co.uk/sport/rss.xml", "BBC Sport"),
        direct("https://www.espn.com/espn/rss/news", "ESPN"),
        direct("https://www.skysports.com/rss/12040", "Sky Sports"),
        direct("https://sports.yahoo.com/rss/", "Yahoo Sports"),
        direct("https://www.cbssports.com/rss/headlines/", "CBS Sports"),
        direct("https://www.theguardian.com/sport/rss", "The Guardian Sport"),
        direct("https://nypost.com/sports/feed/", "NY Post Sports"),
        direct("https://www.si.com/.rss/full/", "Sports Illustrated"),
        direct("https://moxie.foxnews.com/google-publisher/sports.xml", "Fox Sports"),
        direct("https://www.sbnation.com/rss/index.xml", "SB Nation"),
        direct("https://www.nbcsports.com/rss", "NBC Sports")
    )

    private val techDirect = listOf(
        direct("https://techcrunch.com/feed/", "TechCrunch"),
        direct("https://www.theverge.com/rss/index.xml", "The Verge"),
        direct("https://www.wired.com/feed/rss", "Wired"),
        direct("https://feeds.arstechnica.com/arstechnica/index", "Ars Technica"),
        direct("https://www.engadget.com/rss.xml", "Engadget"),
        direct("https://www.cnet.com/rss/news/", "CNET"),
        direct("https://www.zdnet.com/news/rss.xml", "ZDNet"),
        direct("https://www.techradar.com/rss", "TechRadar"),
        direct("https://www.tomsguide.com/feeds/all", "Tom's Guide"),
        direct("https://www.androidpolice.com/feed/", "Android Police"),
        direct("https://www.macrumors.com/macrumors.xml", "MacRumors"),
        direct("https://gizmodo.com/rss", "Gizmodo"),
        direct("https://mashable.com/feeds/rss/all", "Mashable"),
        direct("https://feeds.bbci.co.uk/news/technology/rss.xml", "BBC Tech")
    )

    private val scienceDirect = listOf(
        direct("https://www.sciencedaily.com/rss/all.xml", "Science Daily"),
        direct("https://www.space.com/feeds/all", "Space.com"),
        direct("https://www.nature.com/nature.rss", "Nature"),
        direct("https://www.newscientist.com/feed/home/", "New Scientist"),
        direct("https://phys.org/rss-feed/", "Phys.org"),
        direct("https://www.livescience.com/feeds/all", "Live Science"),
        direct("https://www.sciencenews.org/feed", "Science News"),
        direct("https://earthsky.org/feed/", "EarthSky"),
        direct("https://www.smithsonianmag.com/rss/science-nature/", "Smithsonian"),
        direct("https://feeds.bbci.co.uk/news/science_and_environment/rss.xml", "BBC Science"),
        direct("https://www.nasa.gov/rss/dyn/breaking_news.rss", "NASA")
    )

    private val businessDirect = listOf(
        direct("https://www.cnbc.com/id/10000846/device/rss/rss.html", "CNBC"),
        direct("https://feeds.bbci.co.uk/news/business/rss.xml", "BBC Business"),
        direct("https://www.forbes.com/business/feed/", "Forbes"),
        direct("https://feeds.businessinsider.com/custom/all", "Business Insider"),
        direct("https://www.marketwatch.com/rss/topstories", "MarketWatch"),
        direct("https://www.economist.com/finance-and-economics/rss.xml", "The Economist"),
        direct("https://fortune.com/feed/", "Fortune"),
        direct("https://www.theguardian.com/business/rss", "The Guardian Business"),
        direct("https://rss.nytimes.com/services/xml/rss/nyt/Business.xml", "NYT Business"),
        direct("https://feeds.npr.org/1006/rss.xml", "NPR Business"),
        direct("https://www.cbsnews.com/latest/rss/moneywatch", "CBS MoneyWatch")
    )

    private val entertainmentDirect = listOf(
        direct("https://variety.com/feed/", "Variety"),
        direct("https://www.hollywoodreporter.com/feed/", "Hollywood Reporter"),
        direct("https://deadline.com/feed/", "Deadline"),
        direct("https://people.com/feed/", "People"),
        direct("https://ew.com/feed/", "EW"),
        direct("https://www.tmz.com/rss.xml", "TMZ"),
        direct("https://www.rollingstone.com/feed/", "Rolling Stone"),
        direct("https://www.billboard.com/feed/", "Billboard"),
        direct("https://screenrant.com/feed/", "Screen Rant"),
        direct("https://collider.com/feed/", "Collider"),
        direct("https://pitchfork.com/rss/news/", "Pitchfork"),
        direct("https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml", "BBC Entertainment")
    )

    private val gamingDirect = listOf(
        direct("https://feeds.ign.com/ign/games-all", "IGN"),
        direct("https://www.polygon.com/rss/index.xml", "Polygon"),
        direct("https://www.pcgamer.com/rss/", "PC Gamer"),
        direct("https://www.gamesradar.com/rss/", "GamesRadar"),
        direct("https://esportsinsider.com/feed", "Esports Insider"),
        direct("https://www.rockpapershotgun.com/feed", "Rock Paper Shotgun"),
        direct("https://kotaku.com/rss", "Kotaku"),
        direct("https://www.eurogamer.net/feed/news", "Eurogamer"),
        direct("https://www.nintendolife.com/feeds/latest", "Nintendo Life"),
        direct("https://www.pushsquare.com/feeds/latest", "Push Square"),
        direct("https://www.gematsu.com/feed", "Gematsu"),
        direct("https://www.gamesindustry.biz/feed", "GamesIndustry")
    )

    private val educationDirect = listOf(
        direct("https://feeds.bbci.co.uk/news/education/rss.xml", "BBC Education"),
        direct("https://www.theguardian.com/education/rss", "The Guardian Education"),
        direct("https://www.edweek.org/feed/", "Education Week"),
        direct("https://www.insidehighered.com/rss/feed/news", "Inside Higher Ed"),
        direct("https://rss.nytimes.com/services/xml/rss/nyt/Education.xml", "NYT Education")
    )

    private val weatherDirect = listOf(
        direct("https://moxie.foxnews.com/google-publisher/weather.xml", "Fox Weather"),
        direct("https://rss.nytimes.com/services/xml/rss/nyt/Climate.xml", "NYT Climate"),
        direct("https://www.theguardian.com/environment/climate-crisis/rss", "The Guardian Climate"),
        direct("https://feeds.bbci.co.uk/news/science_and_environment/rss.xml", "BBC Environment")
    )

    private val autoDirect = listOf(
        direct("https://www.autoblog.com/rss.xml", "Autoblog"),
        direct("https://www.motortrend.com/feed/", "MotorTrend"),
        direct("https://www.caranddriver.com/rss/all.xml/", "Car and Driver"),
        direct("https://www.motor1.com/rss/news/all/", "Motor1")
    )

    private val crimeLawDirect = listOf(
        direct("https://lawandcrime.com/feed/", "Law & Crime"),
        direct("https://www.courthousenews.com/feed/", "Courthouse News"),
        direct("https://www.fbi.gov/feeds/fbi-in-the-news/rss.xml", "FBI News"),
        direct("https://www.theguardian.com/law/rss", "The Guardian Law")
    )

    private val editorialDirect = listOf(
        direct("https://rss.nytimes.com/services/xml/rss/nyt/Opinion.xml", "NYT Opinion"),
        direct("https://www.theguardian.com/uk/commentisfree/rss", "The Guardian Opinion"),
        direct("https://feeds.npr.org/1003/rss.xml", "NPR Commentary"),
        direct("https://thehill.com/opinion/feed/", "The Hill Opinion")
    )

    private val trendingDirect = listOf(
        direct("https://moxie.foxnews.com/google-publisher/latest.xml", "Fox News Latest"),
        direct("https://www.huffpost.com/section/front-page/feed", "HuffPost"),
        direct("https://feeds.bbci.co.uk/news/rss.xml", "BBC News"),
        direct("https://www.theguardian.com/international/rss", "The Guardian")
    )

    private val nationalUsDirect = listOf(
        direct("https://feeds.npr.org/1003/rss.xml", "NPR National"),
        direct("https://abcnews.go.com/abcnews/usheadlines", "ABC National"),
        direct("https://www.cbsnews.com/latest/rss/us", "CBS National"),
        direct("https://moxie.foxnews.com/google-publisher/us.xml", "Fox US")
    )

    private fun buildCommonCategories(
        region: String,
        topStoriesName: String,
        topStoriesDirect: List<FeedSource>,
        businessRegional: List<FeedSource>,
        sportsRegional: List<FeedSource>,
        healthRegional: List<FeedSource> = emptyList(),
        techRegional: List<FeedSource> = emptyList(),
        entertainmentRegional: List<FeedSource> = emptyList()
    ): Map<String, List<FeedSource>> {
        val locale = regionLocales[region] ?: regionLocales.getValue(GLOBAL)
        return linkedMapOf(
            topStoriesName to (topStoriesDirect + googleTop(locale)),
            "World" to (globalAllNewsDirect.take(8) + googleTopic("WORLD", locale)),
            "Business & Finance" to (businessRegional + businessDirect.take(6) + googleTopic("BUSINESS", locale)),
            "Technology" to (techRegional + techDirect.take(8) + googleTopic("TECHNOLOGY", locale)),
            "Science" to (scienceDirect.take(8) + googleTopic("SCIENCE", locale)),
            "Health & Medical" to (healthRegional + healthMedicalDirect.take(10) + googleTopic("HEALTH", locale)),
            "Sports" to (sportsRegional + sportsDirect.take(6) + googleTopic("SPORTS", locale)),
            "Entertainment" to (entertainmentRegional + entertainmentDirect.take(8) + googleTopic("ENTERTAINMENT", locale)),
            "eSports & Gaming" to (gamingDirect.take(8) + googleSearch("esports gaming news", region)),
            "Education" to (educationDirect + googleSearch("education university news", region)),
            "Weather & Climate" to (weatherDirect + googleSearch("weather storm climate forecast news", region)),
            "Automobile" to (autoDirect + googleSearch("automobile cars EV news", region)),
            "Crime & Law" to (crimeLawDirect + googleSearch("crime court law justice news", region)),
            "Opinion & Editorial" to (editorialDirect + googleSearch("editorial opinion analysis", region))
        )
    }

    val feeds: Map<String, Map<String, List<FeedSource>>> = linkedMapOf(
        GLOBAL to linkedMapOf(
            "All News" to (globalAllNewsDirect + googleTop(regionLocales.getValue(GLOBAL))),
            "Geopolitics" to (geopoliticsDirect + googleTopic("WORLD", regionLocales.getValue(GLOBAL))),
            "Health & Medical" to (
                healthMedicalDirect +
                    googleTopic("HEALTH", regionLocales.getValue(GLOBAL)) +
                    googleSearch("medical research clinical trial medicine news", GLOBAL, "Medical News")
                ),
            "Sports" to (sportsDirect + googleTopic("SPORTS", regionLocales.getValue(GLOBAL))),
            "Technology" to (techDirect + googleTopic("TECHNOLOGY", regionLocales.getValue(GLOBAL))),
            "Business & Finance" to (businessDirect + googleTopic("BUSINESS", regionLocales.getValue(GLOBAL))),
            "Science" to (scienceDirect + googleTopic("SCIENCE", regionLocales.getValue(GLOBAL))),
            "Entertainment" to (entertainmentDirect + googleTopic("ENTERTAINMENT", regionLocales.getValue(GLOBAL))),
            "eSports & Gaming" to (gamingDirect + googleSearch("esports video games news", GLOBAL)),
            "Education" to (educationDirect + googleSearch("education news", GLOBAL)),
            "Weather & Climate" to (weatherDirect + googleSearch("weather climate news", GLOBAL)),
            "Automobile" to (autoDirect + googleSearch("automotive car news", GLOBAL)),
            "Crime & Law" to (crimeLawDirect + googleSearch("crime court law news", GLOBAL)),
            "Editorial" to (editorialDirect + googleSearch("editorial opinion news", GLOBAL)),
            "Trending" to (trendingDirect + googleTop(regionLocales.getValue(GLOBAL))),
            "National" to (nationalUsDirect + googleTopic("NATION", regionLocales.getValue(GLOBAL)))
        ),
        US to buildCommonCategories(
            region = US,
            topStoriesName = "Top Stories",
            topStoriesDirect = listOf(
                direct("https://moxie.foxnews.com/google-publisher/latest.xml", "Fox News"),
                direct("https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml", "New York Times"),
                direct("https://feeds.npr.org/1001/rss.xml", "NPR"),
                direct("https://www.cbsnews.com/latest/rss/main", "CBS News"),
                direct("https://abcnews.go.com/abcnews/topstories", "ABC News"),
                direct("https://nypost.com/feed/", "New York Post"),
                direct("https://www.latimes.com/local/rss2.0.xml", "LA Times"),
                direct("https://thehill.com/feed/", "The Hill")
            ),
            businessRegional = listOf(
                direct("https://www.cnbc.com/id/10000115/device/rss/rss.html", "CNBC"),
                direct("https://fortune.com/feed/", "Fortune"),
                direct("https://www.marketwatch.com/rss/topstories", "MarketWatch")
            ),
            sportsRegional = listOf(
                direct("https://www.espn.com/espn/rss/news", "ESPN"),
                direct("https://www.cbssports.com/rss/headlines/", "CBS Sports"),
                direct("https://nypost.com/sports/feed/", "NY Post Sports"),
                direct("https://sports.yahoo.com/rss/", "Yahoo Sports")
            ),
            healthRegional = listOf(
                direct("https://kffhealthnews.org/feed/", "KFF Health News"),
                direct("https://www.nih.gov/news-events/news-releases/rss.xml", "NIH")
            )
        ),
        UK to buildCommonCategories(
            region = UK,
            topStoriesName = "Top Stories",
            topStoriesDirect = listOf(
                direct("https://feeds.bbci.co.uk/news/rss.xml", "BBC News"),
                direct("https://feeds.skynews.com/feeds/rss/home.xml", "Sky News"),
                direct("https://www.theguardian.com/uk/rss", "The Guardian"),
                direct("https://www.independent.co.uk/news/uk/rss", "The Independent"),
                direct("https://www.dailymail.co.uk/news/index.rss", "Daily Mail"),
                direct("https://www.mirror.co.uk/news/?service=rss", "The Mirror"),
                direct("https://www.standard.co.uk/news/rss", "Evening Standard")
            ),
            businessRegional = listOf(
                direct("https://feeds.bbci.co.uk/news/business/rss.xml", "BBC Business"),
                direct("https://feeds.skynews.com/feeds/rss/business.xml", "Sky Business"),
                direct("https://www.theguardian.com/uk/business/rss", "Guardian Business")
            ),
            sportsRegional = listOf(
                direct("https://www.skysports.com/rss/12040", "Sky Sports"),
                direct("https://feeds.bbci.co.uk/sport/rss.xml", "BBC Sport"),
                direct("https://www.theguardian.com/uk/sport/rss", "Guardian Sport")
            ),
            healthRegional = listOf(
                direct("https://feeds.bbci.co.uk/news/health/rss.xml", "BBC Health"),
                direct("https://www.theguardian.com/society/health/rss", "Guardian Health")
            )
        ),
        INDIA to buildCommonCategories(
            region = INDIA,
            topStoriesName = "Top Stories",
            topStoriesDirect = listOf(
                direct("https://timesofindia.indiatimes.com/rssfeedstopstories.cms", "Times of India"),
                direct("https://feeds.feedburner.com/ndtvnews-top-stories", "NDTV"),
                direct("https://www.thehindu.com/news/national/feeder/default.rss", "The Hindu"),
                direct("https://www.hindustantimes.com/feeds/rss/topnews/rssfeed.xml", "Hindustan Times"),
                direct("https://indianexpress.com/feed/", "Indian Express"),
                direct("https://www.news18.com/rss/india.xml", "News18"),
                direct("https://zeenews.india.com/rss/india-national-news.xml", "Zee News"),
                direct("https://www.business-standard.com/rss/home_page_top_stories.rss", "Business Standard")
            ),
            businessRegional = listOf(
                direct("https://economictimes.indiatimes.com/rssfeedstopstories.cms", "Economic Times"),
                direct("https://www.livemint.com/rss/news", "Mint"),
                direct("https://www.financialexpress.com/feed/", "Financial Express"),
                direct("https://www.moneycontrol.com/rss/business.xml", "Moneycontrol")
            ),
            sportsRegional = listOf(
                direct("https://timesofindia.indiatimes.com/rssfeeds/4719148.cms", "TOI Sports"),
                direct("https://feeds.feedburner.com/ndtvsports-latest", "NDTV Sports"),
                direct("https://www.thehindu.com/sport/feeder/default.rss", "Hindu Sports"),
                direct("https://indianexpress.com/section/sports/feed/", "Express Sports"),
                direct("https://www.espncricinfo.com/rss/content/story/feeds/0.xml", "ESPNcricinfo")
            ),
            healthRegional = listOf(
                direct("https://timesofindia.indiatimes.com/rssfeeds/3908999.cms", "TOI Health"),
                direct("https://www.thehindu.com/sci-tech/health/feeder/default.rss", "Hindu Health"),
                direct("https://indianexpress.com/section/lifestyle/health/feed/", "Express Health")
            ),
            techRegional = listOf(
                direct("https://timesofindia.indiatimes.com/rssfeeds/66949542.cms", "TOI Tech"),
                direct("https://feeds.feedburner.com/gadgets360-latest", "Gadgets 360"),
                direct("https://indianexpress.com/section/technology/feed/", "Express Tech")
            ),
            entertainmentRegional = listOf(
                direct("https://timesofindia.indiatimes.com/rssfeeds/1081479906.cms", "TOI Entertainment"),
                direct("https://indianexpress.com/section/entertainment/feed/", "Express Entertainment")
            )
        ),
        CANADA to buildCommonCategories(
            region = CANADA,
            topStoriesName = "Top Stories",
            topStoriesDirect = listOf(
                direct("https://www.cbc.ca/webfeed/rss/rss-topstories", "CBC News"),
                direct("https://globalnews.ca/feed/", "Global News"),
                direct("https://www.ctvnews.ca/rss/ctvnews-ca-top-stories-public-rss-1.822009", "CTV News"),
                direct("https://nationalpost.com/feed/", "National Post"),
                direct("https://vancouversun.com/feed/", "Vancouver Sun"),
                direct("https://calgaryherald.com/feed/", "Calgary Herald")
            ),
            businessRegional = listOf(
                direct("https://www.cbc.ca/webfeed/rss/rss-business", "CBC Business"),
                direct("https://financialpost.com/feed/", "Financial Post")
            ),
            sportsRegional = listOf(
                direct("https://www.cbc.ca/webfeed/rss/rss-sports", "CBC Sports"),
                direct("https://www.sportsnet.ca/feed/", "Sportsnet")
            ),
            healthRegional = listOf(
                direct("https://www.cbc.ca/webfeed/rss/rss-health", "CBC Health"),
                direct("https://globalnews.ca/health/feed/", "Global Health")
            )
        ),
        AUSTRALIA to buildCommonCategories(
            region = AUSTRALIA,
            topStoriesName = "Top Stories",
            topStoriesDirect = listOf(
                direct("https://www.abc.net.au/news/feed/51120/rss.xml", "ABC News"),
                direct("https://www.smh.com.au/rss/feed.xml", "Sydney Morning Herald"),
                direct("https://www.theage.com.au/rss/feed.xml", "The Age"),
                direct("https://www.theguardian.com/australia-news/rss", "The Guardian AU"),
                direct("https://www.brisbanetimes.com.au/rss/feed.xml", "Brisbane Times"),
                direct("https://www.sbs.com.au/news/topic/australia/feed", "SBS News")
            ),
            businessRegional = listOf(
                direct("https://www.abc.net.au/news/feed/51892/rss.xml", "ABC Business"),
                direct("https://www.smh.com.au/business/rss/feed.xml", "SMH Business"),
                direct("https://www.theage.com.au/business/rss/feed.xml", "The Age Business")
            ),
            sportsRegional = listOf(
                direct("https://www.abc.net.au/news/feed/45924/rss.xml", "ABC Sport"),
                direct("https://www.smh.com.au/sport/rss/feed.xml", "SMH Sport"),
                direct("https://www.theage.com.au/sport/rss/feed.xml", "The Age Sport")
            ),
            healthRegional = listOf(
                direct("https://www.abc.net.au/news/feed/2942460/rss.xml", "ABC Health")
            )
        ),
        LOCAL to linkedMapOf(
            "Top Stories" to emptyList()
        )
    )

    fun fallbackSearchFor(category: String, country: String): FeedSource {
        val query = when {
            category.contains("All News", true) || category.contains("Top Stories", true) -> "breaking world news"
            category.contains("Health", true) || category.contains("Medical", true) -> "health medical research news"
            category.contains("Sports", true) -> "sports news"
            category.contains("Gaming", true) || category.contains("eSports", true) -> "gaming esports news"
            category.contains("Tech", true) -> "technology news"
            category.contains("Business", true) || category.contains("Finance", true) -> "business finance news"
            category.contains("Science", true) -> "science discovery news"
            category.contains("Entertainment", true) -> "entertainment movies music news"
            category.contains("Geopolitics", true) || category.contains("World", true) -> "world politics geopolitics news"
            category.contains("Weather", true) || category.contains("Climate", true) -> "weather climate news"
            category.contains("Auto", true) -> "automobile cars EV news"
            category.contains("Crime", true) || category.contains("Law", true) -> "crime law court news"
            category.contains("Education", true) -> "education university news"
            category.contains("Editorial", true) || category.contains("Opinion", true) -> "opinion editorial analysis"
            else -> "$category news"
        }
        return googleSearch(query, country)
    }
}
