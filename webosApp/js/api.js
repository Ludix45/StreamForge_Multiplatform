(function () {
  // Public, keyless metadata catalog (Cinemeta / Stremio public addon).
  // No TMDB key is ever required by the app.
  var CINEMETA_BASE = "https://v3-cinemeta.strem.io";
  var cache = {};

  function fetchJson(url) {
    return fetch(url, { credentials: "omit" }).then(function (r) {
      if (!r.ok) throw new Error("HTTP " + r.status);
      return r.json();
    });
  }

  function cachedJson(url) {
    var hit = cache[url];
    if (hit && Date.now() - hit.at < 10 * 60 * 1000) return Promise.resolve(hit.data);
    return fetchJson(url).then(function (data) {
      cache[url] = { at: Date.now(), data: data };
      return data;
    });
  }

  function normalizeServer(url) {
    return (url || "").trim().replace(/\/+$/, "");
  }

  function cinemetaType(type) {
    return type === "series" || type === "tv" ? "series" : "movie";
  }

  function mediaType(type) {
    return cinemetaType(type) === "series" ? "tv" : "movie";
  }

  function posterUrl(value) {
    return value ? String(value).replace("/poster/small/", "/poster/medium/") : "";
  }

  function backdropUrl(value) {
    return value ? String(value).replace("/background/medium/", "/background/large/") : "";
  }

  function mapCinemeta(obj, forcedType) {
    var type = forcedType || cinemetaType(obj.type);
    var date = obj.releaseInfo || obj.year || obj.released || "";
    return {
      id: String(obj.id || obj.imdb_id || ""),
      imdbId: String(obj.id || obj.imdb_id || ""),
      title: obj.name || obj.title || "Untitled",
      type: mediaType(type),
      overview: obj.description || "",
      posterUrl: posterUrl(obj.poster),
      backdropUrl: backdropUrl(obj.background),
      year: String(date).slice(0, 4),
      rating: obj.imdbRating ? String(obj.imdbRating) : "",
      genres: obj.genres || obj.genre || [],
      playbackUrl: "",
      seasons: []
    };
  }

  function mapServerItem(it, fallbackType) {
    return {
      id: String(it.id),
      imdbId: it.imdb_id || "",
      title: it.name,
      type: it.media_type || fallbackType || "movie",
      overview: it.description || "",
      posterUrl: it.poster_url || "",
      backdropUrl: it.backdrop_url || "",
      year: it.year || "",
      rating: it.rating ? String(it.rating) : "",
      playbackUrl: it.playback_url || "",
      seasons: it.seasons || [],
      fromServer: true
    };
  }

  function seasonsFromMeta(meta) {
    var videos = (meta && meta.videos) || [];
    var grouped = {};
    videos.forEach(function (v) {
      var sn = Number(v.season);
      var ep = Number(v.episode);
      if (!(sn > 0) || !(ep > 0)) return;
      if (!grouped[sn]) grouped[sn] = {};
      grouped[sn][ep] = {
        number: ep,
        name: v.name || v.title || ("Episodio " + ep),
        overview: v.overview || "",
        playback_url: ""
      };
    });
    return Object.keys(grouped).map(function (sn) {
      var numbers = Object.keys(grouped[sn]).map(Number).sort(function (a, b) { return a - b; });
      return {
        number: Number(sn),
        name: "Stagione " + sn,
        episodes: numbers.map(function (n) { return grouped[sn][n]; })
      };
    }).sort(function (a, b) { return a.number - b.number; });
  }

  function catalog(type, extra) {
    var t = cinemetaType(type);
    var url = CINEMETA_BASE + "/catalog/" + t + "/top" + (extra || "") + ".json";
    return cachedJson(url).then(function (data) {
      return (data.metas || []).map(function (o) { return mapCinemeta(o, t); });
    });
  }

  function searchType(query, type) {
    var encoded = encodeURIComponent(query).replace(/%20/g, "%20");
    var t = cinemetaType(type);
    var url = CINEMETA_BASE + "/catalog/" + t + "/top/search=" + encoded + ".json";
    return cachedJson(url).then(function (data) {
      return (data.metas || []).map(function (o) { return mapCinemeta(o, t); });
    });
  }

  function metaFor(imdbId, type) {
    if (!imdbId || String(imdbId).indexOf("tt") !== 0) return Promise.resolve(null);
    var url = CINEMETA_BASE + "/meta/" + cinemetaType(type) + "/" + imdbId + ".json";
    return cachedJson(url).then(function (data) { return data.meta || null; });
  }

  function genresOf(meta) {
    return (meta && (meta.genres || meta.genre)) || [];
  }

  window.SF_API = {
    getTrending: function (cfg, type) {
      var server = normalizeServer(cfg.serverUrl);
      if (server) {
        return fetchJson(server + "/api/media/catalog?type=" + encodeURIComponent(type)).then(function (data) {
          return (data.items || []).map(function (it) { return mapServerItem(it, type); });
        });
      }
      return catalog(type).catch(function () { return []; });
    },

    getGenre: function (cfg, genreId) {
      var server = normalizeServer(cfg.serverUrl);
      if (server) return Promise.resolve([]);
      var genre = ({
        28: "Action", 35: "Comedy", 12: "Adventure", 16: "Animation",
        18: "Drama", 27: "Horror", 878: "Sci-Fi", 53: "Thriller"
      })[genreId];
      if (!genre) return Promise.resolve([]);
      return catalog("movie", "/genre=" + encodeURIComponent(genre)).catch(function () { return []; });
    },

    search: function (cfg, query) {
      var server = normalizeServer(cfg.serverUrl);
      if (server) {
        return fetchJson(server + "/api/media/catalog?q=" + encodeURIComponent(query)).then(function (data) {
          return (data.items || []).map(function (it) { return mapServerItem(it); });
        });
      }
      return Promise.all([
        searchType(query, "movie").catch(function () { return []; }),
        searchType(query, "series").catch(function () { return []; })
      ]).then(function (lists) {
        var seen = {};
        return lists[0].concat(lists[1]).filter(function (item) {
          if (seen[item.id]) return false;
          seen[item.id] = true;
          return true;
        });
      });
    },

    getRecommendations: function (cfg, seeds, limit) {
      var cleanSeeds = (seeds || []).filter(function (x) { return x && x.title; }).slice(0, 4);
      if (!cleanSeeds.length) return Promise.resolve([]);
      return Promise.all(cleanSeeds.map(function (seed) {
        var isMovie = seed.type !== "tv" && seed.type !== "serie";
        var imdb = seed.imdbId || (String(seed.id || "").indexOf("tt") === 0 ? seed.id : "");
        var seedPromise = imdb
          ? Promise.resolve({ imdbId: imdb, isMovie: isMovie })
          : searchType(seed.title, isMovie ? "movie" : "series").then(function (results) {
              var first = results[0];
              return first ? { imdbId: first.imdbId, isMovie: isMovie } : null;
            }).catch(function () { return null; });
        return seedPromise.then(function (found) {
          if (!found) return [];
          return metaFor(found.imdbId, found.isMovie ? "movie" : "series").then(function (meta) {
            var genres = genresOf(meta).slice(0, 2);
            if (!genres.length) genres = [found.isMovie ? "Action" : "Drama"];
            return Promise.all(genres.map(function (genre) {
              return catalog(found.isMovie ? "movie" : "series", "/genre=" + encodeURIComponent(genre))
                .catch(function () { return []; });
            })).then(function (batches) {
              var out = [];
              batches.forEach(function (batch) { out = out.concat(batch); });
              return out;
            });
          });
        }).catch(function () { return []; });
      })).then(function (batches) {
        var scores = {};
        var items = {};
        var seedNames = {};
        cleanSeeds.forEach(function (s) { seedNames[String(s.title || "").toLowerCase().trim()] = true; });
        batches.forEach(function (list) {
          list.forEach(function (item) {
            var key = String(item.id);
            var nameKey = String(item.title || "").toLowerCase().trim();
            if (seedNames[nameKey]) return;
            if (scores[key] === undefined) { scores[key] = 0; items[key] = item; }
            scores[key] += 1 + (parseFloat(item.rating) || 0) / 10;
          });
        });
        return Object.keys(items).map(function (id) {
          return { item: items[id], score: scores[id] };
        }).sort(function (a, b) { return b.score - a.score; })
          .map(function (x) { return x.item; })
          .slice(0, limit || 24);
      });
    },

    getDetails: function (cfg, item) {
      var server = normalizeServer(cfg.serverUrl);
      if (server && item.fromServer) {
        return fetchJson(server + "/api/media/items/" + encodeURIComponent(item.id)).then(function (data) {
          var it = data.item || data;
          var mapped = mapServerItem(it, item.type);
          mapped.overview = mapped.overview || item.overview;
          mapped.posterUrl = mapped.posterUrl || item.posterUrl;
          mapped.backdropUrl = mapped.backdropUrl || item.backdropUrl;
          mapped.playbackUrl = mapped.playbackUrl || item.playbackUrl;
          return mapped;
        });
      }
      var imdb = item.imdbId || (String(item.id || "").indexOf("tt") === 0 ? item.id : "");
      if (!imdb) return Promise.resolve(item);
      return metaFor(imdb, item.type).then(function (meta) {
        if (!meta) return item;
        var mapped = mapCinemeta(meta, cinemetaType(item.type));
        mapped.id = item.id;
        mapped.imdbId = imdb;
        mapped.seasons = seasonsFromMeta(meta);
        return mapped;
      }).catch(function () { return item; });
    }
  };
})();
