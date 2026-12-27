package com.appointmentbot.browser

/** JS for form snapshot/restore and submit click without full page reload. */
object FormPageScripts {

    /** Dump all named inputs/selects/textareas as JSON object {name: value}. */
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
        // jsonObjectLiteral is already a JSON object string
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
            var els = document.querySelectorAll('[name="'+name+'"], #'+CSS.escape(name));
            if (!els.length) return;
            els.forEach(function(el){
              try {
                if (el.tagName === 'SELECT') {
                  el.value = val;
                  for (var i=0;i<el.options.length;i++){
                    if (el.options[i].value===val || el.options[i].text===val){ el.selectedIndex=i; break; }
                  }
                  el.dispatchEvent(new Event('change',{bubbles:true}));
                  return;
                }
                if (el.type === 'checkbox' || el.type === 'radio') {
                  el.checked = (el.value === val || val === 'on');
                  el.dispatchEvent(new Event('change',{bubbles:true}));
                  return;
                }
                if (el.type === 'file') return;
                el.focus();
                el.value = val;
                el.dispatchEvent(new Event('input',{bubbles:true}));
                el.dispatchEvent(new Event('change',{bubbles:true}));
              } catch(e){}
            });
          });
          return 'restored:' + Object.keys(data).length;
        })();
        """.trimIndent()
    }

    /** Click the main submit button on the appointment form. */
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
}
