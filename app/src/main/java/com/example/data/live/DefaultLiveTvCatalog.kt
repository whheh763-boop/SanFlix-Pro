package com.example.data.live

import com.example.data.model.LiveChannel

/**
 * Curated SanFlix-Pro Live TV lineup (22 channels):
 * - Music (5): Zoom, VH1 India, B4U Music, 9XM, Nepali Music Channel
 * - Sports (7): Star Sports 1, Star Sports 1 Hindi, Star Sports 2,
 *               Sony Sports Ten 1, Sony Sports Ten 2, DD Sports, Sony Sports Ten 3
 * - Kids (7): Cartoon Network, Pogo, Nickelodeon, Nickelodeon Sonic,
 *             Sony YAY, Discovery Kids, Hungama TV
 * - Nepali Movies (3): Kantipur Cineplex, Nepali Movie Channel, Nepali Cinema Channel
 */
object DefaultLiveTvCatalog {

    val LEGACY_REMOVED_CHANNEL_IDS: Set<String> = setOf(
        "fta_b4u_movies",
        "fta_b4u_kadak",
        "fta_b4u_bhojpuri",
        "fta_shemaroo_bollywood",
        "fta_dangal_tv",
        "fta_shemaroo_umang",
        "fta_gubbare_tv",
        "fta_pbs_kids",
        "fta_redbull_tv"
    )

    val LEGACY_REMOVED_CHANNEL_NAMES: Set<String> = setOf(
        "b4u movies",
        "b4u kadak",
        "b4u bhojpuri",
        "shemaroo bollywood",
        "dangal tv",
        "shemaroo umang",
        "gubbare tv",
        "pbs kids",
        "red bull tv"
    )

    fun isLegacyRemovedChannel(channel: LiveChannel): Boolean {
        val idLower = channel.id.trim().lowercase()
        val nameLower = channel.name.trim().lowercase()
        return idLower in LEGACY_REMOVED_CHANNEL_IDS || nameLower in LEGACY_REMOVED_CHANNEL_NAMES
    }

    val verifiedOfficialChannels: List<LiveChannel> = listOf(
        // ============================================================
        // MUSIC — 5 Channels
        // ============================================================
        LiveChannel(
            id = "ch_zoom",
            name = "Zoom",
            badgeText = "ZOOM",
            category = "Music",
            region = "India",
            language = "Hindi",
            currentProgram = "24/7 Bollywood Music & Entertainment",
            viewerCountLabel = "HD",
            accentHex = "#EC4899",
            streamUrl = "https://pubads.g.doubleclick.net/ssai/event/JCAm25qkRXiKcK1AJMlvKQ/master.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/5/50/Zoom_TV_logo.png/512px-Zoom_TV_logo.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_vh1_india",
            name = "VH1 India",
            badgeText = "VH1",
            category = "Music",
            region = "India",
            language = "English",
            currentProgram = "International Pop & Chartbusters",
            viewerCountLabel = "HD",
            accentHex = "#DB2777",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/9/94/VH1_logonew.svg/512px-VH1_logonew.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_b4u_music",
            name = "B4U Music",
            badgeText = "B4U",
            category = "Music",
            region = "India",
            language = "Hindi",
            currentProgram = "24/7 Bollywood Chartbusters",
            viewerCountLabel = "1080p",
            accentHex = "#F43F5E",
            streamUrl = "https://cdnb4u.wiseplayout.com/B4U_Music/master.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/0/02/B4U_Music_Logo.svg/512px-B4U_Music_Logo.svg.png",
            qualityBadge = "1080p HD",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_9xm",
            name = "9XM",
            badgeText = "9XM",
            category = "Music",
            region = "India",
            language = "Hindi",
            currentProgram = "Non-Stop Bollywood Hits • Haq Se",
            viewerCountLabel = "HD",
            accentHex = "#E11D48",
            streamUrl = "https://d2q8p4pe5spbak.cloudfront.net/bpk-tv/9XM/9XM.isml/index.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/4/41/9XM_Logo.png/512px-9XM_Logo.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_nepali_music_channel",
            name = "Nepali Music Channel",
            badgeText = "NP MUSIC",
            category = "Music",
            region = "Nepal",
            language = "Nepali",
            currentProgram = "24/7 Nepali Lok, Pop & Film Songs",
            viewerCountLabel = "HD",
            accentHex = "#EC4899",
            streamUrl = "",
            logoUrl = "",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),

        // ============================================================
        // SPORTS — 7 Channels
        // ============================================================
        LiveChannel(
            id = "ch_star_sports_1",
            name = "Star Sports 1",
            badgeText = "SS1",
            category = "Sports",
            region = "India",
            language = "English",
            currentProgram = "Live Cricket, IPL & International Sports",
            viewerCountLabel = "1080p",
            accentHex = "#F59E0B",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/5/59/Star_Sports_1_logo.png/512px-Star_Sports_1_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_star_sports_1_hindi",
            name = "Star Sports 1 Hindi",
            badgeText = "SS1 HI",
            category = "Sports",
            region = "India",
            language = "Hindi",
            currentProgram = "Live Cricket Hindi Commentary & Highlights",
            viewerCountLabel = "1080p",
            accentHex = "#D97706",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/5/59/Star_Sports_1_logo.png/512px-Star_Sports_1_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_star_sports_2",
            name = "Star Sports 2",
            badgeText = "SS2",
            category = "Sports",
            region = "India",
            language = "English",
            currentProgram = "Live Kabaddi, Football & Cricket Action",
            viewerCountLabel = "1080p",
            accentHex = "#EA580C",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/5/59/Star_Sports_1_logo.png/512px-Star_Sports_1_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_sony_sports_ten_1",
            name = "Sony Sports Ten 1",
            badgeText = "TEN 1",
            category = "Sports",
            region = "India",
            language = "English",
            currentProgram = "UEFA Champions League, WWE & Live Sports",
            viewerCountLabel = "1080p",
            accentHex = "#2563EB",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/0/07/Sony_Sports_Ten_1_logo.png/512px-Sony_Sports_Ten_1_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_sony_sports_ten_2",
            name = "Sony Sports Ten 2",
            badgeText = "TEN 2",
            category = "Sports",
            region = "India",
            language = "English",
            currentProgram = "UFC, Football & International Athletics",
            viewerCountLabel = "1080p",
            accentHex = "#1D4ED8",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/3/34/Sony_Sports_Ten_2_logo.png/512px-Sony_Sports_Ten_2_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_dd_sports",
            name = "DD Sports",
            badgeText = "DD",
            category = "Sports",
            region = "India",
            language = "Hindi",
            currentProgram = "Live India Sports & National Tournaments",
            viewerCountLabel = "HD",
            accentHex = "#F97316",
            streamUrl = "https://d75dqofg5kmfk.cloudfront.net/bpk-tv/Ddsports/default/index.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/c/c8/DD_Sports_logo.svg/512px-DD_Sports_logo.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_sony_sports_ten_3",
            name = "Sony Sports Ten 3",
            badgeText = "TEN 3",
            category = "Sports",
            region = "India",
            language = "Hindi",
            currentProgram = "Hindi Commentary Cricket, WWE & Football",
            viewerCountLabel = "1080p",
            accentHex = "#3B82F6",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/7/74/Sony_Sports_Ten_3_logo.png/512px-Sony_Sports_Ten_3_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = false,
            liveNow = true,
            published = true
        ),

        // ============================================================
        // KIDS — 7 Channels
        // ============================================================
        LiveChannel(
            id = "ch_cartoon_network",
            name = "Cartoon Network",
            badgeText = "CN",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Ben 10, Tom & Jerry, Teen Titans Go!",
            viewerCountLabel = "HD",
            accentHex = "#10B981",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/80/Cartoon_Network_2010_logo.svg/512px-Cartoon_Network_2010_logo.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_pogo",
            name = "Pogo",
            badgeText = "POGO",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Chhota Bheem, Little Singham & Cartoons",
            viewerCountLabel = "HD",
            accentHex = "#22C55E",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/4/45/Pogo_TV_logo.svg/512px-Pogo_TV_logo.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_nickelodeon",
            name = "Nickelodeon",
            badgeText = "NICK",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Motu Patlu, SpongeBob & Kids Favorites",
            viewerCountLabel = "HD",
            accentHex = "#F97316",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7a/Nickelodeon_2009_logo.svg/512px-Nickelodeon_2009_logo.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_nickelodeon_sonic",
            name = "Nickelodeon Sonic",
            badgeText = "SONIC",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Action Cartoons, Shiva & Golmaal Jr.",
            viewerCountLabel = "HD",
            accentHex = "#06B6D4",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/6/64/Nickelodeon_Sonic_logo.png/512px-Nickelodeon_Sonic_logo.png",
            qualityBadge = "HD LIVE",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_sony_yay",
            name = "Sony YAY",
            badgeText = "YAY!",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Oggy, Honey Bunny & Naruto Hindi",
            viewerCountLabel = "HD",
            accentHex = "#8B5CF6",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/f/fd/Sony_YAY_logo.png/512px-Sony_YAY_logo.png",
            qualityBadge = "HD LIVE",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_discovery_kids",
            name = "Discovery Kids",
            badgeText = "DKIDS",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Fukrey Boyzzz, Little Singham & Adventure",
            viewerCountLabel = "HD",
            accentHex = "#14B8A6",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/cd/Discovery_Kids_2021_logo.svg/512px-Discovery_Kids_2021_logo.svg.png",
            qualityBadge = "HD LIVE",
            isFeatured = false,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_hungama_tv",
            name = "Hungama TV",
            badgeText = "HUNGAMA",
            category = "Kids",
            region = "India",
            language = "Hindi",
            currentProgram = "Shinchan, Doraemon & Classic Anime",
            viewerCountLabel = "HD",
            accentHex = "#EAB308",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/0/0a/Hungama_TV_logo.png/512px-Hungama_TV_logo.png",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),

        // ============================================================
        // NEPALI MOVIES — 3 Channels
        // ============================================================
        LiveChannel(
            id = "ch_kantipur_cineplex",
            name = "Kantipur Cineplex",
            badgeText = "KANTIPUR",
            category = "Nepali Movies",
            region = "Nepal",
            language = "Nepali",
            currentProgram = "24/7 Blockbuster Nepali Cinema & Premieres",
            viewerCountLabel = "1080p",
            accentHex = "#E50914",
            streamUrl = "",
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/e/e1/Kantipur_Cineplex_logo.png/512px-Kantipur_Cineplex_logo.png",
            qualityBadge = "1080p HD",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_nepali_movie_channel",
            name = "Nepali Movie Channel",
            badgeText = "NP MOVIE",
            category = "Nepali Movies",
            region = "Nepal",
            language = "Nepali",
            currentProgram = "Superhit Nepali Feature Films 24/7",
            viewerCountLabel = "HD",
            accentHex = "#DC2626",
            streamUrl = "",
            logoUrl = "",
            qualityBadge = "HD LIVE",
            isFeatured = true,
            liveNow = true,
            published = true
        ),
        LiveChannel(
            id = "ch_nepali_cinema_channel",
            name = "Nepali Cinema Channel",
            badgeText = "NP CINEMA",
            category = "Nepali Movies",
            region = "Nepal",
            language = "Nepali",
            currentProgram = "Classic & New Kollywood Nepali Cinema",
            viewerCountLabel = "HD",
            accentHex = "#B91C1C",
            streamUrl = "",
            logoUrl = "",
            qualityBadge = "HD LIVE",
            isFeatured = false,
            liveNow = true,
            published = true
        )
    )
}
