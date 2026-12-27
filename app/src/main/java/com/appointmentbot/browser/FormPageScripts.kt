package com.appointmentbot.browser

object FormPageScripts {

    val SNAPSHOT = """
    (function(){
      var data = {};
      var nodes = document.querySelectorAll('input, select, textarea');
      nodes.forEach(function(el){
        try {
          var name = el.name || el.id;
          if (!name) return;
          if (el.type === 'file') {
            data[name] = el.files && el.files.length ? ('__file__:' + (el.files[0].name||'file')) : '';
            return;
          }
          if (el.type === 'checkbox' || el.type === 'radio') {
            if (el.checked) data[name] = el.value || 'on';
            return;
          }
          data[name] = el.value;
        } catch(e){}
      });
      return JSON.stringify(data);
    })();
    """.trimIndent()

    fun restore(jsonObjectLiteral: String): String {
        val escaped = jsonObjectLiteral
            .replace("\\", "\\\\")
            .replace("'", "\\'")
        return """
        (function(){
          var raw = '$escaped';
          var data = {};
          try { data = JSON.parse(raw); } catch(e) { return 'parse-error'; }
          Object.keys(data).forEach(function(name){
            var val = data[name];
            if (val === null || val === undefined) return;
            if (typeof val === 'string' && val.indexOf('__file__:') === 0) return;
            var els = document.getElementsByName(name);
            if (!els.length) {
              var byId = document.getElementById(name);
              if (byId) els = [byId];
            }
            if (!els || !els.length) return;
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              try {
                if (el.tagName === 'SELECT') {
                  el.value = val;
                  for (var j=0;j<el.options.length;j++){
                    if (el.options[j].value===val || el.options[j].text===val){ el.selectedIndex=j; break; }
                  }
                  el.dispatchEvent(new Event('change',{bubbles:true}));
                  continue;
                }
                if (el.type === 'checkbox' || el.type === 'radio') {
                  el.checked = (el.value === val || val === 'on');
                  el.dispatchEvent(new Event('change',{bubbles:true}));
                  continue;
                }
                if (el.type === 'file') continue;
                el.focus();
                el.value = val;
                el.dispatchEvent(new Event('input',{bubbles:true}));
                el.dispatchEvent(new Event('change',{bubbles:true}));
              } catch(e){}
            }
          });
          return 'restored:' + Object.keys(data).length;
        })();
        """.trimIndent()
    }

    val CLICK_SUBMIT = """
    (function(){
      var btn = document.querySelector('button[type="submit"], input[type="submit"], button.submit, #submit, [name="submit"]');
      if (!btn) {
        var buttons = Array.prototype.slice.call(document.querySelectorAll('button, input[type="button"]'));
        btn = buttons.find(function(b){
          var t = ((b.innerText||b.value||'')+'').toLowerCase();
          return t.indexOf('submit')>=0 || t.indexOf('ارسال')>=0 || t.indexOf('ثبت')>=0;
        }) || null;
      }
      if (!btn) return JSON.stringify({ok:false, error:'submit-not-found'});
      try {
        btn.click();
        return JSON.stringify({ok:true, at: Date.now(), label: (btn.innerText||btn.value||'submit')});
      } catch(e) {
        return JSON.stringify({ok:false, error: String(e)});
      }
    })();
    """.trimIndent()

    /**
     * Live DOM after JS mutations (not the original network HTML alone).
     * Returns outerHTML of documentElement.
     */
    val CAPTURE_HTML = """
    (function(){
      try {
        if (!document || !document.documentElement) return '';
        // Prefer full serialized DOM including open tags / current form values
        var html = document.documentElement.outerHTML;
        if (!html || html.length < 20) {
          html = document.documentElement.innerHTML || '';
        }
        return html;
      } catch (e) {
        return '';
      }
    })();
    """.trimIndent()
}
