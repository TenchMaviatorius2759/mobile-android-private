"use strict";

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
    '[translate="no"], .notranslate, [contenteditable=""], [contenteditable="true"]';
  const LETTER = /\p{L}/u;
  const CONCURRENCY = 2;

  const state = {
    active: false,
    options: null,
    originals: new Map(),
    done: new WeakSet(),
    observer: null,
    timer: null,
    generation: 0,
  };

  function reportStatus(status, error = "") {
    try {
      browser.runtime.sendMessage({ cmd: "status", state: status, error });
    } catch (_) {
    }
  }

  browser.runtime.onMessage.addListener(message => {
    if (!message) {
      return;
    }
    if (message.cmd === "restore") {
      restore(false);
      return;
    }
    if (message.cmd === "translate") {
      state.options = message;
      if (state.active) {
        restore(true);
      }
      translatePage();
      return;
    }
    if (message.cmd === "toggle") {
      state.options = message;
      if (state.active) {
        restore(false);
      } else {
        translatePage();
      }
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
    reportStatus("translating");
    const failed = await run(collect(document.body), generation);
    if (generation !== state.generation) {
      return;
    }
    if (failed && state.originals.size === 0) {
      state.active = false;
      reportStatus("error", failed.message || "");
      return;
    }
    reportStatus("translated");
    watch();
  }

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

  function restore(silent) {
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
    if (!silent) {
      reportStatus("original");
    }
  }
})();
