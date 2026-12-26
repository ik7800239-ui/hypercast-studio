(function () {
  "use strict";
  var cfg = window.HYPERCAST_ADS || {};
  if (!cfg.familySafeOnly || cfg.allowPopunders) {
    console.warn("HyperCast AdBridge blocked unsafe config.");
    return;
  }
  var lastTrigger = 0;
  var loaded = false;

  function loadSafeMonetag() {
    if (loaded) return;
    loaded = true;
    var web = cfg.web || {};
    if (web.monetagScriptUrl && web.monetagInPageZoneId) {
      var s = document.createElement("script");
      s.async = true;
      s.dataset.zone = web.monetagInPageZoneId;
      s.src = web.monetagScriptUrl;
      document.head.appendChild(s);
    }
  }

  document.addEventListener("click", function (e) {
    var btn = e.target && e.target.closest("[data-ad-safe='1']");
    if (!btn) return;
    var now = Date.now();
    if (now - lastTrigger < (cfg.buttonCooldownMs || 600)) return;
    lastTrigger = now;
    loadSafeMonetag();
  }, { passive: true });
})();
