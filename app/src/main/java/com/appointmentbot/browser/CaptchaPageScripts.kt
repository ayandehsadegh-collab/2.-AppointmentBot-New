package com.appointmentbot.browser

/**
 * JS helpers for detecting CAPTCHA on the live form page and injecting CapMonster tokens.
 * Detection covers reCAPTCHA v2 and Cloudflare Turnstile (common on gov forms).
 */
object CaptchaPageScripts {

    /** Returns JSON: {type, sitekey, invisible, url} */
    val DETECT = """
    (function(){
      var out = {type:null, sitekey:null, invisible:false, url: location.href};
      function pickKey(el){
        if (!el) return null;
        return el.getAttribute('data-sitekey') || el.getAttribute('data-site-key') || null;
      }
      // Turnstile widgets
      var ts = document.querySelector('.cf-turnstile, [data-sitekey].cf-turnstile, iframe[src*="challenges.cloudflare.com"]');
      var tsEl = document.querySelector('[data-sitekey]');
      if (tsEl && (tsEl.className+'' ).indexOf('cf-turnstile') >= 0) {
        out.type = 'turnstile';
        out.sitekey = pickKey(tsEl);
      }
      // reCAPTCHA widgets
      var gr = document.querySelector('.g-recaptcha, [data-sitekey].g-recaptcha');
      if (!out.sitekey && gr) {
        out.type = 'recaptcha';
        out.sitekey = pickKey(gr);
        var size = gr.getAttribute('data-size') || '';
        out.invisible = size === 'invisible';
      }
      // generic data-sitekey
      if (!out.sitekey) {
        var any = document.querySelector('[data-sitekey]');
        if (any) {
          out.sitekey = pickKey(any);
          var cls = (any.className||'') + ' ' + (any.id||'');
          if (cls.indexOf('turnstile') >= 0) out.type = 'turnstile';
          else out.type = out.type || 'recaptcha';
        }
      }
      // grecaptcha cfg fallback
      try {
        if (!out.sitekey && window.___grecaptcha_cfg && window.___grecaptcha_cfg.clients) {
          var clients = window.___grecaptcha_cfg.clients;
          for (var k in clients) {
            var c = clients[k];
            if (!c) continue;
            var stack = [c];
            while (stack.length) {
              var cur = stack.pop();
              if (!cur || typeof cur !== 'object') continue;
              for (var p in cur) {
                try {
                  var v = cur[p];
                  if (typeof v === 'string' && /^6L[\w-]{10,}$/.test(v)) {
                    out.sitekey = v; out.type = 'recaptcha'; break;
                  }
                  if (v && typeof v === 'object') stack.push(v);
                } catch(e){}
              }
              if (out.sitekey) break;
            }
            if (out.sitekey) break;
          }
        }
      } catch(e){}
      // textarea present often means challenge is on page
      if (!out.sitekey) {
        if (document.querySelector('textarea#g-recaptcha-response, textarea[name="g-recaptcha-response"]')) {
          out.type = out.type || 'recaptcha';
        }
        if (document.querySelector('[name="cf-turnstile-response"]')) {
          out.type = out.type || 'turnstile';
        }
      }
      return JSON.stringify(out);
    })();
    """.trimIndent()

    fun injectToken(type: String, token: String): String {
        val t = token.replace("\\", "\\\\").replace("'", "\\'")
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
                inputs.forEach(function(el){ el.value = token; });
              }
              return 'turnstile-injected';
            })();
            """.trimIndent()
            else -> """
            (function(){
              var token = '$t';
              var areas = document.querySelectorAll('#g-recaptcha-response, textarea[name="g-recaptcha-response"]');
              if (!areas.length) {
                var ta = document.createElement('textarea');
                ta.id = 'g-recaptcha-response'; ta.name = 'g-recaptcha-response';
                ta.style.display = 'none'; ta.value = token;
                (document.querySelector('form')||document.body).appendChild(ta);
              } else {
                areas.forEach(function(el){ el.value = token; el.innerHTML = token; });
              }
              // try callback if present on widget
              try {
                var w = document.querySelector('.g-recaptcha');
                var cb = w && w.getAttribute('data-callback');
                if (cb && typeof window[cb] === 'function') window[cb](token);
              } catch(e){}
              return 'recaptcha-injected';
            })();
            """.trimIndent()
        }
    }
}
