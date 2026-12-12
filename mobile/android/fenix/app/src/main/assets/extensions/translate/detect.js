/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Guesses the language of the page on the device, from its text and its lang
// attribute, so the app can skip offering a translation into the same
// language. Only the language code leaves the page; the text stays here.

(() => {
  const SAMPLE_CHARS = 4000;
  const MAX_NODES = 1200;
  const MIN_LETTERS = 40;
  const DOMINANT_FRACTION = 0.6;
  const MAIN = "main, [role='main'], article";
  const IGNORE = "nav, aside, footer, [role='navigation'], [hidden], [aria-hidden='true'], " +
    "script, style, noscript, template, code, pre, textarea, [contenteditable='true'], #rufox-translate-banner";
  const NON_LATIN = new Set(["ru", "uk", "be", "bg", "sr", "mk", "kk", "zh", "ja", "ko", "ar", "he", "el"]);
  const NON_CYRILLIC = new Set(["en", "fi", "de", "fr", "it", "es", "pt", "pl", "tr", "nl", "sv"]);
  const CYRILLIC = new Set(["ru", "uk", "be", "bg", "sr", "mk", "kk", "ky", "mn"]);

  // Letters that only some Cyrillic languages use.
  const CYRILLIC_MARKERS = {
    ru: /[ыэёЫЭЁ]/gu,
    uk: /[іїєґІЇЄҐ]/gu,
    be: /[ўЎ]/gu,
    sr: /[ђјљњћџЂЈЉЊЋЏ]/gu,
    kk: /[әғқңөұүһӘҒҚҢӨҰҮҺ]/gu,
    bg: /[ъЪ]/gu,
  };

  function sampleText(root) {
    if (!root) return "";
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    let text = "";
    let visited = 0;
    while (text.length < SAMPLE_CHARS && visited++ < MAX_NODES && walker.nextNode()) {
      const node = walker.currentNode;
      if (node.parentElement?.closest(IGNORE)) continue;
      text += node.nodeValue.slice(0, SAMPLE_CHARS - text.length) + " ";
    }
    return text;
  }

  function code(tag) {
    const language = (tag || "").trim().toLowerCase().split(/[-_]/)[0];
    return /^[a-z]{2,3}$/.test(language) && !["und", "mul"].includes(language) ? language : "";
  }

  function count(text, pattern) {
    return (text.match(pattern) || []).length;
  }

  function cyrillicLanguage(text, declared) {
    const scores = Object.entries(CYRILLIC_MARKERS)
      .map(([lang, pattern]) => [lang, count(text, pattern)])
      .sort((a, b) => b[1] - a[1]);
    const [best, hits] = scores[0];
    if (hits >= 2 && hits >= scores[1][1] * 2) return best;
    if (CYRILLIC.has(declared)) return declared;
    return hits > 0 && best === "ru" ? "ru" : "";
  }

  function detect() {
    const main = document.querySelector(MAIN);
    const mainText = sampleText(main);
    const useMain = count(mainText, /\p{L}/gu) >= MIN_LETTERS;
    const text = useMain ? mainText : sampleText(document.body);
    const declared = code(useMain ? main.closest("[lang]")?.lang : document.documentElement.lang);
    const letters = count(text, /\p{L}/gu);
    if (letters < MIN_LETTERS) return { language: declared, sparse: true };

    const cyrillic = count(text, /\p{Script=Cyrillic}/gu);
    const latin = count(text, /\p{Script=Latin}/gu);
    if (cyrillic / letters >= DOMINANT_FRACTION) {
      return { language: cyrillicLanguage(text, declared) };
    }
    if (latin / letters >= DOMINANT_FRACTION) {
      return { language: NON_LATIN.has(declared) ? "" : declared };
    }
    if ((latin + cyrillic) / letters >= DOMINANT_FRACTION) return { language: "mul" };
    return { language: NON_CYRILLIC.has(declared) || CYRILLIC.has(declared) ? "" : declared };
  }

  function report({ language }) {
    browser.runtime.sendMessage({ cmd: "lang", lang: language || "und" }).catch(() => {});
  }

  const first = detect();
  if (first.sparse) {
    setTimeout(() => report(detect()), 700);
  } else {
    report(first);
  }
})();
