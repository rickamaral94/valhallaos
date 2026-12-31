package org.valhallaos.launcher.data

/**
 * How one emulator takes a ROM. Packages, activities, actions and extras come
 * from ES-DE's Android tables (es_find_rules.xml / es_systems.xml, MIT), not
 * from guesses; change them only against a source or a device test.
 */
data class Emulator(
    val label: String,
    /** "package/activity" candidates; the first one installed wins. */
    val components: List<String>,
    val action: String? = null,
    val category: String? = null,
    /** Extra holding the ROM; null sends it as the intent's data URI. */
    val extra: String? = null,
    /** The emulator reads a plain file path instead of a content URI. */
    val wantsPath: Boolean = false,
    /** Restart the emulator so a second game replaces the first. */
    val clearTask: Boolean = false,
    /** RetroArch core, without the "_libretro_android.so" suffix. */
    val core: String? = null,
)

data class RomSystem(
    val id: String,
    val label: String,
    /** Accepted folder names, already normalized (lowercase alphanumerics). */
    val folders: Set<String>,
    val extensions: Set<String>,
    val emulators: List<Emulator>,
)

object RomSystems {
    private const val VIEW = "android.intent.action.VIEW"
    private const val MAIN = "android.intent.action.MAIN"
    private const val YUZU = "org.yuzu.yuzu_emu.activities.EmulationActivity"
    private const val CITRA = "org.citra.citra_emu.activities.EmulationActivity"
    private const val MUPEN = "paulscode.android.mupen64plusae.SplashActivity"
    private const val MELON = "me.magnum.melonds.ui.emulator.EmulatorActivity"
    private const val RETROARCH = "com.retroarch.browser.retroactivity.RetroActivityFuture"

    private fun retroArch(core: String, name: String) = Emulator(
        "RetroArch ($name)",
        listOf("com.retroarch.aarch64/$RETROARCH", "com.retroarch/$RETROARCH"),
        wantsPath = true,
        core = core,
    )

    private val dolphin = Emulator(
        "Dolphin", listOf("org.dolphinemu.dolphinemu/org.dolphinemu.dolphinemu.ui.main.TvMainActivity"),
        action = MAIN, category = "android.intent.category.LEANBACK_LAUNCHER", extra = "AutoStartFile",
    )
    private val m64plus = Emulator(
        "M64Plus FZ",
        listOf("org.mupen64plusae.v3.fzurita.pro/$MUPEN", "org.mupen64plusae.v3.fzurita/$MUPEN"),
        action = VIEW,
    )
    private val mame4droid = Emulator(
        "MAME4droid", listOf("com.seleuco.mame4droid/com.seleuco.mame4droid.MAME4droid"), action = VIEW,
    )
    private val fbneo = retroArch("fbneo", "FBNeo")
    private val mame2003 = retroArch("mame2003_plus", "MAME 2003-Plus")
    private val genesisPlus = retroArch("genesis_plus_gx", "Genesis Plus GX")

    private fun aethersx2(label: String, pkg: String) = Emulator(
        label, listOf("$pkg/xyz.aethersx2.android.EmulationActivity"),
        action = MAIN, extra = "bootPath", clearTask = true,
    )

    private val segaCart = setOf("7z", "zip", "bin", "md", "smd", "gen", "sms", "gg", "sg", "68k")
    private val disc = setOf("chd", "cue", "iso", "m3u", "ccd")
    private val dolphinFiles = setOf("iso", "rvz", "gcm", "gcz", "ciso", "wbfs", "wia", "wad", "dol", "m3u")

    val all: List<RomSystem> = listOf(
        system(
            "switch", "Nintendo Switch", "nintendoswitch nsw ns", setOf("nsp", "xci", "nca", "nro", "nso"),
            Emulator(
                "Eden",
                listOf(
                    "dev.eden.eden_emulator/$YUZU", "dev.legacy.eden_emulator/$YUZU",
                    "com.miHoYo.Yuanshen/$YUZU", "dev.eden.eden_emulator.nightly/$YUZU",
                ),
                action = "android.nfc.action.TECH_DISCOVERED",
            ),
            Emulator(
                "Kenji-NX", listOf("org.kenjinx.android/org.kenjinx.android.MainActivity"),
                action = "org.kenjinx.android.LAUNCH_GAME", extra = "bootPath",
            ),
        ),
        system(
            "wiiu", "Wii U", "nintendowiiu", setOf("wua", "wud", "wux", "rpx", "wuhb"),
            Emulator(
                "Cemu",
                listOf(
                    "info.cemu.cemu/info.cemu.cemu.emulation.EmulationActivity",
                    "info.cemu.Cemu/info.cemu.Cemu.emulation.EmulationActivity",
                ),
            ),
        ),
        system("wii", "Wii", "nintendowii", dolphinFiles, dolphin),
        system("gc", "GameCube", "gamecube nintendogamecube ngc", dolphinFiles, dolphin),
        system(
            "n3ds", "Nintendo 3DS", "3ds nintendo3ds",
            setOf("3ds", "cci", "cxi", "3dsx", "app", "zcci", "zcxi", "z3dsx"),
            Emulator(
                "Azahar",
                listOf("org.azahar_emu.azahar/$CITRA", "io.github.lime3ds.android/$CITRA"),
                clearTask = true,
            ),
            Emulator("AzaharPlus", listOf("io.github.azaharplus.android/$CITRA"), clearTask = true),
            Emulator("Citra", listOf("org.citra.citra_emu/$CITRA"), clearTask = true),
        ),
        system(
            "nds", "Nintendo DS", "ds nintendods", setOf("nds", "dsi", "ids", "zip", "7z"),
            Emulator(
                "melonDS", listOf("me.magnum.melonds/$MELON", "me.magnum.melondualds/$MELON"),
                action = "me.magnum.melonds.LAUNCH_ROM", extra = "uri",
            ),
            retroArch("melondsds", "melonDS DS"),
        ),
        system(
            "n64", "Nintendo 64", "nintendo64", setOf("n64", "z64", "v64", "bin", "zip", "7z"),
            m64plus, retroArch("mupen64plus_next_gles3", "Mupen64Plus-Next"),
        ),
        system(
            "snes", "Super Nintendo", "supernintendo supernintendoentertainmentsystem sfc superfamicom snesna",
            setOf("sfc", "smc", "fig", "swc", "bs", "zip", "7z"), retroArch("snes9x", "Snes9x"),
        ),
        system(
            "nes", "Nintendo (NES)", "famicom nintendoentertainmentsystem fc",
            setOf("nes", "fds", "unf", "unif", "zip", "7z"),
            retroArch("nestopia", "Nestopia"), retroArch("mesen", "Mesen"),
        ),
        system(
            "gba", "Game Boy Advance", "gameboyadvance", setOf("gba", "agb", "zip", "7z"),
            retroArch("mgba", "mGBA"),
        ),
        system(
            "gbc", "Game Boy Color", "gameboycolor", setOf("gbc", "cgb", "gb", "zip", "7z"),
            retroArch("gambatte", "Gambatte"),
        ),
        system(
            "gb", "Game Boy", "gameboy", setOf("gb", "gbc", "dmg", "zip", "7z"),
            retroArch("gambatte", "Gambatte"),
        ),
        system(
            "ps3", "PlayStation 3", "playstation3", setOf("iso"),
            Emulator("ARMSX3", listOf("com.armsx3/com.armsx2.Main"), action = VIEW),
            Emulator(
                "aPS3e",
                listOf("aenu.aps3e.premium/aenu.aps3e.EmulatorActivity", "aenu.aps3e/aenu.aps3e.EmulatorActivity"),
                action = "aenu.intent.action.APS3E", extra = "iso_uri",
            ),
        ),
        system(
            "ps2", "PlayStation 2", "playstation2 sonyplaystation2",
            setOf("iso", "chd", "cso", "bin", "img", "mdf", "gz", "isz"),
            aethersx2("NetherSX2 / AetherSX2", "xyz.aethersx2.android"),
            aethersx2("NetherSX2-Turnip", "xyz.aethersx2.tturnip"),
            aethersx2("NetherSX2-Turnip Classic", "xyz.aethersx2.cturnip"),
            Emulator(
                "ARMSX2",
                listOf(
                    "come.nanodata.armsx2/com.armsx2.MainActivity", "com.armsx2/com.armsx2.MainActivity",
                    "come.nanodata.armsx2/kr.co.iefriends.pcsx2.MainActivity",
                ),
                action = VIEW,
            ),
        ),
        system(
            "psx", "PlayStation", "ps1 playstation playstation1 psone sonyplaystation",
            disc + setOf("pbp", "bin", "img", "ecm", "mds"),
            Emulator(
                "DuckStation",
                listOf("com.github.stenzek.duckstation/com.github.stenzek.duckstation.EmulationActivity"),
                extra = "bootPath", clearTask = true,
            ),
            retroArch("pcsx_rearmed", "PCSX ReARMed"),
            retroArch("mednafen_psx_hw", "Beetle PSX HW"),
        ),
        system(
            "psp", "PSP", "playstationportable sonypsp", setOf("iso", "cso", "chd", "pbp"),
            Emulator(
                "PPSSPP",
                listOf(
                    "org.ppsspp.ppssppgold/org.ppsspp.ppsspp.PpssppActivity",
                    "org.ppsspp.ppsspp/org.ppsspp.ppsspp.PpssppActivity",
                ),
                action = VIEW, category = "android.intent.category.DEFAULT",
            ),
            retroArch("ppsspp", "PPSSPP"),
        ),
        system(
            "dreamcast", "Dreamcast", "dc segadreamcast", setOf("chd", "gdi", "cdi", "cue", "m3u"),
            Emulator(
                "Flycast",
                listOf(
                    "com.flycast.emulator/com.flycast.emulator.MainActivity",
                    "com.flycast.emulator/com.reicast.emulator.MainActivity",
                ),
                action = VIEW,
            ),
            Emulator("Redream", listOf("io.recompiled.redream/io.recompiled.redream.MainActivity"), action = VIEW),
            retroArch("flycast", "Flycast"),
        ),
        system(
            "saturn", "Saturn", "segasaturn", disc + setOf("mds", "bin"),
            Emulator(
                "Yaba Sanshiro 2",
                listOf(
                    "org.devmiyax.yabasanshioro2.pro/org.uoyabause.android.Yabause",
                    "org.devmiyax.yabasanshioro2/org.uoyabause.android.Yabause",
                ),
                action = VIEW, extra = "org.uoyabause.android.FileNameUri", clearTask = true,
            ),
            retroArch("mednafen_saturn", "Beetle Saturn"),
        ),
        system("megadrive", "Mega Drive", "genesis segagenesis segamegadrive md", segaCart, genesisPlus),
        system("segacd", "Sega CD", "megacd", disc + setOf("bin"), genesisPlus),
        system("sega32x", "Sega 32X", "32x", setOf("32x", "bin", "md", "zip", "7z"), retroArch("picodrive", "PicoDrive")),
        system("mastersystem", "Master System", "segamastersystem sms", segaCart, genesisPlus),
        system("gamegear", "Game Gear", "segagamegear gg", segaCart, genesisPlus),
        system("arcade", "Arcade", "fbneo fba cps1 cps2 cps3", setOf("zip", "7z"), fbneo, mame2003, mame4droid),
        system("mame", "MAME", "", setOf("zip", "7z"), mame2003, mame4droid, fbneo),
        system("neogeo", "Neo Geo", "snkneogeo", setOf("zip", "7z", "neo"), fbneo, mame4droid),
        system(
            "pcengine", "PC Engine", "turbografx16 tg16 pce", disc + setOf("pce", "sgx", "zip", "7z"),
            retroArch("mednafen_pce_fast", "Beetle PCE Fast"),
        ),
        system("atari2600", "Atari 2600", "", setOf("a26", "bin", "zip", "7z"), retroArch("stella", "Stella")),
        system("ngpc", "Neo Geo Pocket", "ngp neogeopocket neogeopocketcolor", setOf("ngc", "ngp", "ngpc", "zip", "7z"), retroArch("mednafen_ngp", "Beetle NeoPop")),
        system("wonderswan", "WonderSwan", "wonderswancolor", setOf("ws", "wsc", "zip", "7z"), retroArch("mednafen_wswan", "Beetle Cygne")),
        system(
            "xbox360", "Xbox 360", "x360", setOf("iso", "xex", "zar"),
            Emulator(
                "aX360e",
                listOf("aenu.ax360e/aenu.ax360e.EmulatorActivity", "aenu.ax360e.free/aenu.ax360e.EmulatorActivity"),
                action = "aenu.intent.action.AX360E", extra = "game_uri",
            ),
        ),
    )

    private val byFolder = all.flatMap { s -> s.folders.map { it to s } }.toMap()
    private val byId = all.associateBy { it.id }

    fun byId(id: String?): RomSystem? = byId[id]

    /** "Nintendo - Game Boy", "PS2" or "3ds" → the system, or null. */
    fun forFolder(name: String): RomSystem? {
        val key = normalize(name)
        return byFolder[key] ?: makers.firstNotNullOfOrNull { maker ->
            if (key.startsWith(maker)) byFolder[key.removePrefix(maker)] else null
        }
    }

    private val makers = listOf("nintendo", "sega", "sony", "snk", "nec", "atari", "bandai", "microsoft")

    private fun normalize(name: String) = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    private fun system(
        id: String,
        label: String,
        aliases: String,
        extensions: Set<String>,
        vararg emulators: Emulator,
    ) = RomSystem(
        id, label,
        (aliases.split(' ').filter { it.isNotEmpty() } + id).toSet(),
        extensions, emulators.toList(),
    )
}
