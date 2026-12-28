pragma Singleton
import QtQuick

QtObject {
    id: t

    readonly property var cfg: kairo.designConfig || ({})
    readonly property var pal: kairo.tonalPalette || ({})

    // ── 4 Closed Style Architectures ─────────────────────────────────
    readonly property string style_architecture: String(cfg.styleArchitecture || "kairo_expressive")
    readonly property string glass_level:        String(cfg.glassLevel || "frosted") // "flat" | "frosted" | "liquid"
    readonly property bool   is_expressive:      style_architecture === "kairo_expressive"
    readonly property bool   is_glass:           style_architecture === "kairo_glass"
    readonly property bool   is_studio:          style_architecture === "kairo_studio"
    readonly property bool   is_amoled:          style_architecture === "kairo_amoled"
    readonly property bool   tonal_containment:  is_expressive || is_amoled
    readonly property bool   expressive_motion:  is_expressive && animationsMode !== "reduced"

    readonly property string presetId:        String(cfg.presetId || "kairo_expressive")
    readonly property string surfaceTheme:    String(cfg.surfaceTheme || "obsidian")
    readonly property string surfaceMaterial: is_glass ? (String(cfg.surfaceMaterial || "liquid_glass") === "normal" ? "liquid_glass" : String(cfg.surfaceMaterial || "liquid_glass")) : (String(cfg.surfaceMaterial || "normal"))
    readonly property string borderStrength:  String(cfg.borderStrength || (tonal_containment ? "none" : "subtle"))
    readonly property string fontFamilyId:    String(cfg.fontFamilyId || (is_expressive ? "geometric" : "sans"))
    readonly property real   cornerRadius:    Number(cfg.cornerRadiusDp !== undefined ? cfg.cornerRadiusDp : (is_studio ? 6 : 18))

    // Geometry contract (snake_case) + backward-compatible aliases
    readonly property real   container_radius: is_studio ? 8 : (is_glass ? 22 : (is_amoled ? 18 : 22))
    readonly property real   card_radius:      is_studio ? Math.max(2, Math.min(10, cornerRadius)) : Math.max(12, Math.min(26, cornerRadius))
    readonly property real   control_radius:   is_studio ? Math.max(2, Math.min(8, cornerRadius * 0.75)) : Math.max(10, Math.min(20, cornerRadius * 0.85))
    readonly property real   pill_radius:      is_studio ? 6 : 999
    readonly property real   artwork_radius:   cornerRadius <= 0.5 ? 0 : (is_studio ? Math.max(2, Math.min(8, cornerRadius * 0.65)) : Math.max(8, Math.min(18, cornerRadius * 0.72)))

    readonly property real   cardRadius:      card_radius
    readonly property real   controlRadius:   control_radius
    readonly property real   artworkRadius:   artwork_radius

    readonly property string npLayoutStyle:     String(cfg.npLayoutStyle || "immersive_bleed")
    readonly property string npSeekbarStyle:    String(cfg.npSeekbarStyle || "smooth_pill")
    readonly property real   npSeekbarThickness: Number(cfg.npSeekbarThicknessDp !== undefined ? cfg.npSeekbarThicknessDp : 4)
    readonly property real   npArtworkScale:    Number(cfg.npArtworkScale !== undefined ? cfg.npArtworkScale : 1.0)
    readonly property real   npControlsScale:   Number(cfg.npControlsScale !== undefined ? cfg.npControlsScale : 1.0)
    readonly property real   npTextScale:       Number(cfg.npTextScale !== undefined ? cfg.npTextScale : 1.0)
    readonly property string npIconPack:        String(cfg.npIconPack || "rounded")
    readonly property string npBackgroundStyle: String(cfg.npBackgroundStyle || "blur_vivid")
    readonly property bool   npBlurReactive:    cfg.npBlurReactive !== undefined ? Boolean(cfg.npBlurReactive) : true
    readonly property bool   npParallaxEnabled: cfg.npParallaxEnabled !== undefined ? Boolean(cfg.npParallaxEnabled) : true
    readonly property real   npParallaxStrength: Number(cfg.npParallaxStrength !== undefined ? cfg.npParallaxStrength : 0.65)
    readonly property bool   npWaveformEnabled: cfg.npWaveformEnabled !== undefined ? Boolean(cfg.npWaveformEnabled) : true
    readonly property bool   npShowQualityBadge: cfg.npShowQualityBadge !== undefined ? Boolean(cfg.npShowQualityBadge) : true
    readonly property bool   npShowShuffleRepeat: cfg.npShowShuffleRepeat !== undefined ? Boolean(cfg.npShowShuffleRepeat) : true
    readonly property string npArtworkStyle:    String(cfg.npArtworkStyle || "rounded")
    readonly property string npPlayStyle:       String(cfg.npPlayStyle || "morphing_pill")
    readonly property real   npBlurIntensity:   Number(cfg.npBlurIntensity !== undefined ? cfg.npBlurIntensity : 0.85)
    readonly property real   glassTintLevel:    Number(cfg.glassTintLevel !== undefined ? cfg.glassTintLevel : 0.50)
    readonly property string listDensity:       String(cfg.listDensity || "comfortable")
    readonly property bool   showQualityBadges: cfg.showQualityBadges !== undefined ? Boolean(cfg.showQualityBadges) : true
    readonly property bool   showPlayingEqBars: cfg.showPlayingEqBars !== undefined ? Boolean(cfg.showPlayingEqBars) : true
    readonly property string animationsMode:    String(cfg.animationsMode || "expressive")

    readonly property int rowHeight: listDensity === "compact" ? 44 : (listDensity === "spacious" ? 60 : 52)
    readonly property int animMs:    animationsMode === "reduced" ? 0 : (is_studio ? 140 : (animationsMode === "subtle" ? 150 : 220))

    // ── Semantic 5-level Tonal Ladder (from C++20 OKLCH engine, NO onXxx props!) ──
    readonly property color bg:                          pal.bg || "#0f1014"
    readonly property color surface_container_low:       pal.surface_container_low || "#17181e"
    readonly property color surface_container:           pal.surface_container || "#1d1f27"
    readonly property color surface_container_high:      pal.surface_container_high || "#262934"
    readonly property color secondary_container:         pal.secondary_container || "#3a2d29"
    readonly property color text_on_secondary_container: pal.text_on_secondary_container || "#f5ede9"
    readonly property color text_on_accent:              pal.text_on_primary || "#111216"

    // Compatibility aliases mapped to the tonal ladder
    readonly property color surface:      surface_container
    readonly property color surfaceElev:  surface_container_high
    readonly property color borderSubtle: tonal_containment ? "transparent" : (pal.outline_subtle || "#262a34")
    readonly property color borderStrong: pal.outline_strong || "#3b4150"

    // Calibrated WCAG 2.2 AA+ text hierarchy
    readonly property color textPrimary:   pal.text_primary || "#f1efea"
    readonly property color textSecondary: pal.text_secondary || "#c2c6d1"
    readonly property color textMuted:     pal.text_muted || "#9ca2b0"

    // Protected audio semantics (always paired with redundant shape glyphs)
    readonly property color accentBitPerfect: "#38c976"
    readonly property color accentDsd:        "#e5b546"
    readonly property color accentPcm:        "#5ca8ff"
    readonly property color badgeHr:          "#e5b546"
    readonly property color badgeSq:          "#cf86e6"
    readonly property color accentWarning:    "#f26b3a"
    readonly property color accentError:      "#c92a2a"
    readonly property color accentErrorInk:   "#ff7a7a"

    readonly property color accent:       pal.primary || kairo.effectiveAccent
    readonly property color accentOnFill: text_on_accent

    // Adaptive luminance scrim for translucent materials
    readonly property real adaptiveScrimAlpha: {
        var yb = Math.max(0.0, Math.min(1.0, kairo.artworkLuminance))
        var base = Math.max(0.58, Math.min(0.86, 0.58 + 0.28 * Math.pow(yb, 0.6)))
        return Math.max(0.42, Math.min(0.95, base - 0.14 + glassTintLevel * 0.28))
    }

    // Typographic role invariant: displayFont only for big titles; uiFont for lists, tabs, controls
    readonly property string monoFont: "JetBrains Mono"
    readonly property string uiFont: {
        if (fontFamilyId === "geometric") return "Poppins"
        if (fontFamilyId === "mono") return "JetBrains Mono"
        return "IBM Plex Sans"
    }
    readonly property string displayFont: {
        switch (fontFamilyId) {
        case "geometric": return "Poppins"
        case "editorial": return "PT Serif"
        case "mono":      return "JetBrains Mono"
        case "cyber":     return "Chakra Petch"
        case "impact":    return "Russo One"
        case "pixel":     return "Silkscreen"
        case "arcade":    return "Press Start 2P"
        case "crt":       return "VT323"
        default:          return "IBM Plex Sans"
        }
    }
    readonly property real displayScale: {
        switch (fontFamilyId) {
        case "mono":   return 0.93
        case "pixel":  return 0.84
        case "arcade": return 0.72
        case "crt":    return 1.10
        case "impact": return 0.96
        default:       return 1.0
        }
    }

    // 4 Closed Style Architectures metadata
    readonly property var styleArchitectures: [
        {
            id: "kairo_expressive",
            name: "KAIRO Expressive",
            sub: "Contención tonal · Rail flotante · Píldoras",
            sub_en: "Tonal containment · Floating rail · Pills",
            bg: "#111216", low: "#191b22", mid: "#21242d", high: "#2b2f3b", acc: "#f26b3a", r: 18
        },
        {
            id: "kairo_glass",
            name: "KAIRO Liquid Glass",
            sub: "Cristal esmerilado · Scrim adaptativo · Aire",
            sub_en: "Frosted glass · Adaptive scrim · Airy",
            bg: "#0b0f19", low: "#111726", mid: "#151d2e", high: "#1e2940", acc: "#7ce8ff", r: 22
        },
        {
            id: "kairo_studio",
            name: "KAIRO Studio Pro",
            sub: "Neo-Hardware mate · Líneas 1 px · Precisión",
            sub_en: "Matte Neo-Hardware · 1px hairlines · Precision",
            bg: "#0d0e11", low: "#111317", mid: "#14161b", high: "#1c1f26", acc: "#e65c2e", r: 6
        },
        {
            id: "kairo_amoled",
            name: "KAIRO AMOLED",
            sub: "Negro puro #000 · Alto contraste · Nocturno",
            sub_en: "Pure black #000 · High contrast · Night",
            bg: "#000000", low: "#0b0c10", mid: "#12141a", high: "#1b1e27", acc: "#f1efea", r: 18
        }
    ]

    readonly property var glassLevels: [
        { id: "flat",    label: "Plano",      label_en: "Flat" },
        { id: "frosted", label: "Esmerilado", label_en: "Frosted" },
        { id: "liquid",  label: "Líquido",    label_en: "Liquid" }
    ]

    // Full catalog metadata (seeds & collections mapped to the 4 closed architectures)
    readonly property var masterWorldIds: ["kairo_expressive", "kairo_studio", "sunset_poster", "liquid_crystal", "warm_collector", "amoled"]
    readonly property var presetCategories: [
        { k: "all",        label: "Todos (35)" },
        { k: "innovative", label: "Inspiración" },
        { k: "modern",     label: "Moderno" },
        { k: "studio",     label: "Estudio Pro" },
        { k: "atmosphere", label: "Atmósfera" },
        { k: "cyber",      label: "Cyber & Brutal" },
        { k: "retro",      label: "8/16-Bit & Retro" }
    ]
    readonly property var presets: [
        { id:"kairo_expressive", cat:"modern",     name:"KAIRO Expressive",      sub:"Tonal · Rail · Píldoras",    bg:"#111216", surf:"#21242d", acc:"#f26b3a", r:18 },
        { id:"kairo_studio",     cat:"studio",     name:"KAIRO Estudio",         sub:"Obsidiana · Mate · Naranja", bg:"#0d0e11", surf:"#191b1f", acc:"#f26b3a", r:6  },
        { id:"sunset_poster",    cat:"innovative", name:"Atardecer Póster",      sub:"Full-bleed · Cristal",       bg:"#130d14", surf:"#291d2c", acc:"#ffaebc", r:22 },
        { id:"liquid_crystal",   cat:"innovative", name:"Cristal Líquido",       sub:"Refractivo · Parallax",      bg:"#0e141b", surf:"#1f2b38", acc:"#7ce8ff", r:22 },
        { id:"glossy_2000s",     cat:"innovative", name:"Cristal 2000s",         sub:"Brillo espejo · Translúc.",  bg:"#0a1424", surf:"#182a46", acc:"#38c6ff", r:16 },
        { id:"prism_iridescent", cat:"innovative", name:"Prisma Iridescente",    sub:"Borde espectral · Blur",     bg:"#0e0a1d", surf:"#211a3b", acc:"#b388ff", r:20 },
        { id:"amber_drawer",     cat:"innovative", name:"Tarjeta & Letras",      sub:"Cálido · Panel inferior",    bg:"#141210", surf:"#282420", acc:"#f4d06f", r:14 },
        { id:"analog_tape",      cat:"innovative", name:"Casete 1989",           sub:"Carretes vivos · Mono",      bg:"#121214", surf:"#23252a", acc:"#ff8c42", r:8  },
        { id:"modular_bento",    cat:"innovative", name:"Bento Estudio",         sub:"Bloques telemetría",         bg:"#181a1f", surf:"#2a2e38", acc:"#7ce8ff", r:16 },
        { id:"hairline_nordic",  cat:"innovative", name:"Trazo Nórdico",         sub:"Línea fina · Puntos",        bg:"#000000", surf:"#15161a", acc:"#e8ecf2", r:12 },
        { id:"glass_vinyl",      cat:"innovative", name:"Vinilo Cristal",        sub:"Disco giratorio · Menta",    bg:"#101015", surf:"#252732", acc:"#7fffd4", r:20 },
        { id:"expressive",       cat:"modern",     name:"Material Orgánico",     sub:"Suave · Cápsula viva",       bg:"#0d0e11", surf:"#1c1f26", acc:"#f26b3a", r:18 },
        { id:"frosted_glass",    cat:"modern",     name:"Cristal Translúcido",   sub:"Blur total · Carmesí",       bg:"#101015", surf:"#252732", acc:"#ff4d6d", r:16 },
        { id:"acrylic_mica",     cat:"modern",     name:"Mica & Acrílico",       sub:"Plano frío · Cielo",         bg:"#14171e", surf:"#262c3a", acc:"#60cdff", r:8  },
        { id:"one_reach",        cat:"modern",     name:"Alcance Curvo",         sub:"Espacioso · Redondo",        bg:"#000000", surf:"#15161a", acc:"#3e91ff", r:24 },
        { id:"dot_matrix",       cat:"modern",     name:"Matriz Monocroma",      sub:"Mono · Alto contraste",      bg:"#000000", surf:"#15161a", acc:"#e52421", r:20 },
        { id:"braun",            cat:"studio",     name:"Consola Táctica",       sub:"Recto · Instrumento",        bg:"#121214", surf:"#23252a", acc:"#e65c2e", r:4  },
        { id:"pure_utility",     cat:"studio",     name:"Compacto Precisión",    sub:"Ultra-denso · Sobrio",       bg:"#181a1f", surf:"#2a2e38", acc:"#a8b5c8", r:2  },
        { id:"warm_collector",   cat:"studio",     name:"Galería Vinilo",        sub:"Espresso · Disco",           bg:"#141210", surf:"#282420", acc:"#e5b546", r:10 },
        { id:"emerald",          cat:"studio",     name:"Cabina Mastering",      sub:"Equilibrado · Verde",        bg:"#121214", surf:"#23252a", acc:"#38c976", r:12 },
        { id:"amoled",           cat:"atmosphere", name:"Tinta OLED Pura",       sub:"Negro puro · Nocturno",      bg:"#000000", surf:"#15161a", acc:"#ffffff", r:18 },
        { id:"ocean",            cat:"atmosphere", name:"Océano Profundo",       sub:"Azul noche · Glow",          bg:"#0b0f19", surf:"#1a2236", acc:"#56b4ff", r:18 },
        { id:"velvet",           cat:"atmosphere", name:"Terciopelo Nocturno",   sub:"Ciruela · Disco",            bg:"#130d14", surf:"#291d2c", acc:"#ff8ab8", r:22 },
        { id:"tactical_hud",     cat:"cyber",      name:"HUD Táctico",           sub:"Grid neón · Cian",           bg:"#070b12", surf:"#152236", acc:"#00f0ff", r:3  },
        { id:"cyber_2099",       cat:"cyber",      name:"Distrito Neón",         sub:"Amarillo ácido · HUD",       bg:"#080510", surf:"#1c1238", acc:"#fcee0a", r:2  },
        { id:"acid_brutal",      cat:"cyber",      name:"Ácido Brutalista",      sub:"0px · Lima extremo",         bg:"#000000", surf:"#15161a", acc:"#ccff00", r:0  },
        { id:"mech_cockpit",     cat:"cyber",      name:"Cabina Mecha",          sub:"Naranja · Grid",             bg:"#121214", surf:"#23252a", acc:"#ff6b00", r:2  },
        { id:"blood_moon",       cat:"cyber",      name:"Carmesí Extremo",       sub:"Impacto · Láser rojo",       bg:"#000000", surf:"#15161a", acc:"#ff0f39", r:2  },
        { id:"crimson_phantom",  cat:"cyber",      name:"Estilizado Urbano",     sub:"Corte recto · Escarlata",    bg:"#000000", surf:"#15161a", acc:"#ff2a42", r:4  },
        { id:"pixel_8bit",       cat:"retro",      name:"Cartucho 8-Bit",        sub:"0px · Pixel puro",           bg:"#000000", surf:"#15161a", acc:"#ff3864", r:0  },
        { id:"arcade_16bit",     cat:"retro",      name:"Arcade 16-Bit",         sub:"Azul gabinete · Dorado",     bg:"#070b1e", surf:"#182457", acc:"#ffd13b", r:2  },
        { id:"crt_phosphor",     cat:"retro",      name:"Terminal CRT",          sub:"Fósforo verde · Scanlines",  bg:"#030a05", surf:"#0e2414", acc:"#00ff66", r:0  },
        { id:"handheld_retro",   cat:"retro",      name:"Consola Portátil",      sub:"Verde LCD · Retro",          bg:"#0d1410", surf:"#1e2f25", acc:"#b8e986", r:8  },
        { id:"vapor_drive",      cat:"retro",      name:"Turbo 1984",            sub:"Magenta · Grid neón",        bg:"#080510", surf:"#1c1238", acc:"#ff2ec4", r:6  },
        { id:"synth_arcade",     cat:"retro",      name:"Neón Nocturno",         sub:"Índigo · Violeta",           bg:"#0d0a1a", surf:"#221b3d", acc:"#c77dff", r:16 }
    ]

    readonly property var surfaceWorlds: [
        { id:"obsidian", name:"Obsidiana" }, { id:"amoled", name:"OLED Puro" }, { id:"graphite", name:"Grafito" },
        { id:"slate", name:"Pizarra" }, { id:"espresso", name:"Espresso" }, { id:"midnight", name:"Azul Noche" },
        { id:"frosted", name:"Cristal" }, { id:"mica", name:"Mica" }, { id:"plum", name:"Ciruela" },
        { id:"indigo", name:"Índigo" }, { id:"cyber", name:"Cibernético" }, { id:"forest", name:"Bosque" },
        { id:"neon_void", name:"Vacío Neón" }, { id:"arcade_navy", name:"Azul Arcade" }, { id:"crt_green", name:"Fósforo CRT" }
    ]
    readonly property var materials: [
        { id:"normal", name:"Mate" }, { id:"liquid_glass", name:"Liquid Glass" },
        { id:"glossy_2000s", name:"Cristal 2000s" }, { id:"frosted_acrylic", name:"Acrílico" },
        { id:"smoked_glass", name:"Ahumado" }, { id:"holo_prism", name:"Prisma" }
    ]
    readonly property var fonts: [
        { id:"sans", name:"Moderna" }, { id:"geometric", name:"Geométrica" }, { id:"editorial", name:"Editorial" },
        { id:"mono", name:"Técnica Mono" }, { id:"cyber", name:"Cyber Sci-Fi" }, { id:"impact", name:"Brutalista" },
        { id:"pixel", name:"Pixel 8-Bit" }, { id:"arcade", name:"Arcade 16-Bit" }, { id:"crt", name:"Terminal CRT" }
    ]
    readonly property var iconPacks: [
        { id:"rounded", name:"Redondo" }, { id:"outlined", name:"Contorno" }, { id:"sharp", name:"Afilado" },
        { id:"bold_glyph", name:"Sólido" }, { id:"wire_minimal", name:"Fino" }, { id:"split_capsule", name:"Cápsula" },
        { id:"pixel_retro", name:"Pixel" }, { id:"tonal_boxes", name:"Modular" }
    ]
    readonly property var npLayouts: [
        { id:"immersive_bleed", name:"Póster" }, { id:"tonal_poster", name:"Editorial" },
        { id:"sheet_drawer", name:"Tarjeta" }, { id:"classic_card", name:"Clásico" },
        { id:"vinyl_stage", name:"Vinilo" }, { id:"cassette_deck", name:"Casete 1989" },
        { id:"bento_studio", name:"Bento" }, { id:"compact_deck", name:"Consola" },
        { id:"cyber_hud", name:"HUD Cyber" }, { id:"pixel_retro", name:"Retro 8-Bit" }
    ]
    readonly property var seekbarStyles: [
        { id:"smooth_pill", name:"Píldora" }, { id:"pill_stem", name:"Tallo" }, { id:"dotted_rail", name:"Puntos" },
        { id:"squiggly_wave", name:"Onda Viva" }, { id:"needle_bar", name:"Aguja" }, { id:"segmented_bars", name:"Segmentos" },
        { id:"pixel_blocks", name:"Bloques" }, { id:"neon_glow", name:"Neón" }, { id:"dual_wave", name:"Doble Onda" },
        { id:"vu_leds", name:"LED VU" }, { id:"gradient_ribbon", name:"Cinta" }, { id:"retro_track", name:"Casete" }
    ]
    readonly property var accentSwatches: [
        "#F26B3A", "#C2C4F8", "#56B4FF", "#38C976", "#E5B546",
        "#FF8AB8", "#B388FF", "#00F0FF", "#FF2A42", "#B8E986"
    ]
    readonly property var npBackgroundStyles: [
        { id:"blur_vivid", name:"Blur Vivo" }, { id:"blur", name:"Blur Suave" },
        { id:"gradient", name:"Gradiente" }, { id:"amoled_pure", name:"OLED Puro" },
        { id:"cyber_grid", name:"Grid Cyber" }, { id:"crt_scanlines", name:"Scanlines" }
    ]
    readonly property var npArtworkStyles: [
        { id:"rounded", name:"Redonda" }, { id:"square", name:"Recta" },
        { id:"glow", name:"Glow" }, { id:"circle", name:"Circular" }
    ]
    readonly property var npPlayStyles: [
        { id:"morphing_pill", name:"Morphing" }, { id:"circle", name:"Círculo" },
        { id:"block", name:"Bloque" }, { id:"minimal_icon", name:"Solo Ícono" }
    ]
    readonly property var borderStrengths: [
        { id:"none", name:"Sin borde" }, { id:"subtle", name:"Sutil" }, { id:"strong", name:"Fuerte" }
    ]
    readonly property var animationModes: [
        { id:"expressive", name:"Expresiva" }, { id:"subtle", name:"Sutil" }, { id:"reduced", name:"Reducida" }
    ]

    // Complete localized UI dictionary (zero bilingual leakage across ES/EN/PT/FR)
    readonly property var i18n: ({
        es: {
            search:"Buscar", home:"Inicio", library:"BIBLIOTECA", recent:"Agregados rec.",
            artists:"Artistas", albums:"Álbumes", songs:"Canciones", genres:"Géneros",
            composers:"Compositores", folders:"Carpetas", quality:"DSD / Hi-Res",
            collections:"COLECCIONES", favorites:"Favoritos", playlists:"Playlists",
            radio:"Radio", network:"Red", repos:"Repos / NAS", devices:"Dispositivos",
            telegram:"Telegram", audio:"AUDIO", dac:"DAC & Salida", eq:"Ecualizador",
            design:"Diseño", settings:"Ajustes", not_playing:"Sin reproducción",
            ready_bp:"Listo Bit-Perfect", lyrics:"Letras", queue:"Cola", vu:"VU",
            no_lyrics:"Sin letras sincronizadas", search_lrclib:"Buscar en LRCLIB",
            clear:"Limpiar", up_next:"A CONTINUACIÓN",
            shuffle_hifi:"Aleatorio Hi-Fi", add_folder:"Añadir carpeta", open_file:"Abrir archivo",
            play_all:"Reproducir", shuffle:"Aleatorio", back:"Volver", sort:"Orden",
            songs_count:"canciones", empty_lib_title:"Tu biblioteca Hi-Fi está lista",
            empty_lib_sub:"Añade tus carpetas FLAC, DSD, SACD ISO o WAV para escuchar en Bit-Perfect.",
            restore:"Restaurar", architectures:"ARQUITECTURAS DE ESTILO", glass_level:"NIVEL DE CRISTAL",
            refresh:"Refrescar", save_profile:"Guardar perfil", apply:"Aplicar",
            panel_right:"Panel derecho", sidebar_toggle:"Alternar barra lateral",
            showcase_title:"Laboratorio de Componentes KAIRO"
        },
        en: {
            search:"Search", home:"Home", library:"LIBRARY", recent:"Recently Added",
            artists:"Artists", albums:"Albums", songs:"Songs", genres:"Genres",
            composers:"Composers", folders:"Folders", quality:"DSD / Hi-Res",
            collections:"COLLECTIONS", favorites:"Favorites", playlists:"Playlists",
            radio:"Radio", network:"Network", repos:"Repos / NAS", devices:"Devices",
            telegram:"Telegram", audio:"AUDIO", dac:"DAC & Output", eq:"Equalizer",
            design:"Design", settings:"Settings", not_playing:"Not Playing",
            ready_bp:"Bit-Perfect Ready", lyrics:"Lyrics", queue:"Queue", vu:"VU",
            no_lyrics:"No synced lyrics", search_lrclib:"Search LRCLIB",
            clear:"Clear", up_next:"UP NEXT",
            shuffle_hifi:"Hi-Fi Shuffle", add_folder:"Add Folder", open_file:"Open File",
            play_all:"Play All", shuffle:"Shuffle", back:"Back", sort:"Sort",
            songs_count:"songs", empty_lib_title:"Your Hi-Fi library is ready",
            empty_lib_sub:"Add your FLAC, DSD, SACD ISO or WAV folders for Bit-Perfect playback.",
            restore:"Restore", architectures:"STYLE ARCHITECTURES", glass_level:"GLASS LEVEL",
            refresh:"Refresh", save_profile:"Save Profile", apply:"Apply",
            panel_right:"Right panel", sidebar_toggle:"Toggle sidebar",
            showcase_title:"KAIRO Component Showcase"
        },
        pt: {
            search:"Buscar", home:"Início", library:"BIBLIOTECA", recent:"Adicionados rec.",
            artists:"Artistas", albums:"Álbuns", songs:"Músicas", genres:"Gêneros",
            composers:"Compositores", folders:"Pastas", quality:"DSD / Hi-Res",
            collections:"COLEÇÕES", favorites:"Favoritos", playlists:"Playlists",
            radio:"Rádio", network:"Rede", repos:"Repos / NAS", devices:"Dispositivos",
            telegram:"Telegram", audio:"ÁUDIO", dac:"DAC & Saída", eq:"Equalizador",
            design:"Design", settings:"Ajustes", not_playing:"Nada tocando",
            ready_bp:"Pronto Bit-Perfect", lyrics:"Letras", queue:"Fila", vu:"VU",
            no_lyrics:"Sem letras sincronizadas", search_lrclib:"Buscar no LRCLIB",
            clear:"Limpar", up_next:"A SEGUIR",
            shuffle_hifi:"Aleatório Hi-Fi", add_folder:"Adicionar pasta", open_file:"Abrir arquivo",
            play_all:"Reproduzir", shuffle:"Aleatório", back:"Voltar", sort:"Ordem",
            songs_count:"músicas", empty_lib_title:"Sua biblioteca Hi-Fi está pronta",
            empty_lib_sub:"Adicione suas pastas FLAC, DSD, SACD ISO ou WAV para ouvir em Bit-Perfect.",
            restore:"Restaurar", architectures:"ARQUITETURAS DE ESTILO", glass_level:"NÍVEL DE VIDRO",
            refresh:"Atualizar", save_profile:"Salvar perfil", apply:"Aplicar",
            panel_right:"Painel direito", sidebar_toggle:"Alternar barra lateral",
            showcase_title:"Laboratório de Componentes KAIRO"
        },
        fr: {
            search:"Rechercher", home:"Accueil", library:"BIBLIOTHÈQUE", recent:"Ajouts récents",
            artists:"Artistes", albums:"Albums", songs:"Titres", genres:"Genres",
            composers:"Compositeurs", folders:"Dossiers", quality:"DSD / Hi-Res",
            collections:"COLLECTIONS", favorites:"Favoris", playlists:"Playlists",
            radio:"Radio", network:"Réseau", repos:"Dépôts / NAS", devices:"Appareils",
            telegram:"Telegram", audio:"AUDIO", dac:"DAC & Sortie", eq:"Égaliseur",
            design:"Design", settings:"Réglages", not_playing:"Aucune lecture",
            ready_bp:"Prêt Bit-Perfect", lyrics:"Paroles", queue:"File", vu:"VU",
            no_lyrics:"Aucune parole synchronisée", search_lrclib:"Rechercher sur LRCLIB",
            clear:"Vider", up_next:"À SUIVRE",
            shuffle_hifi:"Aléatoire Hi-Fi", add_folder:"Ajouter dossier", open_file:"Ouvrir fichier",
            play_all:"Lire tout", shuffle:"Aléatoire", back:"Retour", sort:"Tri",
            songs_count:"titres", empty_lib_title:"Votre bibliothèque Hi-Fi est prête",
            empty_lib_sub:"Ajoutez vos dossiers FLAC, DSD, SACD ISO ou WAV en Bit-Perfect.",
            restore:"Restaurer", architectures:"ARCHITECTURES DE STYLE", glass_level:"NIVEAU DE VERRE",
            refresh:"Actualiser", save_profile:"Enregistrer profil", apply:"Appliquer",
            panel_right:"Panneau droit", sidebar_toggle:"Basculer barre latérale",
            showcase_title:"Vitrine des Composants KAIRO"
        }
    })

    function tr(key) {
        var lang = kairo.language || "es"
        var tbl = i18n[lang] || i18n["es"]
        return tbl[key] || i18n["es"][key] || key
    }

    function qualityGlyph(tier, isDsd) {
        if (isDsd) return "◆"
        if (tier === "HR") return "▲"
        if (tier === "SQ") return "●"
        return ""
    }
}
