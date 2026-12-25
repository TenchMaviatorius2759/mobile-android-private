"use strict";

(() => {
  const SAMPLE_CHARS = 4000;
  const MAX_NODES = 1200;
  const MIN_LETTERS = 40;
  const DOMINANT_FRACTION = 0.6;
  const MIXED_CYRILLIC_FRACTION = 0.3;
  const MAIN = "main, [role='main'], article";
  const IGNORE = "nav, aside, footer, [role='navigation'], [hidden], [aria-hidden='true'], " +
    "script, style, noscript, template, code, pre, textarea, [contenteditable='true']";
  const NON_LATIN = new Set(["ru", "uk", "be", "bg", "sr", "mk", "kk", "zh", "ja", "ko", "ar", "he", "el"]);
  const NON_CYRILLIC = new Set(["en", "fi", "de", "fr", "it", "es", "pt", "pl", "tr", "nl", "sv"]);
  const CYRILLIC = new Set(["ru", "uk", "be", "bg", "sr", "mk", "kk", "ky", "mn"]);
  const ENGLISH_WORDS = /\b(?:the|and|for|with|that|this|from|have|are|you|not|but|was|all)\b/gi;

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
    if (hits > 0 && best === "ru") return "ru";
    if (hits === 0) return "ru";
    return best;
  }

  function detect() {
    const main = document.querySelector(MAIN);
    const mainText = sampleText(main);
    const useMain = count(mainText, /\p{L}/gu) >= MIN_LETTERS;
    const text = useMain ? mainText : sampleText(document.body);
    const declared =
      code(useMain ? main.closest("[lang]")?.lang : document.documentElement.lang) ||
      code(document.documentElement.lang);
    const letters = count(text, /\p{L}/gu);
    if (letters < MIN_LETTERS) return { language: declared, sparse: true };

    const cyrillic = count(text, /\p{Script=Cyrillic}/gu);
    const latin = count(text, /\p{Script=Latin}/gu);
    if (cyrillic / letters >= DOMINANT_FRACTION) {
      return { language: cyrillicLanguage(text, declared), sparse: false };
    }
    if ((latin + cyrillic) / letters >= DOMINANT_FRACTION && cyrillic / letters >= MIXED_CYRILLIC_FRACTION) {
      return { language: cyrillicLanguage(text, declared), sparse: false };
    }
    if (latin / letters >= DOMINANT_FRACTION) {
      if (declared && !NON_LATIN.has(declared)) {
        return { language: declared, sparse: false };
      }
      if (count(text, ENGLISH_WORDS) >= 3) {
        return { language: "en", sparse: false };
      }
      return { language: NON_LATIN.has(declared) ? "" : declared, sparse: false };
    }
    const kana = count(text, /[\p{Script=Hiragana}\p{Script=Katakana}]/gu);
    const han = count(text, /\p{Script=Han}/gu);
    if ((kana + han) / letters >= DOMINANT_FRACTION) {
      if (kana >= 3 || declared === "ja") return { language: "ja", sparse: false };
      return { language: declared === "zh" || !declared ? "zh" : declared, sparse: false };
    }
    if (count(text, /\p{Script=Hangul}/gu) / letters >= DOMINANT_FRACTION) {
      return { language: "ko", sparse: false };
    }
    if (count(text, /\p{Script=Arabic}/gu) / letters >= DOMINANT_FRACTION) {
      return { language: declared && !NON_CYRILLIC.has(declared) ? declared : "ar", sparse: false };
    }
    if (count(text, /\p{Script=Hebrew}/gu) / letters >= DOMINANT_FRACTION) {
      return { language: "he", sparse: false };
    }
    if (count(text, /\p{Script=Greek}/gu) / letters >= DOMINANT_FRACTION) {
      return { language: "el", sparse: false };
    }
    return { language: NON_CYRILLIC.has(declared) || CYRILLIC.has(declared) ? "" : declared, sparse: false };
  }

  let lastUrl = "";
  let lastLang = "";
  let recheckTimer = null;
  let rechecksForUrl = 0;

  function report(result) {
    const lang = result.language || "und";
    const url = location.href;
    if (url === lastUrl && lang === lastLang) return;
    if (url !== lastUrl) {
      lastUrl = url;
      rechecksForUrl = 0;
    }
    lastLang = lang;
    browser.runtime.sendMessage({ cmd: "lang", lang }).catch(() => {});
  }

  function scheduleRecheck(delayMs) {
    clearTimeout(recheckTimer);
    recheckTimer = setTimeout(() => {
      rechecksForUrl++;
      report(detect());
    }, delayMs);
  }

  const first = detect();
  report(first);
  scheduleRecheck(first.sparse ? 700 : 1200);

  window.addEventListener("popstate", () => scheduleRecheck(500));
  window.addEventListener("hashchange", () => scheduleRecheck(500));

  if (document.body) {
    const observer = new MutationObserver(() => {
      if (location.href !== lastUrl) {
        rechecksForUrl = 0;
        scheduleRecheck(600);
      } else if (rechecksForUrl < 4) {
        scheduleRecheck(1000);
      }
    });
    observer.observe(document.body, { childList: true, subtree: true });
  }
})();
