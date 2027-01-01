// Keeps the download buttons current between site builds: asks GitHub for the latest release
// and updates the links if a newer one is out. If the request fails, the built links stay.
(function () {
  var buttons = document.querySelectorAll("[data-latest-apk]");
  if (!buttons.length) return;
  fetch("https://api.github.com/repos/lionblaze55/zenith/releases/latest", { headers: { Accept: "application/vnd.github+json" } })
    .then(function (r) { return r.ok ? r.json() : null; })
    .then(function (rel) {
      if (!rel) return;
      var apk = (rel.assets || []).filter(function (a) { return /\.apk$/.test(a.name); })[0];
      if (!apk) return;
      var version = rel.tag_name.replace(/^v/, "");
      var size = (apk.size / 1048576).toFixed(1) + " MB";
      var date = new Date(rel.published_at).toLocaleDateString("en-US", { month: "long", day: "numeric", year: "numeric" });
      buttons.forEach(function (b) {
        b.href = apk.browser_download_url;
        var v = b.querySelector("[data-latest-version]");
        if (v) v.textContent = version; else b.textContent = "Download " + version;
      });
      document.querySelectorAll("[data-latest-meta]").forEach(function (m) { m.textContent = "APK · " + size + " · " + date; });
    })
    .catch(function () {});
})();
