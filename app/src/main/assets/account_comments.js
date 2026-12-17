// Legge i commenti YouTube dalla pagina "Le mie attività" di Google (in inglese, hl=en) e chiede
// alla pagina di caricarne altri. Non preme mai nulla oltre a "Load more". Non si basa sui nomi
// delle classi (cambiano spesso) ma su ciò che resta stabile: il pulsante "Delete activity item"
// presente in ogni voce, il link al video, le intestazioni con il giorno e l'ora.
(function () {
  var MONTH = '(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)';
  var DAY = new RegExp('^(?:(?:Mon|Tues?|Wed(?:nes)?|Thu(?:rs)?|Fri|Sat(?:ur)?|Sun)(?:day)?,?\\s+)?(?:Today|Yesterday|' + MONTH + '\\.?\\s+\\d{1,2}(?:,?\\s+\\d{4})?|\\d{1,2}\\s+' + MONTH + '\\.?(?:,?\\s+\\d{4})?)$', 'i');
  var TIME = /(?:^|\s)(\d{1,2}:\d{2}(?:\s*[AP]M)?)(?=$|\s|[•·])/i;
  var JUNK = /^(?:youtube|details|item details|comments?|more|more options|delete|open|[•·\s|]+)$/i;
  var SKIP = /^(?:SCRIPT|STYLE|SVG|BUTTON|NOSCRIPT|TEMPLATE|IMG)$/i;
  function clean(s) { return (s || '').replace(/\u00a0|\u202f/g, ' ').replace(/[\u200e\u200f]/g, '').trim(); }
  function videoLink(a) {
    try {
      var u = new URL(a.href, location.href);
      if (/(^|\.)google\.[a-z.]+$/.test(u.hostname) && u.searchParams.get('q')) u = new URL(u.searchParams.get('q'));
      var v = /youtu\.be$/.test(u.hostname) ? u.pathname.slice(1)
        : /(^|\.)youtube\.com$/.test(u.hostname) ? (u.searchParams.get('v') || (u.pathname.match(/^\/(?:shorts|live)\/([\w-]{11})/) || [])[1]) : null;
      return v && /^[\w-]{11}$/.test(v) ? { v: v, lc: u.searchParams.get('lc') || '' } : null;
    } catch (e) { return null; }
  }
  function label(b) { return clean(b.getAttribute('aria-label')); }
  var DELETE = /^delete activity item\b/i;
  var marks = Array.from(document.querySelectorAll('button[aria-label],[role="button"][aria-label]')).filter(function (b) { return DELETE.test(label(b)); });
  var byLink = !marks.length;
  if (byLink) marks = Array.from(document.querySelectorAll('a[href]')).filter(videoLink);
  // Conteggi per contenitore, calcolati una volta: con migliaia di voci si resta veloci.
  var keysIn = new Map(), daysIn = new Map();
  marks.forEach(function (m) {
    var k = byLink ? videoLink(m).v : m;
    for (var n = m; n; n = n.parentElement) { if (!keysIn.has(n)) keysIn.set(n, new Set()); keysIn.get(n).add(k); }
  });
  Array.from(document.body.getElementsByTagName('*')).forEach(function (e) {
    if (e.children.length || SKIP.test(e.tagName) || !DAY.test(clean(e.textContent))) return;
    for (var n = e; n; n = n.parentElement) daysIn.set(n, (daysIn.get(n) || 0) + 1);
  });
  function single(root) { return keysIn.get(root).size === 1; }
  function hasDay(n, except) { return (daysIn.get(n) || 0) > (daysIn.get(except) || 0); }
  function hasVideo(n) { return Array.from(n.tagName === 'A' ? [n] : n.querySelectorAll('a[href]')).some(videoLink); }
  var items = [], itemSet = new Set();
  marks.forEach(function (m) {
    var n = m;
    // Si sale fino al contenitore della voce, senza inglobare l'intestazione del giorno.
    while (n.parentElement && n.parentElement !== document.body && single(n.parentElement) &&
      !(hasVideo(n) && hasDay(n.parentElement, n))) n = n.parentElement;
    if (!itemSet.has(n)) { itemSet.add(n); items.push({ node: n, mark: m }); }
  });
  // Giorno di ogni voce: l'ultima intestazione incontrata prima di lei nella pagina.
  var days = new Map(), day = '';
  (function walk(n) {
    if (itemSet.has(n)) { days.set(n, day); return; }
    if (SKIP.test(n.tagName)) return;
    if (n.children.length === 0) { var t = clean(n.textContent); if (DAY.test(t)) day = t; return; }
    Array.from(n.children).forEach(walk);
  })(document.body);

  function blocks(n, out) {
    if (SKIP.test(n.tagName) || n.getAttribute('role') === 'button' || n.getAttribute('aria-hidden') === 'true' || /icon/i.test(String(n.className))) return out;
    var own = Array.from(n.childNodes).some(function (c) { return c.nodeType === 3 && clean(c.nodeValue); });
    if (own || n.tagName === 'A') { var t = clean(n.innerText || n.textContent); if (t) out.push({ t: t, n: n }); return out; }
    Array.from(n.children).forEach(function (c) { blocks(c, out); });
    return out;
  }
  var result = items.map(function (it) {
    var rest = byLink ? '' : label(it.mark).replace(DELETE, '').trim();
    var links = Array.from(it.node.querySelectorAll('a[href]')).map(function (a) { return { a: a, l: videoLink(a), t: clean(a.innerText || a.textContent) }; }).filter(function (x) { return x.l; });
    var lc = (links.find(function (x) { return x.l.lc; }) || { l: { lc: '' } }).l.lc;
    // Due link allo stesso video: il titolo e la miniatura, che come testo ha solo la durata.
    var titled = links.filter(function (x) { return x.t && !JUNK.test(x.t) && !/^(?:\d{1,2}:)?\d{1,3}:\d{2}$|^live$/i.test(x.t); });
    var main = titled[0];
    var title = main ? main.t : '';
    var time = '', texts = [];
    blocks(it.node, []).forEach(function (b) {
      if (JUNK.test(b.t)) return;
      var isTitle = main && (b.n === main.a || b.n.contains(main.a) || main.a.contains(b.n));
      if (isTitle) return;
      if (links.some(function (x) { return x !== main && x.a.contains(b.n); })) return;
      var m = b.t.length < 40 && b.t.match(TIME);
      if (m) { time = time || m[1]; return; }
      if (/^(?:commented|replied|reply|added a comment|on)(?:\s+(?:on|to))?:?$/i.test(b.t)) return;
      texts.push(b.t);
    });
    // Voci senza video: la frase sotto al commento dice perché ("Commented on a private video",
    // "… an unavailable video", "… Nome's post").
    var kind = '', owner = '', post = '';
    var about = texts.find(function (t) { return /^(?:Commented|Replied to a comment) on\s/.test(t); });
    var postLink = Array.from(it.node.querySelectorAll('a[href*="youtube.com/post/"],a[href*="/community?"]'))[0];
    if (postLink) {
      kind = 'post'; post = postLink.href;
      var row = postLink.parentElement && clean(postLink.parentElement.innerText || postLink.parentElement.textContent);
      var who = /^(?:Commented|Replied to a comment) on\s+(.+?)['’]s?\s+post$/i.exec(row || '');
      owner = who ? who[1] : '';
      texts = texts.filter(function (t) { return t !== row; });
      try { lc = lc || new URL(post).searchParams.get('lc') || ''; } catch (e) { }
    } else if (about && !title) {
      kind = /\bprivate video$/i.test(about) ? 'private' : /\b(?:unavailable|deleted|removed) video$/i.test(about) ? 'unavailable' : '';
      if (kind) texts = texts.filter(function (t) { return t !== about; });
    }
    // La pagina mostra solo l'inizio dei commenti lunghi; quello intero è nel nome del pulsante.
    var flat = function (t) { return t.replace(/\s+/g, ' ').replace(/\s*(?:…|\.\.\.)$/, ''); };
    var shown = texts.find(function (t) { return rest && (flat(rest).indexOf(flat(t)) === 0 || flat(t).indexOf(flat(rest)) === 0); });
    var text = shown ? (flat(rest).length > flat(shown).length ? rest : shown) : texts[0] || (rest !== title ? rest : '');
    return { v: links.length ? links[0].l.v : '', lc: lc, title: title, kind: kind, owner: owner, post: post, text: text, day: days.get(it.node) || '', time: time };
  }).filter(function (x) { return x.text; });

  // Altri commenti: pulsante "Load more" (fuori dalle voci) e scorrimento fino in fondo.
  Array.from(document.querySelectorAll('button,[role="button"]')).forEach(function (b) {
    if (/^(?:load|show|see) more$/i.test(clean(b.innerText)) && !items.some(function (i) { return i.node.contains(b); })) b.click();
  });
  window.scrollTo(0, document.documentElement.scrollHeight);
  Array.from(document.querySelectorAll('main,[role="main"],c-wiz,div')).forEach(function (e) {
    if (e.scrollHeight > e.clientHeight + 100 && e.clientHeight > 200 && /auto|scroll/.test(getComputedStyle(e).overflowY)) e.scrollTop = e.scrollHeight;
  });
  return JSON.stringify(result);
})()
