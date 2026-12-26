// ═══════════════════════════════════════════════════════════════════════
// KAIRO i18n — Sistema ligero y extensible de idiomas
// Para agregar un nuevo idioma: añade 1 entrada a I18N_LANGS y 1 bloque
// en I18N_STRINGS con las mismas claves. Sin librerías ni compilación.
// ═══════════════════════════════════════════════════════════════════════
(function () {
  const I18N_LANGS = [
    { code: 'en', label: 'English' },
    { code: 'es', label: 'Español' },
    { code: 'pt', label: 'Português' },
    { code: 'fr', label: 'Français' },
  ];

  const I18N_STRINGS = {
    es: {
      nav_search: 'Buscar',
      nav_home: 'Inicio',
    nav_radio: 'Radio',
      nav_library: 'Biblioteca',
      nav_recent: 'Agregados rec.',
      nav_artists: 'Artistas',
      nav_albums: 'Álbumes',
      nav_songs: 'Canciones',
      nav_genres: 'Géneros',
      nav_composers: 'Compositores',
      nav_folders: 'Carpetas',
      nav_quality: 'DSD / Hi-Res',
      nav_collections: 'Colecciones',
      nav_favorites: 'Favoritos',
      nav_playlists: 'Playlists',
      nav_repos: 'Repositorios',
      nav_devices: 'Dispositivos',
      nav_dac_eq: 'DAC & EQ',
      np_album: 'Álbum',
      np_lyrics: 'Letras',
      np_queue: 'A continuación',
      lang_title: 'Idioma de la aplicación',
      lang_sub: 'Cambia el idioma de la interfaz al instante sin reiniciar',
      dyn_accent_title: 'Acento dinámico de carátula',
      dyn_accent_sub: 'Tiñe botones, barras y controles con el color dominante del álbum actual',
      lyrics_style_title: 'Estilo de letras sincronizadas',
      lyrics_style_sub: 'Dinámico anima letra por letra con escala; Básico resalta solo la línea activa',
      lyrics_dynamic: 'Dinámico',
      lyrics_basic: 'Básico',
      obi_title: 'Bandas Obi japonesas en álbumes (DSD / HR / SQ)',
      obi_sub: 'Muestra u oculta las tiras de papel vintage japonés en las carátulas',
      autoeq_hdr: 'AutoEQ — Buscador por Modelo de Audífonos / IEMs',
      autoeq_search: 'Buscar perfiles',
      autoeq_import_txt: 'Pegar .txt',
      peq_hdr: 'Ecualizador Paramétrico 64-bit (RBJ Biquad Studio)',
      peq_load_apo: 'Cargar .txt (APO)',
      peq_export_apo: 'Exportar .txt',
      peq_auto_headroom: 'Auto-Headroom',
      peq_bypass: 'BYPASS TOTAL — RUTA BIT-PERFECT PURA',
      peq_band_on: 'BANDA: ON',
      peq_band_off: 'BANDA: OFF',
      connect_title: 'Dispositivos (KAIRO Connect)',
      connect_sub: 'Control bidireccional Android ↔ PC en tu Wi-Fi.',
      lang_changed: 'Idioma actualizado',
    },
    en: {
      nav_search: 'Search',
      nav_home: 'Home',
    nav_radio: 'Radio',
      nav_library: 'Library',
      nav_recent: 'Recently Added',
      nav_artists: 'Artists',
      nav_albums: 'Albums',
      nav_songs: 'Songs',
      nav_genres: 'Genres',
      nav_composers: 'Composers',
      nav_folders: 'Folders',
      nav_quality: 'DSD / Hi-Res',
      nav_collections: 'Collections',
      nav_favorites: 'Favorites',
      nav_playlists: 'Playlists',
      nav_repos: 'Repositories',
      nav_devices: 'Devices',
      nav_dac_eq: 'DAC & EQ',
      np_album: 'Album',
      np_lyrics: 'Lyrics',
      np_queue: 'Up Next',
      lang_title: 'App Language',
      lang_sub: 'Switch interface language instantly without restarting',
      dyn_accent_title: 'Dynamic Cover Accent',
      dyn_accent_sub: 'Tints buttons, bars, and controls with the current album color',
      lyrics_style_title: 'Synced Lyrics Style',
      lyrics_style_sub: 'Dynamic animates letter-by-letter; Basic highlights only the active line',
      lyrics_dynamic: 'Dynamic',
      lyrics_basic: 'Basic',
      obi_title: 'Japanese Obi Strips on Albums (DSD / HR / SQ)',
      obi_sub: 'Show or hide vintage Japanese paper strips on album artwork',
      autoeq_hdr: 'AutoEQ — Headphone / IEM Profile Finder',
      autoeq_search: 'Search Profiles',
      autoeq_import_txt: 'Paste .txt',
      peq_hdr: '64-bit Parametric Equalizer (RBJ Biquad Studio)',
      peq_load_apo: 'Load .txt (APO)',
      peq_export_apo: 'Export .txt',
      peq_auto_headroom: 'Auto-Headroom',
      peq_bypass: 'FULL BYPASS — PURE BIT-PERFECT PATH',
      peq_band_on: 'BAND: ON',
      peq_band_off: 'BAND: OFF',
      connect_title: 'Devices (KAIRO Connect)',
      connect_sub: 'Bidirectional Android ↔ PC control over your Wi-Fi.',
      lang_changed: 'Language updated',
    },
    pt: {
      nav_search: 'Buscar',
      nav_home: 'Início',
    nav_radio: 'Rádio',
      nav_library: 'Biblioteca',
      nav_recent: 'Adicionados rec.',
      nav_artists: 'Artistas',
      nav_albums: 'Álbuns',
      nav_songs: 'Músicas',
      nav_genres: 'Gêneros',
      nav_composers: 'Compositores',
      nav_folders: 'Pastas',
      nav_quality: 'DSD / Hi-Res',
      nav_collections: 'Coleções',
      nav_favorites: 'Favoritos',
      nav_playlists: 'Playlists',
      nav_repos: 'Repositórios',
      nav_devices: 'Dispositivos',
      nav_dac_eq: 'DAC & EQ',
      np_album: 'Álbum',
      np_lyrics: 'Letras',
      np_queue: 'A seguir',
      lang_title: 'Idioma do aplicativo',
      lang_sub: 'Mude o idioma da interface instantaneamente sem reiniciar',
      dyn_accent_title: 'Cor de destaque dinâmica',
      dyn_accent_sub: 'Adapta botões, barras e controles à cor dominante do álbum atual',
      lyrics_style_title: 'Estilo de letras sincronizadas',
      lyrics_style_sub: 'Dinâmico anima letra por letra; Básico destaca apenas a linha ativa',
      lyrics_dynamic: 'Dinâmico',
      lyrics_basic: 'Básico',
      obi_title: 'Faixas Obi japonesas nos álbuns (DSD / HR / SQ)',
      obi_sub: 'Mostra ou oculta as faixas de papel vintage japonês nas capas',
      autoeq_hdr: 'AutoEQ — Busca por Modelo de Fone / IEM',
      autoeq_search: 'Buscar perfis',
      autoeq_import_txt: 'Colar .txt',
      peq_hdr: 'Equalizador Paramétrico 64-bit (RBJ Biquad Studio)',
      peq_load_apo: 'Carregar .txt (APO)',
      peq_export_apo: 'Exportar .txt',
      peq_auto_headroom: 'Auto-Headroom',
      peq_bypass: 'BYPASS TOTAL — ROTA BIT-PERFECT PURA',
      peq_band_on: 'BANDA: ON',
      peq_band_off: 'BANDA: OFF',
      connect_title: 'Dispositivos (KAIRO Connect)',
      connect_sub: 'Controle bidirecional Android ↔ PC no seu Wi-Fi.',
      lang_changed: 'Idioma atualizado',
    },
    fr: {
      nav_search: 'Rechercher',
      nav_home: 'Accueil',
    nav_radio: 'Radio',
      nav_library: 'Bibliothèque',
      nav_recent: 'Ajouts récents',
      nav_artists: 'Artistes',
      nav_albums: 'Albums',
      nav_songs: 'Titres',
      nav_genres: 'Genres',
      nav_composers: 'Compositeurs',
      nav_folders: 'Dossiers',
      nav_quality: 'DSD / Hi-Res',
      nav_collections: 'Collections',
      nav_favorites: 'Favoris',
      nav_playlists: 'Playlists',
      nav_repos: 'Dépôts',
      nav_devices: 'Appareils',
      nav_dac_eq: 'DAC & EQ',
      np_album: 'Album',
      np_lyrics: 'Paroles',
      np_queue: 'À suivre',
      lang_title: "Langue de l'application",
      lang_sub: "Changez la langue de l'interface instantanément sans redémarrer",
      dyn_accent_title: 'Accent dynamique de pochette',
      dyn_accent_sub: "Teinte les boutons et contrôles avec la couleur dominante de l'album",
      lyrics_style_title: 'Style des paroles synchronisées',
      lyrics_style_sub: 'Dynamique anime lettre par lettre ; Basique surligne la ligne active',
      lyrics_dynamic: 'Dynamique',
      lyrics_basic: 'Basique',
      obi_title: 'Bandes Obi japonaises sur les albums (DSD / HR / SQ)',
      obi_sub: 'Afficher ou masquer les bandes papier japonaises vintage sur les pochettes',
      autoeq_hdr: 'AutoEQ — Recherche de Casque / IEM',
      autoeq_search: 'Rechercher',
      autoeq_import_txt: 'Coller .txt',
      peq_hdr: 'Égaliseur Paramétrique 64-bit (RBJ Biquad Studio)',
      peq_load_apo: 'Charger .txt (APO)',
      peq_export_apo: 'Exporter .txt',
      peq_auto_headroom: 'Auto-Headroom',
      peq_bypass: 'BYPASS TOTAL — CHEMIN BIT-PERFECT PUR',
      peq_band_on: 'BANDE : ON',
      peq_band_off: 'BANDE : OFF',
      connect_title: 'Appareils (KAIRO Connect)',
      connect_sub: 'Contrôle bidirectionnel Android ↔ PC sur votre Wi-Fi.',
      lang_changed: 'Langue mise à jour',
    },
  };

  function detectLang() {
    const saved = localStorage.getItem('kairo_lang');
    if (saved && I18N_STRINGS[saved]) return saved;
    return 'en';
  }

  let currentLang = detectLang();

  window.I18N_LANGS = I18N_LANGS;
  window.I18N_STRINGS = I18N_STRINGS;
  window.getLang = () => currentLang;
  window.setLang = (code) => {
    if (!I18N_STRINGS[code]) return;
    currentLang = code;
    localStorage.setItem('kairo_lang', code);
    window.applyStaticI18n();
  };
  window.t = (key, fallback) => {
    const dict = I18N_STRINGS[currentLang] || I18N_STRINGS.en;
    return dict[key] ?? I18N_STRINGS.en[key] ?? fallback ?? key;
  };
  window.applyStaticI18n = () => {
    document.querySelectorAll('[data-i18n]').forEach((el) => {
      el.textContent = window.t(el.getAttribute('data-i18n'), el.textContent);
    });
    document.querySelectorAll('[data-i18n-placeholder]').forEach((el) => {
      el.setAttribute('placeholder', window.t(el.getAttribute('data-i18n-placeholder'), el.getAttribute('placeholder') || ''));
    });
    document.querySelectorAll('[data-i18n-title]').forEach((el) => {
      el.setAttribute('title', window.t(el.getAttribute('data-i18n-title'), el.getAttribute('title') || ''));
    });
  };
})();
