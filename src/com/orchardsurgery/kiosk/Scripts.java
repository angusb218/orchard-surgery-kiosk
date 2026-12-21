package com.orchardsurgery.kiosk;

/** JavaScript the app adds to pages it shows. */
final class Scripts {
    private Scripts() {}

    /** Turns a Java string into a JavaScript string literal. */
    static String js(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '\\': b.append("\\\\"); break;
                case '"': b.append("\\\""); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '<': b.append("\\u003c"); break;
                default: b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    /**
     * Added to every surgery/appointment page. Finds the NHS login and Airmid
     * buttons, greys them out and swallows any tap on them. It keeps watching
     * because the appointment form changes without reloading the page.
     * Also tells the app when the patient is typing, so typing counts as activity.
     */
    static String blocker() {
        return "(function(){\n"
            + "if (window.__kioskBlockScan) { window.__kioskBlockScan(); return; }\n"
            + "var RX = new RegExp(" + js(Config.BLOCKED_BUTTON_PATTERN) + ", 'i');\n"
            + "var BSEL = " + js(Config.BLOCKED_BUTTON_SELECTOR) + ";\n"
            + "var FRX = new RegExp(" + js(Config.BLOCKED_FORM_ACTION_PATTERN) + ", 'i');\n"
            + "function formBlocked(f){ return !!f && (f.hasAttribute('data-kiosk-blocked-form') || FRX.test(f.action || '') || FRX.test(f.getAttribute('action') || '')); }\n"
            + "function isBlocked(el){ try { if (el.matches(BSEL)) return true; } catch(e){}\n"
            + "  if (el.form && formBlocked(el.form) && /^(submit|image)$/i.test(el.type || '')) return true;\n"
            + "  return RX.test(sig(el)); }\n"
            + "var SEL = 'a,button,input,select,label,summary,[role=button],[role=link],[role=radio],"
            +           "[role=option],[role=menuitem],[role=tab],[onclick],[tabindex]';\n"
            + "var ATTRS = ['aria-label','title','value','href','alt','name','id','data-testid','formaction'];\n"
            + "function sig(el){\n"
            + "  var s = '';\n"
            + "  try { var t = el.innerText || el.textContent || ''; if (t.length <= 160) s += ' ' + t; } catch(e){}\n"
            + "  for (var i=0;i<ATTRS.length;i++){ var v = el.getAttribute && el.getAttribute(ATTRS[i]); if (v) s += ' ' + v; }\n"
            + "  var kids = el.querySelectorAll ? el.querySelectorAll('img,svg,title,[aria-label]') : [];\n"
            + "  for (var k=0;k<kids.length && k<6;k++){ var c = kids[k];\n"
            + "    s += ' ' + (c.getAttribute('alt')||'') + ' ' + (c.getAttribute('aria-label')||'') + ' ' + (c.getAttribute('src')||'');\n"
            + "    if (c.tagName && c.tagName.toLowerCase()==='title') s += ' ' + c.textContent; }\n"
            + "  return s;\n"
            + "}\n"
            + "function mark(el){\n"
            + "  if (!el || el.nodeType!==1 || el.hasAttribute('data-kiosk-blocked')) return;\n"
            + "  el.setAttribute('data-kiosk-blocked','1');\n"
            + "  el.setAttribute('aria-disabled','true');\n"
            + "  // Not disabled on purpose: a disabled button ignores taps silently, and we want to explain.\n"
            + "  if (el.tagName==='A' && el.hasAttribute('href')) { el.setAttribute('data-kiosk-href', el.getAttribute('href')); el.removeAttribute('href'); }\n"
            + "  if (el.tagName==='LABEL' && el.control) mark(el.control);\n"
            + "}\n"
            + "function scan(){\n"
            + "  try {\n"
            + "    var n = document.querySelectorAll(SEL);\n"
            + "    for (var i=0;i<n.length;i++){ var el=n[i]; if (!el.hasAttribute('data-kiosk-blocked') && isBlocked(el)) mark(el); }\n"
            + "    var f = document.querySelectorAll('form');\n"
            + "    for (var j=0;j<f.length;j++){ if (FRX.test(f[j].action||'') || RX.test(f[j].getAttribute('action')||'')) f[j].setAttribute('data-kiosk-blocked-form','1'); }\n"
            + "    if (!document.getElementById('kiosk-block-style') && (document.head||document.documentElement)) {\n"
            + "      var st = document.createElement('style'); st.id = 'kiosk-block-style';\n"
            + "      st.textContent = '[data-kiosk-blocked]{opacity:.35!important;filter:grayscale(1)!important;cursor:not-allowed!important;}'\n"
            + "        + 'a[data-kiosk-blocked]::after,button[data-kiosk-blocked]::after,[role=button][data-kiosk-blocked]::after,label[data-kiosk-blocked]::after'\n"
            + "        + '{content:\" (not available on this tablet)\";font-size:.8em;font-weight:normal;}';\n"
            + "      (document.head||document.documentElement).appendChild(st);\n"
            + "    }\n"
            + "  } catch(e){}\n"
            + "}\n"
            + "function blockedTarget(t){\n"
            + "  for (var el=t, d=0; el && el.nodeType===1 && d<8; el=el.parentElement, d++){\n"
            + "    if (el.hasAttribute('data-kiosk-blocked')) return el;\n"
            + "    if (el.matches && el.matches(SEL) && isBlocked(el)) { mark(el); return el; }\n"
            + "  }\n"
            + "  return null;\n"
            + "}\n"
            + "var lastNotify = 0;\n"
            + "function notify(){ if (Date.now()-lastNotify > 1500) { lastNotify = Date.now(); try { KioskBridge.blocked(); } catch(e){} } }\n"
            + "function guard(e){\n"
            + "  var b = blockedTarget(e.target); if (!b) return;\n"
            + "  e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation();\n"
            + "  if (e.type==='click' || e.type==='keydown') notify();\n"
            + "}\n"
            + "['click','auxclick','dblclick','mousedown','mouseup','pointerdown','pointerup','touchstart','touchend','keydown']"
            + ".forEach(function(t){ window.addEventListener(t, guard, {capture:true, passive:false}); });\n"
            + "window.addEventListener('submit', function(e){\n"
            + "  var f = e.target, s = e.submitter;\n"
            + "  if (formBlocked(f) || (f && RX.test(f.getAttribute('action')||'')) || (s && blockedTarget(s))) {\n"
            + "    e.preventDefault(); e.stopImmediatePropagation(); notify(); }\n"
            + "}, true);\n"
            + "var lastActive = 0;\n"
            + "function active(){ if (Date.now()-lastActive > 5000) { lastActive = Date.now(); try { KioskBridge.activity(); } catch(e){} } }\n"
            + "window.addEventListener('input', active, true);\n"
            + "window.addEventListener('keydown', active, true);\n"
            + "var pending = false;\n"
            + "function later(){ if (pending) return; pending = true; setTimeout(function(){ pending = false; scan(); }, 150); }\n"
            + "try { new MutationObserver(later).observe(document.documentElement, {subtree:true, childList:true, attributes:true, attributeFilter:['href','value','aria-label','src','class']}); } catch(e){}\n"
            + "document.addEventListener('DOMContentLoaded', scan);\n"
            + "setInterval(scan, 2000);\n"
            + "window.__kioskBlockScan = scan;\n"
            + "scan();\n"
            + "})();";
    }

    /**
     * Added to the hidden Wi-Fi sign-in page: ticks the tick boxes (apart from
     * marketing opt-ins) and presses the sign-in button.
     */
    static String portalAutoSignIn() {
        StringBuilder patterns = new StringBuilder("[");
        for (int i = 0; i < Config.PORTAL_BUTTON_PATTERNS.length; i++) {
            if (i > 0) patterns.append(',');
            patterns.append(js(Config.PORTAL_BUTTON_PATTERNS[i]));
        }
        patterns.append(']');
        return "(function(){\n"
            + "var PATTERNS = " + patterns + ".map(function(p){ return new RegExp(p,'i'); });\n"
            + "var AVOID = new RegExp(" + js(Config.PORTAL_AVOID_PATTERN) + ", 'i');\n"
            + "var CB_AVOID = new RegExp(" + js(Config.PORTAL_CHECKBOX_AVOID_PATTERN) + ", 'i');\n"
            + "function report(m){ try { PortalBridge.report(String(m)); } catch(e){} }\n"
            + "function txt(el){ return ((el.innerText||'')+' '+(el.value||'')+' '+(el.getAttribute('aria-label')||'')+' '+(el.title||'')).replace(/\\s+/g,' ').trim(); }\n"
            + "function vis(el){ var r = el.getBoundingClientRect(), s = getComputedStyle(el); return s.display!=='none' && s.visibility!=='hidden' && (r.width>0 || r.height>0); }\n"
            + "function cbLabel(cb){ var t=''; if (cb.labels) for (var i=0;i<cb.labels.length;i++) t += ' ' + cb.labels[i].innerText;\n"
            + "  var p = cb.parentElement; if (p) t += ' ' + (p.innerText||'').slice(0,300); return t; }\n"
            + "function tick(){\n"
            + "  var n = 0, boxes = document.querySelectorAll('input[type=checkbox]');\n"
            + "  for (var i=0;i<boxes.length;i++){ var cb = boxes[i];\n"
            + "    if (cb.checked || cb.disabled || CB_AVOID.test(cbLabel(cb))) continue;\n"
            + "    try { cb.click(); } catch(e){}\n"
            + "    if (!cb.checked) { cb.checked = true; cb.dispatchEvent(new Event('input',{bubbles:true})); cb.dispatchEvent(new Event('change',{bubbles:true})); }\n"
            + "    n++; }\n"
            + "  var roles = document.querySelectorAll('[role=checkbox][aria-checked=false]');\n"
            + "  for (var j=0;j<roles.length;j++){ if (!CB_AVOID.test(roles[j].innerText||'')) { roles[j].click(); n++; } }\n"
            + "  return n;\n"
            + "}\n"
            + "function findButton(){\n"
            + "  var groups = [document.querySelectorAll('button,input[type=submit],input[type=button],[role=button]'), document.querySelectorAll('a')];\n"
            + "  for (var p=0;p<PATTERNS.length;p++) for (var g=0;g<groups.length;g++) for (var i=0;i<groups[g].length;i++){\n"
            + "    var el = groups[g][i]; if (!vis(el)) continue; var t = txt(el);\n"
            + "    if (!t || t.length > 60 || AVOID.test(t)) continue;\n"
            + "    if (PATTERNS[p].test(t)) return el; }\n"
            + "  return null;\n"
            + "}\n"
            + "var tries = 0, ticked = 0;\n"
            + "function attempt(){\n"
            + "  tries++; ticked += tick();\n"
            + "  var b = findButton();\n"
            + "  if (b && !(b.disabled || b.getAttribute('aria-disabled')==='true')) { report('pressed \"' + txt(b) + '\" after ticking ' + ticked + ' box(es)'); b.click(); return; }\n"
            + "  if (tries < 15) { setTimeout(attempt, 700); return; }\n"
            + "  var f = document.querySelector('form');\n"
            + "  if (f) { report('no button found; submitted the form'); try { f.requestSubmit ? f.requestSubmit() : f.submit(); } catch(e){ f.submit(); } return; }\n"
            + "  report('no sign-in button found on ' + location.href);\n"
            + "}\n"
            + "setTimeout(attempt, 300);\n"
            + "})();";
    }

    /** The page shown in place of anything that is blocked. */
    static String blockedPage(String message) {
        String safe = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<!DOCTYPE html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
            + "<style>body{font-family:sans-serif;background:#f0f4f5;color:#212b32;display:flex;"
            + "align-items:center;justify-content:center;height:100vh;margin:0;text-align:center}"
            + "div{max-width:640px;padding:32px}h1{font-size:30px}p{font-size:22px}"
            + "button{font-size:22px;padding:16px 32px;border:0;border-radius:10px;background:#005eb8;color:#fff}</style>"
            + "</head><body><div><h1>Not available on this tablet</h1><p>" + safe + "</p>"
            + "<p><button onclick='history.back()'>Go back</button></p></div></body></html>";
    }
}
