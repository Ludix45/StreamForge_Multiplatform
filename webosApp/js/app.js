(function () {
  var STORE_KEY = "streamforge_webos_state_v1";

  var state = loadState();
  var runtime = {
    tab: "home",
    screen: "main", // main | details | player
    movies: [],
    series: [],
    action: [],
    comedy: [],
    searchQuery: "",
    searchResults: [],
    selectedItem: null,
    playerUrl: "",
    playerTitle: "",
    playerItem: null,
    playerZoomed: false,
    overlayVisible: true,
    overlayTimer: null,
    toastTimer: null,
    updateInfo: null,
    updateState: null,
    splashVisible: true,
    recommended: [],
    playerSheetOpen: false,
    playerRecs: [],
    playerRecsLoading: false
  };

  function defaultState() {
    return {
      lang: "it",
      serverUrl: "",
      favorites: [],
      continueWatching: [],
      episodeProgress: {},
      recentSearches: []
    };
  }

  function loadState() {
    try {
      var raw = localStorage.getItem(STORE_KEY);
      if (!raw) return defaultState();
      return Object.assign(defaultState(), JSON.parse(raw));
    } catch (e) {
      return defaultState();
    }
  }

  function saveState() {
    try {
      localStorage.setItem(STORE_KEY, JSON.stringify(state));
    } catch (e) {}
  }

  function t() {
    return window.SF_I18N[state.lang] || window.SF_I18N.it;
  }

  function showToast(msg) {
    var el = document.getElementById("toast");
    if (!el) return;
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(runtime.toastTimer);
    runtime.toastTimer = setTimeout(function () { el.classList.add("hidden"); }, 3000);
  }

  function esc(str) {
    return String(str || "").replace(/[&<>"']/g, function (c) {
      return ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c];
    });
  }

  function fmtTime(sec) {
    sec = Math.max(0, Math.floor(sec || 0));
    var h = Math.floor(sec / 3600);
    var m = Math.floor((sec % 3600) / 60);
    var s = sec % 60;
    function pad(n) { return (n < 10 ? "0" : "") + n; }
    return h > 0 ? h + ":" + pad(m) + ":" + pad(s) : pad(m) + ":" + pad(s);
  }

  function isFav(id) {
    return state.favorites.some(function (f) { return String(f.id) === String(id); });
  }

  function toggleFav(item) {
    if (isFav(item.id)) {
      state.favorites = state.favorites.filter(function (f) { return String(f.id) !== String(item.id); });
    } else {
      state.favorites.unshift(item);
    }
    saveState();
    render();
  }

  function epKey(itemId, seasonNum, epNum) {
    return String(itemId) + ":" + seasonNum + ":" + epNum;
  }

  function getEpisodeProgress(itemId, seasonNum, epNum) {
    if (!state.episodeProgress) return null;
    return state.episodeProgress[epKey(itemId, seasonNum, epNum)] || null;
  }

  function isCompleted(pos, dur) {
    return dur > 0 && (pos >= dur - 5 || (pos / dur) >= 0.95);
  }

  function saveProgress(item, pos, dur, seasonNum, epNum) {
    if (!item || !(pos > 0)) return;
    if (seasonNum != null && epNum != null) {
      state.episodeProgress = state.episodeProgress || {};
      state.episodeProgress[epKey(item.id, seasonNum, epNum)] = {
        positionSec: pos,
        durationSec: dur || 0,
        timestamp: Date.now()
      };
    }
    state.continueWatching = state.continueWatching.filter(function (c) { return String(c.id) !== String(item.id); });
    var entry = Object.assign({}, item, { positionSec: pos, durationSec: dur || 0 });
    if (seasonNum != null && epNum != null) {
      entry.lastSeasonNumber = seasonNum;
      entry.lastEpisodeNumber = epNum;
    }
    state.continueWatching.unshift(entry);
    state.continueWatching = state.continueWatching.slice(0, 30);
    saveState();
  }

  function profileSeeds() {
    return state.continueWatching.concat(state.favorites)
      .filter(function (x) { return x && x.title; })
      .slice(0, 8);
  }

  function loadHome() {
    var cfg = { lang: state.lang, serverUrl: state.serverUrl };
    var mainPromise = Promise.all([
      window.SF_API.getTrending(cfg, "movie").catch(function () { return []; }),
      window.SF_API.getTrending(cfg, "tv").catch(function () { return []; }),
      window.SF_API.getGenre(cfg, 28).catch(function () { return []; }),
      window.SF_API.getGenre(cfg, 35).catch(function () { return []; })
    ]);
    var recPromise = window.SF_API.getRecommendations(cfg, profileSeeds(), 24).catch(function () { return []; });
    Promise.all([mainPromise, recPromise]).then(function (results) {
      var res = results[0];
      runtime.movies = res[0];
      runtime.series = res[1];
      runtime.action = res[2];
      runtime.comedy = res[3];
      var seen = {};
      state.continueWatching.concat(state.favorites).forEach(function (x) {
        if (x && x.title) seen[String(x.title).toLowerCase().trim()] = true;
      });
      runtime.recommended = (results[1] || []).filter(function (x) {
        return !seen[String(x.title || "").toLowerCase().trim()];
      });
      runtime.splashVisible = false;
      render();
    });
  }

  function openDetails(item) {
    var cfg = { lang: state.lang, serverUrl: state.serverUrl };
    runtime.selectedItem = item;
    runtime.screen = "details";
    render();
    window.SF_API.getDetails(cfg, item).then(function (enriched) {
      runtime.selectedItem = enriched;
      if (runtime.screen === "details") render();
    }).catch(function () {});
  }

  function openPlayer(url, title, item, seasonNum, epNum) {
    if (!url) {
      showToast(t().noStreamHint);
      return;
    }
    runtime.playerUrl = url;
    runtime.playerTitle = title || "StreamForge";
    runtime.playerItem = item || null;
    runtime.playerSeason = seasonNum != null ? seasonNum : null;
    runtime.playerEpisode = epNum != null ? epNum : null;
    runtime.playerZoomed = false;
    runtime.playerSubsOn = false;
    runtime.overlayVisible = true;
    runtime.playerSheetOpen = false;
    runtime.playerRecs = [];
    runtime.playerRecsLoading = false;
    if (item && (item.type === "movie" || item.type === "film")) {
      runtime.playerRecsLoading = true;
      var cfg = { lang: state.lang, serverUrl: state.serverUrl };
      var seeds = [item].concat(profileSeeds());
      window.SF_API.getRecommendations(cfg, seeds, 18).then(function (recs) {
        runtime.playerRecs = (recs || []).filter(function (x) {
          return String(x.title).toLowerCase() !== String(item.title || "").toLowerCase();
        });
        runtime.playerRecsLoading = false;
        if (runtime.screen === "player" && runtime.playerSheetOpen) renderPlayerRefresh();
      }).catch(function () {
        runtime.playerRecsLoading = false;
        if (runtime.screen === "player" && runtime.playerSheetOpen) renderPlayerRefresh();
      });
    }
    runtime.screen = "player";
    render();
    scheduleHideOverlay();
  }

  function renderPlayerRefresh() {
    if (runtime.screen !== "player") return;
    var v = document.getElementById("sf-video");
    var cur = v ? v.currentTime : 0;
    var paused = v ? v.paused : false;
    render();
    var nv = document.getElementById("sf-video");
    if (nv) {
      nv.currentTime = cur;
      if (!paused) { try { nv.play(); } catch (e) {} }
    }
  }

  function scheduleHideOverlay() {
    clearTimeout(runtime.overlayTimer);
    runtime.overlayVisible = true;
    var ov = document.getElementById("player-overlay");
    if (ov) ov.classList.remove("hidden");
    runtime.overlayTimer = setTimeout(function () {
      runtime.overlayVisible = false;
      var el = document.getElementById("player-overlay");
      if (el) el.classList.add("hidden");
    }, 5000);
  }

  function cardHtml(item, showProgress) {
    var prog = "";
    if (showProgress && item.durationSec > 0) {
      var pct = Math.min(100, Math.max(0, (item.positionSec / item.durationSec) * 100));
      prog = '<div class="progress-bar"><div class="progress-fill" style="width:' + pct + '%"></div></div>';
    }
    var rating = item.rating ? '<div class="card-rating">★ ' + esc(item.rating) + '</div>' : '';
    var img = item.posterUrl
      ? '<img class="card-poster" src="' + esc(item.posterUrl) + '" alt="' + esc(item.title) + '">'
      : '<div class="card-poster" style="display:flex;align-items:center;justify-content:center;color:#FF6D00;font-weight:700;font-size:32px;">SF</div>';
    return '<button class="card focusable" data-action="open" data-id="' + esc(item.id) + '">' +
      img + rating + prog +
      '<div class="card-body"><div class="card-title">' + esc(item.title) + '</div>' +
      '<div class="card-meta">' + esc((item.type || "").toUpperCase()) + (item.year ? " · " + esc(item.year) : "") + '</div></div></button>';
  }

  function findItemById(id) {
    var pools = [runtime.movies, runtime.series, runtime.action, runtime.comedy, runtime.recommended, runtime.playerRecs, runtime.searchResults, state.favorites, state.continueWatching];
    for (var i = 0; i < pools.length; i++) {
      var hit = pools[i].find(function (x) { return String(x.id) === String(id); });
      if (hit) return hit;
    }
    return null;
  }

  function renderNav() {
    var s = t();
    var items = [
      ["home", "⌂", s.home],
      ["search", "⌕", s.search],
      ["continue", "▶", s.continueWatching],
      ["favorites", "♥", s.favorites]
    ];
    return '<nav class="nav-rail">' +
      '<div class="brand"><img src="icon.png" alt="SF"><div><div class="brand-name">STREAMFORGE</div><div class="brand-tag">LG webOS</div></div></div>' +
      items.map(function (it) {
        return '<button class="nav-btn focusable ' + (runtime.tab === it[0] ? "active" : "") + '" data-nav="' + it[0] + '"><span>' + it[1] + '</span><span>' + esc(it[2]) + '</span></button>';
      }).join("") +
      '<div class="nav-spacer"></div>' +
      '<button class="nav-btn focusable ' + (runtime.tab === "settings" ? "active" : "") + '" data-nav="settings"><span>⚙</span><span>' + esc(s.settings) + '</span></button>' +
      '</nav>';
  }

  function renderHome() {
    var s = t();
    var hero = runtime.movies[0] || runtime.series[0];
    var html = "";
    if (hero) {
      html += '<div class="hero">' +
        (hero.backdropUrl || hero.posterUrl ? '<img class="hero-bg" src="' + esc(hero.backdropUrl || hero.posterUrl) + '" alt="">' : '') +
        '<div class="hero-scrim">' +
        '<div class="badge-row"><span class="badge badge-accent">' + esc(s.trendingMovies.toUpperCase()) + '</span>' +
        (hero.rating ? '<span class="badge badge-gold">★ ' + esc(hero.rating) + '</span>' : '') +
        (hero.year ? '<span class="badge">' + esc(hero.year) + '</span>' : '') + '</div>' +
        '<h1 class="hero-title">' + esc(hero.title) + '</h1>' +
        (hero.overview ? '<p class="hero-desc">' + esc(hero.overview) + '</p>' : '') +
        '<div class="btn-row">' +
        '<button class="btn btn-primary focusable" data-action="open" data-id="' + esc(hero.id) + '">▶ ' + esc(s.watchNow) + '</button>' +
        '<button class="btn focusable" data-nav="search">⌕ ' + esc(s.search) + '</button>' +
        '</div></div></div>';
    } else {
      html += '<div class="empty-state"><h2>StreamForge for LG webOS</h2><p>' + esc(s.noStreamHint) + '</p>' +
        '<div class="btn-row">' +
        '<button class="btn btn-primary focusable" data-nav="settings">⚙ ' + esc(s.settings) + '</button>' +
        '<button class="btn focusable" data-action="direct-play">▶ ' + esc(s.directPlayLabel) + '</button>' +
        '</div></div>';
    }

    if (state.continueWatching.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.continueWatching) + '</h2><div class="row-scroll">' +
        state.continueWatching.map(function (c) { return cardHtml(c, true); }).join("") + '</div></section>';
    }
    if (runtime.recommended.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.recommendedForYou) + '</h2><div class="row-scroll">' +
        runtime.recommended.map(function (m) { return cardHtml(m, false); }).join("") + '</div></section>';
    }
    if (runtime.series.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.trendingSeries) + '</h2><div class="row-scroll">' +
        runtime.series.map(function (m) { return cardHtml(m, false); }).join("") + '</div></section>';
    }
    if (runtime.movies.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.trendingMovies) + '</h2><div class="row-scroll">' +
        runtime.movies.map(function (m) { return cardHtml(m, false); }).join("") + '</div></section>';
    }
    if (runtime.action.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.actionMovies) + '</h2><div class="row-scroll">' +
        runtime.action.map(function (m) { return cardHtml(m, false); }).join("") + '</div></section>';
    }
    if (runtime.comedy.length) {
      html += '<section class="section"><h2 class="section-title">' + esc(s.comedyMovies) + '</h2><div class="row-scroll">' +
        runtime.comedy.map(function (m) { return cardHtml(m, false); }).join("") + '</div></section>';
    }
    return html;
  }

  function renderSearch() {
    var s = t();
    var html = '<h1 class="section-title">' + esc(s.search) + '</h1>' +
      '<div class="form-row">' +
      '<input id="search-input" class="input focusable" type="text" placeholder="' + esc(s.searchHint) + '" value="' + esc(runtime.searchQuery) + '">' +
      '<button id="search-btn" class="btn btn-primary focusable">' + esc(s.search) + '</button>' +
      '</div>';

    if (state.recentSearches.length && !runtime.searchResults.length) {
      html += '<div class="section"><h3 style="margin-bottom:12px;color:#94A3B8">' + esc(s.recentSearches) + '</h3><div class="btn-row" style="flex-wrap:wrap">' +
        state.recentSearches.map(function (q) {
          return '<button class="btn focusable" data-recent="' + esc(q) + '">' + esc(q) + '</button>';
        }).join("") + '</div></div>';
    }

    var list = runtime.searchResults.length ? runtime.searchResults : (runtime.movies.concat(runtime.series)).slice(0, 12);
    var label = runtime.searchResults.length ? "" : s.popularNow;
    if (label) html += '<h3 style="margin-bottom:12px;color:#94A3B8">' + esc(label) + '</h3>';
    if (list.length) {
      html += '<div class="grid">' + list.map(function (m) { return cardHtml(m, false); }).join("") + '</div>';
    } else {
      html += '<p style="color:#94A3B8">' + esc(s.noResults) + '</p>';
    }
    return html;
  }

  function renderLibrary(title, list, emptyTitle, emptyDesc, isContinue) {
    var s = t();
    if (!list.length) {
      return '<h1 class="section-title">' + esc(title) + '</h1>' +
        '<div class="empty-state"><h2>' + esc(emptyTitle) + '</h2><p>' + esc(emptyDesc) + '</p>' +
        '<button class="btn btn-primary focusable" data-nav="search">' + esc(s.search) + '</button></div>';
    }
    return '<h1 class="section-title">' + esc(title) + '</h1><div class="grid">' +
      list.map(function (m) { return cardHtml(m, isContinue); }).join("") + '</div>';
  }

  function renderSettings() {
    var s = t();
    var langs = [["it", "Italiano"], ["en", "English"], ["es", "Español"], ["fr", "Français"]];
    return '<h1 class="section-title">' + esc(s.settingsTitle) + '</h1>' +
      '<div class="settings-card"><h3>' + esc(s.languageSection) + '</h3><div class="btn-row">' +
      langs.map(function (l) {
        return '<button class="btn focusable ' + (state.lang === l[0] ? "btn-primary" : "") + '" data-lang="' + l[0] + '">' + l[1] + '</button>';
      }).join("") + '</div></div>' +
      '<div class="settings-card"><h3>' + esc(s.sourcesSection) + '</h3>' +
      '<label>' + esc(s.serverLabel) + '</label>' +
      '<input id="cfg-server" class="input focusable" type="text" placeholder="http://192.168.1.100:8000" value="' + esc(state.serverUrl) + '">' +
      '<div class="btn-row" style="margin-top:24px">' +
      '<button id="cfg-save" class="btn btn-primary focusable">' + esc(s.save) + '</button>' +
      '<button class="btn focusable" data-action="direct-play">▶ ' + esc(s.directPlayLabel) + '</button>' +
      '</div></div>' +
      '<div class="settings-card"><div class="btn-row">' +
      '<button id="cfg-clear" class="btn btn-danger focusable">' + esc(s.clearData) + '</button>' +
      '</div><p style="margin-top:20px;color:#94A3B8;font-size:16px">' + esc(s.version) + '</p></div>';
  }

  function renderDetails() {
    var s = t();
    var it = runtime.selectedItem;
    if (!it) return "";
    var html = '<div class="main-content">' +
      '<button class="btn focusable" data-action="back" style="margin-bottom:24px">← ' + esc(s.back) + '</button>' +
      '<div class="details-hero">' +
      '<div class="details-inner">' +
      (it.posterUrl ? '<img class="details-poster" src="' + esc(it.posterUrl) + '" alt="">' : '') +
      '<div style="flex:1;display:flex;flex-direction:column;gap:16px">' +
      '<div class="badge-row"><span class="badge badge-accent">' + esc((it.type || "").toUpperCase()) + '</span>' +
      (it.year ? '<span class="badge">' + esc(it.year) + '</span>' : '') +
      (it.rating ? '<span class="badge badge-gold">★ ' + esc(it.rating) + '</span>' : '') + '</div>' +
      '<h1 class="hero-title">' + esc(it.title) + '</h1>' +
      '<div><div style="color:#94A3B8;font-size:18px;margin-bottom:6px">' + esc(s.overview) + '</div>' +
      '<p style="color:rgba(241,245,249,0.85);font-size:21px;max-width:900px">' + esc(it.overview || "-") + '</p></div>' +
      '<div class="btn-row">' +
      '<button class="btn btn-primary focusable" data-action="play-item">▶ ' + esc(s.play) + '</button>' +
      '<button class="btn focusable" data-action="toggle-fav">' + (isFav(it.id) ? "♥ " + esc(s.removeFavorite) : "♡ " + esc(s.addFavorite)) + '</button>' +
      '</div></div></div></div>';

    if (it.seasons && it.seasons.length) {
      it.seasons.forEach(function (sn) {
        html += '<h2 class="section-title">' + esc(sn.name || ("Season " + sn.number)) + '</h2>';
        (sn.episodes || []).forEach(function (ep) {
          var p = getEpisodeProgress(it.id, sn.number, ep.number);
          var pct = p && p.durationSec > 0 ? Math.min(100, Math.max(0, Math.round((p.positionSec / p.durationSec) * 100))) : 0;
          var done = p && isCompleted(p.positionSec, p.durationSec);
          var progHtml = pct > 0
            ? '<span style="display:flex;align-items:center;gap:12px;flex:1"><span class="episode-progress-bar"><span class="episode-progress-fill" style="width:' + pct + '%"></span></span><span style="color:#FF6D00;font-size:17px;font-weight:700">' + (done ? '100% ✓' : pct + '%') + '</span></span>'
            : '';
          html += '<button class="episode-row focusable" data-ep-url="' + esc(ep.playback_url || "") + '" data-ep-title="' + esc(it.title + " · S" + sn.number + "E" + ep.number) + '" data-ep-season="' + esc(sn.number) + '" data-ep-number="' + esc(ep.number) + '">' +
            '<span class="episode-num">E' + esc(ep.number) + '</span>' +
            '<span style="flex:1;display:flex;flex-direction:column;gap:8px">' +
            '<span style="display:flex;align-items:center;gap:14px"><span style="flex:1;font-size:21px;font-weight:600">' + esc(ep.name) + '</span>' +
            (done ? '<span style="color:#FF6D00;font-weight:700;font-size:19px">✓</span>' : '') +
            '<span style="color:#FF6D00">▶</span></span>' + progHtml + '</span></button>';
        });
      });
    }
    html += '</div>';
    return html;
  }

  function renderSplash() {
    return '<div class="splash-screen">' +
      '<div class="splash-logo"><img src="icon.png" alt="StreamForge"></div>' +
      '<div class="splash-title">STREAMFORGE</div>' +
      '<div class="splash-sub">LG webOS</div>' +
      '<div class="splash-bar"><div class="splash-bar-fill"></div></div>' +
      '<div class="splash-text">' + esc(t().loading) + '</div>' +
      '</div>';
  }

  function renderPlayer() {
    var s = t();
    var item = runtime.playerItem;
    var isMovie = !!(item && (item.type === "movie" || item.type === "film"));
    var sheetLabel = isMovie ? s.recommendedForYou : s.episodes;
    var sheetHtml = "";
    if (runtime.playerSheetOpen) {
      var body = "";
      if (isMovie) {
        if (runtime.playerRecsLoading) {
          body = '<div class="player-sheet-empty">' + esc(s.loading) + '</div>';
        } else if (!runtime.playerRecs.length) {
          body = '<div class="player-sheet-empty">' + esc(s.noResults) + '</div>';
        } else {
          body = '<div class="player-sheet-grid">' + runtime.playerRecs.map(function (rec) {
            return '<button class="sheet-card focusable" data-rec-id="' + esc(rec.id) + '">' +
              (rec.posterUrl ? '<img src="' + esc(rec.posterUrl) + '" alt="">' : '<div class="sheet-card-fallback">SF</div>') +
              '<div class="sheet-card-title">' + esc(rec.title) + '</div></button>';
          }).join("") + '</div>';
        }
      } else {
        var epsHtml = "";
        (item && item.seasons ? item.seasons : []).forEach(function (sn) {
          var eps = sn.episodes || [];
          if (!eps.length) return;
          epsHtml += '<div class="sheet-season">' + esc(sn.name || ("Season " + sn.number)) + '</div>';
          eps.forEach(function (ep) {
            var p = getEpisodeProgress(item.id, sn.number, ep.number);
            var pct = p && p.durationSec > 0 ? Math.min(100, Math.max(0, Math.round((p.positionSec / p.durationSec) * 100))) : 0;
            var done = p && isCompleted(p.positionSec, p.durationSec);
            var progHtml = pct > 0
              ? '<span style="display:flex;align-items:center;gap:12px;flex:1"><span class="episode-progress-bar"><span class="episode-progress-fill" style="width:' + pct + '%"></span></span><span style="color:#FF6D00;font-size:16px;font-weight:700">' + (done ? '100% ✓' : pct + '%') + '</span></span>'
              : '';
            epsHtml += '<button class="episode-row focusable" data-sheet-ep="' + esc(ep.playback_url || "") + '" data-sheet-ep-title="' + esc(item.title + " · S" + sn.number + "E" + ep.number) + '" data-sheet-ep-season="' + esc(sn.number) + '" data-sheet-ep-number="' + esc(ep.number) + '">' +
              '<span class="episode-num">E' + esc(ep.number) + '</span>' +
              '<span style="flex:1;display:flex;flex-direction:column;gap:8px">' +
              '<span style="display:flex;align-items:center;gap:14px"><span style="flex:1;font-size:19px;font-weight:600">' + esc(ep.name) + '</span>' +
              (done ? '<span style="color:#FF6D00;font-weight:700;font-size:18px">✓</span>' : '') +
              '<span style="color:#FF6D00">▶</span></span>' + progHtml + '</span></button>';
          });
        });
        body = epsHtml || '<div class="player-sheet-empty">' + esc(s.noEpisodes) + '</div>';
      }
      sheetHtml = '<div class="player-sheet">' +
        '<div class="player-sheet-head"><h2>' + esc(sheetLabel) + '</h2>' +
        '<button id="pl-sheet-close" class="btn focusable">' + esc(s.close) + '</button></div>' +
        '<div class="player-sheet-body">' + body + '</div></div>';
    }
    var fav = !!(item && isFav(item.id));
    return '<div class="player-root">' +
      '<video id="sf-video" class="player-video ' + (runtime.playerZoomed ? "zoomed" : "") + '" src="' + esc(runtime.playerUrl) + '" autoplay playsinline></video>' +
      '<div id="player-overlay" class="player-overlay ' + (runtime.overlayVisible ? "" : "hidden") + '">' +
      '<div class="player-top">' +
      '<button class="btn focusable" data-action="back">← ' + esc(s.back) + '</button>' +
      '<span class="player-title">' + esc(runtime.playerTitle) + '</span>' +
      '<button id="pl-fav" class="btn focusable' + (fav ? ' btn-primary' : '') + '" title="' + esc(s.favorites) + '">' + (fav ? '★' : '☆') + '</button>' +
      '<button id="pl-copy" class="btn focusable" title="' + esc(s.copyLink) + '">⧉</button>' +
      '</div>' +
      '<div id="player-seek" class="player-seek"><div id="player-seek-fill" class="player-seek-fill" style="width:0%"></div></div>' +
      '<div class="player-controls">' +
      '<button id="pl-toggle" class="btn btn-primary focusable">❚❚</button>' +
      '<button id="pl-rw" class="btn focusable">↺ -10s</button>' +
      '<button id="pl-ff" class="btn focusable">↻ +10s</button>' +
      '<button id="pl-subs" class="btn focusable' + (runtime.playerSubsOn ? ' btn-primary' : '') + '">CC</button>' +
      '<button id="pl-zoom" class="btn focusable">' + esc(runtime.playerZoomed ? s.zoomFill : s.zoomFit) + '</button>' +
      '<button id="pl-sheet" class="btn focusable">☰ ' + esc(sheetLabel) + '</button>' +
      '<span id="pl-time" class="player-time">00:00 / 00:00</span>' +
      '</div></div>' + sheetHtml + '</div>';
  }

  function renderUpdate() {
    var s = t();
    var st = runtime.updateState || { phase: "checking" };
    var body = "";
    if (st.phase === "checking") {
      body = '<div class="update-spinner"></div>' +
        '<h1 class="update-title">' + esc(s.updateChecking) + '</h1>';
    } else if (st.phase === "available" && runtime.updateInfo) {
      var info = runtime.updateInfo;
      var notes = info.notes
        ? '<div class="update-notes"><div class="update-notes-title">' + esc(s.updateWhatsNew) + '</div>' +
          '<div class="update-notes-body">' + esc(info.notes) + '</div></div>'
        : '';
      body = '<h1 class="update-title">' + esc(s.updateAvailable) + '</h1>' +
        '<div class="update-versions">' +
        '<div class="update-version"><span>' + esc(s.updateCurrentLabel) + '</span><strong>' + esc(window.SF_UPDATE.currentVersion) + '</strong></div>' +
        '<div class="update-arrow">→</div>' +
        '<div class="update-version update-version-new"><span>' + esc(s.updateNewLabel) + '</span><strong>' + esc(info.version) + '</strong></div>' +
        '</div>' + notes +
        '<p class="update-preserved">' + esc(s.updatePreserved) + '</p>' +
        '<div class="btn-row update-actions">' +
        '<button class="btn btn-primary focusable" data-action="update-now">' + esc(s.updateInstallNow) + '</button>' +
        '<button class="btn focusable" data-action="update-later">' + esc(s.updateLater) + '</button>' +
        '</div>';
    } else if (st.phase === "downloaded") {
      body = '<h1 class="update-title">' + esc(s.updateAvailable) + '</h1>' +
        '<p class="update-preserved">' + esc(s.updateDownloadStarted) + '</p>' +
        '<div class="btn-row update-actions">' +
        '<button class="btn btn-primary focusable" data-action="update-later">' + esc(s.updateLater) + '</button>' +
        '</div>';
    }
    return '<div class="update-screen"><div class="update-card">' +
      '<div class="update-icon">↻</div>' + body + '</div></div>';
  }

  function dismissUpdate() {
    runtime.updateState = null;
    runtime.screen = "main";
    render();
    if (!runtime.movies.length && !runtime.series.length) loadHome();
  }

  function startWebosUpdate() {
    var info = runtime.updateInfo;
    if (!info) return;
    var a = document.createElement("a");
    a.href = info.url;
    a.target = "_blank";
    a.download = info.name || "";
    document.body.appendChild(a);
    a.click();
    a.remove();
    runtime.updateState = { phase: "downloaded" };
    render();
  }

  function render() {
    var root = document.getElementById("app");
    if (runtime.screen === "update") {
      root.innerHTML = renderUpdate();
      wireEvents();
      focusFirst();
      return;
    }
    if (runtime.splashVisible) {
      root.innerHTML = renderSplash();
      return;
    }
    if (runtime.screen === "player") {
      root.innerHTML = renderPlayer();
      wirePlayer();
      return;
    }
    if (runtime.screen === "details") {
      root.innerHTML = renderDetails();
      wireEvents();
      focusFirst();
      return;
    }
    var main = "";
    if (runtime.tab === "home") main = renderHome();
    else if (runtime.tab === "search") main = renderSearch();
    else if (runtime.tab === "continue") main = renderLibrary(t().continueWatching, state.continueWatching, t().noContinueTitle, t().noContinueDesc, true);
    else if (runtime.tab === "favorites") main = renderLibrary(t().favorites, state.favorites, t().noFavTitle, t().noFavDesc, false);
    else if (runtime.tab === "settings") main = renderSettings();

    root.innerHTML = renderNav() + '<main class="main-content">' + main + '</main>';
    wireEvents();
  }

  function wirePlayer() {
    var v = document.getElementById("sf-video");
    if (!v) return;
    var resumeItem = state.continueWatching.find(function (c) {
      return runtime.playerItem && String(c.id) === String(runtime.playerItem.id);
    });
    v.addEventListener("loadedmetadata", function () {
      if (!runtime.playerItem) return;
      var epProgress = runtime.playerSeason != null && runtime.playerEpisode != null
        ? getEpisodeProgress(runtime.playerItem.id, runtime.playerSeason, runtime.playerEpisode)
        : null;
      var savedPos = 0;
      var savedDur = 0;
      if (epProgress) {
        savedPos = epProgress.positionSec || 0;
        savedDur = epProgress.durationSec || 0;
      } else if (resumeItem && runtime.playerSeason == null) {
        savedPos = resumeItem.positionSec || 0;
        savedDur = resumeItem.durationSec || 0;
      }
      if (savedPos > 5 && savedDur > 0 && !isCompleted(savedPos, savedDur) && savedPos < v.duration - 10) {
        v.currentTime = savedPos;
      }
    });
    v.addEventListener("timeupdate", function () {
      var fill = document.getElementById("player-seek-fill");
      var tm = document.getElementById("pl-time");
      if (fill && v.duration > 0) fill.style.width = ((v.currentTime / v.duration) * 100) + "%";
      if (tm) tm.textContent = fmtTime(v.currentTime) + " / " + fmtTime(v.duration);
      if (runtime.playerItem && Math.floor(v.currentTime) % 5 === 0) {
        saveProgress(runtime.playerItem, v.currentTime, v.duration, runtime.playerSeason, runtime.playerEpisode);
      }
    });
    v.addEventListener("ended", function () {
      if (runtime.playerItem) {
        var dur = v.duration || v.currentTime || 0;
        if (dur > 0) saveProgress(runtime.playerItem, dur, dur, runtime.playerSeason, runtime.playerEpisode);
      }
    });
    v.addEventListener("error", function () {
      showToast("Playback error — verify stream URL / CORS headers");
    });

    document.getElementById("pl-toggle").onclick = function () {
      if (v.paused) { v.play(); this.textContent = "❚❚"; } else { v.pause(); this.textContent = "▶"; }
      scheduleHideOverlay();
    };
    document.getElementById("pl-rw").onclick = function () { v.currentTime = Math.max(0, v.currentTime - 10); scheduleHideOverlay(); };
    document.getElementById("pl-ff").onclick = function () { v.currentTime = Math.min(v.duration || v.currentTime + 10, v.currentTime + 10); scheduleHideOverlay(); };
    document.getElementById("pl-zoom").onclick = function () {
      runtime.playerZoomed = !runtime.playerZoomed;
      v.classList.toggle("zoomed", runtime.playerZoomed);
      this.textContent = runtime.playerZoomed ? t().zoomFill : t().zoomFit;
      this.classList.toggle("btn-primary", runtime.playerZoomed);
      scheduleHideOverlay();
    };
    var favBtn = document.getElementById("pl-fav");
    if (favBtn) favBtn.onclick = function () {
      var it = runtime.playerItem;
      if (!it) return;
      if (isFav(it.id)) {
        state.favorites = state.favorites.filter(function (f) { return String(f.id) !== String(it.id); });
      } else {
        state.favorites.unshift(it);
      }
      saveState();
      var active = isFav(it.id);
      this.textContent = active ? "★" : "☆";
      this.classList.toggle("btn-primary", active);
      showToast(active ? t().addFavorite : t().removeFavorite);
      scheduleHideOverlay();
    };
    var copyBtn = document.getElementById("pl-copy");
    if (copyBtn) copyBtn.onclick = function () {
      var text = runtime.playerUrl || "";
      function fallbackCopy() {
        try {
          var ta = document.createElement("textarea");
          ta.value = text;
          ta.style.position = "fixed";
          ta.style.opacity = "0";
          document.body.appendChild(ta);
          ta.select();
          document.execCommand("copy");
          ta.remove();
        } catch (e) {}
      }
      try {
        if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).catch(fallbackCopy);
        else fallbackCopy();
      } catch (e) { fallbackCopy(); }
      showToast(t().copyLink);
      scheduleHideOverlay();
    };
    var subsBtn = document.getElementById("pl-subs");
    if (subsBtn) subsBtn.onclick = function () {
      runtime.playerSubsOn = !runtime.playerSubsOn;
      try {
        var tracks = v.textTracks || [];
        for (var i = 0; i < tracks.length; i++) tracks[i].mode = runtime.playerSubsOn ? "showing" : "disabled";
      } catch (e) {}
      this.classList.toggle("btn-primary", runtime.playerSubsOn);
      scheduleHideOverlay();
    };
    var seek = document.getElementById("player-seek");
    if (seek) seek.onclick = function (ev) {
      var rect = seek.getBoundingClientRect();
      if (rect.width > 0 && v.duration > 0) {
        var ratio = Math.min(1, Math.max(0, (ev.clientX - rect.left) / rect.width));
        v.currentTime = ratio * v.duration;
      }
      scheduleHideOverlay();
    };
    var sheetBtn = document.getElementById("pl-sheet");
    if (sheetBtn) sheetBtn.onclick = function () {
      runtime.playerSheetOpen = !runtime.playerSheetOpen;
      renderPlayerRefresh();
    };
    var sheetClose = document.getElementById("pl-sheet-close");
    if (sheetClose) sheetClose.onclick = function () {
      runtime.playerSheetOpen = false;
      renderPlayerRefresh();
    };
    document.querySelectorAll("[data-rec-id]").forEach(function (el) {
      el.onclick = function () {
        var rec = findItemById(el.getAttribute("data-rec-id"));
        runtime.playerSheetOpen = false;
        if (rec) openDetails(rec);
      };
    });
    document.querySelectorAll("[data-sheet-ep]").forEach(function (el) {
      el.onclick = function () {
        var url = el.getAttribute("data-sheet-ep");
        var title = el.getAttribute("data-sheet-ep-title");
        var season = parseInt(el.getAttribute("data-sheet-ep-season"), 10);
        var ep = parseInt(el.getAttribute("data-sheet-ep-number"), 10);
        runtime.playerSheetOpen = false;
        if (url) openPlayer(url, title, runtime.playerItem, isNaN(season) ? null : season, isNaN(ep) ? null : ep);
        else promptDirectPlay(title, runtime.playerItem);
      };
    });
    document.querySelector('[data-action="back"]').onclick = goBack;
    focusFirst();
  }

  function wireEvents() {
    document.querySelectorAll("[data-nav]").forEach(function (el) {
      el.onclick = function () {
        runtime.tab = el.getAttribute("data-nav");
        runtime.screen = "main";
        render();
        focusFirst();
      };
    });
    document.querySelectorAll('[data-action="open"]').forEach(function (el) {
      el.onclick = function () {
        var item = findItemById(el.getAttribute("data-id"));
        if (item) openDetails(item);
      };
    });
    document.querySelectorAll('[data-action="back"]').forEach(function (el) {
      el.onclick = goBack;
    });
    document.querySelectorAll('[data-action="toggle-fav"]').forEach(function (el) {
      el.onclick = function () { if (runtime.selectedItem) toggleFav(runtime.selectedItem); };
    });
    document.querySelectorAll('[data-action="play-item"]').forEach(function (el) {
      el.onclick = function () {
        var it = runtime.selectedItem;
        if (!it) return;
        if (it.seasons && it.seasons.length) {
          var cw = state.continueWatching.find(function (c) { return String(c.id) === String(it.id); });
          var targetSeason = cw && cw.lastSeasonNumber != null ? cw.lastSeasonNumber : it.seasons[0].number;
          var sn = it.seasons.find(function (x) { return x.number === targetSeason; }) || it.seasons[0];
          var eps = sn.episodes || [];
          var targetEpNum = cw && cw.lastEpisodeNumber != null ? cw.lastEpisodeNumber : (eps[0] ? eps[0].number : null);
          var ep = eps.find(function (x) { return x.number === targetEpNum; }) || eps[0];
          if (ep && ep.playback_url) {
            openPlayer(ep.playback_url, it.title + " · S" + sn.number + "E" + ep.number, it, sn.number, ep.number);
            return;
          }
        }
        if (it.playbackUrl) openPlayer(it.playbackUrl, it.title, it);
        else promptDirectPlay(it.title, it);
      };
    });
    document.querySelectorAll('[data-action="direct-play"]').forEach(function (el) {
      el.onclick = function () { promptDirectPlay("StreamForge", null); };
    });
    document.querySelectorAll('[data-action="update-now"]').forEach(function (el) {
      el.onclick = startWebosUpdate;
    });
    document.querySelectorAll('[data-action="update-later"]').forEach(function (el) {
      el.onclick = dismissUpdate;
    });
    document.querySelectorAll("[data-ep-url]").forEach(function (el) {
      el.onclick = function () {
        var url = el.getAttribute("data-ep-url");
        var title = el.getAttribute("data-ep-title");
        var season = parseInt(el.getAttribute("data-ep-season"), 10);
        var ep = parseInt(el.getAttribute("data-ep-number"), 10);
        if (url) openPlayer(url, title, runtime.selectedItem, isNaN(season) ? null : season, isNaN(ep) ? null : ep);
        else promptDirectPlay(title, runtime.selectedItem);
      };
    });
    document.querySelectorAll("[data-recent]").forEach(function (el) {
      el.onclick = function () { runSearch(el.getAttribute("data-recent")); };
    });
    document.querySelectorAll("[data-lang]").forEach(function (el) {
      el.onclick = function () {
        state.lang = el.getAttribute("data-lang");
        saveState();
        loadHome();
        render();
      };
    });

    var sBtn = document.getElementById("search-btn");
    var sInp = document.getElementById("search-input");
    if (sBtn && sInp) {
      sBtn.onclick = function () { runSearch(sInp.value); };
      sInp.onkeydown = function (e) { if (e.key === "Enter") runSearch(sInp.value); };
    }

    var saveBtn = document.getElementById("cfg-save");
    if (saveBtn) {
      saveBtn.onclick = function () {
        state.serverUrl = document.getElementById("cfg-server").value.trim();
        saveState();
        showToast(t().saved);
        loadHome();
      };
    }
    var clearBtn = document.getElementById("cfg-clear");
    if (clearBtn) {
      clearBtn.onclick = function () {
        state.favorites = [];
        state.continueWatching = [];
        state.episodeProgress = {};
        state.recentSearches = [];
        saveState();
        showToast(t().cleared);
        render();
      };
    }
  }

  function promptDirectPlay(title, item) {
    var url = window.prompt(t().playStreamPrompt, "");
    if (url && url.trim()) openPlayer(url.trim(), title, item);
  }

  function runSearch(q) {
    var cleaned = (q || "").trim();
    if (!cleaned) return;
    runtime.searchQuery = cleaned;
    state.recentSearches = [cleaned].concat(state.recentSearches.filter(function (x) { return x.toLowerCase() !== cleaned.toLowerCase(); })).slice(0, 8);
    saveState();
    var cfg = { lang: state.lang, serverUrl: state.serverUrl };
    window.SF_API.search(cfg, cleaned).then(function (list) {
      runtime.searchResults = list;
      render();
    }).catch(function () {
      showToast(t().noResults);
    });
  }

  function goBack() {
    if (runtime.screen === "update") {
      dismissUpdate();
    } else if (runtime.screen === "player") {
      runtime.screen = runtime.selectedItem ? "details" : "main";
      render();
      focusFirst();
    } else if (runtime.screen === "details") {
      runtime.screen = "main";
      render();
      focusFirst();
    }
  }

  function focusFirst() {
    var el = document.querySelector(".focusable");
    if (el) el.focus();
  }

  // Spatial D-Pad navigation + LG webOS remote keys
  document.addEventListener("keydown", function (e) {
    var key = e.keyCode || e.which;
    // LG Back (461) or Escape
    if (key === 461 || key === 27) {
      if (runtime.screen !== "main") {
        e.preventDefault();
        goBack();
      }
      return;
    }

    if (runtime.screen === "player") {
      var v = document.getElementById("sf-video");
      scheduleHideOverlay();
      if (v) {
        if (key === 415) { v.play(); return; }      // MediaPlay
        if (key === 19) { v.pause(); return; }      // MediaPause
        if (key === 413) { goBack(); return; }      // MediaStop
        if (key === 412) { v.currentTime = Math.max(0, v.currentTime - 10); return; } // RW
        if (key === 417) { v.currentTime += 10; return; } // FF
      }
    }

    // Spatial arrow-key focus movement across .focusable elements
    if (key >= 37 && key <= 40 && document.activeElement.tagName !== "INPUT") {
      e.preventDefault();
      var nodes = Array.prototype.slice.call(document.querySelectorAll(".focusable")).filter(function (n) {
        return n.offsetParent !== null;
      });
      if (!nodes.length) return;
      var cur = document.activeElement;
      if (nodes.indexOf(cur) === -1) { nodes[0].focus(); return; }
      var cr = cur.getBoundingClientRect();
      var cx = cr.left + cr.width / 2;
      var cy = cr.top + cr.height / 2;
      var best = null, bestScore = Infinity;

      nodes.forEach(function (n) {
        if (n === cur) return;
        var r = n.getBoundingClientRect();
        var nx = r.left + r.width / 2;
        var ny = r.top + r.height / 2;
        var dx = nx - cx;
        var dy = ny - cy;
        if (key === 37 && dx >= -10) return; // left
        if (key === 39 && dx <= 10) return;  // right
        if (key === 38 && dy >= -10) return; // up
        if (key === 40 && dy <= 10) return;  // down
        var primary = (key === 37 || key === 39) ? Math.abs(dx) : Math.abs(dy);
        var cross = (key === 37 || key === 39) ? Math.abs(dy) : Math.abs(dx);
        var score = primary + cross * 2.2;
        if (score < bestScore) { bestScore = score; best = n; }
      });
      if (best) {
        best.focus();
        if (best.scrollIntoView) best.scrollIntoView({ block: "nearest", inline: "nearest" });
      }
    }
  });

  function beginUpdateCheck() {
    // Load the Home subito (splash con logo e barra) enquanto il controllo
    // aggiornamenti gira in background e compare solo se c'è una nuova versione.
    render();
    loadHome();
    if (!window.SF_UPDATE) return;
    window.SF_UPDATE.check().then(function (info) {
      if (info) {
        runtime.updateInfo = info;
        runtime.updateState = { phase: "available" };
        runtime.screen = "update";
        render();
      }
    }).catch(function () {});
  }

  beginUpdateCheck();
})();
