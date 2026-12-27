package com.appointmentbot.browser

/**
 * Detection must work AFTER Submit, when the site injects CAPTCHA asynchronously.
 * Covers Google reCAPTCHA v2 and Cloudflare Turnstile without relying on a single fixed selector.
 */
object CaptchaPageScripts {

    /**
     * Returns JSON:
     * {found,type,sitekey,invisible,url,source,hasIframe,hasWidget}
     */
    val DETECT = """
    (function(){
      var out = {
        found:false, type:null, sitekey:null, invisible:false,
        url: location.href, source:null, hasIframe:false, hasWidget:false
      };
      function okKey(k){
        if (!k || typeof k !== 'string') return false;
        k = k.trim();
        if (k.length < 10) return false;
        return true;
      }
      function setKey(k, type, source){
        if (!okKey(k)) return false;
        out.sitekey = k.trim();
        out.type = type;
        out.source = source;
        out.found = true;
        return true;
      }
      function pickAttr(el){
        if (!el || !el.getAttribute) return null;
        return el.getAttribute('data-sitekey') || el.getAttribute('data-site-key') || el.getAttribute('data-sitekey-v2') || null;
      }
      // --- iframes (recaptcha / turnstile) ---
      var iframes = document.querySelectorAll('iframe');
      for (var i=0;i<iframes.length;i++){
        var src = iframes[i].src || iframes[i].getAttribute('src') || '';
        if (!src) continue;
        if (src.indexOf('recaptcha') >= 0 || src.indexOf('google.com/recaptcha') >= 0) {
          out.hasIframe = true;
          out.type = out.type || 'recaptcha';
          var m = src.match(/[?&]k=([^&]+)/);
          if (m && setKey(decodeURIComponent(m[1]), 'recaptcha', 'iframe-k')) return JSON.stringify(out);
        }
        if (src.indexOf('challenges.cloudflare.com') >= 0 || src.indexOf('turnstile') >= 0) {
          out.hasIframe = true;
          out.type = out.type || 'turnstile';
        }
      }
      // --- explicit widgets ---
      var nodes = document.querySelectorAll('[data-sitekey], [data-site-key], .g-recaptcha, .cf-turnstile');
      for (var n=0;n<nodes.length;n++){
        var el = nodes[n];
        out.hasWidget = true;
        var key = pickAttr(el);
        var cls = ((el.className||'')+' '+(el.id||'')).toLowerCase();
        var type = 'recaptcha';
        if (cls.indexOf('turnstile') >= 0 || cls.indexOf('cf-') >= 0) type = 'turnstile';
        if (el.getAttribute && (el.getAttribute('data-size')||'') === 'invisible') out.invisible = true;
        if (setKey(key, type, 'data-sitekey')) return JSON.stringify(out);
      }
      // --- grecaptcha runtime cfg ---
      try {
        if (window.___grecaptcha_cfg && window.___grecaptcha_cfg.clients) {
          var clients = window.___grecaptcha_cfg.clients;
          var keys = Object.keys(clients);
          for (var ci=0;ci<keys.length;ci++){
            var stack = [clients[keys[ci]]];
            var seen = 0;
            while (stack.length && seen < 400) {
              seen++;
              var cur = stack.pop();
              if (!cur || typeof cur !== 'object') continue;
              for (var p in cur) {
                try {
                  var v = cur[p];
                  if (typeof v === 'string' && /^6L[\w-]{20,}$/.test(v)) {
                    if (setKey(v, 'recaptcha', 'grecaptcha_cfg')) return JSON.stringify(out);
                  }
                  if (v && typeof v === 'object') stack.push(v);
                } catch(e){}
              }
            }
          }
        }
      } catch(e){}
      // --- script tags / inline HTML scan ---
      try {
        var html = document.documentElement.innerHTML || '';
        var m2 = html.match(/data-sitekey=["']([^"']+)["']/i);
        if (m2 && setKey(m2[1], out.type || 'recaptcha', 'html-data-sitekey')) return JSON.stringify(out);
        var m3 = html.match(/[?&]k=(6L[\w-]{20,})/);
        if (m3 && setKey(m3[1], 'recaptcha', 'html-k-param')) return JSON.stringify(out);
        var m4 = html.match(/sitekey["']?\s*[:=]\s*["']([^"']{10,})["']/i);
        if (m4 && setKey(m4[1], out.type || 'recaptcha', 'html-sitekey-assign')) return JSON.stringify(out);
        // turnstile sitekeys often start with 0x
        var m5 = html.match(/0x4[A-Za-z0-9_-]{20,}/);
        if (m5 && setKey(m5[0], 'turnstile', 'html-turnstile-key')) return JSON.stringify(out);
      } catch(e){}
      // presence hints without key yet
      if (document.querySelector('textarea#g-recaptcha-response, textarea[name="g-recaptcha-response"]')) {
        out.type = out.type || 'recaptcha';
        out.hasWidget = true;
      }
      if (document.querySelector('[name="cf-turnstile-response"]')) {
        out.type = out.type || 'turnstile';
        out.hasWidget = true;
      }
      return JSON.stringify(out);
    })();
    """.trimIndent()

    fun injectToken(type: String, token: String): String {
        val t = token
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
            .replace("\r", "")
        return when (type.lowercase()) {
            "turnstile" -> """
            (function(){
              var token = '$t';
              var inputs = document.querySelectorAll('[name="cf-turnstile-response"], input[name*="turnstile"]');
              if (!inputs.length) {
                var i = document.createElement('input');
                i.type = 'hidden'; i.name = 'cf-turnstile-response'; i.value = token;
                (document.querySelector('form')||document.body).appendChild(i);
              } else {
                for (var j=0;j<inputs.length;j++){ inputs[j].value = token; }
              }
              try {
                if (window.turnstile && window.turnstile.getResponse) { /* no-op */ }
              } catch(e){}
              return JSON.stringify({ok:true, type:'turnstile', len: token.length});
            })();
            """.trimIndent()
            else -> """
            (function(){
              var token = '$t';
              var areas = document.querySelectorAll('#g-recaptcha-response, textarea[name="g-recaptcha-response"], textarea.g-recaptcha-response');
              if (!areas.length) {
                var ta = document.createElement('textarea');
                ta.id = 'g-recaptcha-response'; ta.name = 'g-recaptcha-response';
                ta.style.display = 'none'; ta.value = token;
                (document.querySelector('form')||document.body).appendChild(ta);
                areas = [ta];
              }
              for (var i=0;i<areas.length;i++){
                areas[i].value = token;
                try { areas[i].innerHTML = token; } catch(e){}
              }
              try {
                var w = document.querySelector('.g-recaptcha');
                var cb = w && w.getAttribute('data-callback');
                if (cb && typeof window[cb] === 'function') window[cb](token);
              } catch(e){}
              try {
                if (typeof ___grecaptcha_cfg !== 'undefined') { /* present */ }
              } catch(e){}
              return JSON.stringify({ok:true, type:'recaptcha', len: token.length});
            })();
            """.trimIndent()
        }
    }
}
