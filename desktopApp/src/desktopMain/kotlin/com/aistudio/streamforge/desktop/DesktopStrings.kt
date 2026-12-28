package com.aistudio.streamforge.desktop

/** Complete desktop localization mirroring Android's StreamForgeStrings (IT / EN / ES / FR). */
interface DesktopStrings {
    val code: String
    val displayName: String
    val appName: String
    val home: String
    val search: String
    val continueWatching: String
    val favorites: String
    val settings: String
    val back: String
    val confirm: String
    val cancel: String
    val retry: String
    val close: String
    val ready: String
    val loading: String

    // Home
    val heroSubtitle: String
    val watchNow: String
    val details: String
    val searchCta: String
    val recommendedForYou: String
    val trendingSeries: String
    val trendingMovies: String
    val actionMovies: String
    val comedyMovies: String
    val homeLoadError: String

    // Continue / Favorites
    val resumeLabel: String
    val remainingPrefix: String
    val noContinueTitle: String
    val noContinueDesc: String
    val noFavoritesTitle: String
    val noFavoritesDesc: String
    val remove: String

    // Search
    val searchTitle: String
    val searchHint: String
    val searchButton: String
    val searching: String
    val searchNoResults: String
    val searchError: String
    val recentSearches: String
    val clearRecent: String
    val popularSuggestions: String
    val providerLabel: String
    val resultsCount: (Int) -> String

    // Details
    val detailsTitle: String
    val seasons: String
    val episodes: String
    val playMovie: String
    val resumeEpisode: (Int, Int) -> String
    val addFavorite: String
    val removeFavorite: String
    val copyLink: String
    val copySeasonLinks: String
    val linkCopied: String
    val seasonLinksCopied: String
    val loadingDetails: String
    val resolvingStream: String
    val audioVersion: String
    val synopsis: String
    val noSynopsis: String
    val playbackUnavailable: String

    // Player
    val zoomFit: String
    val zoomFill: String
    val subtitlesOff: String
    val audioPrefix: String
    val subPrefix: String
    val nextEpisode: String
    val shortcutsHint: String
    val mpvFailed: String
    val retryMpv: String

    // Settings
    val settingsTitle: String
    val languageSection: String
    val appLanguageTitle: String
    val audioLanguageTitle: String
    val subtitleLanguageTitle: String
    val tmdbKeyTitle: String
    val tmdbKeyHint: String
    val saveKey: String
    val keySaved: String
    val updatesSection: String
    val updateDesc: String
    val updateNow: String
    val updateSuccess: String
    val updateError: String
    val dataSection: String
    val restartOnboarding: String
    val clearHistory: String
    val clearHistoryConfirm: String
    val historyCleared: String
    val versionLabel: String

    // Startup update screen
    val updateChecking: String
    val updateAvailableTitle: String
    val updateLater: String
    val updateInstallNow: String
    val updateDownloading: String
    val updateInstall: String
    val updatePreservedNote: String
    val updateWhatsNew: String
    val updateErrorTitle: String
    val updateRetry: String

    // Onboarding
    val onboarding1Title: String
    val onboarding1Desc: String
    val onboarding2Title: String
    val onboarding2Desc: String
    val onboarding3Title: String
    val onboarding3Desc: String
    val onboardingSkip: String
    val onboardingNext: String
    val onboardingStart: String
}

object DesktopItalianStrings : DesktopStrings {
    override val code = "it"
    override val displayName = "Italiano"
    override val appName = "StreamForge"
    override val home = "Home"
    override val search = "Cerca"
    override val continueWatching = "Continua"
    override val favorites = "Preferiti"
    override val settings = "Impostazioni"
    override val back = "Indietro"
    override val confirm = "Conferma"
    override val cancel = "Annulla"
    override val retry = "Riprova"
    override val close = "Chiudi"
    override val ready = "Pronto"
    override val loading = "Caricamento…"

    override val heroSubtitle = "In tendenza questa settimana"
    override val watchNow = "Guarda ora"
    override val details = "Dettagli"
    override val searchCta = "Esplora catalogo"
    override val recommendedForYou = "Consigliati per te"
    override val trendingSeries = "Serie TV del momento"
    override val trendingMovies = "Film del momento"
    override val actionMovies = "Azione"
    override val comedyMovies = "Commedia"
    override val homeLoadError = "Impossibile caricare la Home. Verifica connessione o chiave TMDB."

    override val resumeLabel = "Riprendi visione"
    override val remainingPrefix = "Mancano"
    override val noContinueTitle = "Nessun titolo in corso"
    override val noContinueDesc = "Avvia un film o una serie dalla scheda Cerca per riprenderlo esattamente da dove hai lasciato."
    override val noFavoritesTitle = "Ancora nessun preferito"
    override val noFavoritesDesc = "Salva i tuoi titoli preferiti con l'icona del cuore nella pagina dettagli o dalla ricerca."
    override val remove = "Rimuovi"

    override val searchTitle = "Ricerca"
    override val searchHint = "Cerca film, serie TV o anime…"
    override val searchButton = "Cerca"
    override val searching = "Ricerca in corso…"
    override val searchNoResults = "Nessun risultato trovato. Prova un altro titolo o provider."
    override val searchError = "Errore durante la ricerca"
    override val recentSearches = "Ricerche recenti"
    override val clearRecent = "Svuota"
    override val popularSuggestions = "Popolari ora"
    override val providerLabel = "Provider"
    override val resultsCount: (Int) -> String = { "$it risultati" }

    override val detailsTitle = "Dettagli"
    override val seasons = "Stagioni"
    override val episodes = "Episodi"
    override val playMovie = "Riproduci film"
    override val resumeEpisode: (Int, Int) -> String = { s, e -> "Riprendi S$s · E$e" }
    override val addFavorite = "Salva nei preferiti"
    override val removeFavorite = "Nei preferiti"
    override val copyLink = "Copia link"
    override val copySeasonLinks = "Copia tutta la stagione"
    override val linkCopied = "Link copiato negli appunti!"
    override val seasonLinksCopied = "Link stagione copiati negli appunti!"
    override val loadingDetails = "Caricamento dettagli…"
    override val resolvingStream = "Risoluzione stream…"
    override val audioVersion = "Versione catalogo"
    override val synopsis = "Trama"
    override val noSynopsis = "Nessuna trama disponibile per questo titolo."
    override val playbackUnavailable = "Riproduzione non disponibile"

    override val zoomFit = "Adatta"
    override val zoomFill = "Riempi"
    override val subtitlesOff = "Sottotitoli: Off"
    override val audioPrefix = "Audio"
    override val subPrefix = "Sub"
    override val nextEpisode = "Prossimo"
    override val shortcutsHint = "Spazio: Play/Pausa · ←/→: ±10s · ↑/↓: Volume · F: Schermo intero · Z: Zoom · M: Muto"
    override val mpvFailed = "MPV non è riuscito ad avviarsi"
    override val retryMpv = "Riprova MPV"

    override val settingsTitle = "Impostazioni"
    override val languageSection = "Lingua e contenuti"
    override val appLanguageTitle = "Lingua app (titoli e trame)"
    override val audioLanguageTitle = "Lingua audio predefinita (StreamingCommunity)"
    override val subtitleLanguageTitle = "Sottotitoli predefiniti"
    override val tmdbKeyTitle = "Chiave API TMDB (opzionale)"
    override val tmdbKeyHint = "Inserisci una chiave TMDB personale"
    override val saveKey = "Salva chiave"
    override val keySaved = "Chiave TMDB salvata!"
    override val updatesSection = "Provider e domini"
    override val updateDesc = "Aggiorna i domini dei siti e le impostazioni API quando un provider non risponde."
    override val updateNow = "Aggiorna domini ora"
    override val updateSuccess = "Domini aggiornati con successo."
    override val updateError = "Aggiornamento non riuscito."
    override val dataSection = "Dati e tutorial"
    override val restartOnboarding = "Riavvia tutorial"
    override val clearHistory = "Cancella cronologia"
    override val clearHistoryConfirm = "Sei sicuro di voler cancellare tutta la cronologia e i consigli personalizzati?"
    override val historyCleared = "Cronologia cancellata."
    override val versionLabel = "StreamForge Desktop v1.4.3"
    override val updateChecking = "Controllo aggiornamenti..."
    override val updateAvailableTitle = "Aggiornamento disponibile"
    override val updateLater = "Più tardi"
    override val updateInstallNow = "Aggiorna ora"
    override val updateDownloading = "Download aggiornamento..."
    override val updateInstall = "Installa aggiornamento"
    override val updatePreservedNote = "Aggiornamento in-place: preferiti, cronologia e impostazioni vengono conservati."
    override val updateWhatsNew = "Novità"
    override val updateErrorTitle = "Impossibile verificare gli aggiornamenti"
    override val updateRetry = "Riprova"

    override val onboarding1Title = "Benvenuto su StreamForge"
    override val onboarding1Desc = "Il tuo cinema desktop: veloce, elegante e progettato per mettere il contenuto al primo posto."
    override val onboarding2Title = "Cinque provider in un'unica app"
    override val onboarding2Desc = "Cerca film, serie e anime tra StreamingCommunity, AnimeUnity, AnimeWorld, EuroStreaming e Cinezo."
    override val onboarding3Title = "Riprendi da dove avevi lasciato"
    override val onboarding3Desc = "Salva preferiti, progressi, tracce audio e sottotitoli in locale con il player MPV integrato."
    override val onboardingSkip = "Salta"
    override val onboardingNext = "Avanti"
    override val onboardingStart = "Inizia ora"
}

object DesktopEnglishStrings : DesktopStrings {
    override val code = "en"
    override val displayName = "English"
    override val appName = "StreamForge"
    override val home = "Home"
    override val search = "Search"
    override val continueWatching = "Continue"
    override val favorites = "Favorites"
    override val settings = "Settings"
    override val back = "Back"
    override val confirm = "Confirm"
    override val cancel = "Cancel"
    override val retry = "Retry"
    override val close = "Close"
    override val ready = "Ready"
    override val loading = "Loading…"

    override val heroSubtitle = "Trending this week"
    override val watchNow = "Watch now"
    override val details = "Details"
    override val searchCta = "Explore catalog"
    override val recommendedForYou = "Recommended for you"
    override val trendingSeries = "Trending Series"
    override val trendingMovies = "Trending Movies"
    override val actionMovies = "Action"
    override val comedyMovies = "Comedy"
    override val homeLoadError = "Could not load Home. Check your connection or TMDB key."

    override val resumeLabel = "Resume watching"
    override val remainingPrefix = "Left:"
    override val noContinueTitle = "Nothing in progress"
    override val noContinueDesc = "Start watching a movie or series from Search to pick up right where you left off."
    override val noFavoritesTitle = "No favorites yet"
    override val noFavoritesDesc = "Save your favorite titles using the heart icon on the details page or search results."
    override val remove = "Remove"

    override val searchTitle = "Search"
    override val searchHint = "Search movies, series or anime…"
    override val searchButton = "Search"
    override val searching = "Searching…"
    override val searchNoResults = "No results found. Try another title or provider."
    override val searchError = "Search error"
    override val recentSearches = "Recent searches"
    override val clearRecent = "Clear"
    override val popularSuggestions = "Popular now"
    override val providerLabel = "Provider"
    override val resultsCount: (Int) -> String = { "$it results" }

    override val detailsTitle = "Details"
    override val seasons = "Seasons"
    override val episodes = "Episodes"
    override val playMovie = "Play movie"
    override val resumeEpisode: (Int, Int) -> String = { s, e -> "Resume S$s · E$e" }
    override val addFavorite = "Add to favorites"
    override val removeFavorite = "In favorites"
    override val copyLink = "Copy link"
    override val copySeasonLinks = "Copy full season"
    override val linkCopied = "Link copied to clipboard!"
    override val seasonLinksCopied = "Season links copied to clipboard!"
    override val loadingDetails = "Loading details…"
    override val resolvingStream = "Resolving stream…"
    override val audioVersion = "Catalog language"
    override val synopsis = "Overview"
    override val noSynopsis = "No overview available for this title."
    override val playbackUnavailable = "Playback unavailable"

    override val zoomFit = "Fit"
    override val zoomFill = "Fill"
    override val subtitlesOff = "Subtitles: Off"
    override val audioPrefix = "Audio"
    override val subPrefix = "Sub"
    override val nextEpisode = "Next"
    override val shortcutsHint = "Space: Play/Pause · ←/→: ±10s · ↑/↓: Volume · F: Fullscreen · Z: Zoom · M: Mute"
    override val mpvFailed = "MPV failed to start"
    override val retryMpv = "Retry MPV"

    override val settingsTitle = "Settings"
    override val languageSection = "Language & content"
    override val appLanguageTitle = "App language (titles & plots)"
    override val audioLanguageTitle = "Default audio language (StreamingCommunity)"
    override val subtitleLanguageTitle = "Default subtitles"
    override val tmdbKeyTitle = "TMDB API Key (optional)"
    override val tmdbKeyHint = "Enter a personal TMDB API key"
    override val saveKey = "Save key"
    override val keySaved = "TMDB key saved!"
    override val updatesSection = "Providers & domains"
    override val updateDesc = "Refresh site domains and API settings if a provider stops responding."
    override val updateNow = "Update domains now"
    override val updateSuccess = "Domains updated successfully."
    override val updateError = "Update failed."
    override val dataSection = "Data & tutorial"
    override val restartOnboarding = "Restart tutorial"
    override val clearHistory = "Clear history"
    override val clearHistoryConfirm = "Are you sure you want to clear your entire watch history and recommendations?"
    override val historyCleared = "History cleared."
    override val versionLabel = "StreamForge Desktop v1.4.3"
    override val updateChecking = "Checking for updates..."
    override val updateAvailableTitle = "Update available"
    override val updateLater = "Later"
    override val updateInstallNow = "Update now"
    override val updateDownloading = "Downloading update..."
    override val updateInstall = "Install update"
    override val updatePreservedNote = "In-place update: favorites, history and settings are preserved."
    override val updateWhatsNew = "What's new"
    override val updateErrorTitle = "Unable to check for updates"
    override val updateRetry = "Retry"

    override val onboarding1Title = "Welcome to StreamForge"
    override val onboarding1Desc = "Your desktop cinema: fast, focused, and crafted to put every story front and center."
    override val onboarding2Title = "Five providers in one place"
    override val onboarding2Desc = "Search movies, series, and anime across StreamingCommunity, AnimeUnity, AnimeWorld, EuroStreaming, and Cinezo."
    override val onboarding3Title = "Never lose your place"
    override val onboarding3Desc = "Save favorites, resume progress, audio tracks, and subtitles locally with the embedded MPV player."
    override val onboardingSkip = "Skip"
    override val onboardingNext = "Next"
    override val onboardingStart = "Start now"
}

object DesktopSpanishStrings : DesktopStrings {
    override val code = "es"
    override val displayName = "Español"
    override val appName = "StreamForge"
    override val home = "Inicio"
    override val search = "Buscar"
    override val continueWatching = "Continuar"
    override val favorites = "Favoritos"
    override val settings = "Ajustes"
    override val back = "Atrás"
    override val confirm = "Confirmar"
    override val cancel = "Cancelar"
    override val retry = "Reintentar"
    override val close = "Cerrar"
    override val ready = "Listo"
    override val loading = "Cargando…"

    override val heroSubtitle = "Tendencia esta semana"
    override val watchNow = "Ver ahora"
    override val details = "Detalles"
    override val searchCta = "Explorar catálogo"
    override val recommendedForYou = "Recomendado para ti"
    override val trendingSeries = "Series del momento"
    override val trendingMovies = "Películas del momento"
    override val actionMovies = "Acción"
    override val comedyMovies = "Comedia"
    override val homeLoadError = "No se pudo cargar Inicio. Comprueba tu conexión o clave TMDB."

    override val resumeLabel = "Reanudar"
    override val remainingPrefix = "Quedan"
    override val noContinueTitle = "Sin títulos en curso"
    override val noContinueDesc = "Empieza a ver una película o serie desde Buscar para retomarla aquí."
    override val noFavoritesTitle = "Aún no hay favoritos"
    override val noFavoritesDesc = "Guarda tus títulos favoritos pulsando el corazón en detalles o búsqueda."
    override val remove = "Quitar"

    override val searchTitle = "Buscar"
    override val searchHint = "Buscar películas, series o anime…"
    override val searchButton = "Buscar"
    override val searching = "Buscando…"
    override val searchNoResults = "No se encontraron resultados. Prueba otro título o proveedor."
    override val searchError = "Error de búsqueda"
    override val recentSearches = "Búsquedas recientes"
    override val clearRecent = "Limpiar"
    override val popularSuggestions = "Popular ahora"
    override val providerLabel = "Proveedor"
    override val resultsCount: (Int) -> String = { "$it resultados" }

    override val detailsTitle = "Detalles"
    override val seasons = "Temporadas"
    override val episodes = "Episodios"
    override val playMovie = "Reproducir película"
    override val resumeEpisode: (Int, Int) -> String = { s, e -> "Reanudar T$s · E$e" }
    override val addFavorite = "Añadir a favoritos"
    override val removeFavorite = "En favoritos"
    override val copyLink = "Copiar enlace"
    override val copySeasonLinks = "Copiar temporada"
    override val linkCopied = "¡Enlace copiado!"
    override val seasonLinksCopied = "¡Enlaces de la temporada copiados!"
    override val loadingDetails = "Cargando detalles…"
    override val resolvingStream = "Resolviendo stream…"
    override val audioVersion = "Idioma catálogo"
    override val synopsis = "Sinopsis"
    override val noSynopsis = "No hay sinopsis disponible."
    override val playbackUnavailable = "Reproducción no disponible"

    override val zoomFit = "Ajustar"
    override val zoomFill = "Llenar"
    override val subtitlesOff = "Subtítulos: Off"
    override val audioPrefix = "Audio"
    override val subPrefix = "Sub"
    override val nextEpisode = "Siguiente"
    override val shortcutsHint = "Espacio: Play/Pausa · ←/→: ±10s · ↑/↓: Volumen · F: Pantalla completa · Z: Zoom · M: Silencio"
    override val mpvFailed = "MPV no pudo iniciarse"
    override val retryMpv = "Reintentar MPV"

    override val settingsTitle = "Ajustes"
    override val languageSection = "Idioma y contenido"
    override val appLanguageTitle = "Idioma de la app (títulos y tramas)"
    override val audioLanguageTitle = "Idioma de audio predeterminado (StreamingCommunity)"
    override val subtitleLanguageTitle = "Subtítulos predeterminados"
    override val tmdbKeyTitle = "Clave API TMDB (opcional)"
    override val tmdbKeyHint = "Introduce una clave API TMDB personal"
    override val saveKey = "Guardar clave"
    override val keySaved = "¡Clave TMDB guardada!"
    override val updatesSection = "Proveedores y dominios"
    override val updateDesc = "Actualiza los dominios cuando un proveedor no responda."
    override val updateNow = "Actualizar dominios"
    override val updateSuccess = "Dominios actualizados correctamente."
    override val updateError = "Error al actualizar."
    override val dataSection = "Datos y tutorial"
    override val restartOnboarding = "Reiniciar tutorial"
    override val clearHistory = "Borrar historial"
    override val clearHistoryConfirm = "¿Seguro que quieres borrar todo el historial?"
    override val historyCleared = "Historial borrado."
    override val versionLabel = "StreamForge Desktop v1.4.3"
    override val updateChecking = "Buscando actualizaciones..."
    override val updateAvailableTitle = "Actualización disponible"
    override val updateLater = "Más tarde"
    override val updateInstallNow = "Actualizar ahora"
    override val updateDownloading = "Descargando actualización..."
    override val updateInstall = "Instalar actualización"
    override val updatePreservedNote = "Actualización in-place: favoritos, historial y ajustes se conservan."
    override val updateWhatsNew = "Novedades"
    override val updateErrorTitle = "No se pudieron buscar actualizaciones"
    override val updateRetry = "Reintentar"

    override val onboarding1Title = "Bienvenido a StreamForge"
    override val onboarding1Desc = "Tu cine de escritorio: rápido, limpio y diseñado para destacar el contenido."
    override val onboarding2Title = "Cinco proveedores en una app"
    override val onboarding2Desc = "Busca en StreamingCommunity, AnimeUnity, AnimeWorld, EuroStreaming y Cinezo."
    override val onboarding3Title = "No pierdas el hilo"
    override val onboarding3Desc = "Guarda favoritos, progreso, pistas de audio y subtítulos con MPV integrado."
    override val onboardingSkip = "Saltar"
    override val onboardingNext = "Siguiente"
    override val onboardingStart = "Empezar"
}

object DesktopFrenchStrings : DesktopStrings {
    override val code = "fr"
    override val displayName = "Français"
    override val appName = "StreamForge"
    override val home = "Accueil"
    override val search = "Rechercher"
    override val continueWatching = "Continuer"
    override val favorites = "Favoris"
    override val settings = "Paramètres"
    override val back = "Retour"
    override val confirm = "Confirmer"
    override val cancel = "Annuler"
    override val retry = "Réessayer"
    override val close = "Fermer"
    override val ready = "Prêt"
    override val loading = "Chargement…"

    override val heroSubtitle = "Tendance cette semaine"
    override val watchNow = "Regarder"
    override val details = "Détails"
    override val searchCta = "Explorer le catalogue"
    override val recommendedForYou = "Recommandé pour vous"
    override val trendingSeries = "Séries du moment"
    override val trendingMovies = "Films du moment"
    override val actionMovies = "Action"
    override val comedyMovies = "Comédie"
    override val homeLoadError = "Impossible de charger l'accueil. Vérifiez votre connexion ou la clé TMDB."

    override val resumeLabel = "Reprendre"
    override val remainingPrefix = "Reste"
    override val noContinueTitle = "Aucun titre en cours"
    override val noContinueDesc = "Lancez un film ou une série depuis Rechercher pour reprendre ici."
    override val noFavoritesTitle = "Aucun favori pour l'instant"
    override val noFavoritesDesc = "Enregistrez vos titres favoris via l'icône cœur."
    override val remove = "Retirer"

    override val searchTitle = "Recherche"
    override val searchHint = "Rechercher films, séries ou anime…"
    override val searchButton = "Rechercher"
    override val searching = "Recherche en cours…"
    override val searchNoResults = "Aucun résultat trouvé."
    override val searchError = "Erreur de recherche"
    override val recentSearches = "Recherches récentes"
    override val clearRecent = "Effacer"
    override val popularSuggestions = "Populaire"
    override val providerLabel = "Fournisseur"
    override val resultsCount: (Int) -> String = { "$it résultats" }

    override val detailsTitle = "Détails"
    override val seasons = "Saisons"
    override val episodes = "Épisodes"
    override val playMovie = "Lire le film"
    override val resumeEpisode: (Int, Int) -> String = { s, e -> "Reprendre S$s · E$e" }
    override val addFavorite = "Ajouter aux favoris"
    override val removeFavorite = "Dans les favoris"
    override val copyLink = "Copier le lien"
    override val copySeasonLinks = "Copier la saison"
    override val linkCopied = "Lien copié !"
    override val seasonLinksCopied = "Liens de la saison copiés !"
    override val loadingDetails = "Chargement des détails…"
    override val resolvingStream = "Résolution du flux…"
    override val audioVersion = "Langue du catalogue"
    override val synopsis = "Synopsis"
    override val noSynopsis = "Aucun synopsis disponible."
    override val playbackUnavailable = "Lecture indisponible"

    override val zoomFit = "Adapter"
    override val zoomFill = "Remplir"
    override val subtitlesOff = "Sous-titres : Off"
    override val audioPrefix = "Audio"
    override val subPrefix = "Sub"
    override val nextEpisode = "Suivant"
    override val shortcutsHint = "Espace : Play/Pause · ←/→ : ±10s · ↑/↓ : Volume · F : Plein écran · Z : Zoom · M : Muet"
    override val mpvFailed = "Échec du démarrage de MPV"
    override val retryMpv = "Réessayer MPV"

    override val settingsTitle = "Paramètres"
    override val languageSection = "Langue et contenu"
    override val appLanguageTitle = "Langue de l'app (titres et synopsis)"
    override val audioLanguageTitle = "Langue audio par défaut (StreamingCommunity)"
    override val subtitleLanguageTitle = "Sous-titres par défaut"
    override val tmdbKeyTitle = "Clé API TMDB (optionnelle)"
    override val tmdbKeyHint = "Entrez une clé API TMDB personnelle"
    override val saveKey = "Enregistrer"
    override val keySaved = "Clé TMDB enregistrée !"
    override val updatesSection = "Fournisseurs et domaines"
    override val updateDesc = "Actualisez les domaines si un fournisseur ne répond plus."
    override val updateNow = "Mettre à jour"
    override val updateSuccess = "Domaines mis à jour."
    override val updateError = "Échec de la mise à jour."
    override val dataSection = "Données et tutoriel"
    override val restartOnboarding = "Relancer le tutoriel"
    override val clearHistory = "Effacer l'historique"
    override val clearHistoryConfirm = "Voulez-vous vraiment effacer tout l'historique ?"
    override val historyCleared = "Historique effacé."
    override val versionLabel = "StreamForge Desktop v1.4.3"
    override val updateChecking = "Recherche de mises à jour..."
    override val updateAvailableTitle = "Mise à jour disponible"
    override val updateLater = "Plus tard"
    override val updateInstallNow = "Mettre à jour"
    override val updateDownloading = "Téléchargement de la mise à jour..."
    override val updateInstall = "Installer la mise à jour"
    override val updatePreservedNote = "Mise à jour in-place : favoris, historique et réglages sont conservés."
    override val updateWhatsNew = "Nouveautés"
    override val updateErrorTitle = "Impossible de vérifier les mises à jour"
    override val updateRetry = "Réessayer"

    override val onboarding1Title = "Bienvenue sur StreamForge"
    override val onboarding1Desc = "Votre cinéma desktop : rapide, élégant et pensé pour le contenu."
    override val onboarding2Title = "Cinq fournisseurs réunis"
    override val onboarding2Desc = "Recherchez sur StreamingCommunity, AnimeUnity, AnimeWorld, EuroStreaming et Cinezo."
    override val onboarding3Title = "Reprenez là où vous étiez"
    override val onboarding3Desc = "Favoris, progression, audio et sous-titres sauvegardés localement avec MPV."
    override val onboardingSkip = "Passer"
    override val onboardingNext = "Suivant"
    override val onboardingStart = "Commencer"
}

val ALL_DESKTOP_LANGUAGES: List<DesktopStrings> = listOf(
    DesktopItalianStrings,
    DesktopEnglishStrings,
    DesktopSpanishStrings,
    DesktopFrenchStrings
)

fun desktopStringsFor(code: String): DesktopStrings = when (code) {
    "en" -> DesktopEnglishStrings
    "es" -> DesktopSpanishStrings
    "fr" -> DesktopFrenchStrings
    else -> DesktopItalianStrings
}

fun tmdbLocaleFor(code: String): String = when (code) {
    "en" -> "en-US"
    "es" -> "es-ES"
    "fr" -> "fr-FR"
    else -> "it-IT"
}
