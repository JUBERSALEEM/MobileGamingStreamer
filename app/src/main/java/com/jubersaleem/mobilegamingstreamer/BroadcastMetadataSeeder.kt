package com.jubersaleem.mobilegamingstreamer

/**
 * Ten ready-to-use broadcast templates (device ask: "default there
 * should be auto templates upto 10 by default so user can update").
 * Seeded on first load when the user has no presets yet — the user's
 * own saves always win, and deleting a seeded template sticks (the
 * seed happens once, guarded by its prefs flag).
 *
 * Pure Kotlin, no Android types.
 */
object BroadcastMetadataSeeder {

    const val SEEDED_FLAG = "metadata_templates_seeded_v1"

    /** The 10 starter templates, in display order. */
    fun templates(): List<MetadataPreset> = listOf(
        preset(
            "BGMI Ranked Grind", "BGMI", "🔴 BGMI Ranked push — Conquest style! " +
                "Drop a like and join the squad.\n\n#bgmi #pubgmobile #gaming #live #esports",
            "#bgmi, #pubgmobile, #ranked, #gaming, #live"
        ),
        preset(
            "BGMI Custom Rooms", "BGMI", "🔴 BGMI custom room scrims live! " +
                "Follow for daily matches.\n\n#bgmi #customroom #tournament #gaming #live",
            "#bgmi, #customroom, #tournament, #gaming"
        ),
        preset(
            "Free Fire Ranked", "Free Fire MAX", "🔥 Free Fire MAX ranked grind — " +
                "Booyah only! Like & follow.\n\n#freefire #booyah #gaming #live",
            "#freefire, #freefiremax, #booyah, #gaming"
        ),
        preset(
            "Valorant Mobile", "Valorant Mobile", "🎯 Valorant Mobile ranked — " +
                "Radiant grind live now!\n\n#valorant #valorantmobile #fps #gaming #live",
            "#valorant, #valorantmobile, #fps, #gaming"
        ),
        preset(
            "Warzone Mobile", "Call of Duty: Warzone Mobile", "💥 Warzone Mobile — " +
                "Victory Royale energy, drops enabled!\n\n#warzonemobile #codm #callofduty #gaming",
            "#warzonemobile, #callofduty, #cod, #gaming"
        ),
        preset(
            "GTA V Roleplay", "GTA V", "🏙️ GTA V roleplay session — " +
                "story in the chat!\n\n#gtav #roleplay #gaming #live",
            "#gtav, #roleplay, #rpgaming, #gaming"
        ),
        preset(
            "Minecraft Build", "Minecraft", "⛏️ Minecraft building stream — " +
                "suggest builds in chat!\n\n#minecraft #building #gaming #live",
            "#minecraft, #building, #creative, #gaming"
        ),
        preset(
            "Fortnite Duo", "Fortnite", "🛡️ Fortnite duos — ranked push with " +
                "the squad.\n\n#fortnite #victoryroyale #gaming #live",
            "#fortnite, #victoryroyale, #duos, #gaming"
        ),
        preset(
            "Clash Wars", "Clash of Clans", "⚔️ Clash of Clans war attacks live — " +
                "join the clan chat!\n\n#clashofclans #clash #war #gaming",
            "#clashofclans, #clash, #warattacks, #gaming"
        ),
        preset(
            "Chill Ludo Night", "Ludo King", "🎲 Chill Ludo night — " +
                "chat, laugh and play along.\n\n#ludo #ludoking #casual #gaming #live",
            "#ludoking, #ludo, #casual, #gaming"
        )
    )

    /** Fresh id per template (stable-ish: name-based, so re-seeds dedupe by name). */
    private fun preset(
        name: String,
        game: String,
        description: String,
        tags: String
    ): MetadataPreset = MetadataPreset(
        id = "tpl_" + name.lowercase().replace(" ", "_").replace(Regex("[^a-z0-9_]"), ""),
        name = name,
        metadata = BroadcastMetadata(
            title = "$game • LIVE gameplay & chat",
            description = description,
            tags = tags,
            category = "Gaming",
            gameName = game
        )
    )
}
