/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Guesses the language of the page on the device, from its text and its lang
// attribute, so the app can skip offering a translation into the same
// language. Only the language code leaves the page; the text stays here.

(() => {
  const SAMPLE_CHARS = 4000;
  const MIN_LETTERS = 40;
  const SKIP_TAGS = new Set(["SCRIPT", "STYLE", "NOSCRIPT", "TEMPLATE", "CODE", "PRE", "TEXTAREA"]);

  // Letters that only some Cyrillic languages use.
  const CYRILLIC_MARKERS = {
    ru: /[ыэёЫЭЁ]/gu,
    uk: /[іїєґІЇЄҐ]/gu,
    be: /[ўЎ]/gu,
    sr: /[ђјљњћџЂЈЉЊЋЏ]/gu,
    kk: /[әғқңөұүһӘҒҚҢӨҰҮҺ]/gu,
    bg: /[ъЪ]/gu,
  };

  function sampleText() {
    const body = document.body;
    if (!body) {
      return "";
    }
    const walker = document.createTreeWalker(body, NodeFilter.SHOW_TEXT, {
      acceptNode(node) {
        const parent = node.parentElement;
        return parent && !SKIP_TAGS.has(parent.tagName) ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT;
      },
    });
    let text = "";
    while (text.length < SAMPLE_CHARS && walker.nextNode()) {
      text += walker.currentNode.nodeValue + " ";
    }
    return text.slice(0, SAMPLE_CHARS);
  }

  function count(text, pattern) {
    return (text.match(pattern) || []).length;
  }

  function cyrillicLanguage(text) {
    const scores = {};
    for (const [lang, pattern] of Object.entries(CYRILLIC_MARKERS)) {
      scores[lang] = count(text, pattern);
    }
    const best = Object.entries(scores)
      .filter(([lang]) => lang !== "bg")
      .sort((a, b) => b[1] - a[1])[0];
    if (best && best[1] > 0) {
      return best[0];
    }
    // Bulgarian has none of the letters above but uses ъ a lot.
    return scores.bg > 0 ? "bg" : "ru";
  }

  function detect() {
    const declared = (document.documentElement.lang || "").trim().toLowerCase().split(/[-_]/)[0];
    const text = sampleText();
    const letters = count(text, /\p{L}/gu);
    if (letters < MIN_LETTERS) {
      return /^[a-z]{2,3}$/.test(declared) ? declared : "";
    }
    const cyrillic = count(text, /\p{Script=Cyrillic}/gu);
    const latin = count(text, /\p{Script=Latin}/gu);
    if (cyrillic / letters > 0.5) {
      return cyrillicLanguage(text);
    }
    // Text in Latin letters: the lang attribute is the best guess we have, unless it
    // names a language written in another script.
    if (latin / letters > 0.5) {
      const nonLatin = new Set(["ru", "uk", "be", "bg", "sr", "mk", "kk", "zh", "ja", "ko", "ar", "he", "el"]);
      return /^[a-z]{2,3}$/.test(declared) && !nonLatin.has(declared) ? declared : "";
    }
    return /^[a-z]{2,3}$/.test(declared) ? declared : "";
  }

  const lang = detect();
  if (lang) {
    browser.runtime.sendMessage({ cmd: "lang", lang }).catch(() => {});
  }
})();
