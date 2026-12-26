/* Loaded after the web app's own script. Swaps the parts that need a browser for Android ones,
   through the HexAndroid object that MainActivity provides. */
(() => {
  const app = window.HexAndroid, $ = id => document.getElementById(id);
  const b64 = bytes => { let s = ''; for (const x of bytes) s += String.fromCharCode(x); return btoa(s); };

  /* ---------- MIDI and backup files ---------- */
  const baseName = () => {
    const saved = (songs.get(S.songId)?.name || '').replace(/#/g, 's').replace(/[^\p{L}\p{N} ._-]/gu, '').replace(/^[ .]+|[ .]+$/g, '');
    return saved || `hex-chords-${S.prog[0] ? ascii(S.prog[0]).replace('#', 's') : 'beat'}-${S.bpm}bpm`;
  };
  const nothing = () => toast('Nothing to export yet. Add a chord or some drum hits.');

  window.exportMidi = () => {
    const all = midi('cbd'); if (!all) return nothing();
    app.save(baseName() + '.mid', b64(all));
  };
  const share = parts => {
    const files = parts.map(([which, suffix]) => [baseName() + suffix + '.mid', midi(which)]).filter(f => f[1]);
    if (!files.length) return nothing();
    app.share(JSON.stringify(files.map(([name, data]) => ({ name, data: b64(data) }))));
  };
  $('backup').onclick = () => {
    const data = JSON.stringify({ app: 'hex-chords', v: 1, songs: [...songs.values()] }, null, 1);
    app.save('hex-chords-songs.json', b64(new TextEncoder().encode(data)));
  };

  const drawWebPanels = drawPanels;
  window.drawPanels = () => {
    drawWebPanels();
    $('export').textContent = 'Save MIDI';
    $('export').insertAdjacentHTML('afterend', '<div class="row"><button id="share" style="flex:1">Share MIDI</button><button id="shareparts" style="flex:1">Share separate parts</button></div>');
    $('share').onclick = () => share([['cbd', '']]);
    $('shareparts').onclick = () => share([['c', '-chords'], ['b', '-bass'], ['d', '-drums']]);
  };
  drawPanels();

  /* ---------- Phone behaviour ---------- */
  // The web app's hold gesture calls this. A haptic tick needs no vibrate permission.
  navigator.vibrate = () => { app.haptic(); return true; };

  // Pads play as the finger lands, several at once. The click that follows a touch would play them again.
  const padAt = e => e.target.closest('[data-pad]');
  $('p5').addEventListener('pointerdown', e => { const b = padAt(e); if (b && !e.button) hitPad(+b.dataset.pad); });
  $('p5').addEventListener('click', e => { if (padAt(e) && e.detail) e.stopPropagation(); });
  document.head.insertAdjacentHTML('beforeend', '<style>#pads{touch-action:none}</style>');

  // WebView slows timers to one a second when hidden, which would make playback stutter, so stop cleanly.
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) return;
    if (playing) stop();
    setTimeout(() => { if (document.hidden && AC) AC.suspend(); }, 300);
  });

  // Back closes the hold menu, then the library, then the chord editor, then leaves the app.
  const menu = $('menu'), lib = $('lib'), edit = $('edit');
  window.hexBack = () => {
    if (!menu.hidden) closeMenu(); else if (lib.open) lib.close(); else if (S.sel) { S.sel = 0; drawProg(); }
  };
  const report = () => app.backCloses(!menu.hidden || lib.open || !edit.hidden);
  const watch = new MutationObserver(report);
  for (const el of [menu, lib, edit]) watch.observe(el, { attributes: true, attributeFilter: ['hidden', 'open'] });
  report();
})();
