(function () {
  var REPO = "Ludix45/StreamForge_Multiplatform";
  var RELEASES_URL = "https://api.github.com/repos/" + REPO + "/releases?per_page=50";
  var CURRENT_VERSION = "1.0.2";

  function extractVersion(raw) {
    var m = String(raw || "").match(/(\d+(?:\.\d+)+)/);
    return m ? m[1] : "";
  }

  function parseVersion(v) {
    return extractVersion(v).split(".").map(function (n) { return parseInt(n, 10) || 0; });
  }

  function isNewer(remote, current) {
    var r = parseVersion(remote);
    var c = parseVersion(current);
    var size = Math.max(r.length, c.length);
    for (var i = 0; i < size; i++) {
      var rv = r[i] || 0;
      var cv = c[i] || 0;
      if (rv > cv) return true;
      if (rv < cv) return false;
    }
    return false;
  }

  /**
   * Controlla gli aggiornamenti dalla branch corrispondente (canale Test:
   * pre-release con tag "webos-v*").
   */
  function check() {
    return fetch(RELEASES_URL, {
      headers: { "Accept": "application/vnd.github+json" },
      credentials: "omit"
    }).then(function (r) {
      if (!r.ok) throw new Error("HTTP " + r.status);
      return r.json();
    }).then(function (releases) {
      var best = null;
      (releases || []).forEach(function (rel) {
        var tag = rel.tag_name || "";
        if (tag.indexOf("webos-v") !== 0) return;
        var asset = (rel.assets || []).find(function (a) { return /\.ipk$/i.test(a.name || ""); });
        if (!asset) return;
        var version = extractVersion(tag) || extractVersion(asset.name);
        if (!version || !isNewer(version, CURRENT_VERSION)) return;
        if (!best || isNewer(version, best.version)) {
          best = {
            version: version,
            tag: tag,
            notes: (rel.body || "").trim(),
            url: asset.browser_download_url,
            name: asset.name,
            size: asset.size || 0
          };
        }
      });
      return best;
    });
  }

  window.SF_UPDATE = {
    currentVersion: CURRENT_VERSION,
    check: check
  };
})();
