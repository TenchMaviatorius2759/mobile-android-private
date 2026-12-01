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

  function showBanner(text, canShowOriginal, canTranslate = false) {
    if (!state.banner) {
      const host = document.createElement("div");
      host.id = "rufox-translate-banner";
      host.style.cssText =
        "position:fixed;top:8px;left:50%;transform:translateX(-50%);z-index:2147483647;" +
        "max-width:calc(100% - 16px);";
      const shadow = host.attachShadow({ mode: "closed" });
      const style = document.createElement("style");
      style.textContent =
        ".b{display:flex;align-items:center;gap:8px;padding:8px 8px 8px 16px;border-radius:24px;" +
        "background:#2b2a33;color:#fbfbfe;font:14px/1.3 system-ui,sans-serif;box-shadow:0 2px 8px rgba(0,0,0,.35)}" +
        ".t{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}" +
        "button{border:0;border-radius:16px;padding:6px 12px;background:#52525e;color:#fbfbfe;font:inherit}" +
        ".x{background:transparent;padding:6px 8px}";
      const bar = document.createElement("div");
      bar.className = "b";
      const label = document.createElement("span");
      label.className = "t";
      const action = document.createElement("button");
      const close = document.createElement("button");
      close.className = "x";
      close.textContent = "✕";
      close.setAttribute("aria-label", state.options.labels.close);
      close.addEventListener("click", () => {
        host.remove();
        state.banner = null;
      });
      bar.append(label, action, close);
      shadow.append(style, bar);
      document.documentElement.append(host);
      state.banner = { host, label, action };
    }
    const { label, action } = state.banner;
    label.textContent = text;
    action.hidden = !(canShowOriginal || canTranslate);
    action.textContent = canShowOriginal ? state.options.labels.showOriginal : state.options.labels.translate;
    action.onclick = () => (state.active ? restore() : translatePage());
  }
})();
