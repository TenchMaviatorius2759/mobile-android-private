/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Translates the visible text of the page in place. Only text nodes change,
// through nodeValue, so translated text can never become markup. The original
// of every changed node is kept to switch back.

(() => {
  if (window.__rufoxTranslate) {
    return;
  }
  window.__rufoxTranslate = true;

  const SKIP_TAGS = new Set([
    "SCRIPT", "STYLE", "NOSCRIPT", "TEMPLATE", "CODE", "PRE", "KBD", "SAMP", "VAR",
    "TEXTAREA", "INPUT", "SELECT", "OPTION", "SVG", "MATH", "CANVAS", "IFRAME",
  ]);
  const SKIP_SELECTOR =
    '[translate="no"], .notranslate, [contenteditable=""], [contenteditable="true"], #rufox-translate-banner';
  const LETTER = /\p{L}/u;
  const CONCURRENCY = 2;

  const state = {
    active: false,
    options: null,
    originals: new Map(),
    done: new WeakSet(),
    observer: null,
    timer: null,
    banner: null,
    generation: 0,
  };

  browser.runtime.onMessage.addListener(message => {
    if (!message || message.cmd !== "toggle") {
      return;
    }
    state.options = message;
    if (state.active) {
      restore();
    } else {
      translatePage();
    }
  });

  function acceptNode(node) {
    const text = node.nodeValue;
    if (!text || !LETTER.test(text) || state.done.has(node)) {
      return NodeFilter.FILTER_REJECT;
    }
    const parent = node.parentElement;
    if (!parent || SKIP_TAGS.has(parent.tagName.toUpperCase()) || parent.closest(SKIP_SELECTOR)) {
      return NodeFilter.FILTER_REJECT;
    }
    return NodeFilter.FILTER_ACCEPT;
  }

  function collect(root) {
    const nodes = [];
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, { acceptNode });
    while (walker.nextNode()) {
      nodes.push(walker.currentNode);
    }
    // What the user is looking at goes first.
    const height = window.innerHeight;
    const near = [];
    const far = [];
    for (const node of nodes) {
      const rect = node.parentElement.getBoundingClientRect();
      (rect.bottom > -height && rect.top < 2 * height ? near : far).push(node);
    }
    return near.concat(far);
  }

  function batches(nodes) {
    const maxTexts = state.options.limits.texts;
    const maxChars = state.options.limits.chars;
    const result = [];
    let current = [];
    let chars = 0;
    for (const node of nodes) {
      const core = node.nodeValue.trim();
      if (core.length > maxChars) {
        continue;
      }
      if (current.length >= maxTexts || chars + core.length > maxChars) {
        result.push(current);
        current = [];
        chars = 0;
      }
      current.push(node);
      chars += core.length;
    }
    if (current.length) {
      result.push(current);
    }
    return result;
  }

  async function translateBatch(batch, generation) {
    const texts = batch.map(node => node.nodeValue.trim());
    const reply = await browser.runtime.sendMessage({ cmd: "tr", texts });
    if (generation !== state.generation || !state.active) {
      return;
    }
    if (!reply || !reply.ok || !Array.isArray(reply.texts) || reply.texts.length !== batch.length) {
      throw new Error((reply && reply.error) || "bad reply");
    }
    batch.forEach((node, i) => {
      const original = node.nodeValue;
      const translated = String(reply.texts[i]);
      state.done.add(node);
      if (!translated || translated === original.trim()) {
        return;
      }
      const lead = original.match(/^\s*/)[0];
      const trail = original.match(/\s*$/)[0];
      if (!state.originals.has(node)) {
        state.originals.set(node, original);
      }
      node.nodeValue = lead + translated + trail;
    });
  }

  async function run(nodes, generation) {
    const queue = batches(nodes);
    let failed = null;
    const worker = async () => {
      while (queue.length && generation === state.generation) {
        try {
          await translateBatch(queue.shift(), generation);
        } catch (e) {
          failed = e;
          queue.length = 0;
        }
      }
    };
    await Promise.all(Array.from({ length: CONCURRENCY }, worker));
    return failed;
  }

  async function translatePage() {
    if (!document.body) {
      return;
    }
    state.active = true;
    const generation = ++state.generation;
    showBanner(state.options.labels.translating, false);
    const failed = await run(collect(document.body), generation);
    if (generation !== state.generation) {
      return;
    }
    if (failed && state.originals.size === 0) {
      state.active = false;
      showBanner(`${state.options.labels.failed}: ${failed.message}`, false);
      return;
    }
    showBanner(state.options.labels.translated, true);
    watch();
  }

  // New content (infinite feeds, opened comments) is translated as it appears.
  function watch() {
    if (state.observer) {
      return;
    }
    state.observer = new MutationObserver(() => {
      clearTimeout(state.timer);
      state.timer = setTimeout(() => {
        if (state.active) {
          run(collect(document.body), state.generation);
        }
      }, 800);
    });
    state.observer.observe(document.body, { childList: true, subtree: true });
  }

  function restore() {
    state.generation++;
    state.active = false;
    clearTimeout(state.timer);
    if (state.observer) {
      state.observer.disconnect();
      state.observer = null;
    }
    for (const [node, original] of state.originals) {
      node.nodeValue = original;
    }
    state.originals.clear();
    state.done = new WeakSet();
    showBanner(state.options.labels.original, false, true);
  }

  // Material 3 Expressive card at the bottom, above the toolbar. Swipe it sideways or down to hide it.
  function showBanner(text, canShowOriginal, canTranslate = false) {
    if (!state.banner) {
      const host = document.createElement("div");
      host.id = "rufox-translate-banner";
      host.style.cssText =
        "position:fixed;left:0;right:0;bottom:0;z-index:2147483647;display:flex;justify-content:center;" +
        "padding:0 12px calc(12px + env(safe-area-inset-bottom));pointer-events:none;";
      const shadow = host.attachShadow({ mode: "closed" });
      const style = document.createElement("style");
      style.textContent = `
        :host { all: initial; }
        .b { --bg:#f3edf7; --fg:#1d1b20; --sub:#49454f; --tonal:#e8def8; --on-tonal:#1d192b; --icon:#6750a4;
          pointer-events:auto; touch-action:none; box-sizing:border-box; width:100%; max-width:560px;
          display:flex; align-items:center; gap:12px; padding:12px 8px 12px 16px; border-radius:28px;
          background:var(--bg); color:var(--fg); font:14px/20px Roboto,system-ui,sans-serif;
          box-shadow:0 2px 6px rgba(0,0,0,.15),0 6px 16px rgba(0,0,0,.18);
          transform:translateY(24px); opacity:0; transition:transform .35s cubic-bezier(.2,0,0,1),opacity .2s; }
        .b.shown { transform:none; opacity:1; }
        .b.drag { transition:none; }
        @media (prefers-color-scheme: dark) {
          .b { --bg:#2b2930; --fg:#e6e0e9; --sub:#cac4d0; --tonal:#4a4458; --on-tonal:#e8def8; --icon:#d0bcff; }
        }
        .i { flex:none; width:40px; height:40px; border-radius:50%; display:grid; place-items:center;
          background:var(--tonal); color:var(--icon); }
        .i svg { width:24px; height:24px; fill:currentColor; }
        .txt { flex:1; min-width:0; }
        .t { font-weight:500; font-size:15px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
        .s { color:var(--sub); font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
        .s:empty { display:none; }
        button { flex:none; border:0; border-radius:20px; min-height:40px; padding:0 16px; font:500 14px/20px inherit;
          font-family:inherit; background:var(--tonal); color:var(--on-tonal); }
        button[hidden] { display:none; }
        .x { padding:0; width:40px; background:transparent; color:var(--sub); font-size:18px; }
      `;
      const bar = document.createElement("div");
      bar.className = "b";
      bar.setAttribute("role", "status");
      const icon = document.createElement("div");
      icon.className = "i";
      const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      svg.setAttribute("viewBox", "0 0 24 24");
      svg.setAttribute("aria-hidden", "true");
      const path = document.createElementNS("http://www.w3.org/2000/svg", "path");
      path.setAttribute(
        "d",
        "M12.87 15.07l-2.54-2.51.03-.03A17.52 17.52 0 0 0 14.07 6H17V4h-7V2H8v2H1v2h11.17C11.5 7.92 10.44 " +
          "9.75 9 11.35 8.07 10.32 7.3 9.19 6.69 8h-2c.73 1.63 1.73 3.17 2.98 4.56l-5.09 5.02L4 19l5-5 " +
          "3.11 3.11.76-2.04zM18.5 10h-2L12 22h2l1.12-3h4.75L21 22h2l-4.5-12zm-2.62 7l1.62-4.33L19.12 17h-3.24z"
      );
      svg.append(path);
      icon.append(svg);
      const texts = document.createElement("div");
      texts.className = "txt";
      const label = document.createElement("div");
      label.className = "t";
      const sub = document.createElement("div");
      sub.className = "s";
      texts.append(label, sub);
      const action = document.createElement("button");
      const close = document.createElement("button");
      close.className = "x";
      close.textContent = "✕";
      close.setAttribute("aria-label", state.options.labels.close);
      close.addEventListener("click", () => hideBanner());
      bar.append(icon, texts, action, close);
      shadow.append(style, bar);
      document.documentElement.append(host);
      enableSwipe(bar);
      state.banner = { host, bar, label, sub, action };
      requestAnimationFrame(() => requestAnimationFrame(() => bar.classList.add("shown")));
    }
    const { label, sub, action } = state.banner;
    label.textContent = text;
    sub.textContent = state.options.labels.provider || "";
    action.hidden = !(canShowOriginal || canTranslate);
    action.textContent = canShowOriginal ? state.options.labels.showOriginal : state.options.labels.translate;
    action.onclick = () => (state.active ? restore() : translatePage());
  }

  function hideBanner(dx = 0, dy = 0) {
    const banner = state.banner;
    if (!banner) {
      return;
    }
    state.banner = null;
    banner.bar.classList.remove("drag");
    banner.bar.style.transform = `translate(${dx}px, ${dy}px)`;
    banner.bar.style.opacity = "0";
    setTimeout(() => banner.host.remove(), 250);
  }

  function enableSwipe(bar) {
    let startX = 0;
    let startY = 0;
    let dx = 0;
    let dy = 0;
    let dragging = false;
    bar.addEventListener("pointerdown", event => {
      if (event.target.closest && event.target.closest("button")) {
        return;
      }
      dragging = true;
      startX = event.clientX;
      startY = event.clientY;
      dx = 0;
      dy = 0;
      bar.classList.add("drag");
      bar.setPointerCapture(event.pointerId);
    });
    bar.addEventListener("pointermove", event => {
      if (!dragging) {
        return;
      }
      dx = event.clientX - startX;
      dy = Math.max(0, event.clientY - startY);
      bar.style.transform = `translate(${dx}px, ${dy}px)`;
      bar.style.opacity = String(Math.max(0.2, 1 - Math.max(Math.abs(dx) / bar.offsetWidth, dy / 120)));
    });
    const end = () => {
      if (!dragging) {
        return;
      }
      dragging = false;
      if (Math.abs(dx) > bar.offsetWidth * 0.3) {
        hideBanner(Math.sign(dx) * bar.offsetWidth, 0);
      } else if (dy > 48) {
        hideBanner(0, bar.offsetHeight + 24);
      } else {
        bar.classList.remove("drag");
        bar.style.transform = "";
        bar.style.opacity = "";
      }
    };
    bar.addEventListener("pointerup", end);
    bar.addEventListener("pointercancel", end);
  }
})();
