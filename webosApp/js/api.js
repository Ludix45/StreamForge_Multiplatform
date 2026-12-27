(function () {
  var TMDB_BASE = "https://api.themoviedb.org/3";
  var IMG_W500 = "https://image.tmdb.org/t/p/w500";
  var IMG_W1280 = "https://image.tmdb.org/t/p/w1280";

  function locale(lang) {
    if (lang === "en") return "en-US";
    if (lang === "es") return "es-ES";
    if (lang === "fr") return "fr-FR";
    return "it-IT";
  }

  function mapTmdbItem(obj, forcedType) {
    var type = forcedType || (obj.media_type === "tv" || obj.first_air_date ? "tv" : "movie");
    var date = obj.release_date || obj.first_air_date || "";
    return {
      id: String(obj.id),
      title: obj.title || obj.name || "Untitled",
      type: type,
      overview: obj.overview || "",
      posterUrl: obj.poster_path ? IMG_W500 + obj.poster_path : "",
      backdropUrl: obj.backdrop_path ? IMG_W1280 + obj.backdrop_path : "",
      year: date ? date.slice(0, 4) : "",
      rating: obj.vote_average ? Number(obj.vote_average).toFixed(1) : "",
      playbackUrl: obj.playback_url || "",
      seasons: obj.seasons || []
    };
  }

  function fetchJson(url) {
    return fetch(url, { credentials: "omit" }).then(function (r) {
      if (!r.ok) throw new Error("HTTP " + r.status);
      return r.json();
    });
  }

  function normalizeServer(url) {
    return (url || "").trim().replace(/\/+$/, "");
  }

  window.SF_API = {
    getTrending: function (cfg, type) {
      var server = normalizeServer(cfg.serverUrl);
      if (server) {
        return fetchJson(server + "/api/media/catalog?type=" + encodeURIComponent(type)).then(function (data) {
          return (data.items || []).map(function (it) {
            return {
              id: String(it.id),
              title: it.name,
              type: it.media_type || type,
              overview: it.description || "",
              posterUrl: it.poster_url || "",
              backdropUrl: it.backdrop_url || "",
              year: it.year || "",
              rating: it.rating ? String(it.rating) : "",
              playbackUrl: it.playback_url || "",
              fromServer: true
            };
          });
        });
      }
      if (!cfg.tmdbKey) return Promise.resolve([]);
      var url = TMDB_BASE + "/trending/" + type + "/week?api_key=" + encodeURIComponent(cfg.tmdbKey) + "&language=" + locale(cfg.lang);
      return fetchJson(url).then(function (data) {
        return (data.results || []).map(function (o) { return mapTmdbItem(o, type); });
      });
    },

    getGenre: function (cfg, genreId) {
      if (!cfg.tmdbKey) return Promise.resolve([]);
      var url = TMDB_BASE + "/discover/movie?api_key=" + encodeURIComponent(cfg.tmdbKey) + "&language=" + locale(cfg.lang) + "&with_genres=" + genreId + "&sort_by=popularity.desc";
      return fetchJson(url).then(function (data) {
        return (data.results || []).map(function (o) { return mapTmdbItem(o, "movie"); });
      });
    },

    search: function (cfg, query) {
      var server = normalizeServer(cfg.serverUrl);
      if (server) {
        return fetchJson(server + "/api/media/catalog?q=" + encodeURIComponent(query)).then(function (data) {
          return (data.items || []).map(function (it) {
            return {
              id: String(it.id),
              title: it.name,
              type: it.media_type || "movie",
              overview: it.description || "",
              posterUrl: it.poster_url || "",
              backdropUrl: it.backdrop_url || "",
              year: it.year || "",
              rating: it.rating ? String(it.rating) : "",
              playbackUrl: it.playback_url || "",
              fromServer: true
            };
          });
        });
      }
      if (!cfg.tmdbKey) return Promise.resolve([]);
      var url = TMDB_BASE + "/search/multi?api_key=" + encodeURIComponent(cfg.tmdbKey) + "&language=" + locale(cfg.lang) + "&query=" + encodeURIComponent(query);
      return fetchJson(url).then(function (data) {
        return (data.results || []).filter(function (o) { return o.media_type === "movie" || o.media_type === "tv"; })
          .map(function (o) { return mapTmdbItem(o); });
      });
    },

    getDetails: function (cfg, item) {
      var server = normalizeServer(cfg.serverUrl);
      if (server && item.fromServer) {
        return fetchJson(server + "/api/media/items/" + encodeURIComponent(item.id)).then(function (data) {
          var it = data.item || data;
          return {
            id: String(it.id),
            title: it.name,
            type: it.media_type || item.type,
            overview: it.description || item.overview,
            posterUrl: it.poster_url || item.posterUrl,
            backdropUrl: it.backdrop_url || item.backdropUrl,
            year: it.year || item.year,
            rating: it.rating ? String(it.rating) : item.rating,
            playbackUrl: it.playback_url || item.playbackUrl,
            seasons: it.seasons || [],
            fromServer: true
          };
        });
      }
      return Promise.resolve(item);
    }
  };
})();
